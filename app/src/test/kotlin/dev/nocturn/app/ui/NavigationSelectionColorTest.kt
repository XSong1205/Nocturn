package dev.nocturn.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.state.AppTab
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.theme.generateMonetColorScheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavigationSelectionColorTest {
    @get:Rule
    val compose = createComposeRule()

    private fun expressivePurpleScheme() = generateMonetColorScheme(
        Color(0xFF6750A4),
        dark = true,
        engine = ColorEngine.Expressive2025,
        variant = DynamicVariant.Expressive,
    )

    private fun expressivePurpleTheme(content: @Composable () -> Unit) {
        compose.setContent {
            NocturnTheme(
                themeMode = ThemeMode.Dark,
                colorSchemeKey = ColorSchemeKey.Custom,
                customSeedColor = 0xFF6750A4,
                colorEngine = ColorEngine.Expressive2025,
                dynamicVariant = DynamicVariant.Expressive,
            ) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    content()
                }
            }
        }
    }

    private fun assertNavigationUsesPrimaryAccent() {
        compose.waitForIdle()
        val scheme = expressivePurpleScheme()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val colors = pixels.toSet()
        assertTrue(
            "selected indicator should paint primaryContainer",
            scheme.primaryContainer.toArgb() in colors,
        )
        assertFalse(
            "navigation must not paint the hue-rotated secondaryContainer",
            scheme.secondaryContainer.toArgb() in colors,
        )
    }

    @Test
    fun bottomNavigationBarUsesPrimaryAccentForSelectedDestination() {
        expressivePurpleTheme {
            ClientNavigationBar(selectedTab = AppTab.Library, onSelect = {})
        }
        assertNavigationUsesPrimaryAccent()
    }

    @Test
    fun navigationRailUsesPrimaryAccentForSelectedDestination() {
        expressivePurpleTheme {
            ClientNavigationRail(selectedTab = AppTab.Library, onSelect = {})
        }
        assertNavigationUsesPrimaryAccent()
    }
}
