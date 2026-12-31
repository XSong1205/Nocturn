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
import dev.nocturn.app.ui.components.LikedCollectionCover
import dev.nocturn.app.ui.components.ScreenError
import dev.nocturn.app.ui.components.ScreenLoading
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.songListColumns
import dev.nocturn.app.ui.components.songListItems
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.LikedSongsUiState
import dev.nocturn.app.ui.theme.NocturnTheme

/**
 * Full-screen list of the account's liked songs.
 *
 * The list scrolls under a frosted bar; the hero (collection cover, title, count, play all)
 * scrolls away and its title then appears in the bar. Rows are the shared [SongRow], so playing
 * state and the single 更多 action look identical everywhere; liking lives in that more sheet.
 * Loading, error and empty states are handled explicitly because this route is often opened right
 * after login.
 */
@Composable
fun LikedSongsScreen(
    state: LikedSongsUiState,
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
                BarBackButton(onBack = onBack, testTag = "liked-back")
                BarTitle(text = "我喜欢的音乐", visible = collapsed)
            }
        },
    ) { topPadding ->
        when {
            state.loading -> ScreenLoading(
                label = "正在加载喜欢的音乐",
                modifier = Modifier
                    .padding(top = topPadding)
                    .testTag("liked-loading"),
            )

            state.error != null -> ScreenError(
                message = state.error,
                modifier = Modifier
                    .padding(top = topPadding)
                    .testTag("liked-error"),
            )

            state.songs.isEmpty() -> Column(Modifier.padding(top = topPadding)) {
                LikedHero(count = 0, onPlayAll = null)
                EmptyState(
                    title = "还没有喜欢的歌曲",
                    message = "在播放页点击爱心即可收藏",
                    modifier = Modifier.testTag("liked-empty"),
                )
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("liked-songs-list"),
                contentPadding = PaddingValues(top = topPadding, bottom = bottomContentPadding()),
            ) {
                item(key = "hero") {
                    LikedHero(
                        count = state.songs.size,
                        onPlayAll = { if (interactive) onPlayAll() },
                    )
                }
                songListItems(
                    songs = state.songs,
                    keyPrefix = "liked-song",
                    nowPlayingSongId = state.nowPlayingSongId,
                    onSongClick = { song, songs -> if (interactive) onSongClick(song, songs) },
                    onSongMore = onSongMore,
                    columns = columns,
                    itemTag = { song, _ -> "liked-song-row-${song.id}" },
                )
            }
        }
    }
}

/** Collection heading, cover tile and play-all action, under the page's large title. */
@Composable
private fun LikedHero(count: Int, onPlayAll: (() -> Unit)?) {
    val haptics = rememberHaptics()
    val isWide = LocalWindowWidthClass.current.isAtLeastMedium
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        LargeTitle(
            text = "我喜欢的音乐",
            subtitle = if (count > 0) "$count 首歌曲" else "收藏歌曲",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LikedCollectionCover(
                size = if (isWide) 112.dp else 96.dp,
                modifier = Modifier.shadow(
                    elevation = 16.dp,
                    shape = MaterialTheme.shapes.large,
                    ambientColor = Color(0xFFE5326F).copy(alpha = 0.5f),
                    spotColor = Color(0xFFE5326F).copy(alpha = 0.6f),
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
                        .testTag("liked-play-all"),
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

@Preview(name = "我喜欢的音乐 · 深色", showBackground = true)
@Composable
private fun LikedSongsPreviewDark() {
    NocturnTheme(themeMode = ThemeMode.Dark) {
        LikedSongsScreen(state = PreviewData.likedSongsState)
    }
}

@Preview(name = "我喜欢的音乐 · 空 · 浅色", showBackground = true)
@Composable
private fun LikedSongsEmptyPreviewLight() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        LikedSongsScreen(state = LikedSongsUiState(loading = false))
    }
}
