package dev.nocturn.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.player.PlayerScreen
import dev.nocturn.app.ui.theme.NocturnTheme
import java.io.File
import org.junit.Assert.assertEquals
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
class LyricsImmersionTest {
    private var motionScale = 1f
    @get:Rule val compose = createComposeRule(effectContext = object : MotionDurationScale {
        override val scaleFactor get() = motionScale
    })

    private fun setLyrics(onSeek: (Float) -> Unit = {}) {
        var active by mutableStateOf(false)
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(PreviewData.bilingualPlayerState, initialLyricsVisible = true, onSeek = onSeek, isActive = active)
            }
        }
        waitForLyricRow(compose, 2)
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { active = true }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private fun hideControls() {
        compose.mainClock.advanceTimeBy(4_500)
        compose.onNodeWithTag("player-dock").assertDoesNotExist()
        compose.onNodeWithTag("player-caption-actions").assertDoesNotExist()
        compose.onNodeWithTag("player-reveal-controls").assertIsDisplayed()
        // A width change prepares lyric rasters off-thread and publishes them on a later frame.
        compose.mainClock.autoAdvance = true
        waitForLyricRow(compose, 2)
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun idleHidesControlsExpandsLyricsAndBlankTapRestartsTimeout() {
        setLyrics()
        val initialHeight = compose.onNodeWithTag("player-lyrics-list").fetchSemanticsNode().boundsInRoot.height
        compose.mainClock.advanceTimeBy(3_500)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("player-dock").assertDoesNotExist()
        val expanded = compose.onNodeWithTag("player-lyrics-list").fetchSemanticsNode().boundsInRoot.height
        assertTrue("lyrics use the released playback space", expanded > initialHeight)
        capture("player-lyrics-immersive-dark.png")
        compose.onNodeWithTag("player-reveal-controls").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(350)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-translation").assertIsDisplayed()
        hideControls()
        // The side gutter below the lyrics header is also a blank recovery target.
        val lyricsTop = compose.onNodeWithTag("player-lyrics-list").fetchSemanticsNode().boundsInRoot.top
        compose.onRoot().performTouchInput { click(Offset(2f, lyricsTop + 24f)) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(350)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
    }

    @Test
    fun immersiveLyricsViewportReachesTheBottomEdge() {
        setLyrics()
        hideControls()
        val viewportBottom = compose.onNodeWithTag("player-lyrics-list")
            .fetchSemanticsNode().boundsInRoot.bottom
        val screenBottom = compose.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(
            "immersive lyrics should reach the bottom edge: viewport=$viewportBottom screen=$screenBottom",
            screenBottom - viewportBottom <= 2f,
        )
    }

    @Test
    fun directThumbnailTapGrowsInsideFinalCoverBoundsWithoutOvershoot() {
        setLyrics()
        hideControls()
        val small = compose.onNodeWithTag("player-cover-thumbnail").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("player-cover-thumbnail").performClick()
        compose.waitForIdle()
        val frames = buildList {
            repeat(80) {
                compose.mainClock.advanceTimeBy(16)
                add(compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot)
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        val settled = compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot

        val safeLeft = minOf(small.left, settled.left)
        val safeTop = minOf(small.top, settled.top)
        val safeRight = maxOf(small.right, settled.right)
        val safeBottom = maxOf(small.bottom, settled.bottom)
        frames.forEachIndexed { index, bounds ->
            assertTrue(
                "frame $index escaped the shared-element envelope: $bounds, small=$small, settled=$settled",
                bounds.left >= safeLeft - 1f && bounds.top >= safeTop - 1f &&
                    bounds.right <= safeRight + 1f && bounds.bottom <= safeBottom + 1f,
            )
        }
        assertTrue("cover expands from thumbnail size", settled.width > small.width)
        assertTrue("cover settles at the anchored playback position", settled.top > small.top)
    }

    @Test
    @Config(qualifiers = "w680dp-h340dp-land")
    fun landscapeKeepsLargeCoverFixedWhileLyricsAndImmersiveControlsToggle() {
        setLyrics()
        val cover = compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("player-cover-thumbnail").assertDoesNotExist()
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        hideControls()
        assertEquals(cover, compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot)
        assertTrue("lyrics sit to the right of the cover", compose.onNodeWithTag("player-lyrics-list").fetchSemanticsNode().boundsInRoot.left > cover.right)

        compose.onNodeWithTag("player-reveal-controls").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-translation").assertIsDisplayed()

        compose.onNodeWithTag("player-toggle-lyrics").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("player-lyrics-list").assertDoesNotExist()
        compose.onNodeWithTag("player-cover").assertIsDisplayed()
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        assertEquals(cover, compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun headerBlankDoesNotRevealAndThumbnailReturnsToCover() {
        setLyrics()
        hideControls()
        compose.onNodeWithTag("player-header").performTouchInput { click(Offset(8f, 8f)) }
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithTag("player-dock").assertDoesNotExist()
        compose.onNodeWithTag("player-cover-thumbnail").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("player-cover").assertIsDisplayed()
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
    }

    @Test
    fun lyricTapSeeksAndScrollingKeepsControlsHidden() {
        var seeks = 0
        setLyrics { seeks++ }
        hideControls()
        compose.onAllNodes(hasClickAction() and hasAnyAncestor(lyricRow(2)), useUnmergedTree = true)
            .onFirst().performTouchInput { click() }
        assertEquals(1, seeks)
        compose.onNodeWithTag("player-dock").assertDoesNotExist()
        compose.onNodeWithTag("player-lyrics-list").performTouchInput { swipeUp() }
        compose.onNodeWithTag("player-dock").assertDoesNotExist()
    }

    @Test
    fun holdingSeekAndOpeningQueueSuspendTimeout() {
        setLyrics()
        compose.onNodeWithTag("player-seek").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.onNodeWithTag("player-seek").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(3_500)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.onNodeWithTag("player-queue").performClick()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithTag("player-queue-sheet").assertIsDisplayed()
        compose.onNodeWithTag("player-dock").assertExists()
    }

    @Test
    fun trackAndPlaybackUpdatesPreserveImmersion() {
        var state by mutableStateOf(PreviewData.bilingualPlayerState)
        compose.setContent {
            NocturnTheme {
                PlayerScreen(state, initialLyricsVisible = true)
            }
        }
        waitForLyricRow(compose, 2)
        compose.mainClock.autoAdvance = false
        hideControls()
        compose.runOnIdle {
            state = state.copy(song = state.song!!.copy(id = state.song!!.id + 1), positionMs = 0, playing = false)
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("player-dock").assertDoesNotExist()
        compose.onNodeWithTag("player-cover-thumbnail").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w680dp-h340dp-land")
    fun shortLandscapeImmersiveLyricsNeverRewrapAndKeepCoverVisible() {
        setLyrics()
        val list = compose.onNodeWithTag("player-lyrics-list")
        val initialBounds = list.fetchSemanticsNode().boundsInRoot
        val measuredWidths = mutableSetOf<Int>()
        compose.mainClock.advanceTimeBy(3_920)
        repeat(32) {
            compose.mainClock.advanceTimeByFrame()
            measuredWidths += list.fetchSemanticsNode().size.width
            compose.onNode(lyricRow(2), useUnmergedTree = true).assertExists()
        }
        assertEquals("lyrics keep a single line-break width while docked", 1, measuredWidths.size)
        hideControls()
        val immersiveBounds = list.fetchSemanticsNode().boundsInRoot
        assertEquals(initialBounds.width, immersiveBounds.width, 1f)
        assertTrue(immersiveBounds.height >= initialBounds.height)
        compose.onNodeWithTag("player-cover").assertIsDisplayed()
        capture("player-lyrics-immersive-landscape.png")
        compose.onNodeWithTag("player-reveal-controls").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.onNodeWithTag("player-toggle-lyrics").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("player-cover").assertIsDisplayed()
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1024dp-h768dp-xhdpi")
    fun tabletKeepsLyricsAndControlsVisible() {
        setLyrics()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-translation").assertIsDisplayed()
        compose.onNodeWithTag("player-cover").assertIsDisplayed()
        compose.onNodeWithTag("player-reveal-controls").assertDoesNotExist()
    }

    @Test
    fun blankTapReversesAnOngoingHideAnimation() {
        setLyrics()
        compose.mainClock.advanceTimeBy(4_100)
        compose.onNodeWithTag("player-reveal-controls").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-translation").assertIsDisplayed()
        hideControls()
    }

    @Test
    fun disabledAnimationsStillHideRestoreAndReturnToCover() {
        motionScale = 0f
        setLyrics()
        hideControls()
        compose.onNodeWithTag("player-reveal-controls").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        compose.onNodeWithTag("player-cover-thumbnail").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("player-cover").assertIsDisplayed()
    }

    private fun capture(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
