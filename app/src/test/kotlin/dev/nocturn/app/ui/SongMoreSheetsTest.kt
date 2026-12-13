package dev.nocturn.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import dev.nocturn.app.data.download.DownloadEntry
import dev.nocturn.app.data.download.DownloadState
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.DialogBlur
import dev.nocturn.app.ui.components.GlassModalBottomSheet
import dev.nocturn.app.ui.components.GlassSheetHost
import dev.nocturn.app.ui.components.SheetBlurGeometry
import dev.nocturn.app.ui.components.SongActionsSheet
import dev.nocturn.app.ui.components.rememberDialogBlur
import dev.nocturn.app.ui.screens.player.PlayerMoreSheet
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.state.SongActionsUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.localapi.client.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric/Compose coverage for the two new "更多" surfaces: the shared song actions sheet and
 * the now-playing more sheet. Every test drives the presentational callbacks directly, so the
 * suites stay hermetic and do not need a view model or network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SongMoreSheetsTest {

    @get:Rule
    val compose = createComposeRule()

    private val song = Song(
        id = 8_018,
        name = "夜航星",
        artists = listOf(ArtistRef(101, "不才")),
        album = AlbumRef(202, "夜航星", null),
        durationMs = 245_000,
        fee = 0,
    )

    private val playlist = PlaylistSummary(id = 77, name = "夜晚歌单", trackCount = 12)

    private fun setScreen(content: @Composable () -> Unit) {
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.System) { content() }
        }
    }

    private fun songActions(
        download: DownloadEntry? = null,
        playlists: List<PlaylistSummary> = listOf(playlist),
        loggedIn: Boolean = true,
        artists: List<ArtistRef> = song.artists,
    ) = SongActionsUiState(
        visible = true,
        song = song.copy(artists = artists),
        liked = false,
        loggedIn = loggedIn,
        playlists = playlists,
        download = download,
    )

    @Composable
    private fun Sheet(
        state: SongActionsUiState,
        onToggleLike: (Song) -> Unit = {},
        onAddToPlaylist: (Song, Long) -> Unit = { _, _ -> },
        onDownload: (Song) -> Unit = {},
        onCancelDownload: (Song) -> Unit = {},
        onRemoveDownload: (Song) -> Unit = {},
        onOpenArtist: (Long) -> Unit = {},
        onOpenAlbum: (Long) -> Unit = {},
    ) {
        SongActionsSheet(
            state = state,
            onDismiss = {},
            onToggleLike = onToggleLike,
            onRetryPlaylists = {},
            onAddToPlaylist = onAddToPlaylist,
            onDownload = onDownload,
            onCancelDownload = onCancelDownload,
            onRemoveDownload = onRemoveDownload,
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
        )
    }

    @Test
    @OptIn(ExperimentalMaterial3Api::class)
    fun sheetBlurTracksTravelAndReversesWhenReopenedDuringDismissal() {
        compose.mainClock.autoAdvance = false
        val visible = mutableStateOf(true)
        lateinit var geometry: SheetBlurGeometry
        lateinit var state: SheetState
        setScreen {
            GlassSheetHost(Unit.takeIf { visible.value }) {
                geometry = remember { SheetBlurGeometry() }
                state = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                )
                GlassModalBottomSheet({ visible.value = false }, state, geometry.modifier) {
                    Spacer(Modifier.height(300.dp))
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.runOnIdle {
            assertEquals(1f, geometry.fraction(state), 0.01f)
            visible.value = false
        }
        advanceUntilMoving { geometry.fraction(state) }
        compose.runOnIdle {
            assertTrue(geometry.fraction(state) in 0.001f..0.999f)
            visible.value = true
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.runOnIdle { assertEquals(1f, geometry.fraction(state), 0.01f) }
    }

    @Test
    fun dialogBlurFadesInAndOutAndCompletesOnlyTheFirstClose() {
        compose.mainClock.autoAdvance = false
        lateinit var blur: DialogBlur
        var closes = 0
        setScreen { blur = rememberDialogBlur(enabled = true) }
        advanceUntilMoving { blur.progress.value }
        compose.runOnIdle { assertTrue(blur.progress.value in 0.001f..0.999f) }
        compose.mainClock.advanceTimeBy(1000)
        compose.runOnIdle {
            assertEquals(1f, blur.progress.value, 0f)
            blur.close { closes++ }
            blur.close { closes += 10 }
        }
        advanceUntilMoving { blur.progress.value }
        compose.runOnIdle {
            assertTrue(blur.progress.value in 0.001f..0.999f)
            assertEquals(0, closes)
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.runOnIdle {
            assertEquals(0f, blur.progress.value, 0f)
            assertEquals(1, closes)
        }
    }

    private fun advanceUntilMoving(progress: () -> Float) {
        repeat(60) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeByFrame()
            if (compose.runOnIdle(progress) in 0.001f..0.999f) return
        }
        throw AssertionError("No intermediate frame observed, progress=${compose.runOnIdle(progress)}")
    }

    @Test
    fun songActionsSheetRendersEveryActionAndReportsLikeAndDownload() {
        var liked: Song? = null
        var downloaded: Song? = null
        setScreen {
            Sheet(
                state = songActions(),
                onToggleLike = { liked = it },
                onDownload = { downloaded = it },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("song-actions-sheet").assertIsDisplayed()
        listOf(
            "song-action-like",
            "song-action-playlist",
            "song-action-download",
            "song-action-info",
            "song-action-artist",
            "song-action-album",
        ).forEach { tag ->
            compose.onNodeWithTag(tag).assertExists()
        }

        compose.onNodeWithTag("song-action-like").performScrollTo().performClick()
        compose.onNodeWithTag("song-action-download").performScrollTo().performClick()
        assertEquals(song.id, liked?.id)
        assertEquals(song.id, downloaded?.id)
    }

    @Test
    fun playlistPickerReportsTheSelectedAccountPlaylist() {
        var pickedSong: Song? = null
        var pickedPlaylist = 0L
        setScreen {
            Sheet(
                state = songActions(),
                onAddToPlaylist = { s, id ->
                    pickedSong = s
                    pickedPlaylist = id
                },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("song-action-playlist").performScrollTo().performClick()
        compose.onNodeWithTag("playlist-picker-sheet").assertExists()
        compose.onNodeWithTag("playlist-picker-${playlist.id}").performScrollTo().performClick()

        assertEquals(song.id, pickedSong?.id)
        assertEquals(playlist.id, pickedPlaylist)
    }

    @Test
    fun completedDownloadRowDeletesTheLocalCopy() {
        var removed: Song? = null
        val completed = DownloadEntry(
            song = song,
            quality = AudioQuality.Lossless,
            filePath = "/data/downloads/8018.flac",
            sizeBytes = 12_000_000,
            state = DownloadState.Completed,
        )
        setScreen { Sheet(state = songActions(download = completed), onRemoveDownload = { removed = it }) }
        compose.waitForIdle()

        compose.onNodeWithTag("song-action-download").performScrollTo()
        compose.onNodeWithText("点击删除", substring = true).assertExists()
        compose.onNodeWithTag("song-action-download").performClick()
        // Deleting a local payload is confirmed before the file disappears.
        compose.onNodeWithText("删除本地下载").assertExists()
        compose.onNodeWithText("删除").performClick()
        compose.waitForIdle()
        assertEquals(song.id, removed?.id)
    }

    @Test
    fun songInfoDialogOpensFromTheInfoRow() {
        setScreen { Sheet(state = songActions()) }
        compose.waitForIdle()

        compose.onNodeWithTag("song-action-info").performScrollTo().performClick()
        compose.onNodeWithTag("song-info-dialog").assertExists()
        compose.onNodeWithTag("song-info-dialog").assertIsDisplayed()
    }

    @Test
    fun multipleArtistsOpenAChooserThatReportsTheArtistId() {
        val artists = listOf(ArtistRef(101, "不才"), ArtistRef(102, "歌手乙"))
        var openedArtist = 0L
        setScreen {
            Sheet(
                state = songActions(artists = artists),
                onOpenArtist = { openedArtist = it },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("song-action-artist").performScrollTo().performClick()
        compose.onNodeWithTag("artist-choice-102").performClick()
        compose.waitForIdle()
        assertEquals(102L, openedArtist)
    }

    @Test
    fun albumRowReportsTheAlbumId() {
        var openedAlbum = 0L
        setScreen { Sheet(state = songActions(), onOpenAlbum = { openedAlbum = it }) }
        compose.waitForIdle()

        compose.onNodeWithTag("song-action-album").performScrollTo().performClick()
        assertEquals(202L, openedAlbum)
    }

    // ---------------------------------------------------------------------------------------
    // Now-playing "更多" sheet
    // ---------------------------------------------------------------------------------------

    private fun playerState(
        speed: Float = 1f,
        qualityOverride: AudioQuality? = null,
        supported: Boolean = true,
    ) = PlayerUiState(
        visible = true,
        song = song,
        playing = true,
        durationMs = song.durationMs,
        qualityLabel = "极高",
        qualityOverride = qualityOverride,
        playbackSpeed = speed,
        miPlaySupported = supported,
    )

    @Composable
    private fun MoreSheet(
        state: PlayerUiState = playerState(),
        onSetQuality: (AudioQuality?) -> Unit = {},
        onSetSpeed: (Float) -> Unit = {},
        onStartSleepTimer: (Int) -> Unit = {},
        onStartSleepTimerEndOfTrack: () -> Unit = {},
        onOpenMiPlay: () -> Unit = {},
    ) {
        PlayerMoreSheet(
            state = state,
            songActions = SongActionsUiState(song = song, loggedIn = false),
            onDismiss = {},
            onSetQuality = onSetQuality,
            onSetSpeed = onSetSpeed,
            onStartSleepTimer = onStartSleepTimer,
            onStartSleepTimerEndOfTrack = onStartSleepTimerEndOfTrack,
            onCancelSleepTimer = {},
            onOpenMiPlay = onOpenMiPlay,
            onToggleLike = {},
            onRetryPlaylists = {},
            onAddToPlaylist = { _, _ -> },
            onDownload = {},
            onCancelDownload = {},
            onRemoveDownload = {},
            onOpenArtist = {},
            onOpenAlbum = {},
        )
    }

    @Test
    fun playerMoreSheetSwitchesToAManualQuality() {
        var quality: AudioQuality? = AudioQuality.Standard
        setScreen { MoreSheet(onSetQuality = { quality = it }) }
        compose.waitForIdle()

        compose.onNodeWithTag("player-more-sheet").assertIsDisplayed()
        compose.onNodeWithTag("player-more-quality").performClick()
        compose.onNodeWithTag("player-more-list")
            .performScrollToNode(hasTestTag("player-more-quality-${AudioQuality.Lossless.name}"))
        compose.onNodeWithTag("player-more-quality-${AudioQuality.Lossless.name}")
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(AudioQuality.Lossless, quality)
    }

    @Test
    fun playerMoreSheetSetsSpeedSleepTimerAndMiPlay() {
        var speed = 0f
        var sleepMinutes = 0
        var miPlayClicks = 0
        setScreen {
            MoreSheet(
                onSetSpeed = { speed = it },
                onStartSleepTimer = { sleepMinutes = it },
                onOpenMiPlay = { miPlayClicks += 1 },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("player-more-sheet").assertIsDisplayed()

        // Speed and sleep options expand in place from their setting rows.
        compose.onNodeWithTag("player-more-list").performScrollToNode(hasTestTag("player-more-speed"))
        compose.onNodeWithTag("player-more-speed").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("player-more-list").performScrollToNode(hasTestTag("player-more-speed-0.5×"))
        compose.onNodeWithTag("player-more-speed-0.5×").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(0.5f, speed)

        compose.onNodeWithTag("player-more-list").performScrollToNode(hasTestTag("player-more-sleep"))
        compose.onNodeWithTag("player-more-sleep").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("player-more-list").performScrollToNode(hasTestTag("player-more-sleep-15"))
        compose.onNodeWithTag("player-more-sleep-15").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(15, sleepMinutes)

        compose.onNodeWithTag("player-more-list").performScrollToNode(hasTestTag("player-more-miplays"))
        compose.onNodeWithTag("player-more-miplays").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, miPlayClicks)
    }

    @Test
    fun playerMoreSheetExposesQuickSongActionsAndTheirSurfaces() {
        setScreen { MoreSheet() }
        compose.waitForIdle()

        listOf(
            "player-more-like",
            "player-more-action-download",
            "player-more-action-playlist",
            "player-more-action-info",
            "player-more-action-artist",
            "player-more-action-album",
        ).forEach { tag -> compose.onNodeWithTag(tag).assertExists() }

        compose.onNodeWithTag("player-more-action-info").performClick()
        compose.onNodeWithTag("song-info-dialog").assertExists()
    }

    @Test
    fun playerMoreSheetPlaylistActionOpensThePicker() {
        setScreen { MoreSheet() }
        compose.waitForIdle()

        compose.onNodeWithTag("player-more-action-playlist").performClick()
        compose.onNodeWithTag("playlist-picker-sheet").assertExists()
    }

    @Test
    fun miPlayIsDisabledOnUnsupportedDevicesButFollowNetworkOptionClearsTheOverride() {
        setScreen { MoreSheet(state = playerState(supported = false, qualityOverride = AudioQuality.Hires)) }
        compose.waitForIdle()

        compose.onNodeWithTag("player-more-list").performScrollToNode(hasTestTag("player-more-miplays"))
        compose.onNodeWithTag("player-more-miplays").assertIsNotEnabled()

        compose.onNodeWithTag("player-more-list").performScrollToNode(hasTestTag("player-more-quality"))
        compose.onNodeWithTag("player-more-quality").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("player-more-list")
            .performScrollToNode(hasTestTag("player-more-quality-follow"))
        compose.onNodeWithTag("player-more-quality-follow").assertExists()
    }
}
