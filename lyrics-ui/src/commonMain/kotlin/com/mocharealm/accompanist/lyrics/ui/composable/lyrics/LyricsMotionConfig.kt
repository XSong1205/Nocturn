package com.mocharealm.accompanist.lyrics.ui.composable.lyrics

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.expm1

/**
 * Motion and progressive-blur tuning for the lyrics renderer.
 *
 * Existing [KaraokeLyricsView] parameters keep their own roles and take precedence:
 * - [KaraokeLyricsView] `scrollAnimationSpec` / `scrollChain` control base scrolling and row springs.
 * - [KaraokeLyricsView] `blurDelta` (in px per distance step, matching upstream) and `useBlurEffect`
 *   control row progressive blur; [maxRowBlurRadius] only adds a smooth saturation ceiling.
 * - [KaraokeLyricsView] `topFade` / `bottomFade` / `anchor` / `keepAliveZone` still shape the viewport.
 *
 * This config covers values upstream previously hardcoded: row focus scale/alpha durations and curves,
 * unlit-syllable alpha, manual-scroll blur fade timing, and caption/accompaniment reveal timing,
 * blur ceiling, scale and alpha/blur progression curves. All animations still run through Compose
 * animators, so system animation scale / reduced-motion settings continue to apply.
 */
@Immutable
data class LyricsMotionConfig(
    // ── Row highlight: scale & opacity ─────────────────────────────────────
    val focusedScale: Float = 1f,
    val unfocusedScale: Float = 0.98f,
    val focusScaleDurationMillis: Int = 480,
    val unfocusScaleDurationMillis: Int = 380,
    val scaleEasing: Easing = DefaultScaleEasing,
    val activeAlpha: Float = 1f,
    val inactiveAlpha: Float = 0.42f,
    val alphaInDurationMillis: Int = 360,
    val alphaOutDurationMillis: Int = 340,
    val alphaEasing: Easing = LinearOutSlowInEasing,
    /** Unsung syllable alpha inside the focused row. Non-focused rows use only [inactiveAlpha]. */
    val unlitAlpha: Float = 0.45f,

    // ── Progressive row blur (distance falloff + manual browsing) ──────────
    /** Smooth asymptotic ceiling for distance-based blur; never exceeded at any distance. */
    val maxRowBlurRadius: Dp = 4.dp,
    /** Duration to clear row blur when manual browsing starts (replaces the abrupt 100 ms drop). */
    val blurClearDurationMillis: Int = 200,
    /** Duration to restore progressive row blur when auto-follow resumes. */
    val blurRestoreDurationMillis: Int = 450,
    val blurEasing: Easing = FastOutSlowInEasing,

    // ── Caption / phonetic / accompaniment reveal ──────────────────────────
    val revealDurationMillis: Int = 420,
    val revealEasing: Easing = DefaultRevealEasing,
    val revealInitialScale: Float = 0.92f,
    /** Peak blur while a caption/accompaniment fades in or out (upstream used 8 dp on all text). */
    val revealMaxBlur: Dp = 2.dp,
    val revealBlurEnabled: Boolean = true,
    /** Normalized progress where alpha reaches 1 with zero slope (smoothstep join). */
    val revealAlphaEndFraction: Float = 0.78f,
    /** Normalized progress where reveal blur reaches 0, before alpha fully saturates. */
    val revealBlurEndFraction: Float = 0.88f,

    // ── Layer bounds ───────────────────────────────────────────────────────
    /** Multiplier from current blur sigma to layer outsets; replaces the fixed 24 dp outset on every row. */
    val blurOutsetMultiplier: Float = 2.5f,
) {
    init {
        require(focusedScale.isFinite() && focusedScale in 0.5f..1.5f) { "focusedScale must be in 0.5..1.5" }
        require(unfocusedScale.isFinite() && unfocusedScale in 0.5f..1.5f) { "unfocusedScale must be in 0.5..1.5" }
        require(
            listOf(
                focusScaleDurationMillis,
                unfocusScaleDurationMillis,
                alphaInDurationMillis,
                alphaOutDurationMillis,
                blurClearDurationMillis,
                blurRestoreDurationMillis,
                revealDurationMillis,
            ).all { it in 0..10_000 },
        ) { "Animation durations must be in 0..10000 ms" }
        require(activeAlpha in 0f..1f && inactiveAlpha in 0f..1f && unlitAlpha in 0f..1f) {
            "Alpha values must be in 0..1"
        }
        require(maxRowBlurRadius.value.isFinite() && maxRowBlurRadius in 0.dp..32.dp) {
            "maxRowBlurRadius must be in 0..32 dp"
        }
        require(revealInitialScale.isFinite() && revealInitialScale in 0.5f..1f) {
            "revealInitialScale must be in 0.5..1"
        }
        require(revealMaxBlur.value.isFinite() && revealMaxBlur in 0.dp..24.dp) {
            "revealMaxBlur must be in 0..24 dp"
        }
        require(
            revealAlphaEndFraction.isFinite() && revealAlphaEndFraction in 0.05f..1f &&
                revealBlurEndFraction.isFinite() && revealBlurEndFraction in 0.05f..1f,
        ) { "Reveal end fractions must be in 0.05..1" }
        require(blurOutsetMultiplier.isFinite() && blurOutsetMultiplier in 0f..6f) {
            "blurOutsetMultiplier must be in 0..6"
        }
    }

    fun scaleAnimationSpec(isFocused: Boolean): TweenSpec<Float> = tween(
        durationMillis = if (isFocused) focusScaleDurationMillis else unfocusScaleDurationMillis,
        easing = scaleEasing,
    )

    fun alphaAnimationSpec(isFocused: Boolean): TweenSpec<Float> = tween(
        durationMillis = if (isFocused) alphaInDurationMillis else alphaOutDurationMillis,
        easing = alphaEasing,
    )

    fun blurAnimationSpec(manualScrolling: Boolean): TweenSpec<Float> = tween(
        durationMillis = if (manualScrolling) blurClearDurationMillis else blurRestoreDurationMillis,
        easing = blurEasing,
    )

    fun revealAnimationSpec(): TweenSpec<Float> = tween(revealDurationMillis, easing = revealEasing)

    /**
     * Distance-based blur with an exponential soft knee. `blurDeltaPx` keeps upstream's pixel unit
     * and role (distance × blurDelta), while saturation to [maxBlurRadiusPx] prevents distant rows
     * from accumulating excessive blur inside the edge fade.
     */
    fun progressiveBlurRadiusPx(distance: Int, blurDeltaPx: Float, maxBlurRadiusPx: Float): Float {
        if (distance <= 0 || !maxBlurRadiusPx.isFinite() || maxBlurRadiusPx <= 0f) return 0f
        if (!blurDeltaPx.isFinite() || blurDeltaPx <= 0f) return 0f
        val ratio = (distance.toDouble() * blurDeltaPx) / maxBlurRadiusPx
        return (-maxBlurRadiusPx.toDouble() * expm1(-ratio)).toFloat()
    }

    /** C1-continuous alpha ramp: smoothstep eases both into the start and into the opaque plateau. */
    fun revealAlpha(progress: Float): Float =
        lyricsSmoothstep(progress.coerceIn(0f, 1f) / revealAlphaEndFraction)

    /** Blur factor decays on smoothstep to zero before alpha reaches full opacity. */
    fun revealBlurFactor(progress: Float): Float =
        (1f - lyricsSmoothstep(progress.coerceIn(0f, 1f) / revealBlurEndFraction)).coerceIn(0f, 1f)

    fun revealBlurRadiusPx(progress: Float, maxBlurRadiusPx: Float): Float =
        if (!revealBlurEnabled || maxBlurRadiusPx <= 0f) 0f
        else maxBlurRadiusPx * revealBlurFactor(progress)

    fun revealScale(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return revealInitialScale + (1f - revealInitialScale) * p
    }

    companion object {
        val DefaultScaleEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
        val DefaultRevealEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
        val Default: LyricsMotionConfig = LyricsMotionConfig()
    }
}

internal fun lyricsSmoothstep(fraction: Float): Float {
    val t = fraction.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Ambient access inside internal render/reveal nodes; [KaraokeLyricsView] provides its config. */
val LocalLyricsMotionConfig = staticCompositionLocalOf { LyricsMotionConfig.Default }
