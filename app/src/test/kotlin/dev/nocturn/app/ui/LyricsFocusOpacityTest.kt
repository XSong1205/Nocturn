package dev.nocturn.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.LyricWord
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.screens.player.LyricsView
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsFocusOpacityTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun upcomingKaraokeLineDoesNotDarkenWhenItGainsFocusInAGap() = assertUpcomingLineHoldsOpacity(3_000, 2_200)

    @Test
    fun upcomingKaraokeLineDoesNotDarkenWhenItGainsFocusAtItsStart() = assertUpcomingLineHoldsOpacity(2_000, 2_050)

    private fun assertUpcomingLineHoldsOpacity(line1Start: Long, switchTo: Long) {
        fun karaokeLine(start: Long, text: String) = LyricLine(
            startMs = start,
            text = text,
            durationMs = 2_000,
            words = listOf(
                LyricWord(start, 1_000, text.take(text.length / 2)),
                LyricWord(start + 1_000, 1_000, text.drop(text.length / 2)),
            ),
        )
        val lyrics = Lyrics(listOf(karaokeLine(0, "第一行歌词"), karaokeLine(line1Start, "第二行歌词")))
        val sample = mutableLongStateOf(1_900L)
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    LyricsView(lyrics, sample.longValue, false, Modifier.fillMaxSize(), durationMs = 10_000)
                }
            }
        }
        waitForLyricRow(compose, 1)

        fun rowPeakLuminance(row: Int = 1): Float {
            val bounds = compose.onNode(lyricRow(row), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val pixels = compose.onRoot().captureToImage().toPixelMap()
            val left = bounds.left.toInt().coerceIn(0, pixels.width - 1)
            val right = bounds.right.toInt().coerceIn(left + 1, pixels.width)
            val top = bounds.top.toInt().coerceIn(0, pixels.height - 1)
            val bottom = bounds.bottom.toInt().coerceIn(top + 1, pixels.height)
            var peak = 0f
            for (y in top until bottom) for (x in left until right) {
                peak = maxOf(peak, pixels[x, y].luminance())
            }
            return peak
        }

        val before = rowPeakLuminance()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { sample.longValue = switchTo }
        var darkest = before
        for (frame in 1..40) {
            compose.mainClock.advanceTimeByFrame()
            val peak = rowPeakLuminance()
            darkest = minOf(darkest, peak)
        }
        assertTrue(
            "upcoming line darkened after focus: before=$before darkest=$darkest",
            darkest >= before * 0.9f,
        )
    }
}
