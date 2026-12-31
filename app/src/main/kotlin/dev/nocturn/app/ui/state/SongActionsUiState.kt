package dev.nocturn.app.ui.state

import dev.nocturn.app.data.download.DownloadEntry
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Song

/**
 * State for the shared song "更多" sheet.
 *
 * One sheet instance lives in the shell and is opened from any track row (home grid, playlist,
 * album, artist, search, liked/recent, play queue) as well as from the now-playing "更多" menu.
 * [visible] is false while the sheet is closed; the now-playing menu reuses the same [song] data
 * without presenting this sheet, so the two entry points never stack on top of each other.
 */
data class SongActionsUiState(
    val visible: Boolean = false,
    val song: Song? = null,
    val liked: Boolean = false,
    val loggedIn: Boolean = false,
    /** Account playlists the song can be added to; loaded lazily when the sheet opens. */
    val playlists: List<PlaylistSummary> = emptyList(),
    val playlistsLoading: Boolean = false,
    val playlistsError: String? = null,
    /** Playlist the song was opened from, when the row belongs to a playlist page. */
    val sourcePlaylistId: Long? = null,
    val sourcePlaylistName: String? = null,
    val canRemoveFromSource: Boolean = false,
    /** Download row state for [song], if a download entry exists. */
    val download: DownloadEntry? = null,
    /** Last action feedback while the sheet is open (mutations can't show the shell snackbar). */
    val actionMessage: String? = null,
)
