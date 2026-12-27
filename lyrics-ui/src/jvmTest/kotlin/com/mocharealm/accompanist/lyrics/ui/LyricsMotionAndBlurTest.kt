package com.mocharealm.accompanist.lyrics.ui

import androidx.compose.ui.unit.dp
import com.mocharealm.accompanist.lyrics.ui.composable.list.LyricsScrollChain
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsMotionConfig
import com.mocharealm.accompanist.lyrics.ui.internal.effects.SmoothSweepInterpolator
import com.mocharealm.accompanist.lyrics.ui.internal.effects.highlightGlowEnvelope
import com.mocharealm.accompanist.lyrics.ui.internal.effects.revealAlpha
import com.mocharealm.accompanist.lyrics.ui.internal.layout.LyricsScrollChainState
import com.mocharealm.accompanist.lyrics.ui.internal.rendering.compensatedUnlitAlpha
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LyricsMotionAndBlurTest {
    private val config = LyricsMotionConfig.Default

    @Test
    fun defaultsExposeSaneMotionAndBlurBudget() {
        assertTrue(config.maxRowBlurRadius.value in 2f..8f)
        assertTrue(config.revealMaxBlur.value in 1f..3f)
        assertTrue(config.revealBlurEnabled)
        assertTrue(config.inactiveAlpha in 0.35f..0.5f)
        assertTrue(config.unlitAlpha in 0.4f..0.6f)
        assertTrue(config.blurClearDurationMillis < config.blurRestoreDurationMillis)
        assertTrue(config.revealAlphaEndFraction <= config.revealBlurEndFraction)
    }

    @Test
    fun invalidConfigValuesFailFast() {
        assertFailsWith<IllegalArgumentException> { LyricsMotionConfig(inactiveAlpha = 1.5f) }
        assertFailsWith<IllegalArgumentException> { LyricsMotionConfig(revealAlphaEndFraction = 0f) }
        assertFailsWith<IllegalArgumentException> { LyricsMotionConfig(revealDurationMillis = -1) }
        assertFailsWith<IllegalArgumentException> { LyricsMotionConfig(maxRowBlurRadius = (-1).dp) }
        assertFailsWith<IllegalArgumentException> { LyricsMotionConfig(revealMaxBlur = 40.dp) }
    }

    @Test
    fun progressiveBlurIsMonotonicBoundedAndOverflowSafe() {
        val maxPx = 12f // 4 dp at 3x density
        val stepPx = 4.05f // 1.35 dp at 3x density
        var previous = 0f
        for (distance in 0..40) {
            val r = config.progressiveBlurRadiusPx(distance, stepPx, maxPx)
            assertTrue(r >= previous - 1e-5f, "blur must not decrease: d=$distance $r < $previous")
            assertTrue(r <= maxPx + 1e-4f, "blur must stay below ceiling: $r")
            assertTrue(r.isFinite())
            previous = r
        }
        assertEquals(0f, config.progressiveBlurRadiusPx(0, stepPx, maxPx))
        assertEquals(0f, config.progressiveBlurRadiusPx(3, stepPx, 0f))
        assertTrue(config.progressiveBlurRadiusPx(Int.MAX_VALUE, stepPx, maxPx) <= maxPx)
        assertTrue(config.progressiveBlurRadiusPx(3, Float.MAX_VALUE, maxPx) <= maxPx)
        assertEquals(0f, config.progressiveBlurRadiusPx(3, Float.NaN, maxPx))
        // Gentle first neighbor (d=1) while still meaningfully separated from distant rows.
        val near = config.progressiveBlurRadiusPx(1, stepPx, maxPx)
        val far = config.progressiveBlurRadiusPx(5, stepPx, maxPx)
        assertTrue(near in 2.5f..4.5f, "near blur should be gentle in px, got $near")
        assertTrue(far > near * 2f)
    }

    @Test
    fun revealCurveReachesFullOpacityWithoutLingeringBlurOrSlopeKink() {
        assertEquals(0f, config.revealAlpha(0f))
        assertEquals(1f, config.revealAlpha(1f))
        assertEquals(0.92f, config.revealScale(0f), 1e-4f)
        assertEquals(1f, config.revealScale(1f), 1e-4f)

        var previousAlpha = 0f
        var previousBlur = 2f
        for (step in 0..1000) {
            val p = step / 1000f
            val a = config.revealAlpha(p)
            val b = config.revealBlurFactor(p)
            assertTrue(a >= previousAlpha - 1e-5f, "alpha non-monotonic at $p")
            assertTrue(b <= previousBlur + 1e-5f, "blur factor non-monotonic at $p")
            assertTrue(a in 0f..1f && b in 0f..1f)
            assertTrue(abs(a - previousAlpha) < 0.02f, "alpha step too large at $p")
            previousAlpha = a
            previousBlur = b
        }
        // At the point alpha becomes 1, blur sigma must already be sub-pixel (< 0.5 px at 3x density).
        val blurAtFullAlphaPx = config.revealBlurRadiusPx(config.revealAlphaEndFraction, 6f)
        assertTrue(blurAtFullAlphaPx < 0.5f, "opaque text still blurred: radius=$blurAtFullAlphaPx px")

        // Slope continuity at alpha plateau: last 1% before plateau is nearly flat (old linear ramp had ~1.5 slope).
        val end = config.revealAlphaEndFraction
        val slopeNearEnd = (config.revealAlpha(end) - config.revealAlpha(end - 0.01f)) / 0.01f
        assertTrue(slopeNearEnd < 0.15f, "alpha joins plateau with a visible kink, slope=$slopeNearEnd")

        // Complementary crossfade with alphaEndFraction = 1 sums to 1.
        for (step in 0..100) {
            val p = step / 100f
            assertEquals(1f, revealAlpha(p, 1f) + revealAlpha(1f - p, 1f), 1e-5f)
        }
    }

    @Test
    fun glowEnvelopeFadesInAndOutWithoutEndpointVelocitySpikes() {
        assertEquals(0f, highlightGlowEnvelope(0f), 1e-6f)
        assertEquals(0f, highlightGlowEnvelope(1f), 1e-6f)
        assertEquals(1f, highlightGlowEnvelope(0.45f), 1e-5f)
        val startSlope = highlightGlowEnvelope(0.01f) / 0.01f
        val endSlope = (highlightGlowEnvelope(0.99f) - highlightGlowEnvelope(1f)) / 0.01f
        assertTrue(startSlope < 1.5f, "glow turns on with velocity spike: $startSlope")
        assertTrue(abs(endSlope) < 1.5f, "glow cuts off with velocity spike: $endSlope")
    }

    @Test
    fun smoothSweepNeverReversesOrTeleportsAcrossBoundaries() {
        // Overlapping ink bounds on glyph 1→2 and duplicate timing on 2→3 stress boundary handling.
        val starts = intArrayOf(1000, 1200, 1400, 1400, 1700, 2100)
        val ends = intArrayOf(1200, 1400, 1390, 1700, 2050, 2600)
        val lefts = floatArrayOf(0f, 22f, 45f, 45f, 68f, 95f)
        val rights = floatArrayOf(23f, 50f, 65f, 65f, 96f, 120f) // glyph 1 right overlaps glyph 2 left
        val sweep = SmoothSweepInterpolator(starts, ends, lefts, rights, 20f, rtl = false)
        val cursor = intArrayOf(0)
        var prev = sweep.positionAt(sweep.firstTimeMs - 50, cursor)
        val startPos = prev
        var maxDelta = 0f
        for (t in (sweep.firstTimeMs - 50)..(sweep.lastTimeMs + 50) step 2) {
            val pos = sweep.positionAt(t, cursor)
            assertTrue(pos >= prev - 1e-3f, "sweep moved backwards at $t: $prev -> $pos")
            maxDelta = maxOf(maxDelta, pos - prev)
            prev = pos
        }
        val endPos = sweep.positionAt(sweep.lastTimeMs + 100, cursor)
        assertEquals(startPos - 0f, sweep.positionAt(sweep.firstTimeMs - 500, cursor), 1e-3f)
        assertEquals(130f, endPos, 0.5f) // last right + halfFade (20 / 2)
        val avgStep = (endPos - startPos) / ((sweep.lastTimeMs - (sweep.firstTimeMs - 50)) / 2f)
        assertTrue(maxDelta < avgStep * 4f, "sweep teleports: maxDelta=$maxDelta avgStep=$avgStep")

        // RTL mirrors physical direction monotonically right-to-left.
        val rtlSweep = SmoothSweepInterpolator(starts, ends, lefts, rights, 20f, rtl = true)
        val rtlCursor = intArrayOf(0)
        var prevX = rtlSweep.positionAt(rtlSweep.firstTimeMs, rtlCursor)
        for (t in rtlSweep.firstTimeMs..rtlSweep.lastTimeMs step 3) {
            val x = rtlSweep.positionAt(t, rtlCursor)
            assertTrue(x <= prevX + 1e-3f, "RTL sweep moved rightwards at $t: $prevX -> $x")
            prevX = x
        }
    }

    @Test
    fun upcomingRowDoesNotBlinkDarkerWhenItGainsFocus() {
        // Before focus the row is drawn at inactiveAlpha with full-strength word alpha; the helper
        // leaves the unlit target untouched when focus dimming is disabled.
        val inactiveAlpha = config.inactiveAlpha
        val unlitAlpha = config.unlitAlpha
        assertEquals(unlitAlpha, compensatedUnlitAlpha(inactiveAlpha, unlitAlpha, dimUnlit = false), 1e-5f)

        // At focus the layer starts at inactiveAlpha and animates to 1. The word alpha is
        // compensated per frame, so effective opacity never dips below the inactive row.
        var previous = inactiveAlpha
        for (step in 0..40) {
            val layer = inactiveAlpha + (1f - inactiveAlpha) * step / 40f
            val effective = layer * compensatedUnlitAlpha(layer, unlitAlpha, dimUnlit = true)
            assertTrue(effective >= previous - 1e-4f, "dark frame at layer=$layer: $previous -> $effective")
            assertTrue(effective >= inactiveAlpha - 1e-4f, "row dipped below inactiveAlpha: $effective")
            assertTrue(effective <= maxOf(inactiveAlpha, unlitAlpha) + 1e-4f, "row overshot: $effective")
            previous = effective
        }
        // Once the layer has settled, focused-but-unsung words land on the configured unlitAlpha.
        assertEquals(unlitAlpha, compensatedUnlitAlpha(1f, unlitAlpha, dimUnlit = true), 1e-5f)
        // A fully transparent layer is guarded against division by zero.
        assertEquals(1f, compensatedUnlitAlpha(0f, unlitAlpha, dimUnlit = true))
    }

    @Test
    fun disablingAndReenablingScrollChainKeepsOffsetsContinuousAndDecaysToZero() {
        val chainConfig = LyricsScrollChain(
            stiffness = 280f, damping = 32f, coupling = 0.28f,
            distanceFalloff = 0.10f, minResponse = 0.50f,
        )
        val state = LyricsScrollChainState()
        state.configure(8, chainConfig, position = 200.0, viewport = 700)
        state.retain(0, 8)
        state.layoutAt(3, 500.0, 0.0, preserveScreenPosition = true)
        state.layoutAt(3, 540.0, 0.0, preserveScreenPosition = true)
        assertTrue(state.chainHasNonZeroOffsetForTest())

        state.configure(8, null, position = 200.0, viewport = 700)
        val rightAfterDisable = state.offset(3)
        assertTrue(abs(rightAfterDisable) > 1f, "disabling chain snapped row offset to zero")

        repeat(60) { state.advance(0.016f) }
        assertTrue(abs(state.offset(3)) < 0.2f, "residual offset did not converge: ${state.offset(3)}")
        assertFalse(state.active)

        state.configure(8, chainConfig, position = 200.0, viewport = 700)
        assertTrue(abs(state.offset(3)) < 0.2f, "re-enabling chain caused jump: ${state.offset(3)}")
    }

    private fun LyricsScrollChainState.chainHasNonZeroOffsetForTest() =
        abs(offset(3)) > 1f || active
}
