package dev.nocturn.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.nocturn.app.data.download.DownloadEntry
import dev.nocturn.app.data.download.DownloadState
import dev.nocturn.app.data.download.DownloadStorageLocation
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.screens.library.DownloadsScreen
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.localapi.client.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric/Compose tests for the offline downloads library ("我的下载").
 *
 * Entries are built inline from deterministic [Song] values with null artwork, so no test touches
 * the network. The suites cover the empty page, the completed/active/failed row life cycles and
 * the callback wiring behind every action.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setScreen(content: @Composable () -> Unit) {
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.System) { content() }
        }
    }

    private fun sampleSong(id: Long, name: String, durationMs: Long = 225_000): Song = Song(
        id = id,
        name = name,
        artists = listOf(ArtistRef(id = id + 1, name = "测试歌手")),
        album = AlbumRef(id = id + 2, name = "测试专辑", coverUrl = null),
        durationMs = durationMs,
        coverUrl = null,
    )

    private fun completedEntry(
        song: Song,
        sizeBytes: Long = 8_388_608,
        quality: AudioQuality? = AudioQuality.Exhigh,
    ): DownloadEntry = DownloadEntry(
        song = song,
        quality = quality,
        filePath = "/data/user/0/dev.nocturn.app/files/downloads/${song.id}.flac",
        sizeBytes = sizeBytes,
        createdAt = 1_700_000_000_000,
        state = DownloadState.Completed,
    )

    // ---------------------------------------------------------------------------------------
    // Empty library
    // ---------------------------------------------------------------------------------------

    @Test
    fun emptyLibraryShowsEmptyStateAndBackButtonNavigates() {
        var backClicks = 0
        setScreen {
            DownloadsScreen(
                entries = emptyList(),
                onBack = { backClicks += 1 },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("downloads-screen").assertExists()
        compose.onNodeWithTag("downloads-empty").assertExists()
        compose.onNodeWithText("还没有下载的歌曲").assertExists()
        compose.onNodeWithText("在歌曲菜单中选择「下载」即可离线收听").assertExists()
        compose.onNodeWithText("我的下载").assertExists()
        compose.onNodeWithTag("downloads-play-all").assertDoesNotExist()

        compose.onNodeWithTag("downloads-back").assertExists().performClick()
        assertEquals(1, backClicks)
    }

    // ---------------------------------------------------------------------------------------
    // Completed entries
    // ---------------------------------------------------------------------------------------

    @Test
    fun completedDownloadShowsSummaryAndDeleteReportsSong() {
        val song = sampleSong(186_016, "晴天")
        val entry = completedEntry(song)
        var deletedSong: Song? = null
        var openedSong: Song? = null
        setScreen {
            DownloadsScreen(
                entries = listOf(entry),
                nowPlayingSongId = null,
                onSongClick = { openedSong = it },
                onDeleteClick = { deletedSong = it },
            )
        }
        compose.waitForIdle()

        // Header summary: one completed track at the given on-disk size.
        compose.onNodeWithText("1 首歌曲，共 8.0 MB").assertExists()
        compose.onNodeWithTag("downloads-play-all").assertExists()

        // Row content: title, quality chip and duration from the custom trailing slot.
        compose.onNodeWithTag("download-song-${song.id}").assertExists()
        compose.onNodeWithText("晴天").assertExists()
        compose.onNodeWithText("极高").assertExists()
        compose.onNodeWithText("3:45").assertExists()
        compose.onNodeWithContentDescription("删除下载").assertExists()

        compose.onNodeWithTag("download-delete-${song.id}").performClick()
        assertEquals(song, deletedSong)
        assertNull(openedSong)
    }

    @Test
    fun completedDownloadRowReportsSongPlaybackClick() {
        val song = sampleSong(288_152, "平凡之路")
        var openedSong: Song? = null
        setScreen {
            DownloadsScreen(
                entries = listOf(completedEntry(song)),
                onSongClick = { openedSong = it },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("download-song-${song.id}").performClick()
        assertEquals(song, openedSong)
    }

    // ---------------------------------------------------------------------------------------
    // In-flight entries
    // ---------------------------------------------------------------------------------------

    @Test
    fun activeDownloadShowsProgressAndCancelReportsSong() {
        val song = sampleSong(9_000_001, "夜曲")
        val entry = DownloadEntry(
            song = song,
            state = DownloadState.Downloading,
            progress = 0.5f,
            sizeBytes = 4_194_304,
            totalBytes = 8_388_608,
        )
        var cancelledSong: Song? = null
        setScreen {
            DownloadsScreen(
                entries = listOf(entry),
                onCancelClick = { cancelledSong = it },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("download-active-${song.id}").assertExists()
        compose.onNodeWithText("夜曲").assertExists()
        compose.onNodeWithText("下载中 50%").assertExists()
        compose.onNodeWithText("4.0 MB / 8.0 MB").assertExists()
        compose.onNodeWithContentDescription("取消下载").assertExists()

        compose.onNodeWithTag("download-cancel-${song.id}").performClick()
        assertEquals(song, cancelledSong)
    }

    // ---------------------------------------------------------------------------------------
    // Failed entries
    // ---------------------------------------------------------------------------------------

    @Test
    fun failedDownloadOffersRetryAndDelete() {
        val song = sampleSong(9_000_002, "稻香")
        val entry = DownloadEntry(
            song = song,
            state = DownloadState.Failed,
            error = "网络中断",
        )
        var retriedSong: Song? = null
        var deletedSong: Song? = null
        setScreen {
            DownloadsScreen(
                entries = listOf(entry),
                onRetryClick = { retriedSong = it },
                onDeleteClick = { deletedSong = it },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("download-failed-${song.id}").assertExists()
        compose.onNodeWithText("下载失败：网络中断").assertExists()
        compose.onNodeWithContentDescription("重新下载").assertExists()

        compose.onNodeWithTag("download-retry-${song.id}").performClick()
        assertEquals(song, retriedSong)

        compose.onNodeWithTag("download-delete-${song.id}").performClick()
        assertEquals(song, deletedSong)
    }

    // ---------------------------------------------------------------------------------------
    // Play all
    // ---------------------------------------------------------------------------------------

    @Test
    fun playAllReportsCallbackForCompletedEntries() {
        val song = sampleSong(347_230, "海阔天空")
        var playAllClicks = 0
        setScreen {
            DownloadsScreen(
                entries = listOf(completedEntry(song)),
                onPlayAll = { playAllClicks += 1 },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("downloads-play-all").assertExists().performClick()
        assertTrue(playAllClicks == 1)
    }

    @Test
    fun playAllIsDisabledWithoutCompletedEntries() {
        val song = sampleSong(9_000_010, "等待下载的歌")
        var playAllClicks = 0
        setScreen {
            DownloadsScreen(
                entries = listOf(DownloadEntry(song = song, state = DownloadState.Queued)),
                onPlayAll = { playAllClicks += 1 },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("downloads-play-all").assertExists().assertIsNotEnabled()
        compose.onNodeWithTag("downloads-play-all").performClick()
        assertEquals(0, playAllClicks)
    }

    // ---------------------------------------------------------------------------------------
    // Storage location
    // ---------------------------------------------------------------------------------------

    @Test
    fun defaultStorageCardShowsPrivateFolderAndReportsChooseClick() {
        var chooseClicks = 0
        setScreen {
            DownloadsScreen(
                entries = emptyList(),
                onChooseLocation = { chooseClicks += 1 },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("downloads-storage-card").assertExists()
        compose.onNodeWithText("保存位置").assertExists()
        compose.onNodeWithText("默认位置").assertExists()
        compose.onNodeWithText("应用私有目录 · 仅本应用可访问").assertExists()
        compose.onNodeWithTag("downloads-reset-location").assertDoesNotExist()

        compose.onNodeWithTag("downloads-change-location").assertExists().performClick()
        assertEquals(1, chooseClicks)
    }

    @Test
    fun customStorageCardShowsFolderPathAndReportsResetClick() {
        var chooseClicks = 0
        var resetClicks = 0
        val song = sampleSong(9_000_011, "自定义文件夹")
        setScreen {
            DownloadsScreen(
                entries = listOf(completedEntry(song)),
                storage = DownloadStorageLocation(
                    treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FNocturn",
                    name = "Nocturn",
                    path = "内部存储/Music/Nocturn",
                ),
                onChooseLocation = { chooseClicks += 1 },
                onResetLocation = { resetClicks += 1 },
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("downloads-storage-card").assertExists()
        compose.onNodeWithText("Nocturn").assertExists()
        compose.onNodeWithText("内部存储/Music/Nocturn").assertExists()
        compose.onNodeWithText("更改").assertExists()
        compose.onNodeWithText("新下载将保存到所选文件夹").assertExists()

        compose.onNodeWithTag("downloads-change-location").performClick()
        assertEquals(1, chooseClicks)

        compose.onNodeWithTag("downloads-reset-location").assertExists().performClick()
        assertEquals(1, resetClicks)
    }

    @Test
    fun nonEmptyLibraryGroupsInFlightFailedAndCompletedSections() {
        val active = DownloadEntry(
            song = sampleSong(9_000_020, "缓冲中"),
            state = DownloadState.Downloading,
            progress = 0.2f,
        )
        val failed = DownloadEntry(
            song = sampleSong(9_000_021, "加载出错"),
            state = DownloadState.Failed,
            error = "网络中断",
        )
        val completed = completedEntry(sampleSong(9_000_022, "离线歌曲"))
        setScreen {
            DownloadsScreen(entries = listOf(active, failed, completed))
        }
        compose.waitForIdle()

        compose.onNodeWithText("正在下载").assertExists()
        compose.onNodeWithTag("download-active-${active.song.id}").assertExists()

        compose.onNodeWithTag("downloads-screen")
            .performScrollToNode(hasTestTag("download-failed-${failed.song.id}"))
        compose.onNodeWithText("下载失败").assertExists()
        compose.onNodeWithTag("download-failed-${failed.song.id}").assertExists()

        compose.onNodeWithTag("downloads-screen")
            .performScrollToNode(hasTestTag("download-song-${completed.song.id}"))
        compose.onNodeWithTag("download-song-${completed.song.id}").assertExists()
        compose.onNodeWithTag("downloads-screen")
            .performScrollToNode(hasText("已完成"))
        compose.onNodeWithText("已完成").assertExists()
    }
}
