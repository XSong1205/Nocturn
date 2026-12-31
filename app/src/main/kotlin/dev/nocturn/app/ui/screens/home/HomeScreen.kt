@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.data.model.Toplist
import dev.nocturn.app.ui.components.ChartCard
import dev.nocturn.app.ui.components.EmptyState
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.components.PlaylistCard
import dev.nocturn.app.ui.components.ScreenError
import dev.nocturn.app.ui.components.ScreenLoading
import dev.nocturn.app.ui.components.SectionHeader
import dev.nocturn.app.ui.components.SongGridPager
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.HomeUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.util.greetingForHour
import dev.nocturn.app.ui.util.todayLabel

/** Keep the app bar and refresh gesture available even if the feed could not be loaded. */
@Composable
fun HomeScreen(
    state: HomeUiState,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onChartClick: (Toplist) -> Unit = {},
    onSongClick: (Song, List<Song>) -> Unit = { _, _ -> },
    onSongMore: (Song) -> Unit = {},
    onOpenDaily: () -> Unit = {},
    onPlayAllDaily: () -> Unit = {},
    onPlayPlaylist: (Long) -> Unit = {},
    onRoamingClick: () -> Unit = {},
    onPlayRoaming: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onAccountClick: () -> Unit = {},
    onFreeListenClick: () -> Unit = {},
    reselectFlow: kotlinx.coroutines.flow.Flow<Unit>? = null,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(reselectFlow) {
        reselectFlow?.collect {
            listState.animateScrollToItem(0)
        }
    }
    val today = remember { todayLabel() }
    val greeting = state.greeting.ifBlank { greetingForHour() }
    val refreshState = rememberPullToRefreshState()
    val scrolled by remember { derivedStateOf { listState.canScrollBackward } }
    val gridSongs = remember(state.personalizedSongs, state.charts) {
        state.gridSongs(limit = 12)
    }

    GlassScaffold(
        modifier = modifier,
        topBar = {
            GlassTopBar(scrolled = scrolled) {
                HomeBarContent(
                    greeting = greeting,
                    subtitle = today,
                    showFreeListen = state.showFreeListenButton,
                    onFreeListenClick = onFreeListenClick,
                    onSearchClick = onSearchClick,
                    onAccountClick = onAccountClick,
                )
            }
        },
    ) { topPadding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
            state = refreshState,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = refreshState,
                    isRefreshing = state.refreshing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topPadding),
                )
            },
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("home-feed"),
                verticalArrangement = if (state.hasContent) Arrangement.Top else Arrangement.Center,
                contentPadding = PaddingValues(top = topPadding + 8.dp, bottom = bottomContentPadding()),
            ) {
                if (!state.hasContent) {
                    item(key = "status") {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                state.loading || state.refreshing -> ScreenLoading(label = "正在加载")
                                state.error != null -> ScreenError(message = state.error, onRetry = onRefresh)
                                else -> EmptyState(
                                    title = "暂时没有内容",
                                    message = "下拉刷新试试",
                                    actionLabel = "刷新",
                                    onAction = onRefresh,
                                )
                            }
                        }
                    }
                    return@LazyColumn
                }

                item(key = "hero") {
                    HomeHeroRow(
                        state = state,
                        onOpenDaily = onOpenDaily,
                        onPlayAllDaily = onPlayAllDaily,
                        onPlaylistClick = onPlaylistClick,
                        onPlayPlaylist = onPlayPlaylist,
                        onRadarUnavailable = onRefresh,
                        onRoamingClick = onRoamingClick,
                        onPlayRoaming = onPlayRoaming.takeIf { state.isLoggedIn },
                        onAccountClick = onAccountClick,
                        roamingSubtitle = if (state.isLoggedIn) "按你的口味连续播放" else "登录后开启",
                        roamingCover = state.personalizedSongs.firstOrNull()?.cover,
                    )
                }

                if (state.error != null) {
                    item(key = "inline-error") {
                        InlineError(message = state.error, onRetry = onRefresh)
                    }
                }

                if (gridSongs.isNotEmpty()) {
                    item(key = "song-grid") {
                        SongGridPager(
                            title = state.gridTitle,
                            songs = gridSongs,
                            onSongClick = { song -> onSongClick(song, gridSongs) },
                            onSongMore = onSongMore,
                            nowPlayingSongId = state.nowPlayingSongId,
                            modifier = Modifier.padding(top = 16.dp).testTag("home-song-grid"),
                        )
                    }
                }

                if (state.recommendedPlaylists.isNotEmpty()) {
                    item(key = "playlists") {
                        HomeSection("歌单推荐")
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                            val width = (maxWidth * 0.37f).coerceIn(132.dp * scale, 176.dp * scale)
                                .coerceAtMost((maxWidth - 40.dp).coerceAtLeast(1.dp))
                            LazyRow(
                                modifier = Modifier.fillMaxWidth().testTag("home-playlists"),
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(state.recommendedPlaylists, key = { it.id }) { playlist ->
                                    PlaylistCard(
                                        playlist = playlist,
                                        width = width,
                                        onClick = { onPlaylistClick(playlist.id) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.charts.isNotEmpty()) {
                    item(key = "charts") {
                        HomeSection("官方榜单")
                        LazyRow(
                            modifier = Modifier.fillMaxWidth().testTag("home-charts-row"),
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.charts, key = { it.id }) { chart ->
                                ChartCard(
                                    toplist = chart,
                                    onClick = { onChartClick(chart) },
                                    modifier = Modifier.testTag("home-hero-chart-${chart.id}"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Greeting, date and the two quick actions, pinned in the frosted home bar. */
@Composable
private fun RowScope.HomeBarContent(
    greeting: String,
    subtitle: String,
    showFreeListen: Boolean,
    onFreeListenClick: () -> Unit,
    onSearchClick: () -> Unit,
    onAccountClick: () -> Unit,
) {
    val largeText = LocalDensity.current.fontScale > 1.3f
    val date: @Composable () -> Unit = {
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("home-greeting").semantics { heading() },
                )
                if (!largeText) date()
            }
            HomeBarActions(showFreeListen, onFreeListenClick, onSearchClick, onAccountClick)
        }
        if (largeText) date()
    }
}

@Composable
private fun HomeBarActions(
    showFreeListen: Boolean,
    onFreeListenClick: () -> Unit,
    onSearchClick: () -> Unit,
    onAccountClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    if (showFreeListen) {
        val listen = {
            haptics.tap()
            onFreeListenClick()
        }
        val button = Modifier.heightIn(min = 48.dp).testTag("home-free-listen")
        if (LocalDensity.current.fontScale > 1.3f) {
            IconButton(onClick = listen, modifier = button.size(48.dp)) {
                Icon(Icons.Rounded.Headphones, contentDescription = "免费听")
            }
        } else {
            FilledTonalButton(
                onClick = listen,
                modifier = button,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(text = "免费听", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    IconButton(
        onClick = {
            haptics.tap()
            onSearchClick()
        },
        modifier = Modifier.size(48.dp).testTag("home-search"),
    ) {
        Icon(Icons.Rounded.Search, contentDescription = "搜索")
    }
    IconButton(
        onClick = {
            haptics.tap()
            onAccountClick()
        },
        modifier = Modifier.size(48.dp).testTag("home-account"),
    ) {
        Icon(Icons.Rounded.Person, contentDescription = "我的账号")
    }
}

@Composable
private fun HomeSection(title: String) {
    SectionHeader(
        title = title,
        modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)
            .semantics(mergeDescendants = true) { heading() },
    )
}

@Composable
private fun InlineError(message: String, onRetry: () -> Unit) {
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            haptics.tap()
            onRetry()
        }) { Text("重试", color = MaterialTheme.colorScheme.onErrorContainer) }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

@Preview(name = "首页 · 浅色", showBackground = true)
@Composable
private fun HomeScreenLightPreview() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        NocturnBackdrop {
            HomeScreen(state = PreviewData.homeState)
        }
    }
}

@Preview(name = "首页 · 深色", showBackground = true)
@Composable
private fun HomeScreenDarkPreview() {
    NocturnTheme(themeMode = ThemeMode.Dark) {
        NocturnBackdrop {
            HomeScreen(state = PreviewData.homeState)
        }
    }
}

@Preview(name = "首页 · 未登录", showBackground = true)
@Composable
private fun HomeScreenAnonymousPreview() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        NocturnBackdrop {
            HomeScreen(state = PreviewData.homeStateAnonymous)
        }
    }
}
