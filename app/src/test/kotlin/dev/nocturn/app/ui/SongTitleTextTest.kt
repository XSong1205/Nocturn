package dev.nocturn.app.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.SongTitleSuffixScale
import dev.nocturn.app.ui.components.SongTitleText
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SongTitleTextTest {

    @get:Rule
    val compose = createComposeRule()

    private fun textLayout(tag: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    @Test
    fun bracketedSuffixIsSmallerLighterAndWeakerThanMainTitle() {
        val title = "Sway (Live)（翻唱）"
        var mainSize = 0f
        var suffixColor = 0
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Light) {
                val style = MaterialTheme.typography.titleSmall
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                mainSize = style.fontSize.value
                suffixColor = muted.toArgb()
                SongTitleText(
                    title = title,
                    style = style,
                    color = MaterialTheme.colorScheme.onSurface,
                    suffixColor = muted,
                    modifier = Modifier.testTag("title"),
                )
            }
        }
        val layout = textLayout("title")
        assertEquals("semantics keep the full title", title, layout.layoutInput.text.text)
        val span = layout.layoutInput.text.spanStyles.single()
        assertEquals("Sway ".length, span.start)
        assertEquals(title.length, span.end)
        assertEquals(mainSize * SongTitleSuffixScale, span.item.fontSize.value, 0.02f)
        assertTrue(span.item.fontSize.value < mainSize)
        assertEquals(FontWeight.Normal, span.item.fontWeight)
        assertEquals(suffixColor, span.item.color.toArgb())
    }

    @Test
    fun plainTitleNeverGetsASuffixSpan() {
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                SongTitleText(
                    title = "Difficult",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("title"),
                )
            }
        }
        val layout = textLayout("title")
        assertEquals("Difficult", layout.layoutInput.text.text)
        assertTrue(layout.layoutInput.text.spanStyles.isEmpty())
    }

    @Test
    fun narrowRowsEllipsizeTheSuffixFirstWhileKeepingTheMainTitle() {
        val title = "Out of Time (feat. Eric Lumiere) (Live at Wembley)"
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Light) {
                SongTitleText(
                    title = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.width(150.dp).testTag("title"),
                )
            }
        }
        val layout = textLayout("title")
        assertEquals(title, layout.layoutInput.text.text)
        assertTrue("suffix should be truncated on narrow rows", layout.isLineEllipsized(0))
        val sample = layout.getLineEnd(0, visibleEnd = true)
        assertTrue("main title stays visible", sample >= "Out of Time".length)
        assertTrue("aux info is trimmed before the main title", sample < title.length)
    }
}
