package dev.nocturn.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.adaptive.currentWindowWidthClass
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.home.HomeScreen
import dev.nocturn.app.ui.theme.NocturnTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun phoneShowsAllFeaturesWithoutSwiping() {
        renderHome("home-360-light")
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun narrowPhoneKeepsFreeListenTouchableAtDoubleFontScale() {
        renderHome("home-320-large-text", fontScale = 2f, freeListen = true)
        compose.onNodeWithTag("home-free-listen").assertIsDisplayed().assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(qualifiers = "w640dp-h900dp-xhdpi")
    fun mediumWindowShowsAllFeaturesInDarkTheme() {
        renderHome("home-640-dark", theme = ThemeMode.Dark)
    }

    @Test
    @Config(qualifiers = "w960dp-h800dp-land-xhdpi")
    fun wideWindowShowsTwoColumnsOfThreeRecommendations() {
        renderHome("home-960-light")
        val tiles = PreviewData.personalizedSongs.take(6).map { visibleBounds("song-tile-${it.id}") }
        assertTrue(tiles[2].right <= tiles[5].left)
    }

    private fun renderHome(
        name: String,
        theme: ThemeMode = ThemeMode.Light,
        fontScale: Float = 1f,
        freeListen: Boolean = false,
    ) {
        val state = PreviewData.homeState.copy(freeListenEntryUnlocked = freeListen, isVip = false)
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalWindowWidthClass provides currentWindowWidthClass(),
            ) {
                NocturnTheme(themeMode = theme, colorSchemeKey = ColorSchemeKey.NocturnClassic) {
                    NocturnBackdrop { HomeScreen(state = state) }
                }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        listOf("home-hero-daily", "home-hero-radar", "home-hero-roaming").forEach { visibleBounds(it) }
    }

    private fun visibleBounds(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed()
        .fetchSemanticsNode().let { node ->
            val bounds = node.boundsInRoot
            assertTrue("$tag is clipped horizontally", bounds.width >= node.size.width - 1f)
            bounds
        }
}
