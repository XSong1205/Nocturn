package dev.nocturn.app.ui.state

import dev.nocturn.app.data.model.RoamingPreset
import dev.nocturn.app.data.model.Song

data class RoamingUiState(
    val active: Boolean = false,
    /** The mode currently playing, or the last choice while idle. */
    val preset: RoamingPreset = RoamingPreset(),
    /** A mode change is being prepared; the old queue keeps playing until it succeeds. */
    val pendingPreset: RoamingPreset? = null,
    val songs: List<Song> = emptyList(),
    val loadingMore: Boolean = false,
    val exhausted: Boolean = false,
    val nextError: String? = null,
    val error: String? = null,
    val loginRequired: Boolean = false,
    val trashSongId: Long? = null,
)
