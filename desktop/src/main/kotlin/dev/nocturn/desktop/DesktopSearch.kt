package dev.nocturn.desktop

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.ui.state.SearchTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

internal data class SearchResults(
    val tracks: List<Track> = emptyList(),
    val collections: List<Playlist> = emptyList(),
    val nextOffset: Int? = null,
)

/** Each tab owns its results, page cursor and scroll position until the query changes. */
internal class DesktopSearch(
    private val scope: CoroutineScope,
    private val music: MusicRepository,
    private val library: LibraryStore,
) {
    var query by mutableStateOf("")
        private set
    var submitted by mutableStateOf("")
        private set
    var tab by mutableStateOf(SearchTab.Songs)
        private set
    val hot = ContentPage<List<String>>(emptyList())
    val suggestions = ContentPage<List<String>>(emptyList())
    private val pages = SearchTab.entries.associateWith { ContentPage(SearchResults()) }
    private val positions = SearchTab.entries.associateWith { LazyListState() }
    val page get() = pages.getValue(tab)
    val scroll get() = positions.getValue(tab)

    fun edit(value: String) {
        query = value.take(200)
        val keyword = query.trim()
        suggestions.clear()
        if (keyword.isBlank() || keyword == submitted) return
        suggestions.load(scope) {
            delay(280)
            music.searchSuggestions(keyword).distinct().take(6)
        }
    }

    fun clear() {
        query = ""
        submitted = ""
        suggestions.clear()
        pages.values.forEach { it.clear() }
    }

    fun submit(value: String) {
        val keyword = value.trim().take(200)
        if (keyword.isEmpty()) return
        clear()
        submitted = keyword
        query = keyword
        val history = (listOf(keyword) + library.data.searches).distinct().take(12)
        library.save(library.data.copy(searches = history))
        load()
    }

    fun select(next: SearchTab) {
        tab = next
        if (!page.loaded && !page.loading && submitted.isNotBlank()) load()
    }

    fun load(more: Boolean = false) {
        val keyword = submitted
        if (keyword.isEmpty()) {
            hot.load(scope, music::hotSearches)
            return
        }
        val target = tab
        val previous = if (more) page.value else SearchResults()
        val offset = if (more) previous.nextOffset ?: return else 0
        if (!more) scroll.requestScrollToItem(0)
        page.load(scope) {
            fun cursor(count: Int, hasMore: Boolean) =
                (offset + 30).takeIf { hasMore && count > 0 && it <= 100_000 }

            fun items(results: List<Playlist>, hasMore: Boolean) = SearchResults(
                collections = (previous.collections + results).distinctBy { it.id },
                nextOffset = cursor(results.size, hasMore),
            )

            when (target) {
                SearchTab.Songs -> music.searchSongs(keyword, offset, 30).let {
                    SearchResults(
                        tracks = (previous.tracks + it.songs.map(Track::online)).distinctBy { track -> track.key },
                        nextOffset = cursor(it.songs.size, it.hasMore),
                    )
                }
                SearchTab.Playlists -> music.searchPlaylists(keyword, offset, 30).let {
                    items(it.playlists.map { item -> item.target() }, it.hasMore)
                }
                SearchTab.Albums -> music.searchAlbums(keyword, offset, 30).let {
                    items(it.albums.map { item -> item.target() }, it.hasMore)
                }
                SearchTab.Artists -> music.searchArtists(keyword, offset, 30).let {
                    items(it.artists.map { item -> item.target() }, it.hasMore)
                }
            }
        }
    }
}
