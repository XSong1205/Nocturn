package dev.nocturn.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.graphics.asAndroidBitmap
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.adaptive.WindowWidthClass
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.playlist.PlaylistScreen
import dev.nocturn.app.ui.state.PlaylistUiState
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
 * Host-rendered visual review captures for the Material 3 Expressive playlist redesign.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaylistVisualCaptureTest {
    @get:Rule
    val compose = createComposeRule()

    private data class Scene(
        val id: Int = 0,
        val theme: ThemeMode = ThemeMode.Light,
        val state: PlaylistUiState = PreviewData.playlistState,
        val widthClass: WindowWidthClass = WindowWidthClass.Compact,
    )

    private val scene = mutableStateOf(Scene())

    private fun ensureContent() {
        if (!started) {
            started = true
            compose.setContent {
                androidx.compose.runtime.key(scene.value.id) {
                    NocturnTheme(themeMode = scene.value.theme) {
                        CompositionLocalProvider(LocalWindowWidthClass provides scene.value.widthClass) {
                            NocturnBackdrop {
                                PlaylistScreen(state = scene.value.state)
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private var started = false

    private fun applyScene(value: Scene) {
        compose.runOnIdle { scene.value = value }
        ensureContent()
    }

    private fun save(name: String) {
        compose.waitForIdle()
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, name).writeBytes(
            ByteArrayOutputStream().also { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }.toByteArray(),
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
    fun capturePhoneLightDarkAndPinnedStates() {
        var step = 0
        applyScene(Scene(id = ++step, theme = ThemeMode.Light))
        save("playlist-light.png")

        // Deep-scroll a 50-song list so the inline actions leave composition and sticky Play All pins.
        val longState = PreviewData.playlistState.copy(
            songs = List(5) { PreviewData.songs }.flatten().distinctBy { it.id } +
                List(4) { index -> PreviewData.songs.map { it.copy(id = it.id + (index + 1) * 1000L) } }.flatten(),
            hasMore = false,
        )
        applyScene(Scene(id = ++step, theme = ThemeMode.Light, state = longState))
        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-24"))
        compose.waitForIdle()
        save("playlist-pinned-light.png")

        applyScene(Scene(id = ++step, theme = ThemeMode.Dark))
        save("playlist-dark.png")

        compose.onNodeWithTag("playlist-more").performClick()
        compose.waitForIdle()
        save("playlist-menu-dark.png")
        compose.onNodeWithText("复制歌单链接").assertExists()
        compose.onNodeWithText("随机播放").assertExists()

        applyScene(Scene(id = ++step, theme = ThemeMode.Light))
        compose.onNodeWithTag("playlist-search").performClick()
        compose.onNodeWithTag("playlist-search-field").performTextInput("周杰伦")
        compose.waitForIdle()
        save("playlist-search-light.png")

        applyScene(
            Scene(
                id = ++step,
                theme = ThemeMode.Light,
                state = PreviewData.playlistState.copy(
                    detail = PreviewData.playlistsDetail.copy(subscribed = true),
                    nowPlayingSongId = PreviewData.songs.first().id,
                ),
            ),
        )
        save("playlist-subscribed-playing-light.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
    fun captureCompactPhone360() {
        applyScene(Scene(theme = ThemeMode.Light))
        save("playlist-compact-360-light.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1024dp-h768dp-xhdpi")
    fun captureTabletLight() {
        applyScene(Scene(theme = ThemeMode.Light, widthClass = WindowWidthClass.Expanded))
        save("tablet-playlist-expanded.png")
    }
}
