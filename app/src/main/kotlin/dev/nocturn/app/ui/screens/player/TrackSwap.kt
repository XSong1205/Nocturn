package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The now-playing track unit: cover, song name and artist behave as one widget that swaps
 * tracks on a shared conveyor. Every surface that shows the track — the hero cover, the hero
 * text, the compact lyrics dock and the landscape panel — subscribes to the same engine, so a
 * track change glides the whole unit in a single continuous, nonlinear (spring) motion instead
 * of the old sequential exit-then-enter blink.
 *
 * Continuity is the contract: layers never restart. On a new track every layer already on
 * screen retargets its springs from the live value and velocity, which makes rapid consecutive
 * skips flow as one conveyor. The arriving track draws on top while departing layers sink
 * underneath, and each layer keeps the exact same layout bounds, so the container never
 * resizes mid-transition.
 */
internal class SwapLayer internal constructor(val song: Song) {
    val offset = Animatable(0f)
    val alpha = Animatable(1f)
    val scale = Animatable(1f)

    /** Departing layers keep gliding out until their springs settle, then leave the stage. */
    var exiting: Boolean by mutableStateOf(false)
        internal set

    internal var job: Job? = null
}

@Stable
internal class PlayerSwapEngine internal constructor(private val scope: CoroutineScope) {
    val layers = mutableStateListOf<SwapLayer>()

    /** Slide distance of one swap step in pixels; refreshed from density on every composition. */
    internal var travelPx = 0f

    /** Direction hint for the next swap: +1 forward, -1 backward. Consumed once, then reset. */
    private var pendingDirection = 1

    /** Call before the song state lands so a manual next/previous slides the right way. */
    fun expectDirection(direction: Int) {
        pendingDirection = if (direction < 0) -1 else 1
    }

    /**
     * Retargets every layer for a new track. Suspend because the arriving layer is snapped to
     * its off-screen start before the animation job takes over: without that order the layer
     * would draw one frame at the old position and then jump.
     */
    suspend fun update(song: Song?) {
        val direction = pendingDirection
        pendingDirection = 1
        if (song == null) {
            layers.forEach { it.job?.cancel() }
            layers.clear()
            return
        }
        val settled = layers.firstOrNull()
        if (settled != null && settled.song.id == song.id) return

        // Every layer on screen — including one still arriving — keeps its live velocity and
        // retargets out the far side. Retargeting from the current value is what makes rapid
        // skips feel like one unbroken conveyor instead of the old hard replacement.
        layers.forEach { exit(it, direction) }
        while (layers.size > MaxSwapLayers) {
            layers.removeAt(layers.lastIndex).job?.cancel()
        }

        val layer = SwapLayer(song)
        if (settled == null) {
            // First track after the empty state: no motion, it simply is.
            layers.add(layer)
            return
        }
        layer.offset.snapTo(travelPx * direction)
        layer.alpha.snapTo(0f)
        layer.scale.snapTo(TrackSwapEnterScale)
        layers.add(0, layer)
        layer.job = scope.launch {
            coroutineScope {
                launch { layer.offset.animateTo(0f, SwapSlideSpec) }
                launch { layer.alpha.animateTo(1f, SwapFadeSpec) }
                launch { layer.scale.animateTo(1f, SwapScaleSpec) }
            }
        }
    }

    private fun exit(layer: SwapLayer, direction: Int) {
        layer.exiting = true
        layer.job?.cancel()
        layer.job = scope.launch {
            coroutineScope {
                launch { layer.offset.animateTo(-travelPx * direction, SwapSlideSpec) }
                launch { layer.alpha.animateTo(0f, SwapFadeSpec) }
                launch { layer.scale.animateTo(TrackSwapExitScale, SwapScaleSpec) }
            }
            layers.remove(layer)
        }
    }

    private companion object {
        /** One arriving track plus two departing layers covers the fastest skip spam. */
        const val MaxSwapLayers = 3
    }
}

/** Travel of one swap step. Subtle on the hero cover, unmistakable in the dock. */
private val TrackSwapTravel = 48.dp

/** The dock row travels shorter so a 64dp thumbnail never crosses the whole text column. */
internal const val DockSwapTravelScale = 0.6f

private const val TrackSwapEnterScale = 0.96f
private const val TrackSwapExitScale = 0.96f

// Slightly under-damped slide with a hair of overshoot reads as silky without being bouncy;
// fades stay critically damped so text is always fully legible at rest.
private val SwapSlideSpec = spring<Float>(dampingRatio = 0.86f, stiffness = 380f)
private val SwapFadeSpec = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 440f)
private val SwapScaleSpec = spring<Float>(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)

@Composable
internal fun rememberPlayerSwapEngine(song: Song?): PlayerSwapEngine {
    val scope = rememberCoroutineScope()
    val engine = remember { PlayerSwapEngine(scope) }
    val travel = with(LocalDensity.current) { TrackSwapTravel.toPx() }
    // Negative travel flips the conveyor for RTL without changing any call site.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    SideEffect { engine.travelPx = if (rtl) -travel else travel }
    LaunchedEffect(song) { engine.update(song) }
    return engine
}

/**
 * Stacks the engine's active layers in one Box and drives their position, alpha and scale from
 * the shared springs. All layers receive identical constraints, so mixed content can never
 * change the container size while a transition runs. [travelScale] lets compact surfaces (the
 * lyrics dock) shorten the slide while cover and text inside one surface stay in lockstep.
 */
@Composable
internal fun TrackSwapLayers(
    swap: PlayerSwapEngine,
    travelScale: Float = 1f,
    modifier: Modifier = Modifier,
    layerContent: @Composable (song: Song, current: Boolean) -> Unit,
) {
    Box(modifier) {
        // Iterate bottom-up so the arriving track draws above the departing ones.
        for (index in swap.layers.indices.reversed()) {
            val layer = swap.layers[index]
            key(layer) {
                Box(
                    modifier = Modifier.graphicsLayer {
                        translationX = layer.offset.value * travelScale
                        alpha = layer.alpha.value
                        scaleX = layer.scale.value
                        scaleY = layer.scale.value
                    },
                ) {
                    layerContent(layer.song, !layer.exiting)
                }
            }
        }
    }
}
