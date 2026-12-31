package dev.nocturn.app.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.material3.MotionScheme
import androidx.navigationevent.NavigationEvent
import kotlin.math.abs

/**
 * Motion tokens and pure geometry for the continuous stack-coordinate page transition.
 *
 * Every page transform is a pure function of its fixed stack slot minus the shared continuous
 * [PageTransitionController.position] coordinate, so push, pop, predictive seek and release all move
 * along one physical curve with no second animation layer.
 */
internal object PageTransitions {
    /** Fraction of the viewport width a covered page shifts as parallax while recessed. */
    const val ParallaxFraction = 0.22f

    /** Scale reached by a covered page at full recession (`delta == -1`). */
    const val UnderlyingScale = 0.94f

    /**
     * Critically damped spatial spring in stack-index units. Damping is forced to 1 (the M3 spatial
     * stiffness token is kept) so the coordinate never overshoots past a destination index and
     * underlying/covering roles never invert mid-animation.
     */
    fun positionSpring(motionScheme: MotionScheme): SpringSpec<Float> {
        val base = motionScheme.fastSpatialSpec<Float>() as? SpringSpec<Float>
        return spring(
            dampingRatio = 1f,
            stiffness = base?.stiffness ?: 1400f,
            visibilityThreshold = 0.002f,
        )
    }

    /** Tab cross-dissolve token (`dampingRatio = 1`, zero bounce). */
    fun tabExitSpec(motionScheme: MotionScheme): FiniteAnimationSpec<Float> =
        motionScheme.defaultEffectsSpec()

    /** Physical edge-following sign: left edge slides the top card right, right edge slides it left. */
    fun swipeSignForEdge(@NavigationEvent.SwipeEdge swipeEdge: Int, layoutDirectionSign: Float): Float =
        if (swipeEdge == NavigationEvent.EDGE_RIGHT) -layoutDirectionSign else layoutDirectionSign

    /**
     * Transform for a layer whose continuous offset from the viewport coordinate is [delta].
     *
     * - `delta == 0`: resting, full-screen, opaque, unscaled (`translationX = 0`).
     * - `delta > 0`: covering card displaced by `delta` of a viewport along [slideSign].
     * - `delta < 0`: underlying card parallaxing from [ParallaxFraction] width and [UnderlyingScale]
     *   back toward rest as `delta` approaches 0. Both pages keep alpha 1 to avoid ghosting.
     */
    fun transformFor(
        delta: Float,
        widthPx: Float,
        slideSign: Float,
        crossfade: Boolean,
    ): PageVisualTransform {
        if (crossfade) {
            val alpha = (1f - abs(delta)).coerceIn(0f, 1f)
            return PageVisualTransform(translationX = 0f, scale = 1f, alpha = alpha)
        }
        return if (delta >= 0f) {
            PageVisualTransform(
                translationX = delta * widthPx * slideSign,
                scale = 1f,
                alpha = 1f,
            )
        } else {
            val recession = (-delta).coerceIn(0f, 1f)
            PageVisualTransform(
                translationX = -slideSign * recession * ParallaxFraction * widthPx,
                scale = 1f - (1f - UnderlyingScale) * recession,
                alpha = 1f,
            )
        }
    }
}

internal data class PageVisualTransform(
    val translationX: Float,
    val scale: Float,
    val alpha: Float,
)
