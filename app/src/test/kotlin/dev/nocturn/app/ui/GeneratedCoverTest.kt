package dev.nocturn.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.GeneratedCover
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Locks the unified placeholder contract: every missing cover uses the page surface and renders the
 * same glyph regardless of the identity seed, so track lists stay calm and free of random colour
 * blocks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GeneratedCoverTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun everySeedPaintsTheSameSurfaceColouredPlaceholder() {
        var surfaceArgb = 0
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Light) {
                val surface = MaterialTheme.colorScheme.surface
                SideEffect { surfaceArgb = surface.toArgb() }
                Row {
                    GeneratedCover(
                        seed = 1,
                        modifier = Modifier
                            .size(80.dp)
                            .testTag("cover-seed-1"),
                    )
                    GeneratedCover(
                        seed = 2,
                        modifier = Modifier
                            .size(80.dp)
                            .testTag("cover-seed-2"),
                    )
                }
            }
        }

        val first = compose.onNodeWithTag("cover-seed-1").captureToImage().asAndroidBitmap()
        val second = compose.onNodeWithTag("cover-seed-2").captureToImage().asAndroidBitmap()

        assertEquals(surfaceArgb, first.getPixel(0, 0))
        assertTrue("different seeds must not produce different placeholders", first.sameAs(second))

        var tintedPixels = 0
        for (y in 0 until first.height) {
            for (x in 0 until first.width) {
                if (first.getPixel(x, y) != surfaceArgb) tintedPixels += 1
            }
        }
        assertTrue("the placeholder still shows its glyph", tintedPixels > 0)
    }
}
