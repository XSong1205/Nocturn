package dev.nocturn.app.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.ui.unit.dp
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsMotionConfig
import dev.nocturn.app.ui.screens.player.LineScrollAnimation
import dev.nocturn.app.ui.screens.player.LineScrollChain
import dev.nocturn.app.ui.screens.player.LyricBlurDeltaPerLine
import dev.nocturn.app.ui.screens.player.updateLyricDirection
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMotionTuningTest {
    @Test
    fun scrollSpecUsesRecommendedDurationAndFluidDecelerateCurve() {
        val spec = LineScrollAnimation
        assertEquals(560, spec.durationMillis)
        assertTrue(spec.easing is CubicBezierEasing)

        // Monotonic progress, prompt onset and gentle landing (no overshoot past 1).
        var prev = 0f
        for (i in 0..1000) {
            val p = spec.easing.transform(i / 1000f)
            assertTrue("easing non-monotonic at $i", p >= prev - 1e-4f)
            assertTrue("easing overshoots: $p", p in -1e-4f..1.0001f)
            prev = p
        }
        assertEquals(0f, spec.easing.transform(0f), 1e-5f)
        assertEquals(1f, spec.easing.transform(1f), 1e-4f)
        // Halfway through the duration, more than half of the travel is done (soft landing tail).
        assertTrue(spec.easing.transform(0.5f) > 0.55f)
    }

    @Test
    fun scrollChainIsNearCriticallyDampedAndPropagatesNeighbors() {
        assertEquals(280f, LineScrollChain.stiffness)
        assertEquals(32f, LineScrollChain.damping)
        val zeta = LineScrollChain.damping / (2f * sqrt(LineScrollChain.stiffness))
        assertTrue("leading row damping ratio should avoid bounce: $zeta", zeta in 0.90f..1.05f)
        assertTrue(LineScrollChain.coupling > 0.15f && LineScrollChain.coupling < 0.6f)
        assertEquals(0.50f, LineScrollChain.minResponse)
    }

    @Test
    fun directionTrackerDoesNotStickAfterSeekUntilForwardProgress() {
        val state = intArrayOf(5, 0)
        updateLyricDirection(state, 2) // rewind to line 2
        assertEquals(1, state[1])
        updateLyricDirection(state, 2) // stays on line 2
        assertEquals(1, state[1])
        updateLyricDirection(state, 1) // another backward line
        assertEquals(1, state[1])
        updateLyricDirection(state, 3) // forward progress resumes normal chain
        assertEquals(0, state[1])
    }

    @Test
    fun recommendedPresetAndBlurDeltaShareCompatibleUnits() {
        assertEquals(1.35.dp.value, LyricBlurDeltaPerLine.value)
        val config = LyricsMotionConfig.Default
        // At 3x density: blurDeltaPx = 4.05px, maxBlur = 12px. Neighbor row stays crisp-ish (~3.4px),
        // distant rows stay below the 12px ceiling instead of saturating an integer px ladder.
        val blurDeltaPx = LyricBlurDeltaPerLine.value * 3f
        val maxPx = config.maxRowBlurRadius.value * 3f
        val r1 = config.progressiveBlurRadiusPx(1, blurDeltaPx, maxPx)
        val r4 = config.progressiveBlurRadiusPx(4, blurDeltaPx, maxPx)
        assertTrue(r1 > 2f && r1 < r4)
        assertTrue(r4 < maxPx)
        // Row alpha animation curve is non-overshooting (never > 1.0f like bouncy springs).
        val alphaSpec = config.alphaAnimationSpec(isFocused = true)
        assertEquals(config.alphaInDurationMillis, alphaSpec.durationMillis)
        for (i in 0..100) {
            val v = alphaSpec.easing.transform(i / 100f)
            assertTrue(v in 0f..1f)
        }
    }
}
