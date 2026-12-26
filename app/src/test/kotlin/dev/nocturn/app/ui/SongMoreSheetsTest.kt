package dev.nocturn.app.ui

import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.download.DownloadEntry
import dev.nocturn.app.data.download.DownloadState
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.data.model.selectableQualities
import dev.nocturn.app.ui.components.DialogBlur
import dev.nocturn.app.ui.components.GlassModalBottomSheet
import dev.nocturn.app.ui.components.GlassSheetHost
import dev.nocturn.app.ui.components.SheetBlurGeometry
import dev.nocturn.app.ui.components.SongActionsSheet
import dev.nocturn.app.ui.components.rememberDialogBlur
import dev.nocturn.app.ui.screens.player.PlayerMoreSheet
import dev.nocturn.app.ui.screens.player.rememberMediaOutputLauncher
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.state.SongActionsUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.localapi.client.AudioQuality
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
    ) = PlayerUiState(
        membership = MusicMembership.Svip,
        isLoggedIn = true,
        visible = true,
        song = song,
        playing = true,
        durationMs = song.durationMs,
        qualityLabel = "极高",
        qualityOverride = qualityOverride,
        playbackSpeed = speed,
    )

    @Composable
    private fun MoreSheet(
        state: PlayerUiState = playerState(),
        onSetQuality: (AudioQuality?) -> Unit = {},
        onSetSpeed: (Float) -> Unit = {},
        onStartSleepTimer: (Int) -> Unit = {},
        onStartSleepTimerEndOfTrack: () -> Unit = {},
        onOpenMediaOutput: () -> Boolean = { true },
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
            onOpenMediaOutput = onOpenMediaOutput,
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

    private fun screenshot(name: String) {
        val image = compose.onNodeWithTag("player-more-sheet").captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun playerMoreSheetSwitchesToAManualQuality() {
        var quality: AudioQuality? = AudioQuality.Standard
        setScreen { MoreSheet(state = playerState().copy(membership = MusicMembership.Vip), onSetQuality = { quality = it }) }
        compose.waitForIdle()

        compose.onNodeWithTag("player-more-sheet").assertIsDisplayed()
        screenshot("player-more")
        compose.onNodeWithTag("player-more-quality").performClick()
        compose.onNodeWithContentDescription("当前身份：黑胶 VIP").assertIsDisplayed()
        screenshot("player-quality")
        compose.onNodeWithTag("player-more-quality-follow").assertIsSelected()
        compose.onNodeWithTag("player-more-quality-Dolby").assertDoesNotExist()
        compose.onNodeWithTag("player-more-speed").assertDoesNotExist()
        compose.onNodeWithTag("player-more-quality-Lossless").assertIsDisplayed().performClick()
        compose.onNodeWithTag("player-more-quality").assertIsDisplayed()
        compose.onNodeWithTag("player-more-quality-follow").assertDoesNotExist()
        assertEquals(AudioQuality.Lossless, quality)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun svipCanSelectEveryQualityWithoutSwitchingTabs() {
        val choices = mutableListOf<AudioQuality?>()
        setScreen { MoreSheet(onSetQuality = { choices.add(it) }) }
        selectableQualities.forEach { quality ->
            compose.onNodeWithTag("player-more-quality").performClick()
            if (choices.isEmpty()) screenshot("player-quality-svip")
            val tag = "player-more-quality-${quality.name}"
            compose.onNodeWithTag(tag).assertIsDisplayed().performClick()
        }
        assertEquals(selectableQualities, choices)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun freeAccountOnlyShowsStandardAndExhighBesidesAutomatic() {
        setScreen { MoreSheet(state = playerState().copy(membership = MusicMembership.Free)) }
        compose.onNodeWithTag("player-more-quality").performClick()
        compose.onNodeWithText("非会员").assertIsDisplayed()
        screenshot("player-quality-free")
        compose.onNodeWithTag("player-more-quality-follow").assertIsSelected()
        selectableQualities.forEach { quality ->
            val option = compose.onNodeWithTag("player-more-quality-${quality.name}")
            if (quality == AudioQuality.Standard || quality == AudioQuality.Exhigh) {
                option.assertIsDisplayed()
            } else {
                option.assertDoesNotExist()
            }
        }
        compose.onNodeWithText("较高").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun qualityTitleAndOptionsTrackAccountChangesWhileOpen() {
        val state = mutableStateOf(playerState())
        setScreen { MoreSheet(state = state.value) }
        compose.onNodeWithContentDescription("当前身份：黑胶 SVIP").assertDoesNotExist()
        compose.onNodeWithTag("player-more-quality").performClick()
        compose.onNodeWithContentDescription("当前身份：黑胶 SVIP").assertIsDisplayed()
        compose.onNodeWithTag("player-more-quality-Jymaster").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(membership = MusicMembership.Vip) }
        compose.onNodeWithContentDescription("当前身份：黑胶 VIP").assertIsDisplayed()
        compose.onNodeWithTag("player-more-quality-Jymaster").assertDoesNotExist()
        compose.runOnIdle {
            state.value = state.value.copy(membership = MusicMembership.Free, isLoggedIn = false)
        }
        compose.onNodeWithText("游客").assertIsDisplayed()
        screenshot("player-quality-guest")
        compose.onNodeWithContentDescription("当前身份：黑胶 VIP").assertDoesNotExist()
        compose.onNodeWithTag("player-more-quality-Lossless").assertDoesNotExist()
        compose.onNodeWithTag("player-more-back").performClick()
        compose.onNodeWithTag("player-more-speed").performClick()
        compose.onNodeWithText("游客").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [28])
    fun legacyAndroidOffersAnExplicitBluetoothShortcut() {
        setScreen { MoreSheet(onOpenMediaOutput = rememberMediaOutputLauncher()) }
        compose.onNodeWithTag("player-more-output").performClick()
        compose.onNodeWithText("打开蓝牙设置").performClick()
        val intent = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, intent.action)
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp-mdpi")
    fun compactWindowAndDoubleFontSizeKeepLastQualityReachable() {
        var quality: AudioQuality? = null
        setScreen {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                MoreSheet(onSetQuality = { quality = it })
            }
        }
        compose.onNodeWithTag("player-more-quality").performScrollTo().performClick()
        compose.onNodeWithTag("player-more-quality-Sky").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(AudioQuality.Sky, quality)
    }

    @Test
    fun advancedQualityCanBeChosenAndBackLeavesSelectionUntouched() {
        val selections = mutableListOf<AudioQuality?>()
        setScreen { MoreSheet(onSetQuality = { selections.add(it) }) }
        compose.onNodeWithTag("player-more-quality").performClick()
        compose.onNodeWithTag("player-more-quality-Hires").assertIsDisplayed()
        compose.onNodeWithTag("player-more-back").performClick()
        compose.onNodeWithTag("player-more-quality").performClick()
        assertTrue(selections.isEmpty())
        compose.onNodeWithTag("player-more-quality-Dolby").performClick()
        compose.onNodeWithTag("player-more-output").assertIsDisplayed()
        assertEquals(listOf(AudioQuality.Dolby), selections)
    }

    @Test
    fun playerMoreReturnsToActionsAfterSpeedAndSleepSelection() {
        var speed = 0f
        var sleepMinutes = 0
        var outputClicks = 0
        setScreen {
            MoreSheet(
                onSetSpeed = { speed = it },
                onStartSleepTimer = { sleepMinutes = it },
                onOpenMediaOutput = {
                    outputClicks++
                    true
                },
            )
        }

        compose.onNodeWithTag("player-more-speed").performClick()
        compose.onNodeWithTag("player-more-speed-1.0×").assertIsSelected()
        compose.onNodeWithTag("player-more-speed-0.5×").performClick()
        assertEquals(0.5f, speed)
        compose.onNodeWithTag("player-more-sleep").performClick()
        compose.onNodeWithTag("player-more-sleep-15").performClick()
        assertEquals(15, sleepMinutes)
        compose.onNodeWithTag("player-more-output").performClick()
        compose.onNodeWithText("打开蓝牙设置").assertDoesNotExist()
        assertEquals(1, outputClicks)
    }

    @Test
    fun mediaOutputOffersBluetoothFallbackOnlyWhenSwitcherIsUnavailable() {
        var available = false
        setScreen { MoreSheet(onOpenMediaOutput = { available }) }
        compose.onNodeWithTag("player-more-output").performClick()
        compose.onNodeWithText("打开蓝牙设置").assertIsDisplayed()
        available = true
        compose.onNodeWithTag("player-more-output").performClick()
        compose.onNodeWithText("打开蓝牙设置").assertDoesNotExist()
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
    fun currentQualityIsVisibleAndFollowNetworkClearsOverride() {
        var quality: AudioQuality? = AudioQuality.Sky
        setScreen { MoreSheet(state = playerState(qualityOverride = quality), onSetQuality = { quality = it }) }
        compose.onNodeWithTag("player-more-quality").performClick()
        compose.onNodeWithText("特色音质").assertDoesNotExist()
        compose.onNodeWithTag("player-more-quality-Sky").assertIsSelected()
        compose.onNodeWithTag("player-more-quality-follow").performClick()
        compose.onNodeWithTag("player-more-quality").assertIsDisplayed()
        assertEquals(null, quality)
    }
}
