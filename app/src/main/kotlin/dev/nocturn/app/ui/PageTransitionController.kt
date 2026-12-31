package dev.nocturn.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.navigation3.scene.Scene
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventTransitionState
import dev.nocturn.app.ui.state.AppTab
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Single record per `contentKey` rendered in the host's single keyed loop.
 *
 * A record moves between being an active stack entry, an outgoing pop exit, or a fading tab-switch
 * layer **in place** — it never moves between composable call sites, so Nav3's `SaveableStateProvider`
 * / `movableContent` never see cross-call-site forget+remember collisions.
 */
@Stable
internal class PageRecord(
    val contentKey: String,
    slot: Float,
    initialScene: Scene<ScreenDestination>,
) {
    var slot: Float by mutableFloatStateOf(slot)
        internal set

    var scene: Scene<ScreenDestination> by mutableStateOf(initialScene)
        internal set

    var inBackStack: Boolean by mutableStateOf(true)
        internal set

    var isCurrent: Boolean by mutableStateOf(false)
        internal set

    var zOrder: Float by mutableFloatStateOf(slot)
        internal set

    /** Non-null when this record is fading out as a tab-switch snapshot at a fixed position. */
    var exitDelta: Float? by mutableStateOf(null)
        internal set

    var exitSlideSign: Float by mutableFloatStateOf(1f)
        internal set

    val tabExitAlpha: Animatable<Float, AnimationVector1D> = Animatable(1f, Float.VectorConverter)

    var exitJob: Job? = null
}

/**
 * Single-owner state machine driving Navigation 3 page transitions along one continuous coordinate.
 *
 * Invariants:
 * - `position` is a critically damped [Animatable] in stack-index units (`0` = tab root, `1` = first
 *   pushed page, ...). Retargets never overshoot the target index.
 * - Predictive back finger progress maps linearly onto stack position via sequential `snapTo` — never
 *   scrubs a spring's wall-clock timeline and never runs overlapping seeks.
 * - Release velocity is bounded by `omega * distance` so a critically damped spring carries momentum
 *   monotonically without ever crossing the target index.
 * - Active window is `{activeLastIndex, floor(position), ceil(position)}` plus visible outgoing
 *   records: one active page at rest, full viewport coverage during motion, exact disposal at rest.
 * - `RESUMED` belongs to the current route page immediately, never gated on spring tail frames.
 */
@Immutable
internal data class RenderLayer(
    val contentKey: String,
    val slot: Float,
    val scene: Scene<ScreenDestination>,
    val isCurrent: Boolean,
    val zOrder: Float,
    val exitDelta: Float?,
    val exitSlideSign: Float,
    val tabExitAlpha: Animatable<Float, AnimationVector1D>?,
)

@Stable
internal class PageTransitionController(
    initialTab: AppTab,
    initialLastIndex: Int,
    initialSlideSign: Float,
    private val scope: CoroutineScope,
) {
    val position: Animatable<Float, AnimationVector1D> =
        Animatable(initialLastIndex.coerceAtLeast(0).toFloat(), Float.VectorConverter)

    val records: SnapshotStateMap<String, PageRecord> = mutableStateMapOf()

    var slideSign by mutableFloatStateOf(initialSlideSign)
        private set

    var activeLastIndex by mutableIntStateOf(initialLastIndex.coerceAtLeast(0))
        private set

    private var currentTab: AppTab = initialTab
    private var defaultSlideSign = initialSlideSign
    private var isBackEnabledNow = initialLastIndex >= 1
    private var positionSpec: FiniteAnimationSpec<Float> =
        spring(dampingRatio = 1f, stiffness = 1400f, visibilityThreshold = 0.002f)

    private var inGesture = false
    private var gestureStartPosition = initialLastIndex.coerceAtLeast(0).toFloat()
    private var gestureTargetPosition = (initialLastIndex - 1).coerceAtLeast(0).toFloat()
    private var lastSettleTarget: Float? = null
    private var pendingSeek: Float? = null
    private var settleJob: Job? = null
    private var seekJob: Job? = null
    private var exitSequence = 0L
    private val progressSamples = ArrayDeque<Pair<Long, Float>>()

    fun sync(
        tab: AppTab,
        destinations: List<ScreenDestination>,
        scenes: Map<String, Scene<ScreenDestination>>,
        gesture: NavigationEventTransitionState,
        backEnabled: Boolean,
        layoutDirectionSign: Float,
        positionSpec: FiniteAnimationSpec<Float>,
        tabExitSpec: FiniteAnimationSpec<Float>,
    ) {
        this.positionSpec = positionSpec
        defaultSlideSign = layoutDirectionSign
        val lastIndex = (destinations.size - 1).coerceAtLeast(0)
        val activeKeys = HashSet<String>(destinations.size)
        destinations.forEach { activeKeys.add(it.contentKey) }

        val pendingExitAnimations = ArrayList<Pair<PageRecord, FiniteAnimationSpec<Float>>>()
        val tabChanged = tab != currentTab

        Snapshot.withMutableSnapshot {
            val previousLastIndex = activeLastIndex

            if (tabChanged) {
                // Convert the visible outgoing tab layers to in-place tab-exit records; leave any
                // already-fading exit layers running undisturbed.
                val outgoingSnapshot = computeDrawnRecords(position.value, previousLastIndex)
                    .mapTo(HashSet()) { it.contentKey }
                val toRemove = ArrayList<String>()
                for (record in records.values) {
                    if (record.contentKey !in activeKeys) {
                        when {
                            record.exitDelta != null -> Unit
                            record.contentKey in outgoingSnapshot -> {
                                record.inBackStack = false
                                record.isCurrent = false
                                record.exitDelta = record.slot - position.value
                                record.exitSlideSign = slideSign
                                record.zOrder = TabExitBaseZ + (++exitSequence).toFloat()
                                pendingExitAnimations.add(record to tabExitSpec)
                            }
                            else -> toRemove.add(record.contentKey)
                        }
                    }
                }
                toRemove.forEach { records.remove(it) }
                currentTab = tab
            }

            activeLastIndex = lastIndex
            isBackEnabledNow = backEnabled && lastIndex >= 1

            for ((index, destination) in destinations.withIndex()) {
                val scene = scenes[destination.contentKey] ?: continue
                val record = records[destination.contentKey]
                if (record == null) {
                    records[destination.contentKey] = PageRecord(
                        contentKey = destination.contentKey,
                        slot = index.toFloat(),
                        initialScene = scene,
                    ).also {
                        it.isCurrent = index == lastIndex
                        it.zOrder = index.toFloat()
                    }
                } else {
                    record.exitJob?.cancel()
                    record.exitJob = null
                    record.exitDelta = null
                    record.slot = index.toFloat()
                    record.zOrder = index.toFloat()
                    record.scene = scene
                    record.inBackStack = true
                    record.isCurrent = index == lastIndex
                }
            }

            for (record in records.values) {
                if (record.contentKey !in activeKeys && record.exitDelta == null) {
                    record.inBackStack = false
                    record.isCurrent = false
                    record.zOrder = record.slot
                }
            }

            // A new destination occupying the exact stack slot of a non-exit outgoing record
            // supersedes it (only on replacement of a slot, not on clean stack push/pop).
            val superseded = ArrayList<String>()
            for (record in records.values) {
                if (!record.inBackStack && record.exitDelta == null &&
                    record.slot.toInt() in 0..lastIndex
                ) {
                    superseded.add(record.contentKey)
                }
            }
            superseded.forEach { records.remove(it) }

            pruneOffscreenOutgoingInSnapshot()
        }

        if (tabChanged) {
            inGesture = false
            pendingSeek = null
            seekJob?.cancel()
            settleJob?.cancel()
            lastSettleTarget = lastIndex.toFloat()
            slideSign = layoutDirectionSign
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                position.snapTo(lastIndex.toFloat())
            }
        }
        for ((record, spec) in pendingExitAnimations) {
            record.exitJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                record.tabExitAlpha.snapTo(1f)
                record.tabExitAlpha.animateTo(0f, spec)
                Snapshot.withMutableSnapshot {
                    if (records[record.contentKey] === record && record.exitDelta != null) {
                        records.remove(record.contentKey)
                    }
                }
            }
        }

        when (gesture) {
            is NavigationEventTransitionState.InProgress -> {
                if (isBackEnabledNow) {
                    updateGesture(gesture.latestEvent)
                } else if (inGesture) {
                    cancelGestureToRest()
                }
            }

            is NavigationEventTransitionState.Idle -> {
                // Tab switch already snapped position directly to the new tab's top index; only
                // non-tab-switch transitions need spring reconciliation here.
                if (!tabChanged) {
                    if (inGesture) {
                        // Fallback if the gesture reached Idle without a terminal callback.
                        inGesture = false
                        startSettle(
                            target = activeLastIndex.toFloat(),
                            velocity = 0f,
                            resetSlideSignWhenDone = true,
                        )
                    } else {
                        val target = activeLastIndex.toFloat()
                        if (position.value != target &&
                            (settleJob?.isActive != true || lastSettleTarget != target)
                        ) {
                            startSettle(
                                target = target,
                                velocity = 0f,
                                resetSlideSignWhenDone = true,
                                resetSlideSignImmediately = true,
                            )
                        }
                    }
                }
            }
        }
    }

    /** Terminal callback from `NavigationBackHandler`: commit pop once and release toward previous slot. */
    fun onBackCompleted(onPop: () -> Unit) {
        if (!isBackEnabledNow) {
            cancelGestureToRest()
            return
        }
        val commitTarget = if (inGesture) gestureTargetPosition else (activeLastIndex - 1f).coerceAtLeast(0f)
        val releaseVelocity = if (inGesture) gestureVelocity() else 0f
        inGesture = false
        onPop()
        startSettle(
            target = commitTarget.coerceIn(0f, activeLastIndex.toFloat()),
            velocity = releaseVelocity,
            resetSlideSignWhenDone = true,
        )
    }

    /** Terminal callback from `NavigationBackHandler`: keep current route and spring back to its rest index. */
    fun onBackCancelled() {
        if (!inGesture) return
        val releaseVelocity = gestureVelocity()
        inGesture = false
        startSettle(
            target = activeLastIndex.toFloat(),
            velocity = releaseVelocity,
            resetSlideSignWhenDone = true,
        )
    }

    /**
     * Pure render list derived during composition: active pages come straight from current route
     * [destinations]/[scenes] (so a newly pushed page mounts on the very first composition with zero
     * SideEffect round-trip lag); outgoing pop and tab-exit layers come from controller bookkeeping.
     */
    fun drawnLayers(
        p: Float,
        destinations: List<ScreenDestination>,
        scenes: Map<String, Scene<ScreenDestination>>,
    ): List<RenderLayer> {
        val lastIndex = (destinations.size - 1).coerceAtLeast(0)
        val floorSlot = floor(p.toDouble()).toInt().coerceIn(0, lastIndex)
        val ceilSlot = ceil(p.toDouble()).toInt().coerceIn(0, lastIndex)
        val activeKeys = HashSet<String>(destinations.size)
        val result = ArrayList<RenderLayer>(destinations.size + records.size)

        for ((index, destination) in destinations.withIndex()) {
            activeKeys.add(destination.contentKey)
            if (index == lastIndex || index == floorSlot || index == ceilSlot) {
                val scene = scenes[destination.contentKey] ?: continue
                result.add(
                    RenderLayer(
                        contentKey = destination.contentKey,
                        slot = index.toFloat(),
                        scene = scene,
                        isCurrent = index == lastIndex,
                        zOrder = index.toFloat(),
                        exitDelta = null,
                        exitSlideSign = 1f,
                        tabExitAlpha = null,
                    )
                )
            }
        }

        for (record in records.values) {
            if (record.contentKey in activeKeys) continue
            val recordExitDelta = record.exitDelta
            if (recordExitDelta != null) {
                result.add(
                    RenderLayer(
                        contentKey = record.contentKey,
                        slot = record.slot,
                        scene = record.scene,
                        isCurrent = false,
                        zOrder = record.zOrder,
                        exitDelta = recordExitDelta,
                        exitSlideSign = record.exitSlideSign,
                        tabExitAlpha = record.tabExitAlpha,
                    )
                )
            } else {
                val delta = record.slot - p
                if (delta > -2.5f && delta < 1f) {
                    result.add(
                        RenderLayer(
                            contentKey = record.contentKey,
                            slot = record.slot,
                            scene = record.scene,
                            isCurrent = false,
                            zOrder = record.slot,
                            exitDelta = null,
                            exitSlideSign = slideSign,
                            tabExitAlpha = null,
                        )
                    )
                }
            }
        }
        return result.sortedBy { it.zOrder }
    }

    private fun computeDrawnRecords(p: Float, lastIndex: Int): List<PageRecord> {
        val safeLast = lastIndex.coerceAtLeast(0)
        val floorSlot = floor(p.toDouble()).toInt().coerceIn(0, safeLast)
        val ceilSlot = ceil(p.toDouble()).toInt().coerceIn(0, safeLast)
        return records.values.filter { record ->
            when {
                record.exitDelta != null -> true
                record.inBackStack -> {
                    val slot = record.slot.toInt()
                    slot == safeLast || slot == floorSlot || slot == ceilSlot
                }
                else -> {
                    val delta = record.slot - p
                    delta > -2.5f && delta < 1f
                }
            }
        }.sortedBy { it.zOrder }
    }

    private fun updateGesture(event: NavigationEvent) {
        val progress = event.progress.coerceIn(0f, 1f)
        if (!inGesture) {
            settleJob?.cancel()
            inGesture = true
            gestureStartPosition = position.value
            gestureTargetPosition = (activeLastIndex - 1f).coerceAtLeast(0f)
            progressSamples.clear()
        }
        if (event.swipeEdge != NavigationEvent.EDGE_NONE) {
            slideSign = PageTransitions.swipeSignForEdge(event.swipeEdge, defaultSlideSign)
        }
        val targetPos = (
            gestureStartPosition + (gestureTargetPosition - gestureStartPosition) * progress
            ).coerceAtLeast(0f)
        val now = System.nanoTime()
        recordSample(now, targetPos)
        enqueueSeek(targetPos)
    }

    private fun enqueueSeek(value: Float) {
        pendingSeek = value
        if (seekJob?.isActive != true) {
            seekJob = scope.launch {
                while (true) {
                    val next = pendingSeek ?: break
                    pendingSeek = null
                    position.snapTo(next)
                }
            }
        }
    }

    private fun recordSample(nowNanos: Long, value: Float) {
        progressSamples.addLast(nowNanos to value)
        while (progressSamples.size > 2 && nowNanos - progressSamples.first().first > SAMPLE_WINDOW_NANOS) {
            progressSamples.removeFirst()
        }
    }

    private fun gestureVelocity(): Float {
        if (progressSamples.size < 2) return 0f
        val first = progressSamples.first()
        val last = progressSamples.last()
        val dtSeconds = (last.first - first.first) / 1_000_000_000f
        if (dtSeconds <= 0.004f) return 0f
        return ((last.second - first.second) / dtSeconds).coerceIn(-30f, 30f)
    }

    private fun cancelGestureToRest() {
        inGesture = false
        startSettle(
            target = activeLastIndex.toFloat(),
            velocity = 0f,
            resetSlideSignWhenDone = true,
        )
    }

    private fun startSettle(
        target: Float,
        velocity: Float,
        resetSlideSignWhenDone: Boolean,
        resetSlideSignImmediately: Boolean = false,
    ) {
        settleJob?.cancel()
        pendingSeek = null
        seekJob?.cancel()
        val safeTarget = target.coerceAtLeast(0f)
        lastSettleTarget = safeTarget
        if (resetSlideSignImmediately) slideSign = defaultSlideSign
        val spec = positionSpec
        val initialVelocity = safeInitialVelocity(position.value, safeTarget, velocity, spec)
        settleJob = scope.launch {
            position.animateTo(
                targetValue = safeTarget,
                animationSpec = spec,
                initialVelocity = initialVelocity,
            )
            position.snapTo(safeTarget)
            if (resetSlideSignWhenDone) {
                Snapshot.withMutableSnapshot { slideSign = defaultSlideSign }
            }
            Snapshot.withMutableSnapshot { clearStackOutgoingInSnapshot() }
        }
    }

    private fun safeInitialVelocity(
        from: Float,
        target: Float,
        velocity: Float,
        spec: FiniteAnimationSpec<Float>,
    ): Float {
        val distance = abs(target - from)
        if (distance < 1e-4f || !velocity.isFinite()) return 0f
        val stiffness = (spec as? SpringSpec<Float>)?.stiffness ?: 1400f
        val omega = sqrt(stiffness.toDouble()).toFloat().coerceAtLeast(1f)
        val direction = if (target > from) 1f else -1f
        val along = (velocity * direction).coerceIn(0f, omega * distance)
        return direction * along
    }

    private fun pruneOffscreenOutgoingInSnapshot() {
        val p = position.value
        val toRemove = ArrayList<String>()
        for (record in records.values) {
            if (!record.inBackStack && record.exitDelta == null) {
                val delta = record.slot - p
                if (delta >= 1f || delta <= -2.5f) toRemove.add(record.contentKey)
            }
        }
        toRemove.forEach { records.remove(it) }
    }

    private fun clearStackOutgoingInSnapshot() {
        val toRemove = records.values
            .filter { !it.inBackStack && it.exitDelta == null }
            .map { it.contentKey }
        toRemove.forEach { records.remove(it) }
    }

    private companion object {
        const val SAMPLE_WINDOW_NANOS = 120_000_000L
        const val TabExitBaseZ = 1_000_000f
    }
}
