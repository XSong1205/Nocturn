package dev.nocturn.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.home.RoamingScreen
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.state.RoamingUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.localapi.client.RoamingMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
class RoamingScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun setScreen(content: @Composable () -> Unit) {
        compose.setContent { NocturnTheme(themeMode = ThemeMode.Dark) { content() } }
    }

    @Test
    fun activeRoamingShowsTheReferenceModesAndForwardsActions() {
        val songs = PreviewData.songs.take(3)
        var mode: RoamingMode? = null
        var disliked = false
        var continued = false
        setScreen {
            RoamingScreen(
                state = RoamingUiState(
                    active = true,
                    songs = songs,
                    nextError = "下一批加载失败，请重试",
                ),
                player = PlayerUiState(song = songs.first(), playing = true, queue = songs, currentIndex = 0),
                onMode = { mode = it },
                onTrashCurrent = { disliked = true },
                onContinue = { continued = true },
            )
        }
        listOf("默认模式", "熟悉模式", "探索模式", "场景模式", "拼图模式").forEach { label ->
            compose.onAllNodesWithText(label).onFirst().assertExists()
        }
        compose.onNodeWithText("沿着目前喜好继续聆听").assertExists()
        compose.onNodeWithTag("roaming-mode-Explore").performClick()
        compose.onNodeWithTag("roaming-dislike").performClick()
        compose.onNodeWithText("继续漫游").performClick()
        assertEquals(RoamingMode.Explore, mode)
        assertEquals(true, disliked)
        assertEquals(true, continued)
    }

    @Test
    fun sceneModeRequiresChoosingOneOfTheScenes() {
        val songs = PreviewData.songs.take(2)
        setScreen {
            RoamingScreen(
                state = RoamingUiState(active = true, songs = songs),
                player = PlayerUiState(song = songs.first(), queue = songs, currentIndex = 0),
            )
        }
        compose.onNodeWithTag("roaming-mode-Scene").performClick()
        compose.onNodeWithText("选一个此刻想听的场景").assertExists()
        compose.onNodeWithText("下雨天").assertExists()
        compose.onNodeWithText("打游戏").assertExists()
    }
}
