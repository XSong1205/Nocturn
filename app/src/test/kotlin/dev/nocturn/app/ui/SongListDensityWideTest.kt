package dev.nocturn.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.adaptive.WindowWidthClass
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.components.SongListDensity
import dev.nocturn.app.ui.components.SongRow
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.playlist.PlaylistScreen
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Wide-window half of the shared density contract: once the list leaves a column at least
 * [SongListDensity.minColumnWidth] wide, tracks pair up two per line without changing row height.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1024dp-h768dp-xhdpi")
class SongListDensityWideTest {

    @get:Rule
    val compose = createComposeRule()

    @Composable
    private fun ReferenceRow() {
        CompositionLocalProvider(LocalWindowWidthClass provides WindowWidthClass.Expanded) {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                Box {
                    SongRow(
                        song = PreviewData.songs.first(),
                        onClick = {},
                        modifier = Modifier.testTag("reference-row"),
                        index = 1,
                        isLiked = false,
                        onLikeClick = {},
                        onMoreClick = {},
                    )
                }
            }
        }
    }

    private fun showPlaylistForReference() {
        val showingScreen = mutableStateOf(false)
        compose.setContent {
            if (showingScreen.value) {
                CompositionLocalProvider(LocalWindowWidthClass provides WindowWidthClass.Expanded) {
                    NocturnTheme(themeMode = ThemeMode.Dark) {
                        NocturnBackdrop { PlaylistScreen(state = PreviewData.playlistState) }
                    }
                }
            } else {
                ReferenceRow()
            }
        }
        compose.runOnIdle { showingScreen.value = true }
        compose.waitForIdle()
        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-0"))
    }

    @Test
    fun expandedPlaylistPairsTwoTracksPerLine() {
        showPlaylistForReference()

        val first = compose.onNodeWithTag("playlist-song-0").fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithTag("playlist-song-1").fetchSemanticsNode().boundsInRoot
        assertEquals("two tracks share a line", first.top, second.top, 1f)
        assertTrue("the paired columns split the width", second.left > first.right)

        val columnDp = first.width / compose.density.density
        assertTrue(
            "each column keeps at least ${SongListDensity.minColumnWidth}",
            columnDp >= SongListDensity.minColumnWidth.value,
        )
    }

    @Test
    fun pairedRowsKeepTheSingleColumnRowHeight() {
        val reference = mutableStateOf(0f)
        val showingScreen = mutableStateOf(false)
        compose.setContent {
            if (showingScreen.value) {
                CompositionLocalProvider(LocalWindowWidthClass provides WindowWidthClass.Expanded) {
                    NocturnTheme(themeMode = ThemeMode.Dark) {
                        NocturnBackdrop { PlaylistScreen(state = PreviewData.playlistState) }
                    }
                }
            } else {
                ReferenceRow()
            }
        }
        reference.value = compose.onNodeWithTag("reference-row").fetchSemanticsNode().boundsInRoot.height
        compose.runOnIdle { showingScreen.value = true }
        compose.waitForIdle()
        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-0"))

        val paired = compose.onNodeWithTag("playlist-song-0").fetchSemanticsNode().boundsInRoot.height
        assertEquals("a paired row is still one row tall", reference.value, paired, 1f)
    }
}
