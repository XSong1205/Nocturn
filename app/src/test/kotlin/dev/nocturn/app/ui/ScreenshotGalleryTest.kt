package dev.nocturn.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Base64
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import dev.nocturn.app.data.model.QrChallenge
import dev.nocturn.app.data.model.QrLoginState
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.adaptive.WindowWidthClass
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.home.DailySongsScreen
import dev.nocturn.app.ui.screens.home.HomeScreen
import dev.nocturn.app.ui.screens.library.LibraryScreen
import dev.nocturn.app.ui.screens.library.DownloadsScreen
import dev.nocturn.app.ui.screens.library.LikedSongsScreen
import dev.nocturn.app.ui.screens.library.RecentSongsScreen
import dev.nocturn.app.ui.screens.library.LoginSheetContent
import dev.nocturn.app.ui.screens.player.PlayerScreen
import dev.nocturn.app.ui.screens.playlist.AlbumScreen
import dev.nocturn.app.ui.screens.playlist.ArtistScreen
import dev.nocturn.app.ui.screens.playlist.PlaylistScreen
import dev.nocturn.app.ui.screens.search.SearchScreen
import dev.nocturn.app.ui.screens.settings.SettingsAboutScreen
import dev.nocturn.app.ui.screens.settings.SettingsAppearanceScreen
import dev.nocturn.app.ui.screens.settings.SettingsGeneralScreen
import dev.nocturn.app.ui.screens.settings.SettingsPlaybackScreen
import dev.nocturn.app.ui.screens.settings.SettingsScreen
import dev.nocturn.app.ui.screens.settings.SettingsStorageScreen
import dev.nocturn.app.ui.state.LoginUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders every top-level surface with deterministic preview data and writes PNG screenshots to
 * `app/build/screenshots/`. These are host renders (Robolectric), not device screenshots, and are
 * used to review the Material 3 Expressive visual language without an attached device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotGalleryTest {
    @get:Rule
    val compose = createComposeRule()

    private val target = mutableStateOf(GalleryTarget.Home)
    private val dark = mutableStateOf(false)
    private val loginState = LoginUiState(
        visible = true,
        loading = false,
        challenge = QrChallenge("gallery-demo-key", demoQrBase64()),
        state = QrLoginState.WaitingForScan,
    )

    @Test
    fun captureEveryScreen() {
        compose.setContent {
            NocturnTheme(themeMode = if (dark.value) ThemeMode.Dark else ThemeMode.Light) {
                NocturnBackdrop {
                    Box(Modifier.fillMaxSize()) {
                        when (target.value) {
                            GalleryTarget.Home -> HomeScreen(state = PreviewData.homeState)
                            GalleryTarget.HomeUnlocked -> HomeScreen(
                                state = PreviewData.homeState.copy(freeListenEntryUnlocked = true, isVip = false),
                            )
                            GalleryTarget.HomeAnonymous -> HomeScreen(state = PreviewData.homeStateAnonymous)
                            GalleryTarget.Search -> SearchScreen(state = PreviewData.searchIdle)
                            GalleryTarget.SearchDark -> SearchScreen(state = PreviewData.searchIdle)
                            GalleryTarget.SearchMode -> SearchScreen(
                                state = PreviewData.searchIdle.copy(
                                    expanded = true,
                                    query = "周",
                                    suggestions = listOf("周杰伦", "周传雄", "告白气球"),
                                ),
                            )
                            GalleryTarget.SearchModeIdle -> SearchScreen(
                                state = PreviewData.searchIdle.copy(expanded = true),
                            )
                            GalleryTarget.SearchResults -> SearchScreen(
                                state = PreviewData.searchResults,
                            )
                            GalleryTarget.SearchResultsDark -> SearchScreen(
                                state = PreviewData.searchResults,
                            )
                            GalleryTarget.Library -> LibraryScreen(state = PreviewData.libraryLoggedIn)
                            GalleryTarget.LibraryAnonymous -> LibraryScreen(state = PreviewData.libraryAnonymous)
                            GalleryTarget.Playlist -> PlaylistScreen(state = PreviewData.playlistState)
                            GalleryTarget.Album -> AlbumScreen(state = PreviewData.albumState)
                            GalleryTarget.Artist -> ArtistScreen(state = PreviewData.artistState)
                            GalleryTarget.LikedSongs -> LikedSongsScreen(state = PreviewData.likedSongsState)
                            GalleryTarget.RecentSongs -> RecentSongsScreen(state = PreviewData.libraryLoggedIn)
                            GalleryTarget.DailySongs -> DailySongsScreen(state = PreviewData.homeState)
                            GalleryTarget.Downloads -> DownloadsScreen(entries = PreviewData.downloadEntries)
                            GalleryTarget.DownloadsEmpty -> DownloadsScreen(entries = emptyList())
                            GalleryTarget.PlayerCover -> PlayerScreen(state = PreviewData.playerState)
                            GalleryTarget.PlayerLyrics -> PlayerScreen(
                                state = PreviewData.playerState.copy(positionMs = 46_000),
                                initialLyricsVisible = true,
                            )
                            GalleryTarget.LoginQr -> Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            ) {
                                LoginSheetContent(
                                    state = loginState,
                                    onClose = {},
                                    onRefresh = {},
                                )
                            }
                            GalleryTarget.Settings -> SettingsScreen(state = PreviewData.settingsState)
                            GalleryTarget.SettingsPlayback -> SettingsPlaybackScreen(state = PreviewData.settingsState)
                            GalleryTarget.SettingsAppearance -> SettingsAppearanceScreen(state = PreviewData.settingsState)
                            GalleryTarget.SettingsGeneral -> SettingsGeneralScreen(state = PreviewData.settingsState)
                            GalleryTarget.SettingsStorage -> SettingsStorageScreen(state = PreviewData.settingsState)
                            GalleryTarget.SettingsAbout -> SettingsAboutScreen(state = PreviewData.settingsState)
                            GalleryTarget.SettingsAboutDark -> SettingsAboutScreen(state = PreviewData.settingsState)
                            GalleryTarget.SettingsAboutLower -> SettingsAboutScreen(state = PreviewData.settingsState)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        GalleryTarget.entries.forEach { entry ->
            compose.runOnIdle {
                dark.value = entry.dark
                target.value = entry
            }
            compose.waitForIdle()
            if (entry == GalleryTarget.PlayerLyrics) waitForLyricRow(compose, 6)
            if (entry == GalleryTarget.SettingsAboutLower) {
                compose.onNodeWithTag("settings-about-screen")
                    .performScrollToNode(hasTestTag("settings-about-disclaimer"))
                compose.waitForIdle()
            }
            capture(entry.fileName)
        }
    }

    @Test
    @Config(qualifiers = "w1024dp-h820dp-xhdpi")
    fun captureAboutOnExpandedWindow() {
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Light) {
                NocturnBackdrop {
                    CompositionLocalProvider(LocalWindowWidthClass provides WindowWidthClass.Expanded) {
                        Box(Modifier.fillMaxSize()) {
                            SettingsAboutScreen(state = PreviewData.settingsState)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        capture("settings-about-expanded-light")
    }

    @Test
    fun captureAboutWithLargeText() {
        compose.setContent {
            val density = LocalDensity.current
            NocturnTheme(themeMode = ThemeMode.Dark) {
                NocturnBackdrop {
                    CompositionLocalProvider(
                        LocalDensity provides Density(density.density, fontScale = 2f),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            SettingsAboutScreen(state = PreviewData.settingsState)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        capture("settings-about-large-text-dark")
    }

    @Test
    fun captureAboutWithNocturnClassicPalette() {
        val classicDark = mutableStateOf(false)
        compose.setContent {
            NocturnTheme(
                themeMode = if (classicDark.value) ThemeMode.Dark else ThemeMode.Light,
                colorSchemeKey = ColorSchemeKey.NocturnClassic,
            ) {
                NocturnBackdrop {
                    Box(Modifier.fillMaxSize()) {
                        SettingsAboutScreen(state = PreviewData.settingsState)
                    }
                }
            }
        }
        compose.waitForIdle()
        capture("settings-about-classic-light")
        compose.runOnIdle { classicDark.value = true }
        compose.waitForIdle()
        capture("settings-about-classic-dark")
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val file = File("build/screenshots/$name.png").apply { parentFile?.mkdirs() }
        val view = android.view.inspector.WindowInspector.getGlobalWindowViews()
            .lastOrNull { it.width > 0 && it.height > 0 && it.visibility == android.view.View.VISIBLE }
            ?: error("No visible window to capture")
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private enum class GalleryTarget(val fileName: String, val dark: Boolean) {
        Home("home-light", false),
        HomeUnlocked("home-free-listen-unlocked-light", false),
        HomeAnonymous("home-anonymous-light", false),
        Search("search-idle-light", false),
        SearchDark("search-idle-dark", true),
        SearchMode("search-mode-light", false),
        SearchModeIdle("search-mode-idle-light", false),
        SearchResults("search-results-light", false),
        SearchResultsDark("search-results-dark", true),
        Library("library-light", false),
        LibraryAnonymous("library-anonymous-light", false),
        Playlist("playlist-light", false),
        Album("album-light", false),
        Artist("artist-light", false),
        LikedSongs("liked-songs-light", false),
        RecentSongs("recent-songs-light", false),
        DailySongs("daily-songs-light", false),
        Downloads("downloads-light", false),
        DownloadsEmpty("downloads-empty-dark", true),
        PlayerCover("player-cover-dark", true),
        PlayerLyrics("player-lyrics-dark", true),
        LoginQr("login-qr-light", false),
        Settings("settings-light", false),
        SettingsPlayback("settings-playback-light", false),
        SettingsAppearance("settings-appearance-light", false),
        SettingsGeneral("settings-general-light", false),
        SettingsStorage("settings-storage-light", false),
        SettingsAbout("settings-about-light", false),
        SettingsAboutDark("settings-about-dark", true),
        SettingsAboutLower("settings-about-lower-light", false),
    }

    /** Generates a deterministic placeholder QR bitmap so the login sheet render needs no network. */
    private fun demoQrBase64(): String {
        val size = 480
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint().apply {
            color = android.graphics.Color.BLACK
            style = Paint.Style.FILL
        }
        val cells = 25
        val cell = size.toFloat() / cells
        val random = java.util.Random(42)
        for (row in 0 until cells) {
            for (column in 0 until cells) {
                val finder = (row < 7 && column < 7) || (row < 7 && column >= cells - 7) ||
                    (row >= cells - 7 && column < 7)
                if (finder || random.nextInt(100) < 46) {
                    canvas.drawRect(
                        column * cell,
                        row * cell,
                        (column + 1) * cell,
                        (row + 1) * cell,
                        paint,
                    )
                }
            }
        }
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        bitmap.recycle()
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }
}
