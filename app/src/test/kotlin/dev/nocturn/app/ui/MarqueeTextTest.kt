package dev.nocturn.app.ui

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.MarqueeMaxPassMillis
import dev.nocturn.app.ui.components.MarqueeRestMillis
import dev.nocturn.app.ui.components.MarqueeRampMillis
import dev.nocturn.app.ui.components.MarqueeStillMillis
import dev.nocturn.app.ui.components.MarqueeText
import dev.nocturn.app.ui.components.marqueeMaskStops
import dev.nocturn.app.ui.components.marqueePassSpec
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarqueeTextTest {

    @get:Rule
    val compose = createComposeRule()

    private val longLine = List(12) { "Monka Shan & Benlon & New Beautiful World" }.joinToString(" ")

    @Test
    fun cadenceRestsFourSecondsAtBothEnds() {
        // The opening stillness is part of the NowPlaying contract; the far edge mirrors it.
        assertEquals(4_000L, MarqueeStillMillis)
        assertEquals(4_000L, MarqueeRestMillis)
    }

    @Test
    fun passSpecAcceleratesGlidesAndLandsSoftly() {
        // 300px at density 1: 30px/s cruise means 10s of travel plus 1s of ramps = 11s.
        val (passMillis, easing) = marqueePassSpec(300f, Density(1f))
        assertEquals(11_000, passMillis.toLong())
        assertEquals(0f, easing.transform(0f), 1e-5f)
        assertEquals(1f, easing.transform(1f), 1e-4f)

        // Monotonic progress without overshoot.
        var prev = 0f
        for (i in 0..1000) {
            val p = easing.transform(i / 1000f)
            assertTrue("easing non-monotonic at $i", p >= prev - 1e-4f)
            assertTrue("easing overshoots: $p", p in -1e-4f..1.0001f)
            prev = p
        }

        // Nonlinear acceleration: the first tenth of the ramp is far slower than linear.
        val ramp = MarqueeRampMillis / passMillis
        val early = easing.transform(ramp / 10f)
        assertTrue("opening should crawl, was $early", early < ramp / 10f * 0.5f)
        val late = 1f - easing.transform(1f - ramp / 10f)
        assertTrue("landing should ease out, was $late", late < ramp / 10f * 0.5f)

        // Velocity stays continuous across the accelerate→cruise and cruise→decelerate joins,
        // otherwise the glide visibly snaps at the phase boundaries.
        val step = 1e-3f
        for (join in floatArrayOf(ramp, 1f - ramp)) {
            val before = (easing.transform(join) - easing.transform(join - step)) / step
            val after = (easing.transform(join + step) - easing.transform(join)) / step
            assertEquals("velocity jumps at the join", before, after, before * 0.15f)
        }
    }

    @Test
    fun passDurationScalesWithDistanceAndStaysBounded() {
        assertEquals(11_000, marqueePassSpec(300f, Density(1f)).first.toLong())
        // Giant overhangs cap out so a huge title cannot crawl for a minute.
        assertEquals(MarqueeMaxPassMillis.toLong(), marqueePassSpec(900f, Density(1f)).first.toLong())
        // Short overhangs never reach cruise speed: a single ease-in-out arc instead.
        val (shortMillis, shortEasing) = marqueePassSpec(20f, Density(1f))
        assertTrue("short pass should stay in the arc range: $shortMillis", shortMillis in 1_200..2_000)
        assertTrue("short pass should use the plain arc", shortEasing === FastOutSlowInEasing)
    }

    @Test
    fun maskKeepsTheRestingHeadAndLandedTailOpaque() {
        val width = 300f
        val fade = 48f

        // Resting at the start: the head is fully opaque, only the clipped tail dissolves.
        val atStart = marqueeMaskStops(clippedLeftPx = 0f, clippedRightPx = 200f, width = width, fadePx = fade)
        assertEquals(3, atStart.size)
        assertEquals(0f, atStart.first().first)
        assertEquals(1f, atStart.first().second.alpha)
        assertEquals(0f, atStart.last().second.alpha)

        // Landed at the far edge: the tail is fully readable, only the head dissolves back.
        val atEnd = marqueeMaskStops(clippedLeftPx = 200f, clippedRightPx = 0f, width = width, fadePx = fade)
        assertEquals(3, atEnd.size)
        // The landed tail dissolves on the left, so the first stop sits at the very edge.
        assertEquals(0f, atEnd.first().second.alpha)
        assertEquals(0f, atEnd.first().first)
        assertEquals(1f, atEnd.last().second.alpha)

        // Mid glide with both edges clipping: both dissolve, stops stay strictly ordered.
        val midGlide = marqueeMaskStops(clippedLeftPx = 60f, clippedRightPx = 60f, width = width, fadePx = fade)
        assertEquals(4, midGlide.size)
        assertTrue(midGlide.asList().zipWithNext().all { (a, b) -> a.first < b.first })
        assertEquals(0f, midGlide.first().second.alpha)
        assertEquals(0f, midGlide.last().second.alpha)
        assertEquals(1f, midGlide[1].second.alpha)
        assertEquals(1f, midGlide[2].second.alpha)

        // Oversized clipping and a degenerate narrow viewport never produce unordered stops.
        val clamped = marqueeMaskStops(clippedLeftPx = 10_000f, clippedRightPx = 10_000f, width = width, fadePx = fade)
        assertTrue(clamped.asList().zipWithNext().all { (a, b) -> a.first <= b.first })
        val narrow = marqueeMaskStops(clippedLeftPx = 60f, clippedRightPx = 60f, width = 40f, fadePx = fade)
        assertTrue(narrow.asList().zipWithNext().all { (a, b) -> a.first <= b.first })
    }

    @Test
    fun overflowingTextGlidesStopsAtTheFarEdgeAndReturns() {
        // A ~3700dp line in a 120dp viewport overflows far past the 570dp needed to clamp the
        // pass at 20s, which makes every phase boundary below exact and density independent.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                MarqueeText(
                    text = longLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(120.dp),
                )
            }
        }
        compose.waitForIdle()
        // Settle the first frames before the reference capture: the feather modifier only
        // exists once layout has measured the overflow. 3s stays inside the 4s stillness.
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        val atRest = compose.onRoot().captureToImage().asAndroidBitmap()

        // Past the 4s stillness the pass is mid-flight: the tail is gliding in from the right.
        compose.mainClock.advanceTimeBy(12_000)
        compose.waitForIdle()
        val midPass = compose.onRoot().captureToImage().asAndroidBitmap()
        assertFalse("the text should move after the opening stillness", atRest.sameAs(midPass))

        // 24s: the first pass has eased to a stop at the far edge and is resting there.
        compose.mainClock.advanceTimeBy(11_000)
        compose.waitForIdle()
        val atFarEdge = compose.onRoot().captureToImage().asAndroidBitmap()
        assertFalse("the far edge should reveal the tail, not the head", atRest.sameAs(atFarEdge))

        // 50s: the return pass has eased back into the resting position, tail 4s rest window.
        compose.mainClock.advanceTimeBy(24_000)
        compose.waitForIdle()
        val backAtRest = compose.onRoot().captureToImage().asAndroidBitmap()
        assertTrue("the cycle should return to the resting position", atRest.sameAs(backAtRest))

        // 54s: the next forward pass is underway again.
        compose.mainClock.advanceTimeBy(4_000)
        compose.waitForIdle()
        val secondPass = compose.onRoot().captureToImage().asAndroidBitmap()
        assertFalse("the cycle should repeat", backAtRest.sameAs(secondPass))
    }

    @Test
    fun fittingTextNeverScrolls() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                MarqueeText(
                    text = "Difficult",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(300.dp),
                )
            }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        val atRest = compose.onRoot().captureToImage().asAndroidBitmap()

        compose.mainClock.advanceTimeBy(52_000)
        compose.waitForIdle()
        val muchLater = compose.onRoot().captureToImage().asAndroidBitmap()
        assertTrue("fitting text must stay perfectly still", atRest.sameAs(muchLater))
    }
}
