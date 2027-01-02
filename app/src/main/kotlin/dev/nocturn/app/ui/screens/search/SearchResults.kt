@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.AlbumSummary
import dev.nocturn.app.data.model.ArtistSummary
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.EmptyState
import dev.nocturn.app.ui.components.PlaylistCard
import dev.nocturn.app.ui.components.ScreenError
import dev.nocturn.app.ui.components.ScreenLoading
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.songListColumns
import dev.nocturn.app.ui.components.songListItems
import dev.nocturn.app.ui.state.SearchTab
import dev.nocturn.app.ui.state.SearchUiState
import dev.nocturn.app.ui.util.formatCount

/**
 * The result surface of the search page.
 *
 * The four kinds are parallel views over one result set, so they share a [SearchResultTabs] row
 * and swap the list below it. Every list keeps the app wide song rhythm through
 * [songListItems], and the paging footer asks for the next page as soon as it enters the
 * composition; the view model de-duplicates those requests and drops the pages of a keyword or
 * tab that is no longer on screen.
 */
@Composable
internal fun SearchResultsContent(
    state: SearchUiState,
    modifier: Modifier = Modifier,
    onTabChange: (SearchTab) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onBack: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        SearchResultTabs(selected = state.tab, onTabChange = onTabChange)
        val errorMessage = state.error
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                state.loading -> ScreenLoading(label = "正在搜索「${state.submittedKeyword.orEmpty()}」")
                errorMessage != null -> ScreenError(
                    message = errorMessage,
                    onRetry = onRetry,
                    modifier = Modifier.testTag("search-error"),
                )
                state.resultCount(state.tab) == 0 -> EmptyState(
                    title = "没有找到相关内容",
                    message = "换个关键词试试",
                    actionLabel = "重新搜索",
                    onAction = onBack,
                    modifier = Modifier.testTag("search-empty"),
                )
                else -> when (state.tab) {
                    SearchTab.Songs -> SearchSongsTab(
                        state = state,
                        onSongClick = onSongClick,
                        onSongMore = onSongMore,
                        onLoadMore = onLoadMore,
                    )
                    SearchTab.Playlists -> SearchPlaylistsTab(
                        state = state,
                        onPlaylistClick = onPlaylistClick,
                        onLoadMore = onLoadMore,
                    )
                    SearchTab.Albums -> SearchAlbumsTab(
                        state = state,
                        onAlbumClick = onAlbumClick,
                        onLoadMore = onLoadMore,
                    )
                    SearchTab.Artists -> SearchArtistsTab(
                        state = state,
                        onArtistClick = onArtistClick,
                        onLoadMore = onLoadMore,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSongsTab(
    state: SearchUiState,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    onLoadMore: () -> Unit,
) {
    // The row inset comes from the shared density, so the column edges here match the playlist
    // and daily lists instead of stacking an extra 8 dp on top of the row padding.
    val columns = songListColumns()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("search-results-songs"),
        contentPadding = PaddingValues(top = 0.dp, bottom = bottomContentPadding()),
    ) {
        songListItems(
            songs = state.songs,
            keyPrefix = "search-result",
            nowPlayingSongId = state.nowPlayingSongId,
            onSongClick = onSongClick,
            onSongMore = onSongMore,
            columns = columns,
            itemTag = { _, _ -> "search-result-song" },
        )
        item(key = "paging-songs") {
            SearchPagingFooter(state = state, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun SearchPlaylistsTab(
    state: SearchUiState,
    onPlaylistClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 140.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("search-results-playlists"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomContentPadding()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        gridItems(state.playlists, key = { it.id }) { playlist ->
            PlaylistCard(
                playlist = playlist,
                onClick = { onPlaylistClick(playlist.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search-result-playlist"),
                showCreator = true,
            )
        }
        item(key = "paging-playlists") {
            SearchPagingFooter(state = state, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun SearchAlbumsTab(
    state: SearchUiState,
    onAlbumClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("search-results-albums"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 0.dp, bottom = bottomContentPadding()),
    ) {
        items(state.albums, key = { it.id }) { album ->
            SearchAlbumRow(album = album, onClick = { onAlbumClick(album.id) })
        }
        item(key = "paging-albums") {
            SearchPagingFooter(state = state, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun SearchAlbumRow(
    album: AlbumSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    ListItem(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier
            .heightIn(min = 56.dp)
            .testTag("search-result-album"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        leadingContent = {
            CoverArt(
                imageUrl = album.coverUrl,
                modifier = Modifier.size(48.dp),
                shape = MaterialTheme.shapes.small,
                seed = album.id.hashCode(),
                contentDescription = album.name,
            )
        },
        supportingContent = {
            Text(
                text = buildString {
                    if (album.artistText.isNotBlank()) append(album.artistText)
                    if (album.trackCount > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("${album.trackCount} 首")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Text(
            text = album.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchArtistsTab(
    state: SearchUiState,
    onArtistClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("search-results-artists"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 0.dp, bottom = bottomContentPadding()),
    ) {
        items(state.artists, key = { it.id }) { artist ->
            SearchArtistRow(artist = artist, onClick = { onArtistClick(artist.id) })
        }
        item(key = "paging-artists") {
            SearchPagingFooter(state = state, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun SearchArtistRow(
    artist: ArtistSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    ListItem(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier
            .heightIn(min = 56.dp)
            .testTag("search-result-artist"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        leadingContent = {
            CoverArt(
                imageUrl = artist.avatarUrl,
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                seed = artist.id.hashCode(),
                contentDescription = artist.name,
            )
        },
        supportingContent = {
            Text(
                text = buildString {
                    if (artist.songCount > 0) append("${artist.songCount} 首单曲")
                    if (artist.fansCount > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("${formatCount(artist.fansCount)} 粉丝")
                    }
                    if (isEmpty()) append("歌手")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Text(
            text = artist.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Infinite-scroll footer. It asks for the next page as soon as it enters the composition; the view
 * model de-duplicates requests through [SearchUiState.loadingMore] and [SearchUiState.hasMore].
 * Once the last page has arrived it states that the list is complete instead of vanishing.
 */
@Composable
private fun SearchPagingFooter(
    state: SearchUiState,
    onLoadMore: () -> Unit,
) {
    if (!state.hasMore && !state.loadingMore) {
        if (state.resultCount(state.tab) == 0) return
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .testTag("search-paging-end"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "已显示全部结果",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LaunchedEffect(state.tab, state.resultCount(state.tab), state.hasMore) {
        if (state.hasMore && !state.loadingMore) onLoadMore()
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("search-paging"),
        contentAlignment = Alignment.Center,
    ) {
        if (state.loadingMore) {
            CircularWavyProgressIndicator(
                modifier = Modifier.size(32.dp),
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            Text(
                text = "正在加载更多…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
