package dev.nocturn.app.ui.state

import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Song

data class PlaylistUiState(
    val playlistId: Long = 0,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val preparingPlayback: Boolean = false,
    val error: String? = null,
    val detail: PlaylistDetail? = null,
    val songs: List<Song> = emptyList(),
    val hasMore: Boolean = false,
    val nextOffset: Int? = null,
    val likedSongIds: Set<Long> = emptySet(),
    val isLoggedIn: Boolean = false,
    val subscribing: Boolean = false,
    val subscribeError: String? = null,
    val nowPlayingSongId: Long? = null,
    /** True when the signed-in account owns this regular playlist and may edit/reorder it. */
    val canManage: Boolean = false,
    val editDialogVisible: Boolean = false,
    val editSaving: Boolean = false,
    val editError: String? = null,
    val deleting: Boolean = false,
    val selectionMode: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val tracksBusy: Boolean = false,
    val tracksError: String? = null,
    val reorderMode: Boolean = false,
    val reorderPreparing: Boolean = false,
    val reorderSaving: Boolean = false,
)

data class PlaylistPickerUiState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val playlists: List<PlaylistSummary> = emptyList(),
    val excludedPlaylistId: Long? = null,
    val title: String = "添加到歌单",
    val submitting: Boolean = false,
)

data class AlbumUiState(
    val albumId: Long = 0,
    val loading: Boolean = true,
    val error: String? = null,
    val detail: AlbumDetail? = null,
    val likedSongIds: Set<Long> = emptySet(),
    val nowPlayingSongId: Long? = null,
)

data class ArtistUiState(
    val artistId: Long = 0,
    val loading: Boolean = true,
    val error: String? = null,
    val detail: ArtistDetail? = null,
    val likedSongIds: Set<Long> = emptySet(),
    val nowPlayingSongId: Long? = null,
)
