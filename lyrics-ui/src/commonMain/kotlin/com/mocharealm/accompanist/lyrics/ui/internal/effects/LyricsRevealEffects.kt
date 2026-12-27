package com.mocharealm.accompanist.lyrics.ui.internal.effects

import androidx.compose.animation.core.spring
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.lyricsSmoothstep

internal val LyricsRevealSpring =
    spring<Float>(dampingRatio = 1f, stiffness = 320f, visibilityThreshold = 0.001f)

internal fun revealScale(progress: Float, initialScale: Float = 0.92f): Float {
    val p = progress.coerceIn(0f, 1f)
    return initialScale + (1f - initialScale) * p
}

/**
 * C1-continuous alpha ramp with zero end slope at [alphaEndFraction]. Pass `1f` for exact
 * complementary crossfades (`A(p) + A(1 - p) == 1`).
 */
internal fun revealAlpha(progress: Float, alphaEndFraction: Float = 0.78f): Float =
    lyricsSmoothstep(progress.coerceIn(0f, 1f) / alphaEndFraction.coerceAtLeast(0.05f))

internal fun revealBlurIndex(progress: Float) = ((1f - progress.coerceIn(0f, 1f)) * 64f).toInt()

/**
 * Smooth syllable glow bell curve. Upstream's quadratic peaked at 0.7 with non-zero slope at both
 * ends, so glow snapped on at full speed and cut off abruptly. Smoothstep rise/fall gives zero
 * derivative at start, peak and end.
 */
internal fun highlightGlowEnvelope(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return if (p <= 0.45f) lyricsSmoothstep(p / 0.45f)
    else lyricsSmoothstep((1f - p) / 0.55f)
}
