package dev.nocturn.app.ui.screens.player

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class MembershipBadgeMonetTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun vipAndSvipBadgesFollowMonetLightAndDarkSchemes() {
        var themeMode by mutableStateOf(ThemeMode.Light)
        var seed by mutableStateOf(0xFF6750A4L)
        var membership by mutableStateOf(MusicMembership.Vip)
        var capturedColors = emptyList<Color>()

        compose.setContent {
            NocturnTheme(
                themeMode = themeMode,
                colorSchemeKey = ColorSchemeKey.Custom,
                customSeedColor = seed,
            ) {
                capturedColors = listOf(
                    MaterialTheme.colorScheme.onPrimaryContainer,
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onTertiaryContainer,
                    MaterialTheme.colorScheme.tertiaryContainer,
                )
                Surface(modifier = Modifier.testTag("membership-sheet")) {
                    PlaybackChoices(
                        setting = PlaybackSetting.Quality,
                        state = PlayerUiState(
                            membership = membership,
                            isLoggedIn = true,
                            visible = true,
                            qualityLabel = "极高",
                        ),
                        onBack = {},
                        onSetQuality = {},
                        onSetSpeed = {},
                        onStartSleepTimer = {},
                        onStartSleepTimerEndOfTrack = {},
                        onCancelSleepTimer = {},
                    )
                }
            }
        }

        val seeds = listOf(0xFF6750A4L, 0xFF00696EL, 0xFFB3261EL)
        seeds.forEachIndexed { index, s ->
            listOf(ThemeMode.Light to false, ThemeMode.Dark to true).forEach { (mode, dark) ->
                compose.runOnIdle {
                    themeMode = mode
                    seed = s
                    membership = MusicMembership.Vip
                }
                compose.waitForIdle()
                assertTrue(contrast(capturedColors[0], capturedColors[1]) >= 4.5f)
                assertTrue(contrast(capturedColors[2], capturedColors[3]) >= 4.5f)
                compose.onNodeWithContentDescription("当前身份：黑胶 VIP").assertIsDisplayed()
                screenshot("vip-m${index}-${mode.name.lowercase()}")

                compose.runOnIdle { membership = MusicMembership.Svip }
                compose.waitForIdle()
                compose.onNodeWithContentDescription("当前身份：黑胶 SVIP").assertIsDisplayed()
                screenshot("svip-m${index}-${mode.name.lowercase()}")
            }
        }
    }

    private fun luminance(c: Color): Float {
        fun lin(v: Float) = if (v <= 0.04045f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
        return 0.2126f * lin(c.red) + 0.7152f * lin(c.green) + 0.0722f * lin(c.blue)
    }

    private fun contrast(a: Color, b: Color): Float {
        val l1 = luminance(a)
        val l2 = luminance(b)
        return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
    }

    private fun screenshot(name: String) {
        val bitmap = compose.onNodeWithTag("membership-sheet").captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
