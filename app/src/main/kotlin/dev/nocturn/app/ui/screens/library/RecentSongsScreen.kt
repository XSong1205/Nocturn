@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.components.BarBackButton
import dev.nocturn.app.ui.components.BarTitle
import dev.nocturn.app.ui.components.EmptyState
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.LargeTitle
import dev.nocturn.app.ui.components.RecentCollectionCover
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.songListColumns
import dev.nocturn.app.ui.components.songListItems
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.LibraryUiState
import dev.nocturn.app.ui.theme.NocturnTheme

/** Recently played songs, opened from the library entry. */
@Composable
fun RecentSongsScreen(
    state: LibraryUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onPlayAll: () -> Unit = {},
    onSongClick: (Song, List<Song>) -> Unit = { _, _ -> },
    onSongMore: (Song) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val collapsed by listState.scrolledPast(200)
    val columns = songListColumns()
    var interactive by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        interactive = true
    }
    GlassScaffold(
        modifier = modifier,
        topBar = {
            GlassTopBar(scrolled = collapsed) {
                BarBackButton(onBack = onBack, testTag = "recent-back")
                BarTitle(text = "最近播放", visible = collapsed)
            }
        },
    ) { topPadding ->
        when {
            state.recentSongs.isEmpty() -> Column(Modifier.padding(top = topPadding)) {
                RecentHero(count = 0, onPlayAll = null)
                EmptyState(
                    title = "还没有播放记录",
                    message = "播放过的歌曲会出现在这里",
                    modifier = Modifier.testTag("recent-empty"),
                )
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("recent-songs-list"),
                contentPadding = PaddingValues(top = topPadding, bottom = bottomContentPadding()),
            ) {
                item(key = "hero") {
                    RecentHero(
                        count = state.recentSongs.size,
                        onPlayAll = { if (interactive) onPlayAll() },
                    )
                }
                songListItems(
                    songs = state.recentSongs,
                    keyPrefix = "recent-song",
                    nowPlayingSongId = state.nowPlayingSongId,
                    onSongClick = { song, songs -> if (interactive) onSongClick(song, songs) },
                    onSongMore = onSongMore,
                    columns = columns,
                    itemTag = { song, _ -> "recent-song-row-${song.id}" },
                )
            }
        }
    }
}

/** History heading, cover tile and play-all action, under the page's large title. */
@Composable
private fun RecentHero(count: Int, onPlayAll: (() -> Unit)?) {
    val haptics = rememberHaptics()
    val isWide = LocalWindowWidthClass.current.isAtLeastMedium
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        LargeTitle(
            text = "最近播放",
            subtitle = if (count > 0) "$count 首歌曲" else "播放记录",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecentCollectionCover(
                size = if (isWide) 112.dp else 96.dp,
                modifier = Modifier.shadow(
                    elevation = 16.dp,
                    shape = MaterialTheme.shapes.large,
                    ambientColor = Color(0xFF0099FF).copy(alpha = 0.5f),
                    spotColor = Color(0xFF0099FF).copy(alpha = 0.6f),
                ),
            )
            if (onPlayAll != null) {
                Spacer(Modifier.width(if (isWide) 24.dp else 16.dp))
                Button(
                    onClick = {
                        haptics.confirm()
                        onPlayAll()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("recent-play-all"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("播放全部")
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

@Preview(name = "最近播放 · 深色", showBackground = true)
@Composable
private fun RecentSongsPreviewDark() {
    NocturnTheme(themeMode = ThemeMode.Dark) {
        RecentSongsScreen(state = PreviewData.libraryLoggedIn)
    }
}

@Preview(name = "最近播放 · 空 · 浅色", showBackground = true)
@Composable
private fun RecentSongsEmptyPreviewLight() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        RecentSongsScreen(state = PreviewData.libraryLoggedIn.copy(recentSongs = emptyList()))
    }
}
