package dev.nocturn.app.ui

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.home.HomeScreen
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
class HomePagingTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun changingGroupsKeepsTheFullQueueAndDoesNotRefreshTheFeed() {
        val songs = PreviewData.personalizedSongs.take(4)
        var refreshes = 0
        var selected: Song? = null
        var queue = emptyList<Song>()
        compose.setContent {
            NocturnTheme {
                HomeScreen(
                    state = PreviewData.homeState.copy(personalizedSongs = songs),
                    onRefresh = { refreshes++ },
                    onSongClick = { song, all ->
                        selected = song
                        queue = all
                    },
                )
            }
        }

        val grid = compose.onNodeWithTag("home-song-grid")
        val height = grid.fetchSemanticsNode().boundsInRoot.height
        val first = compose.onNodeWithTag("song-tile-${songs.first().id}")
        val last = compose.onNodeWithTag("song-tile-${songs.last().id}")
        first.assertIsDisplayed()
        compose.onNodeWithText("换一组").performClick()
        last.assertIsDisplayed().performClick()
        assertEquals(height, grid.fetchSemanticsNode().boundsInRoot.height, 1f)
        compose.onNodeWithText("换一组").performClick()
        first.assertIsDisplayed()
        first.performTouchInput { swipeLeft() }
        last.assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(songs.last(), selected)
            assertEquals(songs, queue)
            assertEquals(0, refreshes)
        }
    }

    @Test
    fun oneGroupShowsThePlayingTrackWithoutNumbersOrPaging() {
        val songs = PreviewData.personalizedSongs.take(3)
        compose.setContent {
            NocturnTheme {
                HomeScreen(
                    state = PreviewData.homeState.copy(
                        personalizedSongs = songs,
                        nowPlayingSongId = songs.first().id,
                    ),
                )
            }
        }
        compose.onNodeWithTag("song-tile-${songs.last().id}").assertIsDisplayed()
        compose.onNodeWithText("换一组").assertDoesNotExist()
        compose.onNodeWithTag("song-tile-${songs.first().id}").assert(hasStateDescription("正在播放"))
        for (number in 1..3) compose.onNodeWithText(number.toString()).assertDoesNotExist()
    }
}
