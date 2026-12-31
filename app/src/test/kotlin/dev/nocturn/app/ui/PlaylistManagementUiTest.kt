package dev.nocturn.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.SongActionsSheet
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.library.LibraryScreen
import dev.nocturn.app.ui.screens.playlist.PlaylistScreen
import dev.nocturn.app.ui.state.SongActionsUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
class PlaylistManagementUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun setScreen(content: @Composable () -> Unit) {
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) { content() }
        }
    }

    private fun managedState(detail: PlaylistDetail = PreviewData.playlistsDetail) =
        PreviewData.playlistState.copy(
            detail = detail.copy(creatorId = PreviewData.profile.id, canSubscribe = false),
            canManage = true,
        )

    // -----------------------------------------------------------------------------------------
    // Library create playlist
    // -----------------------------------------------------------------------------------------

    @Test
    fun createPlaylistDialogReportsTrimmedNameAndPrivacy() {
        var createdName: String? = null
        var createdPrivate = false
        setScreen {
            LibraryScreen(
                state = PreviewData.libraryLoggedIn.copy(createPlaylistVisible = true),
                onCreatePlaylist = { name, privatePlaylist ->
                    createdName = name
                    createdPrivate = privatePlaylist
                },
            )
        }
        compose.onNodeWithTag("create-playlist-dialog").assertExists()
        compose.onNodeWithTag("create-playlist-name").performTextInput("  夜行选集 ")
        compose.onNodeWithTag("create-playlist-private").performClick()
        compose.onNodeWithTag("create-playlist-confirm").performClick()
        compose.runOnIdle {
            assertEquals("夜行选集", createdName)
            assertTrue(createdPrivate)
        }
    }

    @Test
    fun createPlaylistDialogShowsValidationErrorAndDisablesBlankSubmit() {
        setScreen {
            LibraryScreen(
                state = PreviewData.libraryLoggedIn.copy(
                    createPlaylistVisible = true,
                    createPlaylistError = "歌单名称需为 1–40 个字符",
                ),
            )
        }
        compose.onNodeWithTag("create-playlist-error").assertExists()
        compose.onNodeWithTag("create-playlist-confirm").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun libraryEmptyPlaylistsOffersCreateAction() {
        var clicked = false
        setScreen {
            LibraryScreen(
                state = PreviewData.libraryLoggedIn.copy(playlists = listOf(PreviewData.favoritePlaylist)),
                onCreatePlaylistClick = { clicked = true },
            )
        }
        compose.onNodeWithTag("library-playlists-empty").assertExists()
        compose.onAllNodesWithText("新建歌单").onFirst().performClick()
        compose.runOnIdle { assertTrue(clicked) }
    }

    // -----------------------------------------------------------------------------------------
    // Special playlist titles
    // -----------------------------------------------------------------------------------------

    @Test
    fun likedPlaylistTitleIsReplacedWithMine() {
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState.copy(
                    detail = PreviewData.playlistsDetail.copy(
                        name = "XSong0507喜欢的音乐",
                        specialType = 5,
                    ),
                ),
            )
        }
        compose.onNodeWithTag("playlist-title").assertExists()
        compose.onNodeWithText("我喜欢的音乐").assertExists()
        compose.onAllNodesWithText("XSong0507喜欢的音乐").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test
    fun radarPlaylistMovesRadarLabelIntoTheEyebrow() {
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState.copy(
                    detail = PreviewData.playlistsDetail.copy(name = "今日从Hotel听起|私人雷达"),
                ),
            )
        }
        compose.onNodeWithTag("playlist-title").assertExists()
        compose.onNodeWithText("今日从Hotel听起").assertExists()
        compose.onNodeWithText("私人雷达").assertExists()
    }

    // -----------------------------------------------------------------------------------------
    // Playlist overflow "更多"
    // -----------------------------------------------------------------------------------------

    @Test
    fun ownedPlaylistMenuExposesEditSelectReorderAndDelete() {
        var editClicked = false
        setScreen {
            PlaylistScreen(
                state = managedState(),
                onOpenPlaylistEditor = { editClicked = true },
            )
        }
        compose.onNodeWithTag("playlist-more").performClick()
        listOf(
            "playlist-menu-edit",
            "playlist-menu-select",
            "playlist-menu-reorder",
            "playlist-menu-delete",
        ).forEach { compose.onNodeWithTag(it).assertExists() }
        compose.onNodeWithTag("playlist-menu-edit").performClick()
        compose.runOnIdle { assertTrue(editClicked) }
    }

    @Test
    fun foreignPlaylistMenuHidesOwnerOnlyActionsButKeepsSubscribeAndSelect() {
        setScreen { PlaylistScreen(state = PreviewData.playlistState.copy(canManage = false)) }
        compose.onNodeWithTag("playlist-more").performClick()
        compose.onNodeWithTag("playlist-menu-subscribe").assertExists()
        compose.onNodeWithTag("playlist-menu-select").assertExists()
        compose.onNodeWithTag("playlist-menu-edit").assertDoesNotExist()
        compose.onNodeWithTag("playlist-menu-delete").assertDoesNotExist()
        compose.onNodeWithTag("playlist-menu-reorder").assertDoesNotExist()
    }

    @Test
    fun deleteFromMenuRequiresConfirmation() {
        var deleted = 0
        setScreen {
            PlaylistScreen(
                state = managedState(),
                onDeletePlaylist = { deleted += 1 },
            )
        }
        compose.onNodeWithTag("playlist-more").performClick()
        compose.onNodeWithTag("playlist-menu-delete").performClick()
        compose.onNodeWithTag("playlist-delete-dialog").assertExists()
        assertEquals(0, deleted)
        compose.onNodeWithTag("playlist-delete-confirm").performClick()
        compose.runOnIdle { assertEquals(1, deleted) }
    }

    @Test
    fun editDialogReportsEditedNameDescriptionAndTags() {
        var savedName: String? = null
        var savedDesc: String? = null
        var savedTags: List<String>? = null
        setScreen {
            PlaylistScreen(
                state = managedState().copy(editDialogVisible = true),
                onSavePlaylistEdit = { name, description, tags ->
                    savedName = name
                    savedDesc = description
                    savedTags = tags
                },
            )
        }
        compose.onNodeWithTag("playlist-edit-dialog").assertExists()
        compose.onNodeWithTag("playlist-edit-name").performTextReplacement("新名字")
        compose.onNodeWithTag("playlist-edit-desc").performTextReplacement("新简介")
        compose.onNodeWithTag("playlist-edit-tags").performTextReplacement("华语, 夜晚")
        compose.onNodeWithTag("playlist-edit-save").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals("新名字", savedName)
            assertEquals("新简介", savedDesc)
            assertEquals(listOf("华语", "夜晚"), savedTags)
        }
    }

    // -----------------------------------------------------------------------------------------
    // Multi-select and batch operations
    // -----------------------------------------------------------------------------------------

    @Test
    fun selectionModeTogglesRowsAndReportsBatchActions() {
        val songs = PreviewData.playlistState.songs.take(3)
        var toggled: Long? = null
        var batchAdd: List<Long>? = null
        var batchRemove: List<Long>? = null
        setScreen {
            PlaylistScreen(
                state = managedState().copy(
                    songs = songs,
                    selectionMode = true,
                    selectedIds = setOf(songs[0].id, songs[1].id),
                ),
                onToggleSongSelection = { toggled = it },
                onBatchAddToPlaylist = { batchAdd = it },
                onRemoveSelectedSongs = { batchRemove = it },
            )
        }
        compose.onNodeWithTag("playlist-selection-bar").assertExists()
        compose.onAllNodesWithText("已选 2 首").onFirst().assertExists()
        compose.onNodeWithTag("playlist-song-0").performClick()
        compose.runOnIdle { assertEquals(songs[0].id, toggled) }

        compose.onNodeWithTag("playlist-selection-add").performClick()
        compose.runOnIdle { assertEquals(listOf(songs[0].id, songs[1].id), batchAdd) }

        compose.onNodeWithTag("playlist-selection-remove").performClick()
        compose.onNodeWithTag("playlist-remove-dialog").assertExists()
        compose.onNodeWithTag("playlist-remove-confirm").performClick()
        compose.runOnIdle { assertEquals(listOf(songs[0].id, songs[1].id), batchRemove) }
    }

    @Test
    fun selectAllAndCloseSelectionReportCallbacks() {
        var selectAll = false
        var closed = false
        setScreen {
            PlaylistScreen(
                state = managedState().copy(selectionMode = true),
                onSelectAllSongs = { selectAll = it },
                onSelectionModeChange = { if (!it) closed = true },
            )
        }
        compose.onNodeWithTag("playlist-select-all").performClick()
        compose.onNodeWithTag("playlist-selection-close").performClick()
        compose.runOnIdle {
            assertTrue(selectAll)
            assertTrue(closed)
        }
    }

    // -----------------------------------------------------------------------------------------
    // Reorder mode
    // -----------------------------------------------------------------------------------------

    @Test
    fun reorderModeReportsMoveSaveAndCancel() {
        var moved: Pair<Long, Int>? = null
        var saved = false
        var cancelled = false
        val songs = PreviewData.playlistState.songs.take(3)
        setScreen {
            PlaylistScreen(
                state = managedState().copy(songs = songs, reorderMode = true, hasMore = false),
                onMoveSong = { id, delta -> moved = id to delta },
                onSavePlaylistOrder = { saved = true },
                onCancelPlaylistReorder = { cancelled = true },
            )
        }
        compose.onNodeWithTag("playlist-move-down-0").performClick()
        compose.runOnIdle { assertEquals(songs[0].id to 1, moved) }
        compose.onNodeWithTag("playlist-reorder-save").performClick()
        compose.onNodeWithTag("playlist-reorder-cancel").performClick()
        compose.runOnIdle {
            assertTrue(saved)
            assertTrue(cancelled)
        }
    }

    // -----------------------------------------------------------------------------------------
    // Song "更多" remove from source playlist
    // -----------------------------------------------------------------------------------------

    @Test
    fun songActionsShowsRemoveFromPlaylistOnlyWithManagedSourceContext() {
        var removed: Pair<Song, Long>? = null
        val song = PreviewData.songs.first()
        setScreen {
            SongActionsSheet(
                state = SongActionsUiState(
                    visible = true,
                    song = song,
                    loggedIn = true,
                    playlists = PreviewData.playlists,
                    sourcePlaylistId = 42L,
                    sourcePlaylistName = "我的歌单",
                    canRemoveFromSource = true,
                ),
                onDismiss = {},
                onToggleLike = {},
                onRetryPlaylists = {},
                onAddToPlaylist = { _, _ -> },
                onDownload = {},
                onCancelDownload = {},
                onRemoveDownload = {},
                onOpenArtist = {},
                onOpenAlbum = {},
                onRemoveFromPlaylist = { s, id -> removed = s to id },
            )
        }
        compose.onNodeWithTag("song-action-remove-from-playlist").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(song.id, removed?.first?.id)
            assertEquals(42L, removed?.second)
        }
    }

    @Test
    fun songActionsHidesRemoveRowWithoutSourceContext() {
        setScreen {
            SongActionsSheet(
                state = SongActionsUiState(
                    visible = true,
                    song = PreviewData.songs.first(),
                    loggedIn = true,
                    playlists = PreviewData.playlists,
                ),
                onDismiss = {},
                onToggleLike = {},
                onRetryPlaylists = {},
                onAddToPlaylist = { _, _ -> },
                onDownload = {},
                onCancelDownload = {},
                onRemoveDownload = {},
                onOpenArtist = {},
                onOpenAlbum = {},
            )
        }
        compose.onNodeWithTag("song-action-remove-from-playlist").assertDoesNotExist()
        assertFalse(PreviewData.playlistState.canManage)
    }
}
