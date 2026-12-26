package dev.nocturn.app.ui.state

import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.Toplist

data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val greeting: String = "夜深了",
    val recommendedPlaylists: List<PlaylistSummary> = emptyList(),
    val charts: List<Toplist> = emptyList(),
    val dailySongs: List<Song> = emptyList(),
    val personalizedSongs: List<Song> = emptyList(),
    val radarPlaylist: PlaylistSummary? = null,
    val isLoggedIn: Boolean = false,
    /** A guest feed can be restored with Undo while the listener is signed in. */
    val songsFromAccount: Boolean = isLoggedIn && personalizedSongs.isNotEmpty(),
    val isVip: Boolean = false,
    val likedSongIds: Set<Long> = emptySet(),
    val nowPlayingSongId: Long? = null,
    /** Revealed by the five-tap gesture on the About page, then kept for future launches. */
    val freeListenEntryUnlocked: Boolean = false,
) {
    val showFreeListenButton: Boolean
        get() = freeListenEntryUnlocked && !isVip

    val hasContent: Boolean
        get() = recommendedPlaylists.isNotEmpty() ||
            charts.isNotEmpty() || dailySongs.isNotEmpty() || personalizedSongs.isNotEmpty() ||
            radarPlaylist != null
}
