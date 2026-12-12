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
import dev.nocturn.app.ui.components.SongRow
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.home.DailySongsScreen
import dev.nocturn.app.ui.screens.library.RecentSongsScreen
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
 * Guards the shared song-list density.
 *
 * Host font metrics differ from a device, so heights are never asserted as absolute dp: each test
 * renders one standalone [SongRow] as a reference and compares the real screen against it. Equal
 * heights mean the playlist, daily picks, recent history and paired columns really share one
 * rhythm, and the column rule breaks at the same width everywhere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
class SongListDensityTest {

    @get:Rule
    val compose = createComposeRule()

    /** Bare [SongRow] used as the density yardstick inside the same composition. */
    @Composable
    private fun ReferenceRow(widthClass: WindowWidthClass) {
        CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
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

    /**
     * Measures the reference row first, then the real screen, and asserts the first track line is
     * exactly as tall as a bare [SongRow].
     */
    private fun assertRowsMatchReference(
        listTag: String,
        rowTag: String,
        widthClass: WindowWidthClass = WindowWidthClass.Compact,
        screen: @Composable () -> Unit,
    ) {
        val showingScreen = mutableStateOf(false)
        compose.setContent {
            if (showingScreen.value) {
                CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                    NocturnTheme(themeMode = ThemeMode.Dark) { screen() }
                }
            } else {
                ReferenceRow(widthClass)
            }
        }

        val reference = compose.onNodeWithTag("reference-row").fetchSemanticsNode().boundsInRoot.height
        compose.runOnIdle { showingScreen.value = true }
        compose.waitForIdle()

        compose.onNodeWithTag(listTag).performScrollToNode(hasTestTag(rowTag))
        val row = compose.onNodeWithTag(rowTag).fetchSemanticsNode().boundsInRoot
        assertEquals("$rowTag must reuse the shared row density", reference, row.height, 1f)
    }

    @Test
    fun playlistTrackRowsMatchTheSharedRow() {
        assertRowsMatchReference(listTag = "playlist-list", rowTag = "playlist-song-0") {
            NocturnBackdrop { PlaylistScreen(state = PreviewData.playlistState) }
        }
    }

    @Test
    fun dailyTrackRowsMatchTheSharedRow() {
        assertRowsMatchReference(listTag = "daily-list", rowTag = "daily-song-0") {
            NocturnBackdrop { DailySongsScreen(state = PreviewData.homeState) }
        }
    }

    @Test
    fun recentTrackRowsMatchTheSharedRow() {
        val firstRecent = PreviewData.libraryLoggedIn.recentSongs.first()
        assertRowsMatchReference(
            listTag = "recent-songs-list",
            rowTag = "recent-song-row-${firstRecent.id}",
        ) {
            NocturnBackdrop { RecentSongsScreen(state = PreviewData.libraryLoggedIn) }
        }
    }

    @Test
    fun narrowWindowStaysSingleColumnEvenWhenTheClassSaysExpanded() {
        val widthClass = mutableStateOf(WindowWidthClass.Expanded)
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                CompositionLocalProvider(LocalWindowWidthClass provides widthClass.value) {
                    NocturnBackdrop { PlaylistScreen(state = PreviewData.playlistState) }
                }
            }
        }

        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-0"))
        val first = compose.onNodeWithTag("playlist-song-0").fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithTag("playlist-song-1").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "a 411 dp window never squeezes two columns in",
            second.top >= first.bottom - 1f,
        )
    }
}
