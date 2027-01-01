@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui

import android.graphics.Paint as NativePaint
import android.graphics.RectF
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.nocturn.app.ui.screens.player.LocalPlayerMorphBridge
import dev.nocturn.app.ui.screens.player.PlayerMorphBridge
import dev.nocturn.app.ui.screens.player.PlayerSheetDrag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Matches the mini player capsule so the morph lands on its exact outline. */
private val MiniCornerRadius = 28.dp
private const val FULL_SCREEN_CORNER_TRANSITION = 0.18f
private val MaxBackgroundBlur = 24.dp
private const val MAX_BACKGROUND_DIM = 0.12f

/** How far a full predictive back gesture pulls the open player toward the mini player. */
private const val BACK_PREVIEW_DEPTH = 0.22f
private val BackPreviewEasing = CubicBezierEasing(0f, 0f, 0f, 1f)

/** Releases faster than these pixel speeds (px/s, downward positive) commit in their direction. */
private const val FLING_OPEN_VELOCITY = 1100f
private const val FLING_CLOSE_VELOCITY = 1000f

/** Position fallback when release speed does not clear the fling thresholds. */
private const val POSITION_SETTLE_THRESHOLD = 0.42f

/** Extra pull beyond the endpoints produces resisted vertical give instead of a dead wall. */
private const val OVERSCROLL_RESISTANCE = 0.2f

/** Mini content cross-fade out and full-screen chrome entrance windows. */
private const val MINI_CONTENT_FADE_OUT = 0.16f
private const val FULL_CHROME_FADE_START = 0.24f
private const val FULL_CHROME_FADE_END = 0.72f

/** Used until the host supplies the theme's spatial spring. */
private fun fallbackSpring(): FiniteAnimationSpec<Float> =
    spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.0005f)

/** Keep Material's timing, but settle at screen edges without overshoot or a visible final snap. */
private fun FiniteAnimationSpec<Float>.forContainer(): FiniteAnimationSpec<Float> =
    if (this is SpringSpec<Float>) {
        spring(dampingRatio = dampingRatio.coerceAtLeast(1f), stiffness = stiffness, visibilityThreshold = 0.0005f)
    } else {
        this
    }

private data object PlayerSheetInfo : NavigationEventInfo()

/**
 * The now-playing surface as one continuous morph between the mini player (progress 0) and the
 * full-screen player (progress 1). Progress is read in the draw phase only; composition sees it
 * once, through [composed], when the player has to be attached or can be dropped.
 */
@Stable
internal class PlayerSheetState(private val scope: CoroutineScope) : PlayerSheetDrag, PlayerMorphBridge {
    private val animatable = Animatable(0f)
    private var dragProgress by mutableFloatStateOf(0f)
    internal var overscrollPx by mutableFloatStateOf(0f)
        private set
    internal var dragging by mutableStateOf(false)
        private set
    private var backPreviewing by mutableStateOf(false)
    private var settleJob: Job? = null
    private var settleTarget = 0f
    internal var maxOverscrollPx = 64f

    /** Root bounds of the mini player capsule, written from its layout callback. */
    var miniBounds: Rect? = null

    // Cover flight anchors and bitmap. Rect anchors are plain fields written from
    // onGloballyPositioned and read in draw only; the bitmap is snapshot state so a newly loaded
    // cover repaints the flight layer immediately.
    internal var miniCoverBounds: Rect? = null
    internal var miniCoverCornerPx: Float? = null
    internal var heroCoverBounds: Rect? = null
    internal var dockCoverBounds: Rect? = null
    internal var lyricsVisible: Boolean = false
    internal var coverBitmap: ImageBitmap? by mutableStateOf(null)
    internal var playerLayerCoords: LayoutCoordinates? = null

    internal var containerSize: Size = Size.Zero
    internal var expanded: Boolean by mutableStateOf(false)
    internal var onExpand: () -> Unit = {}
    internal var onCollapse: () -> Unit = {}

    /** Large entrances get more time than exits. */
    internal var expandSpec: FiniteAnimationSpec<Float> = fallbackSpring()
    internal var collapseSpec: FiniteAnimationSpec<Float> = fallbackSpring()

    val progress: Float get() = (if (dragging || backPreviewing) dragProgress else animatable.value).coerceIn(0f, 1f)

    /** True while any part of the player must be composed. */
    val composed: Boolean by derivedStateOf {
        dragging || expanded || animatable.value > 0f
    }

    /** The full-screen rect morphs from here. */
    internal fun miniRect(density: Density): Rect = miniBounds?.takeIf { !it.isEmpty } ?: run {
        val height = with(density) { 72.dp.toPx() }
        val inset = with(density) { 12.dp.toPx() }
        Rect(inset, containerSize.height - height - inset, containerSize.width - inset, containerSize.height - inset)
    }

    private val travel: Float
        get() = (miniBounds?.top ?: (containerSize.height * 0.85f)).coerceAtLeast(1f)

    override fun onDragStart() {
        val current = progress
        settleJob?.cancel()
        dragProgress = current
        dragging = true
        backPreviewing = false
    }

    override fun onDrag(deltaY: Float) {
        val next = dragProgress - deltaY / travel
        when {
            next < 0f -> {
                dragProgress = 0f
                overscrollPx = (overscrollPx + deltaY * OVERSCROLL_RESISTANCE).coerceIn(0f, maxOverscrollPx)
            }
            next > 1f -> {
                dragProgress = 1f
                overscrollPx = (overscrollPx + deltaY * OVERSCROLL_RESISTANCE).coerceIn(-maxOverscrollPx, 0f)
            }
            else -> {
                dragProgress = next
                overscrollPx = 0f
            }
        }
    }

    override fun onDragEnd(velocityY: Float) {
        if (!dragging) return
        val progressVelocity = (-velocityY / travel).coerceIn(-8f, 8f)
        val open = when {
            velocityY <= -FLING_OPEN_VELOCITY -> true
            velocityY >= FLING_CLOSE_VELOCITY -> false
            else -> dragProgress > POSITION_SETTLE_THRESHOLD
        }
        // The drag hands over to the spring only once the spring holds the dragged value, so
        // no frame falls back to the stale animated value in between.
        settle(if (open) 1f else 0f, from = dragProgress, velocity = progressVelocity, releaseDrag = true)
        if (open != expanded) {
            if (open) onExpand() else onCollapse()
        }
    }

    /** Back preview moves the drag channel synchronously, one value per incoming event. */
    internal fun preview(backProgress: Float) {
        if (!backPreviewing) {
            settleJob?.cancel()
            backPreviewing = true
        }
        val depth = BACK_PREVIEW_DEPTH * BackPreviewEasing.transform(backProgress.coerceIn(0f, 1f))
        dragProgress = (1f - depth).coerceIn(0f, 1f)
    }

    internal fun endBackPreview(cancelled: Boolean) {
        if (!backPreviewing) {
            if (cancelled) settle(1f) else onCollapse()
            return
        }
        val from = progress
        settle(if (cancelled) 1f else 0f, from = from, velocity = 0f, releaseDrag = true)
        if (!cancelled) onCollapse()
    }

    /** Animates toward [target] unless a settle toward it is already running. */
    internal fun settle(
        target: Float,
        from: Float = progress,
        velocity: Float = animatable.velocity,
        releaseDrag: Boolean = false,
    ) {
        if (!releaseDrag && settleTarget == target && settleJob?.isActive == true) return
        settleJob?.cancel()
        settleTarget = target
        settleJob = scope.launch {
            coroutineScope {
                if (releaseDrag && overscrollPx != 0f) {
                    launch {
                        animate(
                            initialValue = overscrollPx,
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
                        ) { value, _ -> overscrollPx = value }
                    }
                }
                // Only a gesture needs snapping. Retargeting an animation keeps its current position
                // and velocity, so a quick reversal does not stop dead for a frame.
                if (releaseDrag) {
                    animatable.snapTo(from)
                    dragging = false
                    backPreviewing = false
                }
                animatable.animateTo(
                    target,
                    if (target == 1f) expandSpec else collapseSpec,
                    initialVelocity = velocity,
                )
            }
        }
    }

    /** Sync with the view model when nothing is holding the sheet. */
    internal fun follow(expanded: Boolean) {
        this.expanded = expanded
        if (dragging || backPreviewing) return
        val target = if (expanded) 1f else 0f
        if (animatable.value != target || settleTarget != target) settle(target)
    }

    // ------------------------------------------------------------------
    // Draw-phase cover and chrome curves
    // ------------------------------------------------------------------

    override fun miniContentAlpha(): Float =
        ((MINI_CONTENT_FADE_OUT - progress) / MINI_CONTENT_FADE_OUT).coerceIn(0f, 1f)

    override fun chromeAlpha(): Float =
        ((progress - FULL_CHROME_FADE_START) / (FULL_CHROME_FADE_END - FULL_CHROME_FADE_START)).coerceIn(0f, 1f)

    /** True while a root-layer flight cover can cover both endpoints without losing artwork. */
    internal fun canFlyCover(): Boolean =
        miniCoverBounds != null && (heroCoverBounds != null || dockCoverBounds != null)

    internal fun isCoverInFlight(): Boolean {
        val p = progress
        return canFlyCover() && p > 0f && p < 1f
    }

    override fun coverSlotAlpha(): Float = if (isCoverInFlight()) 0f else 1f

    override fun reportCoverBounds(thumbnail: Boolean, coords: LayoutCoordinates) {
        val container = playerLayerCoords
        val rect = if (container != null && container.isAttached) {
            // Express the target in the untransformed sheet layer's space so the parent morph's
            // scale/translation never feeds back into the target rect.
            container.localBoundingBoxOf(coords, clipBounds = false)
        } else {
            coords.boundsInRoot()
        }
        if (thumbnail) dockCoverBounds = rect else heroCoverBounds = rect
    }

    override fun releaseCoverBounds(thumbnail: Boolean) {
        if (thumbnail) dockCoverBounds = null else heroCoverBounds = null
    }

    override fun reportMiniCover(bounds: Rect, cornerRadiusPx: Float) {
        miniCoverBounds = bounds
        miniCoverCornerPx = cornerRadiusPx
    }

    override fun updatePlayerMeta(lyricsVisible: Boolean, coverBitmap: ImageBitmap?) {
        this.lyricsVisible = lyricsVisible
        this.coverBitmap = coverBitmap
    }

    internal fun flightTargetRect(): Rect? {
        val hero = heroCoverBounds
        val dock = dockCoverBounds
        return if (lyricsVisible) (dock ?: hero) else (hero ?: dock)
    }
}

/** Square-to-square lerp keeps width == height at every progress, with zero aspect distortion. */
internal fun coverFlightRect(mini: Rect, target: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    val left = lerp(mini.left, target.left, p)
    val top = lerp(mini.top, target.top, p)
    val width = lerp(mini.width, target.width, p)
    val height = lerp(mini.height, target.height, p)
    return Rect(left, top, left + width, top + height)
}

@Composable
internal fun rememberPlayerSheetState(): PlayerSheetState {
    val scope = rememberCoroutineScope()
    return remember(scope) { PlayerSheetState(scope) }
}

/**
 * Hosts the shell and, above it, the now-playing sheet. The shell stays composed and drawn under
 * the sheet at every progress, so the mini player and chrome are revealed exactly as they are.
 */
@Composable
internal fun PlayerNavigationHost(
    visible: Boolean,
    onCollapse: () -> Unit,
    shell: @Composable () -> Unit,
    player: @Composable () -> Unit,
    onExpand: () -> Unit = {},
    state: PlayerSheetState = rememberPlayerSheetState(),
) {
    state.onExpand = onExpand
    state.expandSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>().forContainer()
    state.collapseSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>().forContainer()
    state.onCollapse = onCollapse
    LaunchedEffect(state, visible) { state.follow(visible) }

    val density = LocalDensity.current
    SideEffect {
        state.maxOverscrollPx = with(density) { 32.dp.toPx() }
    }
    val canBlurBackground = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val scrim = MaterialTheme.colorScheme.scrim
    val flightFallback = MaterialTheme.colorScheme.surface
    val blurCache = remember { BlurEffectCache() }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { state.containerSize = Size(it.width.toFloat(), it.height.toFloat()) },
    ) {
        CompositionLocalProvider(LocalPlayerMorphBridge provides state) {
            ShellLayer(
                state = state,
                canBlurBackground = canBlurBackground,
                scrim = scrim,
                blurCache = blurCache,
                shell = shell,
            )
            if (visible || state.composed) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { state.playerLayerCoords = it }
                        .graphicsLayer {
                            val p = state.progress
                            val mini = state.miniRect(density)
                            val left = lerp(mini.left, 0f, p)
                            val top = lerp(mini.top, 0f, p) + state.overscrollPx
                            val right = lerp(mini.right, size.width, p)
                            val bottom = lerp(mini.bottom, size.height, p) + state.overscrollPx
                            val width = (right - left).coerceAtLeast(1f)
                            // Uniform scale keeps the player's own layout; the clip below does the
                            // non-uniform part, so its corners are never stretched.
                            val scale = width / size.width
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = scale
                            scaleY = scale
                            translationX = left
                            translationY = top
                            // Ease the capsule radius into the full-screen outline across a
                            // generous final stretch so corners never snap straight at the end.
                            val miniRadius = MiniCornerRadius.toPx()
                            val cornerProgress = ((1f - p) / FULL_SCREEN_CORNER_TRANSITION).coerceIn(0f, 1f)
                            val rounding = FastOutSlowInEasing.transform(cornerProgress)
                            shape = MorphShape(
                                height = (bottom - top) / scale,
                                radius = miniRadius * rounding / scale,
                            )
                            clip = p < 1f
                            // Cross-fade the full surface in over the first stretch while the
                            // mini player fades its own content out underneath.
                            alpha = LinearOutSlowInEasing.transform((p / 0.16f).coerceIn(0f, 1f))
                        },
                ) {
                    player()
                }
                CoverFlightLayer(state = state, fallbackColor = flightFallback)
            }
        }
    }

    PlayerBackHandler(state = state, enabled = visible)
}

/**
 * Draws the moving cover in root coordinates, outside the sheet's scale and rounded clip, so the
 * 44dp capsule cover glides continuously into the hero cover (or lyrics dock thumbnail).
 */
@Composable
private fun CoverFlightLayer(state: PlayerSheetState, fallbackColor: Color) {
    val path = remember { Path() }
    val dstRect = remember { RectF() }
    val paint = remember {
        NativePaint(NativePaint.ANTI_ALIAS_FLAG or NativePaint.FILTER_BITMAP_FLAG)
    }
    Box(
        Modifier.fillMaxSize().drawBehind {
            if (!state.isCoverInFlight()) return@drawBehind
            val mini = state.miniCoverBounds ?: return@drawBehind
            val target = state.flightTargetRect() ?: return@drawBehind
            val rect = coverFlightRect(mini, target, state.progress)
            if (rect.width <= 0.5f || rect.height <= 0.5f) return@drawBehind
            val miniRadius = state.miniCoverCornerPx ?: (rect.width * 0.32f)
            val radius = lerp(miniRadius, target.width * 0.10f, state.progress)
            path.rewind()
            path.addRoundRect(RoundRect(rect.left, rect.top, rect.right, rect.bottom, CornerRadius(radius)))
            drawIntoCanvas { canvas ->
                canvas.save()
                canvas.clipPath(path)
                val bitmap = state.coverBitmap?.asAndroidBitmap()
                if (bitmap != null) {
                    dstRect.set(rect.left, rect.top, rect.right, rect.bottom)
                    paint.color = android.graphics.Color.BLACK
                    paint.alpha = 255
                    canvas.nativeCanvas.drawBitmap(bitmap, null, dstRect, paint)
                } else {
                    paint.color = fallbackColor.toArgb()
                    paint.alpha = 255
                    canvas.nativeCanvas.drawRoundRect(rect.left, rect.top, rect.right, rect.bottom, radius, radius, paint)
                }
                canvas.restore()
            }
        },
    )
}

private class BlurEffectCache {
    private var lastRadiusPx = -1f
    private var cached: BlurEffect? = null

    fun get(radiusPx: Float): BlurEffect? {
        // Integer pixel quantization avoids recreating a RenderEffect on every tiny spring tick.
        val quantized = radiusPx.roundToInt().toFloat()
        if (quantized <= 0.5f) {
            lastRadiusPx = -1f
            cached = null
            return null
        }
        if (quantized != lastRadiusPx) {
            lastRadiusPx = quantized
            cached = BlurEffect(quantized, quantized, TileMode.Clamp)
        }
        return cached
    }
}

@Composable
private fun ShellLayer(
    state: PlayerSheetState,
    canBlurBackground: Boolean,
    scrim: Color,
    blurCache: BlurEffectCache,
    shell: @Composable () -> Unit,
) {
    // Derived booleans flip only at the endpoints, never on intermediate progress frames.
    val shellBlocked by remember(state) {
        derivedStateOf { state.expanded || state.dragging || state.progress > 0f }
    }
    Box(
        Modifier
            .fillMaxSize()
            .then(if (shellBlocked) Modifier.clearAndSetSemantics {} else Modifier)
            .then(
                if (canBlurBackground) {
                    Modifier.graphicsLayer {
                        val p = state.progress
                        // At either endpoint the shell is sharp or fully covered by the player.
                        renderEffect = if (p > 0f && p < 1f) {
                            // Ease blur in so early expansion stays legible and collapse un-blurs early.
                            blurCache.get(MaxBackgroundBlur.toPx() * p * p)
                        } else {
                            null
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        shell()
    }
    if (!canBlurBackground && shellBlocked) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                val alpha = MAX_BACKGROUND_DIM * state.progress
                if (alpha > 0f) drawRect(scrim, alpha = alpha)
            },
        )
    }
    if (shellBlocked) {
        // Swallow taps and drags that land outside the morphing window so the page underneath never
        // reacts while the player is open, opening or closing.
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        )
    }
}

@Composable
private fun PlayerBackHandler(state: PlayerSheetState, enabled: Boolean) {
    val navigationState = rememberNavigationEventState(currentInfo = PlayerSheetInfo)
    val latestState by rememberUpdatedState(state)
    NavigationBackHandler(
        state = navigationState,
        isBackEnabled = enabled,
        onBackCancelled = { latestState.endBackPreview(cancelled = true) },
        onBackCompleted = { latestState.endBackPreview(cancelled = false) },
    )
    LaunchedEffect(navigationState) {
        snapshotFlow { navigationState.transitionState }
            .filterIsInstance<NavigationEventTransitionState.InProgress>()
            .collect { gesture -> latestState.preview(gesture.latestEvent.progress) }
    }
}

/** A rounded rect of the given height at the top of the layer, in unscaled layer pixels. */
private data class MorphShape(val height: Float, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(
            RoundRect(
                rect = Rect(0f, 0f, size.width, height.coerceIn(0f, size.height)),
                cornerRadius = CornerRadius(radius),
            ),
        )
}

private fun lerp(start: Float, stop: Float, fraction: Float) = start + (stop - start) * fraction
