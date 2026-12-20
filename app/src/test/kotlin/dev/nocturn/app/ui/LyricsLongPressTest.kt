package dev.nocturn.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.ui.components.LocalHapticsEnabled
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.player.LyricsView
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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
class LyricsLongPressTest {
    @get:Rule val compose = createComposeRule()

    private val shared = mutableListOf<Int>()
    private val played = mutableListOf<LyricLine>()
    private val position = mutableLongStateOf(74_000L)
    private val pulses = mutableListOf<HapticFeedbackType>()
    private var slop = 0f
    private var consumeMoves = false
    private val action = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
    private fun row(index: Int = 10) =
        compose.onAllNodes(action and hasAnyAncestor(lyricRow(index)), useUnmergedTree = true).onFirst()

    private fun mount(lyrics: Lyrics = PreviewData.lyrics, index: Int = 10, tactile: Boolean = true) {
        val feedback = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                pulses += hapticFeedbackType
            }
        }
        compose.setContent {
            NocturnTheme {
                slop = LocalViewConfiguration.current.touchSlop
                CompositionLocalProvider(LocalHapticsEnabled provides tactile, LocalHapticFeedback provides feedback) {
                    LyricsView(
                        lyrics, position.longValue, false,
                        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    if (consumeMoves) event.changes.filter { it.previousPressed }.forEach { it.consume() }
                                }
                            }
                        },
                        durationMs = 269_000,
                        onLineClick = { played += it },
                        onLineLongClick = { shared += it },
                        showRomanization = true,
                    )
                }
            }
        }
        waitForLyricRow(compose, index)
        row(index).assertIsDisplayed()
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun shortPressStillSeeksAndLongHoldSharesOnlyOnceWithoutSeeking() {
        mount()
        row().performTouchInput { down(center); advanceEventTime(499); up() }
        compose.mainClock.advanceTimeBy(640)
        assertEquals(listOf(PreviewData.lyrics.lines[10]), played)
        assertTrue(shared.isEmpty())
        pulses.clear()
        row().performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(499, ignoreFrameDuration = true)
        assertTrue(shared.isEmpty())
        compose.mainClock.advanceTimeBy(2, ignoreFrameDuration = true)
        assertEquals(listOf(10), shared)
        compose.mainClock.advanceTimeBy(1100)
        row().performTouchInput { up() }
        assertEquals(listOf(10), shared)
        assertEquals(1, played.size)
        assertEquals(listOf(HapticFeedbackType.ContextClick), pulses)
    }

    @Test
    fun exceedingSlopThenReturningMultitouchParentConsumptionOrCancelCannotShare() {
        mount()
        row().performTouchInput {
            down(center)
            moveBy(Offset(slop + 2f, 0f))
            moveTo(center)
            advanceEventTime(750)
            up()
        }
        row().performTouchInput {
            down(0, center)
            down(1, center + Offset(10f, 2f))
            up(1)
            advanceEventTime(650)
            up(0)
        }
        consumeMoves = true
        row().performTouchInput { down(center); moveBy(Offset(0f, 2f)); advanceEventTime(660); up() }
        consumeMoves = false
        row().performTouchInput { down(center); cancel() }
        compose.mainClock.advanceTimeBy(1000)
        assertTrue(shared.isEmpty())
        assertTrue(played.isEmpty())
        compose.onNodeWithTag("player-lyrics-list").performTouchInput { swipeUp(durationMillis = 650) }
        compose.mainClock.advanceTimeBy(1000)
        assertTrue(shared.isEmpty())
    }

    @Test
    fun locksDownIndexEvenWhenPlaybackScrollsOriginalRowOffscreen() {
        mount()
        row().performTouchInput { down(center) }
        position.longValue = 139_000
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithTag("player-lyrics-list").performTouchInput { up() }
        assertEquals(listOf(10), shared)
        assertTrue(played.isEmpty())
    }

    @Test
    fun captionAndAccessibleLongClickUseLogicalIndexWithoutHapticsWhenDisabled() {
        val line = LyricLine(0, "同一行多次重复也能保持原始索引和所有自然换行", "一行译文", romanization = "yin yi")
        mount(Lyrics(listOf(line, line, line)), 1, false)
        row(1).performTouchInput { down(Offset(center.x, height - 5f)); advanceEventTime(500); up() }
        row(1).performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(listOf(1, 1), shared)
        assertTrue(played.isEmpty())
        assertTrue(pulses.isEmpty())
    }

    @Test
    @Config(sdk = [28])
    fun legacyRowsSeekAndShareTheCorrectOccurrenceIncludingRomanization() {
        val lyrics = Lyrics(listOf(
            LyricLine(0, "白昼", "Daytime"),
            LyricLine(1000, "月色", "Moonlight", romanization = "yue se"),
            LyricLine(2000, "月色", "Moonlight", romanization = "yue se"),
        ))
        compose.setContent {
            NocturnTheme {
                LyricsView(
                    lyrics, 0, false, modifier = Modifier.fillMaxSize(), durationMs = 3000,
                    onLineClick = { played += it }, onLineLongClick = { shared += it },
                    showTranslation = true, showRomanization = true,
                )
            }
        }
        compose.onAllNodes(action)[1].performTouchInput { click() }
        compose.onAllNodes(action)[2].performTouchInput {
            down(Offset(center.x, height - 8f))
            advanceEventTime(550)
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(2), shared)
        assertSame(lyrics.lines[1], played.single())
    }

    @Test
    fun unsortedRowsResolveTheOriginalIndexForBothTapAndHold() {
        val lyrics = Lyrics(listOf(LyricLine(60_000, "同一句"), LyricLine(0, "同一句"), LyricLine(40_000, "另一句")))
        position.longValue = 0
        mount(lyrics, index = 1)
        row(1).performTouchInput { down(center); advanceEventTime(500); up() }
        compose.mainClock.advanceTimeBy(550)
        assertEquals(listOf(2), shared)
        row(1).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(550)
        assertSame(lyrics.lines[2], played.single())
    }

    @Test
    fun secondPointerOutsideLyricViewportCancelsTheHold() {
        compose.setContent {
            NocturnTheme {
                LyricsView(
                    PreviewData.lyrics, 74_000L, false,
                    modifier = Modifier.fillMaxSize().padding(top = 96.dp),
                    onLineClick = { played += it }, onLineLongClick = { shared += it },
                )
            }
        }
        waitForLyricRow(compose, 10)
        val target = row(10)
        val bounds = target.fetchSemanticsNode().boundsInRoot
        target.performTouchInput {
            down(0, center)
            down(1, Offset(center.x, 24f - bounds.top))
            advanceEventTime(650)
            up(1)
            up(0)
        }
        compose.waitForIdle()
        assertTrue(shared.isEmpty())
        assertTrue(played.isEmpty())
    }

    @Test
    fun nextHoldAfterShortTapAndFollowUsesTheNewHit() {
        val lyrics = Lyrics(listOf(LyricLine(60_000, "同一句"), LyricLine(0, "同一句"), LyricLine(40_000, "另一句")))
        mount(lyrics, index = 1)
        row(1).performTouchInput { click() }
        // A press immediately after the seek is consumed to stop the in-flight follow scroll.
        row(1).performTouchInput { down(center); advanceEventTime(500); up() }
        assertTrue(shared.isEmpty())
        position.longValue = 40_000
        compose.mainClock.advanceTimeBy(800)
        row(1).performTouchInput { down(center); advanceEventTime(500); up() }
        compose.mainClock.advanceTimeBy(550)
        assertSame(lyrics.lines[2], played.single())
        assertEquals(listOf(2), shared)
    }
}
