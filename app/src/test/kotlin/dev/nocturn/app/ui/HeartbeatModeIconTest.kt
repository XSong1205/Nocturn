package dev.nocturn.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.HeartbeatModeIcon
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.library.LibraryScreen
import dev.nocturn.app.ui.screens.player.PlayerScreen
import dev.nocturn.app.ui.screens.playlist.PlaylistScreen
import dev.nocturn.app.ui.state.PlaybackMode
import dev.nocturn.app.ui.theme.NocturnTheme
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the extracted heartbeat artwork through Material tinting and in its real entry points. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeartbeatModeIconTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun tintRecolorsTheWhiteAlphaArtwork() {
        val tint = Color(0xFFFF6D00)
        compose.setContent {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(Color.Black)
                    .testTag("heartbeat-icon-tile"),
                contentAlignment = Alignment.Center,
            ) {
                HeartbeatModeIcon(
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    tint = tint,
                )
            }
        }
        compose.waitForIdle()

        val bitmap = compose.onNodeWithTag("heartbeat-icon-tile").captureToImage().asAndroidBitmap()
        val reference = tint.toArgb()
        val refR = Color(reference).red
        val refG = Color(reference).green
        val refB = Color(reference).blue
        var tintedPixels = 0
        var peakRed = 0f
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = Color(bitmap.getPixel(x, y))
                peakRed = maxOf(peakRed, pixel.red)
                if (pixel.red > 0.15f) {
                    tintedPixels++
                    // The original is pure white. A proper SrcIn tint leaves only the requested
                    // hue ratios; an untinted or multicolour asset would break these ratios.
                    assertTrue("blue must stay near zero, got ${pixel.blue}", pixel.blue < 0.03f)
                    assertTrue(
                        "green/red ratio must match the tint, got ${pixel.green / pixel.red}",
                        abs(pixel.green / pixel.red - refG / refR) < 0.05f,
                    )
                } else if (maxOf(pixel.red, pixel.green, pixel.blue) > 0.015f) {
                    // Faint antialiased rim: still orange rather than white.
                    tintedPixels++
                    assertTrue("antialiased rim stays orange", pixel.blue < 0.02f && pixel.red > pixel.green)
                } else {
                    assertTrue("background stays black", maxOf(pixel.red, pixel.green, pixel.blue) <= 0.015f)
                }
            }
        }
        assertTrue("expected the tinted heartbeat glyph to cover many pixels", tintedPixels > 200)
        assertTrue("opaque glyph body reaches the requested tint red, got $peakRed", peakRed > 0.97f)
        assertTrue("reference tint should be orange", refR == 1f && refG > 0.4f && refB == 0f)
    }

    @Test
    fun heartbeatEntriesRenderWithTheExtractedGlyph() {
        var target by mutableStateOf(Entry.Player)
        compose.setContent {
            when (target) {
                Entry.Player -> NocturnTheme(themeMode = ThemeMode.Dark) {
                    PlayerScreen(
                        state = PreviewData.playerState.copy(playbackMode = PlaybackMode.Heartbeat),
                    )
                }
                Entry.Library -> NocturnTheme(themeMode = ThemeMode.Light) {
                    LibraryScreen(state = PreviewData.libraryLoggedIn)
                }
                Entry.Playlist -> NocturnTheme(themeMode = ThemeMode.Light) {
                    PlaylistScreen(state = PreviewData.playlistState)
                }
            }
        }
        compose.waitForIdle()
        capture("heartbeat-mode-player-dark.png")

        compose.runOnIdle { target = Entry.Library }
        compose.waitForIdle()
        compose.onNodeWithTag("library-screen").performScrollToNode(hasTestTag("library-heartbeat-button"))
        capture("heartbeat-mode-library-light.png")

        compose.runOnIdle { target = Entry.Playlist }
        compose.waitForIdle()
        compose.onNodeWithTag("playlist-list").performScrollToNode(hasText("心动模式"))
        capture("heartbeat-mode-playlist-light.png")
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private enum class Entry { Player, Library, Playlist }
}
