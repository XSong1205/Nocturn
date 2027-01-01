package dev.nocturn.app.ui

import android.graphics.Bitmap
import androidx.activity.BackEventCompat
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.player.MiniPlayer
import dev.nocturn.app.ui.screens.player.PlayerScreen
import dev.nocturn.app.ui.screens.player.PlayerSheetDrag
import dev.nocturn.app.ui.state.PlaybackMode
import dev.nocturn.app.ui.state.PlayerUiState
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
import org.robolectric.shadows.ShadowDialog

/**
 * Robolectric + Compose semantics tests for the player surfaces.
 *
 * The tests render the real [PlayerScreen]/[MiniPlayer] against [PreviewData] (no network, null
 * artwork URLs) at a phone-sized window and assert both the visible copy and the callback wiring.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setPlayer(
        state: PlayerUiState = PreviewData.playerState,
        onCollapse: () -> Unit = {},
        onTogglePlay: () -> Unit = {},
        onNext: () -> Unit = {},
        onPrevious: () -> Unit = {},
        onSeek: (Float) -> Unit = {},
        onToggleLike: () -> Unit = {},
        onToggleShuffle: () -> Unit = {},
        onCycleRepeat: () -> Unit = {},
        onQueueSongClick: (Int) -> Unit = {},
        onOpenMore: () -> Unit = {},
        onSongMore: (Song) -> Unit = {},
    ) {
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(
                    state = state,
                    isActive = false,
                    onCollapse = onCollapse,
                    onTogglePlay = onTogglePlay,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onSeek = onSeek,
                    onToggleLike = onToggleLike,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                    onQueueSongClick = onQueueSongClick,
                    onOpenMore = onOpenMore,
                    onSongMore = onSongMore,
                )
            }
        }
    }

    @Test
    fun fullPlayerShowsSongDetails() {
        setPlayer()

        compose.onNodeWithText("晴天").assertExists()
        compose.onNodeWithText("周杰伦").assertExists()
        compose.onNodeWithText("极高").assertDoesNotExist()
    }

    @Test
    fun transportAndLikeButtonsDispatchCallbacks() {
        var togglePlayCount = 0
        var nextCount = 0
        var previousCount = 0
        var likeCount = 0
        setPlayer(
            onTogglePlay = { togglePlayCount++ },
            onNext = { nextCount++ },
            onPrevious = { previousCount++ },
            onToggleLike = { likeCount++ },
        )

        compose.onNodeWithTag("player-toggle-play").performClick()
        compose.onNodeWithTag("player-next").performClick()
        compose.onNodeWithTag("player-previous").performClick()
        compose.onNodeWithTag("player-like").performClick()

        assertEquals(1, togglePlayCount)
        assertEquals(1, nextCount)
        assertEquals(1, previousCount)
        assertEquals(1, likeCount)
    }

    @Test
    fun coverAndLyricsKeepTheSamePlayButtonHeightAndReturnFromQueueOnce() {
        val player = PreviewData.bilingualPlayerState
        val longQueue = List(60) { player.queue.first().copy(id = it.toLong() + 1) }
        setPlayer(state = player.copy(queue = longQueue))
        val play = compose.onNodeWithTag("player-toggle-play")
        val coverY = play.fetchSemanticsNode().boundsInRoot.center.y
        val screenHeight = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        fun openAndDismissQueue() {
            compose.onNodeWithTag("player-queue").performClick()
            val sheet = compose.onNodeWithTag("player-queue-sheet").assertIsDisplayed()
            val top = sheet.fetchSemanticsNode().boundsInRoot.top
            assertTrue(top < screenHeight / 3)
            val dispatcher = compose.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher }
            compose.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 200f, 0f, BackEventCompat.EDGE_LEFT)) }
            compose.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(80f, 200f, 0.4f, BackEventCompat.EDGE_LEFT)) }
            compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
            assertTrue(sheet.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top < screenHeight / 3)
            compose.runOnIdle { dispatcher.onBackPressed() }
            compose.onNodeWithTag("player-queue-sheet").assertDoesNotExist()
            play.assertIsDisplayed()
        }
        openAndDismissQueue()
        compose.onNodeWithTag("player-toggle-lyrics").performClick()
        compose.onNodeWithTag("player-lyrics-list").assertIsDisplayed()
        assertEquals(coverY, play.fetchSemanticsNode().boundsInRoot.center.y, 1f)
        openAndDismissQueue()
        compose.onNodeWithTag("player-lyrics-list").assertIsDisplayed()
    }

    @Test
    fun playerMoreButtonDispatchesCallback() {
        var moreClicks = 0
        setPlayer(onOpenMore = { moreClicks++ })

        compose.onNodeWithTag("player-more").performClick()
        assertEquals(1, moreClicks)
    }

    @Test
    fun queueSongMoreReportsTheTrackFromTheQueueSheet() {
        var moreSong: Song? = null
        setPlayer(onSongMore = { moreSong = it })

        compose.onNodeWithTag("player-queue").performClick()
        compose.onNodeWithTag("player-queue-sheet").assertExists()
        compose.onAllNodesWithTag("song-more").onFirst().performClick()

        val current = PreviewData.playerState.queue.getOrNull(PreviewData.playerState.currentIndex)
        assertEquals(current?.id, moreSong?.id)
    }

    @Test
    fun playbackModeButtonDispatchesCallback() {
        var cycleModeCount = 0
        setPlayer(
            onCycleRepeat = { cycleModeCount++ },
        )

        compose.onNodeWithTag("player-mode").performClick()
        assertEquals(1, cycleModeCount)
        compose.onNodeWithTag("player-mode-feedback").assertDoesNotExist()
    }

    @Test
    fun confirmedPlaybackModesReplaceTheLabelAboveTheButtonAndFadeOut() {
        val cycle = listOf(
            PlaybackMode.Heartbeat to "心动模式",
            PlaybackMode.Shuffle to "随机播放",
            PlaybackMode.SingleCycle to "单曲循环",
            PlaybackMode.Sequence to "顺序播放",
        )
        var player by mutableStateOf(PreviewData.playerState.copy(playbackMode = PlaybackMode.Sequence))
        var nextMode = 0
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(
                    state = player,
                    onCyclePlaybackMode = { player = player.copy(playbackMode = cycle[nextMode++].first) },
                )
            }
        }

        val button = compose.onNodeWithTag("player-mode")
        val feedback = compose.onNodeWithTag("player-mode-feedback")
        feedback.assertDoesNotExist()
        val anchor = button.fetchSemanticsNode().boundsInRoot
        cycle.forEachIndexed { index, (_, label) ->
            button.performClick()
            compose.onNodeWithText(label).assertIsDisplayed()
            if (index > 0) compose.onNodeWithText(cycle[index - 1].second).assertDoesNotExist()
            val bounds = feedback.fetchSemanticsNode().boundsInRoot
            assertTrue("feedback sits above the mode icon", bounds.bottom < anchor.center.y)
            assertTrue("feedback stays over the mode button", anchor.center.x in bounds.left..bounds.right)
            assertEquals(anchor, button.fetchSemanticsNode().boundsInRoot)
        }
        capture("player-mode-feedback-dark.png")

        compose.mainClock.advanceTimeBy(2_500)
        feedback.assertDoesNotExist()
    }

    @Test
    fun heartbeatLoadingFeedbackAppearsImmediatelyAndDoesNotBlockSwitching() {
        var player by mutableStateOf(PreviewData.playerState.copy(playbackMode = PlaybackMode.Sequence))
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(
                    state = player,
                    onCyclePlaybackMode = {
                        player = if (player.playbackMode == PlaybackMode.Sequence) {
                            player.copy(playbackMode = PlaybackMode.Heartbeat, heartbeatLoading = true)
                        } else {
                            player.copy(playbackMode = PlaybackMode.Shuffle, heartbeatLoading = false)
                        }
                    },
                )
            }
        }

        val button = compose.onNodeWithTag("player-mode")
        button.performClick()
        compose.onNodeWithText("心动模式开启中").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onNodeWithText("心动模式开启中").assertIsDisplayed()
        button.performClick()
        compose.onNodeWithText("随机播放").assertIsDisplayed()
        compose.onNodeWithText("心动模式开启中").assertDoesNotExist()
    }

    @Test
    fun lyricsToggleShowsCurrentSyncedLine() {
        setPlayer()

        compose.onNodeWithTag("player-toggle-lyrics").performClick()
        compose.waitForIdle()

        // PreviewData.positionMs = 74s -> the "我怎么看不见" line (70s) is the active line.
        compose.onNodeWithText("我怎么看不见").assertExists()

        waitForLyricRow(compose, 10)
        // Accompanist anchors the row's top at 13% to leave room for the following lyrics.
        val listBounds = compose.onNodeWithTag("player-lyrics-list").fetchSemanticsNode().boundsInRoot
        val lineBounds = compose.onNode(lyricRow(10), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val anchorY = listBounds.top + listBounds.height * 0.13f
        assertTrue(
            "current lyric should sit at the reading anchor: line=${lineBounds.top} anchor=$anchorY",
            kotlin.math.abs(lineBounds.top - anchorY) <= lineBounds.height,
        )
    }

    @Test
    fun lyricsPlaceholderShowsForInstrumentalSongs() {
        setPlayer(state = PreviewData.playerState.copy(lyrics = Lyrics.EMPTY))

        compose.onNodeWithTag("player-toggle-lyrics").performClick()

        compose.onNodeWithText("暂无歌词").assertExists()
    }

    @Test
    fun switchingSongsInLyricsModeUpdatesLyricsAndAnimatesTransition() {
        val songA = PreviewData.songs[0]
        val songB = PreviewData.songs[1]
        val lyricsA = PreviewData.lyrics
        val lyricsB = Lyrics(listOf(
            dev.nocturn.app.data.model.LyricLine(startMs = 0, text = "新歌的第一行歌词"),
            dev.nocturn.app.data.model.LyricLine(startMs = 5_000, text = "新歌的第二行歌词"),
        ))
        val playerState = mutableStateOf(
            PreviewData.playerState.copy(
                song = songA,
                lyrics = lyricsA,
                positionMs = 74_000,
                durationMs = 269_000,
            )
        )
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(
                    state = playerState.value,
                    initialLyricsVisible = true,
                )
            }
        }
        waitForLyricRow(compose, 10)
        compose.onNodeWithText("我怎么看不见").assertExists()

        // Switch song while lyrics page is visible
        compose.runOnIdle {
            playerState.value = playerState.value.copy(
                song = songB,
                lyrics = lyricsB,
                positionMs = 1_000,
                durationMs = 180_000,
            )
        }
        waitForLyricRow(compose, 0)
        compose.onNodeWithText("新歌的第一行歌词").assertExists()
    }

    @Test
    fun switchingSongShowsLoadingBeforeNewLyricsArriveWithoutDisruption() {
        val songA = PreviewData.songs[0]
        val songB = PreviewData.songs[1]
        val lyricsA = PreviewData.lyrics
        val playerState = mutableStateOf(
            PreviewData.playerState.copy(
                song = songA,
                lyrics = lyricsA,
                positionMs = 74_000,
            )
        )
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(
                    state = playerState.value,
                    initialLyricsVisible = true,
                )
            }
        }
        waitForLyricRow(compose, 10)
        compose.onNodeWithText("我怎么看不见").assertExists()

        // Song switches, lyrics are loading
        compose.runOnIdle {
            playerState.value = playerState.value.copy(
                song = songB,
                lyrics = Lyrics.EMPTY,
                lyricsLoading = true,
                positionMs = 0,
            )
        }
        compose.onNodeWithText("正在加载歌词").assertExists()

        // Lyrics arrive
        compose.runOnIdle {
            playerState.value = playerState.value.copy(
                lyrics = Lyrics(listOf(dev.nocturn.app.data.model.LyricLine(0, "加载完成的歌词"))),
                lyricsLoading = false,
            )
        }
        waitForLyricRow(compose, 0)
        compose.onNodeWithText("加载完成的歌词").assertExists()
    }

    @Test
    fun playPauseShapeMorphHasNoStepJumpAfterRelease() {
        var playing by mutableStateOf(true)
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(
                    PreviewData.playerState.copy(playing = playing),
                    isActive = false,
                    onTogglePlay = { playing = !playing },
                )
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val button = compose.onNodeWithTag("player-toggle-play")
        button.performTouchInput { down(center) }
        repeat(12) { compose.mainClock.advanceTimeByFrame() }
        button.performTouchInput { up() }

        val topSpans = buildList {
            repeat(48) {
                compose.mainClock.advanceTimeByFrame()
                val bitmap = button.captureToImage().asAndroidBitmap()
                val corner = bitmap.getPixel(0, 0)
                add((0 until bitmap.width).count { x -> bitmap.getPixel(x, 0) != corner })
            }
        }
        val largestStep = topSpans.zipWithNext().maxOf { (before, after) -> before - after }
        val tolerance = (4f * compose.density.density).toInt().coerceAtLeast(4)
        assertTrue(
            "the container shape must not snap back to an intermediate corner: $topSpans",
            largestStep <= tolerance,
        )
        assertTrue("the shape still completes its play-to-pause morph", topSpans.first() - topSpans.last() >= 10)
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun pressingArtworkDoesNotPaintRipple() {
        setPlayer()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val cover = compose.onNodeWithTag("player-cover")
        val before = cover.captureToImage().asAndroidBitmap()
            .copy(Bitmap.Config.ARGB_8888, false)
        cover.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(240)
        val during = cover.captureToImage().asAndroidBitmap()
        assertTrue("the cover must remain unchanged while pressed", before.sameAs(during))
        cover.performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun pausedArtworkUsesTheLargerSpringScaleAmplitude() {
        var playing by mutableStateOf(true)
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(
                    PreviewData.playerState.copy(playing = playing),
                    isActive = false,
                    onTogglePlay = { playing = !playing },
                )
            }
        }
        compose.waitForIdle()
        val playingWidth = compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot.width
        compose.runOnIdle { playing = false }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val pausedWidth = compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot.width
        val amplitude = 1f - pausedWidth / playingWidth
        assertTrue("pause scale amplitude is slightly larger than the old 2%: $amplitude", amplitude in 0.03f..0.055f)

        compose.runOnIdle { playing = true }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val resumedWidth = compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot.width
        assertEquals("playing restores the full artwork size", playingWidth, resumedWidth, 1f)
    }

    @Test
    fun artworkTravelsBetweenTheCoverAndTheLyricsThumbnail() {
        setPlayer()
        val cover = compose.onNodeWithTag("player-cover")
        val thumbnail = compose.onNodeWithTag("player-cover-thumbnail")
        val large = cover.fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false
        cover.performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(112)
        capture("player-cover-to-lyrics-midpoint.png")
        val shrinking = thumbnail.fetchSemanticsNode().boundsInRoot
        compose.mainClock.advanceTimeBy(1_000)
        val small = thumbnail.fetchSemanticsNode().boundsInRoot
        assertTrue("the cover shrinks towards the thumbnail", shrinking.width > small.width && shrinking.width < large.width)
        assertTrue("the cover moves towards the song information", shrinking.center.x > small.center.x && shrinking.center.x < large.center.x)

        thumbnail.performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(112)
        val growing = cover.fetchSemanticsNode().boundsInRoot
        assertTrue("the thumbnail expands back towards the cover", growing.width > small.width && growing.width < large.width)
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(large, cover.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun captionControlsFloatOverTheBottomEndOfLyrics() {
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(state = PreviewData.bilingualPlayerState, initialLyricsVisible = true, isActive = false)
            }
        }
        waitForLyricRow(compose, 2)
        val header = compose.onNodeWithTag("player-header").fetchSemanticsNode().boundsInRoot
        val toggle = compose.onNodeWithTag("player-toggle-lyrics").assertIsOn().fetchSemanticsNode().boundsInRoot
        val actions = compose.onNodeWithTag("player-supporting-actions").fetchSemanticsNode().boundsInRoot
        assertTrue("lyrics toggle belongs in the playback toolbar", toggle.top >= actions.top && toggle.bottom <= actions.bottom)
        val translation = compose.onNodeWithTag("lyrics-translation").assertIsOn().fetchSemanticsNode().boundsInRoot
        val captions = compose.onNodeWithTag("player-caption-actions").fetchSemanticsNode().boundsInRoot
        val lyrics = compose.onNodeWithTag("player-lyrics-list").fetchSemanticsNode().boundsInRoot
        val seek = compose.onNodeWithTag("player-seek").fetchSemanticsNode().boundsInRoot
        val dp = compose.density.density
        val handle = compose.onNodeWithTag("player-drag-handle", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val collapse = compose.onNodeWithTag("player-collapse").fetchSemanticsNode().boundsInRoot
        assertEquals("the handle sits near the safe top edge", header.top + 8 * dp, handle.top, dp)
        assertEquals("the header reserves just 32dp for the handle", 32 * dp, header.height, dp)
        assertTrue("the collapse control remains easy to tap", collapse.width >= 48 * dp && collapse.height >= 48 * dp)
        assertEquals("lyrics continue behind the caption container", lyrics.bottom, captions.bottom, dp)
        assertEquals("the caption container floats at the end of the viewport", lyrics.right, captions.right, dp)
        assertEquals("the caption background fits closely around the toggle", 0f, captions.right - translation.right, dp)
        assertEquals("the caption background fits the smaller controls", 0f, captions.bottom - translation.bottom, dp)
        assertTrue("the seek bar stays below the lyrics", lyrics.bottom <= seek.top)
        val artwork = compose.onNodeWithTag("player-cover-thumbnail").fetchSemanticsNode().boundsInRoot
        val track = compose.onNodeWithTag("player-track-details").fetchSemanticsNode().boundsInRoot
        assertTrue("the thumbnail should sit below the toolbar", artwork.top >= header.bottom + 11 * dp)
        assertTrue("the full-height lyrics view should have a 64dp thumbnail", artwork.height >= 63 * dp)
        assertEquals("the song information is vertically centered with the thumbnail", artwork.center.y, track.center.y, dp)
        assertEquals("the thumbnail aligns with the lyrics viewport", lyrics.left, artwork.left, dp)
        assertTrue("compact visuals should retain full touch targets", toggle.height >= 48 * dp && translation.height >= 48 * dp)
        compose.onNodeWithText("译").assertExists()
        compose.onNodeWithText("译文").assertDoesNotExist()
        compose.onNodeWithText("Hi-Res").assertDoesNotExist()
        compose.onNodeWithText("倘若失去", substring = true).assertExists()
        compose.onNodeWithTag("lyrics-translation").performClick()
        compose.onNodeWithTag("lyrics-translation").assertIsOff()
        compose.onNodeWithText("倘若失去", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("player-toggle-lyrics").performClick()
        compose.onNodeWithTag("lyrics-translation").assertDoesNotExist()
        compose.onNodeWithTag("player-toggle-lyrics").performClick()
        waitForLyricRow(compose, 2)
        compose.onNodeWithText("倘若失去", substring = true).assertDoesNotExist()
    }

    @Test
    fun captureBilingualLyricsInBothThemes() {
        val theme = mutableStateOf(ThemeMode.Dark)
        compose.setContent {
            NocturnTheme(themeMode = theme.value) {
                PlayerScreen(state = PreviewData.bilingualPlayerState, initialLyricsVisible = true, isActive = false)
            }
        }
        waitForLyricRow(compose, 2)
        capture("player-lyrics-bilingual-dark.png")
        compose.onNodeWithTag("lyrics-translation").performClick().assertIsOff()
        capture("player-lyrics-caption-off-dark.png")
        compose.onNodeWithTag("lyrics-translation").performClick().assertIsOn()
        compose.runOnIdle { theme.value = ThemeMode.Light }
        waitForLyricRow(compose, 2)
        capture("player-lyrics-bilingual-light.png")
        compose.onNodeWithTag("lyrics-translation").performClick().assertIsOff()
        capture("player-lyrics-caption-off-light.png")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun captionContainersFitLargeTextAndToggleIndependently() {
        val state = PreviewData.bilingualPlayerState.copy(
            lyrics = Lyrics(PreviewData.bilingualPlayerState.lyrics.lines.map { it.copy(romanization = "romaji") }),
        )
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                NocturnTheme(themeMode = ThemeMode.Dark) {
                    PlayerScreen(state = state, initialLyricsVisible = true, isActive = false)
                }
            }
        }
        waitForLyricRow(compose, 2)
        for ((tag, label) in listOf("lyrics-translation" to "译", "lyrics-romanization" to "音")) {
            val button = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val text = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("caption text fits inside its button", button.contains(text.topLeft) && button.contains(text.bottomRight))
        }
        compose.onNodeWithTag("lyrics-translation").assertIsOn()
        compose.onNodeWithTag("lyrics-romanization").assertIsOff().performClick().assertIsOn()
        compose.onNodeWithTag("lyrics-translation").performClick().assertIsOff()
        compose.onNodeWithTag("lyrics-romanization").assertIsOn()
        capture("player-lyrics-captions-large-text.png")
    }

    @Test
    fun seekSliderDispatchesFractionOnRelease() {
        val seeked = mutableListOf<Float>()
        setPlayer(onSeek = { seeked.add(it) })

        compose.onNodeWithTag("player-seek").performTouchInput {
            swipe(start = center, end = centerRight, durationMillis = 200)
        }
        compose.waitForIdle()

        assertTrue("seek callback should fire on release", seeked.isNotEmpty())
        assertTrue("dragging right should seek forward", seeked.last() > 0.4f)
    }

    @Test
    fun seekSliderCenterTapCommitsHalfwayOnce() {
        val seeked = mutableListOf<Float>()
        setPlayer(onSeek = { seeked.add(it) })

        compose.onNodeWithTag("player-seek").performTouchInput { click(center) }

        assertEquals(1, seeked.size)
        assertEquals(0.5f, seeked.single(), 0.01f)
    }

    @Test
    fun draggingCenteredSeekThumbCommitsOnlyOnRelease() {
        val seeked = mutableListOf<Float>()
        setPlayer(
            state = PreviewData.playerState.copy(positionMs = 50_000L, durationMs = 100_000L),
            onSeek = { seeked.add(it) },
        )

        val seek = compose.onNodeWithTag("player-seek")
        seek.assertRangeInfoEquals(ProgressBarRangeInfo(0.5f, 0f..1f))
        seek.performTouchInput {
            down(center)
            moveTo(centerRight)
        }
        compose.runOnIdle { assertTrue("dragging only previews progress", seeked.isEmpty()) }
        seek.performTouchInput { up() }

        assertEquals(1, seeked.size)
        assertTrue("release commits the final position", seeked.single() > 0.9f)
    }

    @Test
    fun playingSeekWaveStaysBeforeTheThumbAtDifferentPositions() {
        val durationMs = 100_000L
        val positions = listOf(18_000L, 60_000L, 75_000L, 96_000L)
        var positionMs by mutableStateOf(positions.first())
        var layoutDirection by mutableStateOf(LayoutDirection.Ltr)
        var primaryArgb = 0
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                val primary = MaterialTheme.colorScheme.primary.toArgb()
                SideEffect { primaryArgb = primary }
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    PlayerScreen(
                        state = PreviewData.playerState.copy(
                            playing = true,
                            positionMs = positionMs,
                            durationMs = durationMs,
                        ),
                    )
                }
            }
        }

        val thumbPixelThreshold = 24 * compose.density.density
        val seek = compose.onNodeWithTag("player-seek")
        for (direction in LayoutDirection.entries) {
            compose.runOnIdle { layoutDirection = direction }
            for (position in positions) {
                compose.runOnIdle { positionMs = position }
                seek.assertRangeInfoEquals(ProgressBarRangeInfo(position.toFloat() / durationMs, 0f..1f))
                for (phaseStepMs in listOf(144L, 848L)) {
                    compose.mainClock.advanceTimeBy(phaseStepMs)
                    val image = seek.captureToImage().asAndroidBitmap()
                    val primaryPixelsByColumn = IntArray(image.width) { fromStart ->
                        val x = if (direction == LayoutDirection.Ltr) fromStart else image.width - 1 - fromStart
                        (0 until image.height).count { y -> image.getPixel(x, y) == primaryArgb }
                    }
                    // The tall thumb and short wave share a color. Their heights identify the thumb.
                    val thumb = primaryPixelsByColumn.indices.filter { primaryPixelsByColumn[it] >= thumbPixelThreshold }
                    val sample = "$direction, $position ms, animation phase ${compose.mainClock.currentTime} ms"
                    assertTrue("seek thumb should be visible at $sample", thumb.isNotEmpty())
                    assertTrue(
                        "active wave should be visible before the thumb at $sample",
                        (0 until thumb.first()).any { primaryPixelsByColumn[it] > 0 },
                    )
                    assertTrue(
                        "active wave should end before the thumb at $sample",
                        (thumb.last() + 1 until image.width).none { primaryPixelsByColumn[it] > 0 },
                    )
                }
                if (direction == LayoutDirection.Ltr && position == 75_000L) {
                    capture("player-cover-progress-75-dark.png")
                }
            }
        }
    }

    @Test
    fun playbackErrorIsSurfaced() {
        setPlayer(state = PreviewData.playerState.copy(error = "获取播放地址失败"))

        compose.onNodeWithText("获取播放地址失败").assertExists()
    }

    @Test
    fun queueSheetOpensFromQueueButton() {
        setPlayer()

        compose.onNodeWithTag("player-queue").performClick()

        compose.onNodeWithTag("player-queue-sheet").assertExists()
        compose.onNodeWithText("播放队列").assertExists()
    }

    @Test
    fun miniPlayerShowsTrackAndDispatchesActions() {
        var expandCount = 0
        var toggleCount = 0
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                MiniPlayer(
                    state = PreviewData.miniPlayerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    onExpand = { expandCount++ },
                    onTogglePlay = { toggleCount++ },
                )
            }
        }

        compose.onNodeWithText("晴天").assertExists()
        compose.onNodeWithText("周杰伦").assertExists()

        compose.onNodeWithTag("mini-player").performClick()
        compose.onNodeWithTag("mini-player-toggle-play").performClick()

        assertEquals(1, expandCount)
        assertEquals(1, toggleCount)
    }

    @Test
    fun miniPlayerSwipesSkipTracksWithoutExpanding() {
        var expandCount = 0
        var nextCount = 0
        var previousCount = 0
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                MiniPlayer(
                    state = PreviewData.miniPlayerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    onExpand = { expandCount++ },
                    onNext = { nextCount++ },
                    onPrevious = { previousCount++ },
                )
            }
        }

        compose.onNodeWithTag("mini-player").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithTag("mini-player").performTouchInput { swipeRight() }
        compose.waitForIdle()

        assertEquals(1, nextCount)
        assertEquals(1, previousCount)
        assertEquals("a horizontal swipe must not open the full player", 0, expandCount)
    }

    @Test
    fun diagonalUpwardSwipeOnMiniPlayerPrefersSheetDragOverTrackSkip() {
        var nextCount = 0
        var previousCount = 0
        val sheetDeltas = mutableListOf<Float>()
        var sheetDragEnds = 0
        val fakeSheetDrag = object : PlayerSheetDrag {
            override fun onDragStart() = Unit
            override fun onDrag(deltaY: Float) { sheetDeltas += deltaY }
            override fun onDragEnd(velocityY: Float) { sheetDragEnds++ }
        }
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                MiniPlayer(
                    state = PreviewData.miniPlayerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    onNext = { nextCount++ },
                    onPrevious = { previousCount++ },
                    sheetDrag = fakeSheetDrag,
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("mini-player").performTouchInput {
            swipe(
                start = center,
                end = center.copy(x = center.x - 70f, y = center.y - 240f),
                durationMillis = 180,
            )
        }
        compose.waitForIdle()

        assertEquals("Diagonal upward pull must not skip forward", 0, nextCount)
        assertEquals("Diagonal upward pull must not skip backward", 0, previousCount)
        assertEquals(1, sheetDragEnds)
        assertTrue("Sheet received the vertical pull", sheetDeltas.sum() < -40f)
    }

    @Test
    fun miniPlayerSwipeUpdatesSongSmoothly() {
        var currentSong by mutableStateOf(PreviewData.songs[0])
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                MiniPlayer(
                    state = PreviewData.miniPlayerState.copy(song = currentSong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    onNext = { currentSong = PreviewData.songs[1] },
                )
            }
        }

        compose.onNodeWithText("晴天").assertExists()

        compose.onNodeWithTag("mini-player").performTouchInput { swipeLeft() }
        compose.waitForIdle()

        compose.onNodeWithText("起风了").assertExists()
    }

    @Test
    fun capturePlayerScreenshotsForReview() {
        val theme = mutableStateOf(ThemeMode.Light)
        var bottomSystemInset = 0
        compose.setContent {
            val safeDrawingBottom = WindowInsets.safeDrawing.getBottom(LocalDensity.current)
            SideEffect { bottomSystemInset = safeDrawingBottom }
            NocturnTheme(themeMode = theme.value) {
                PlayerScreen(state = PreviewData.playerState)
            }
        }
        compose.waitForIdle()
        capture("player-cover-light.png")
        val dp = compose.density.density
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val dock = compose.onNodeWithTag("player-dock").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val play = compose.onNodeWithTag("player-toggle-play").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val mode = compose.onNodeWithTag("player-mode").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val queue = compose.onNodeWithTag("player-queue").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val bottomMargin = (root.bottom - dock.bottom - bottomSystemInset) / dp
        assertTrue("regular portrait leaves room below the controls: ${bottomMargin}dp", bottomMargin in 36f..52f)
        val lyrics = compose.onNodeWithTag("player-toggle-lyrics").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("supporting actions have their own row below transport", lyrics.top > play.bottom && mode.top > play.bottom && queue.top > play.bottom)
        assertEquals("lyrics and mode share the supporting row", lyrics.center.y, mode.center.y, dp)
        assertEquals("mode and queue share the supporting row", mode.center.y, queue.center.y, dp)
        assertTrue("the toolbar orders lyrics, mode, then queue", lyrics.center.x < mode.center.x && mode.center.x < queue.center.x)
        assertTrue("the play button is more prominent than the supporting actions", play.height > mode.height && play.height > queue.height)
        val previous = compose.onNodeWithTag("player-previous").fetchSemanticsNode().boundsInRoot
        val next = compose.onNodeWithTag("player-next").fetchSemanticsNode().boundsInRoot
        assertEquals("play is centered", root.center.x, play.center.x, dp)
        assertEquals("skip buttons sit symmetrically around play", play.center.x - previous.center.x, next.center.x - play.center.x, dp)
        assertTrue("skip controls have enough space around play", play.left - previous.right >= 15 * dp)

        compose.runOnIdle { theme.value = ThemeMode.Dark }
        capture("player-cover-dark.png")
        compose.onNodeWithTag("player-toggle-lyrics").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        waitForLyricRow(compose, 10)
        compose.onNodeWithText("我怎么看不见").assertIsDisplayed()
        capture("player-lyrics-dark.png")
    }

    @Test
    fun capturePlayerPausedScreenshotForReview() {
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                PlayerScreen(state = PreviewData.playerState.copy(playing = false))
            }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        capture("player-cover-paused-dark.png")
    }

    @Test
    @Config(qualifiers = "w320dp-h396dp")
    fun shortPortraitKeepsArtworkAndPlaybackControlsAboveSystemBars() {
        setPlayer()

        val artwork = compose.onNodeWithTag("player-cover").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val details = compose.onNodeWithTag("player-track-details").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val seek = compose.onNodeWithTag("player-seek").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val play = compose.onNodeWithTag("player-toggle-play").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val mode = compose.onNodeWithTag("player-mode").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val queue = compose.onNodeWithTag("player-queue").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val dp = compose.density.density
        capture("player-small-window-cover.png")
        assertTrue("short window should retain a large cover, measured ${artwork.width / dp}dp", artwork.width >= 144 * dp)
        assertTrue("short portrait leaves a small gap before the track details", (details.top - artwork.bottom) / dp in 4f..24f)
        assertTrue("short portrait leaves a small gap before seeking", (seek.top - details.bottom) / dp in 4f..24f)
        assertEquals("mode shares the compact transport row", play.center.y, mode.center.y, dp)
        assertEquals("queue shares the compact transport row", play.center.y, queue.center.y, dp)
        assertTrue("play remains a full touch target", play.width >= 48 * dp && play.height >= 48 * dp)
        assertTrue("queue remains a full touch target", queue.width >= 48 * dp && queue.height >= 48 * dp)
    }

    @Test
    @Config(qualifiers = "w680dp-h340dp-land")
    fun shortLandscapeUsesHorizontalSpaceForArtworkAndLyrics() {
        setPlayer(state = PreviewData.bilingualPlayerState)

        val artwork = compose.onNodeWithTag("player-cover").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val dock = compose.onNodeWithTag("player-dock").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("cover and controls should be side by side", artwork.right < dock.left)
        assertTrue("landscape should retain a large cover", artwork.width >= 200 * compose.density.density)
        compose.onNodeWithTag("player-cover-thumbnail").assertDoesNotExist()
        compose.onNodeWithTag("player-toggle-lyrics").assertIsDisplayed()
        capture("player-short-landscape-cover.png")

        compose.onNodeWithTag("player-toggle-lyrics").performClick()
        waitForLyricRow(compose, 2)
        val lyrics = compose.onNodeWithTag("player-lyrics-list").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("lyrics belong on the right pane beside the cover", artwork.right < lyrics.left)
        assertEquals("cover stays put when switching to lyrics", artwork, compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("player-track-details").assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithTag("player-track-details").fetchSemanticsNodes().size)
        compose.onNodeWithTag("lyrics-translation").assertIsDisplayed()
        capture("player-short-landscape-lyrics.png")
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-land")
    fun phoneLandscapeMatchesReferenceTwoPaneRhythmWithoutDuplicateSongInfo() {
        setPlayer(state = PreviewData.bilingualPlayerState)
        val dp = compose.density.density
        val rootBounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val cover = compose.onNodeWithTag("player-cover").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val details = compose.onNodeWithTag("player-track-details").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val seek = compose.onNodeWithTag("player-seek").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val play = compose.onNodeWithTag("player-toggle-play").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val toggle = compose.onNodeWithTag("player-toggle-lyrics").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val queue = compose.onNodeWithTag("player-queue").assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        assertTrue("cover starts close to the leading edge: cover=$cover root=$rootBounds", cover.left <= 40 * dp)
        assertTrue("cover has compact top and bottom margins: cover=$cover root=$rootBounds", cover.top <= 36 * dp && rootBounds.bottom - cover.bottom <= 40 * dp)
        assertTrue("cover stays square: $cover", kotlin.math.abs(cover.width - cover.height) <= 1f)
        assertTrue(
            "details, progress and transport form the right pane: cover=$cover details=$details seek=$seek play=$play",
            cover.right < details.left && kotlin.math.abs(details.left - seek.left) <= 16 * dp && seek.bottom <= play.top,
        )
        assertTrue(
            "lyrics, mode and queue form the bottom action row: toggle=$toggle play=$play queue=$queue",
            toggle.top >= play.bottom - dp && toggle.center.x < play.center.x && queue.center.x > play.center.x,
        )
        assertEquals(1, compose.onAllNodesWithTag("player-track-details").fetchSemanticsNodes().size)
        capture("player-phone-landscape-cover.png")

        compose.onNodeWithTag("player-toggle-lyrics").performClick().assertIsOn()
        waitForLyricRow(compose, 2)
        val lyrics = compose.onNodeWithTag("player-lyrics-list").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("lyrics sit below the single song header on the right", cover.right < lyrics.left && lyrics.left <= details.left + 1f && lyrics.top >= details.bottom)
        assertEquals(cover, compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot)
        assertEquals(details.top, compose.onNodeWithTag("player-track-details").fetchSemanticsNode().boundsInRoot.top, dp)
        assertEquals(1, compose.onAllNodesWithTag("player-track-details").fetchSemanticsNodes().size)
        compose.onNodeWithTag("player-cover-thumbnail").assertDoesNotExist()
        capture("player-phone-landscape-lyrics-controls.png")

        // Tapping the large cover toggles back to the transport view.
        compose.onNodeWithTag("player-cover").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("player-toggle-lyrics").assertIsOff()
        assertEquals(cover, compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot)
    }

    @Test
    @Config(qualifiers = "w320dp-h400dp")
    fun veryShortWindowWithLargeTextCanScrollToPlaybackControls() {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                NocturnTheme(themeMode = ThemeMode.Dark) {
                    PlayerScreen(state = PreviewData.playerState)
                }
            }
        }

        compose.onNodeWithTag("player-track-title").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("player-seek").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("player-toggle-play").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("player-queue").assertIsDisplayed()
    }

    private fun capture(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
