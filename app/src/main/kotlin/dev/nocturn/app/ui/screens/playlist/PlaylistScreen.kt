@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.components.BarBackButton
import dev.nocturn.app.ui.components.BarTitle
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.EmptyState
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.HeartbeatModeIcon
import dev.nocturn.app.ui.components.LocalBottomChromePadding
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.components.ScreenError
import dev.nocturn.app.ui.components.ScreenLoading
import dev.nocturn.app.ui.components.SectionHeader
import dev.nocturn.app.ui.components.SongRow
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.components.songListColumns
import dev.nocturn.app.ui.components.songListItems
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.PlaylistUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.util.formatCount

/**
 * 歌单 / 排行榜详情页。
 *
 * 沉浸式头部（大封面 + 渐变环境光 + 名称 / 创建者 / 播放量 / 标签 / 可展开简介）+ 悬浮返回栏，
 * 动作区用一个 Expressive ButtonGroup 承载播放全部、收藏切换与心动模式，曲目列表触底自动分页。
 *
 * 右上角搜索图标打开 **本歌单内搜索**：只在当前歌单已加载的歌曲里筛选，不跳转全局搜索，
 * 退出搜索（关闭按钮 / 返回手势）后仍停留在本页，并恢复原来的滚动位置。
 * 歌曲行保持简洁：只在行尾保留一个「更多」入口，收藏、下载等操作都在共享的更多菜单里。
 *
 * [searchBackEnabled] 由宿主在播放器等覆盖层占用返回时置为 false，避免本页抢走那次返回。
 */
@Composable
fun PlaylistScreen(
    state: PlaylistUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onPlayAll: (List<Song>) -> Unit = {},
    onSongClick: (Song, List<Song>) -> Unit = { _, _ -> },
    onSongMore: (Song) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onRetry: () -> Unit = {},
    onSubscribeToggle: () -> Unit = {},
    onHeartbeatMode: () -> Unit = {},
    searchBackEnabled: Boolean = true,
) {
    val detail = state.detail
    if (detail == null) {
        GlassScaffold(
            modifier = modifier,
            topBar = {
                GlassTopBar(scrolled = false) {
                    BarBackButton(onBack = onBack, testTag = "playlist-back")
                    Spacer(Modifier.weight(1f))
                }
            },
        ) { topPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding, bottom = LocalBottomChromePadding.current),
                contentAlignment = Alignment.Center,
            ) {
                val error = state.error
                when {
                    state.loading -> ScreenLoading(label = "正在打开歌单")
                    error != null -> ScreenError(message = error, onRetry = onRetry)
                    else -> EmptyState(
                        title = "找不到这个歌单",
                        message = "可能已下架或设为私密",
                    )
                }
            }
        }
        return
    }

    PlaylistContent(
        state = state,
        detail = detail,
        modifier = modifier,
        onBack = onBack,
        onPlayAll = onPlayAll,
        onSongClick = onSongClick,
        onSongMore = onSongMore,
        onLoadMore = onLoadMore,
        onRetry = onRetry,
        onSubscribeToggle = onSubscribeToggle,
        onHeartbeatMode = onHeartbeatMode,
        searchBackEnabled = searchBackEnabled,
    )
}

@Composable
private fun PlaylistContent(
    state: PlaylistUiState,
    detail: PlaylistDetail,
    modifier: Modifier,
    onBack: () -> Unit,
    onPlayAll: (List<Song>) -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onSubscribeToggle: () -> Unit,
    onHeartbeatMode: () -> Unit,
    searchBackEnabled: Boolean,
) {
    val listState = rememberLazyListState()
    var descriptionExpanded by rememberSaveable { mutableStateOf(false) }

    // In-page search. It only filters this playlist's own tracks and never hands control to the
    // global search tab, so leaving it always lands back on this page.
    var searchActive by rememberSaveable(detail.id) { mutableStateOf(false) }
    var query by rememberSaveable(detail.id) { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = rememberHaptics()

    val exitSearch = {
        searchActive = false
        query = ""
    }

    // Back first leaves search, then (once it is closed) the page's normal back applies.
    BackHandler(enabled = searchActive && searchBackEnabled) {
        haptics.tap()
        exitSearch()
    }

    LaunchedEffect(searchActive) {
        if (searchActive) {
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Throwable) {
                // The field can be detached for one frame right after the mode switch.
            }
        } else {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    val normalizedQuery = query.trim()
    val results = remember(state.songs, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            emptyList()
        } else {
            state.songs.filter { it.matchesQuery(normalizedQuery) }
        }
    }
    val songPositions = remember(state.songs) {
        state.songs.withIndex().associate { it.value.id to it.index }
    }

    val shouldLoadMore by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(searchActive, shouldLoadMore, state.hasMore, state.loadingMore, state.songs.size, state.error) {
        if (!searchActive && shouldLoadMore && state.hasMore && !state.loadingMore && state.error == null) {
            onLoadMore()
        }
    }
    // Once the hero has scrolled away the playlist name appears in the frosted bar.
    val heroScrolledAway by listState.scrolledPast(160)

    val widthClass = LocalWindowWidthClass.current
    // One column count for every track list in the app, so the playlist breaks at the same width
    // as the daily picks and the recent history.
    val columns = songListColumns()
    val isWide = widthClass.isAtLeastMedium

    GlassScaffold(
        modifier = modifier,
        topBar = {
            if (searchActive) {
                GlassTopBar(scrolled = true) {
                    IconButton(
                        onClick = {
                            haptics.tap()
                            exitSearch()
                        },
                        modifier = Modifier.testTag("playlist-search-close"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "退出歌单内搜索",
                        )
                    }
                    PlaylistSearchField(
                        value = query,
                        onValueChange = { query = it.take(MAX_PLAYLIST_QUERY_LENGTH) },
                        focusRequester = searchFocusRequester,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                }
            } else {
                GlassTopBar(scrolled = heroScrolledAway) {
                    BarBackButton(onBack = onBack, testTag = "playlist-back")
                    BarTitle(text = detail.name, visible = heroScrolledAway)
                    IconButton(
                        onClick = {
                            haptics.tap()
                            query = ""
                            searchActive = true
                        },
                        modifier = Modifier.testTag("playlist-search"),
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = "搜索歌单",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
    ) { topPadding ->
        if (searchActive) {
            PlaylistSearchResults(
                state = state,
                detail = detail,
                query = normalizedQuery,
                results = results,
                positions = songPositions,
                topPadding = topPadding,
                onSongClick = onSongClick,
                onSongMore = onSongMore,
                onLoadMore = onLoadMore,
                onRetry = onRetry,
            )
            return@GlassScaffold
        }
        // Immersive: the hero's ambient gradient runs under the frosted bar, its content starts
        // below it.
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("playlist-list"),
            contentPadding = PaddingValues(bottom = bottomContentPadding(32.dp)),
        ) {
            item(key = "hero") {
                PlaylistHero(
                    topInset = topPadding,
                    detail = detail,
                    expanded = descriptionExpanded,
                    onToggleDescription = { descriptionExpanded = !descriptionExpanded },
                )
            }
            item(key = "actions") {
                PlaylistActions(
                    state = state,
                    detail = detail,
                    onPlayAll = onPlayAll,
                    onSubscribeToggle = onSubscribeToggle,
                    onHeartbeatMode = onHeartbeatMode,
                )
            }
            item(key = "tracks-header") {
                SectionHeader(
                    title = "歌曲列表",
                    subtitle = buildString {
                        append(detail.trackCount.coerceAtLeast(state.songs.size))
                        append(" 首")
                        if (state.hasMore) append("，上滑加载更多")
                    },
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                    compact = true,
                )
            }
            if (state.songs.isEmpty() && !state.loadingMore) {
                item(key = "empty-tracks") {
                    EmptyState(
                        title = "歌单是空的",
                        message = "这个歌单里还没有歌曲",
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
            songListItems(
                songs = state.songs,
                keyPrefix = "playlist-song",
                nowPlayingSongId = state.nowPlayingSongId,
                onSongClick = onSongClick,
                onSongMore = onSongMore,
                columns = columns,
                itemTag = { _, index -> "playlist-song-$index" },
            )
            if (state.loadingMore) {
                item(key = "loading-more") { LoadingMoreRow() }
            } else if (!state.hasMore && state.songs.isNotEmpty()) {
                item(key = "list-end") { ListEnd() }
            }
            val inlineError = state.error
            if (inlineError != null) {
                item(key = "inline-error") {
                    InlineError(message = inlineError, onRetry = onRetry)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// In-playlist search
// ---------------------------------------------------------------------------------------------

/** Long enough for a CJK phrase, short enough to stay one line in the bar. */
private const val MAX_PLAYLIST_QUERY_LENGTH = 60

/** Filters by song title, alias, artist and album — all local, no request is issued. */
private fun Song.matchesQuery(query: String): Boolean =
    name.contains(query, ignoreCase = true) ||
        alias?.contains(query, ignoreCase = true) == true ||
        artistText.contains(query, ignoreCase = true) ||
        album?.name?.contains(query, ignoreCase = true) == true

/** Capsule search field that replaces the bar title while the playlist is being searched. */
@Composable
private fun PlaylistSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val keyboard = LocalSoftwareKeyboardController.current
    Surface(
        modifier = modifier.height(44.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = "搜索歌单内的歌曲",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("playlist-search-field"),
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = {
                        haptics.tap()
                        onValueChange("")
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("playlist-search-clear"),
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "清空搜索",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Results surface for the in-playlist search: a focused list of the playlist's own matching
 * tracks, with an explicit note about how much of a paged playlist has been searched.
 */
@Composable
private fun PlaylistSearchResults(
    state: PlaylistUiState,
    detail: PlaylistDetail,
    query: String,
    results: List<Song>,
    positions: Map<Long, Int>,
    topPadding: Dp,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(query) {
        if (results.isNotEmpty()) listState.scrollToItem(0)
    }
    val loadedCount = state.songs.size
    val totalCount = detail.trackCount.coerceAtLeast(loadedCount)
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("playlist-search-results"),
        contentPadding = PaddingValues(top = topPadding, bottom = bottomContentPadding(32.dp)),
    ) {
        item(key = "search-header") {
            SectionHeader(
                title = if (query.isEmpty()) "搜索这个歌单" else "搜索结果",
                subtitle = if (query.isEmpty()) {
                    "共 $totalCount 首歌曲"
                } else {
                    "「$query」找到 ${results.size} 首"
                },
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                compact = true,
            )
        }
        when {
            query.isEmpty() -> item(key = "search-hint") {
                EmptyState(
                    title = "在歌单内查找",
                    message = "输入歌名、歌手或专辑",
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            results.isEmpty() -> item(key = "search-empty") {
                Column {
                    EmptyState(
                        title = "没有找到相关歌曲",
                        message = if (state.hasMore) {
                            "可以加载更多歌曲后再试"
                        } else {
                            "换个关键词试试"
                        },
                        actionLabel = if (state.hasMore && !state.loadingMore) "加载更多" else null,
                        onAction = if (state.hasMore && !state.loadingMore) onLoadMore else null,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (state.loadingMore) LoadingMoreRow()
                }
            }
            else -> {
                itemsIndexed(
                    items = results,
                    key = { _, song -> "search-${song.id}" },
                ) { index, song ->
                    SongRow(
                        song = song,
                        onClick = { onSongClick(song, results) },
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .testTag("playlist-search-result-$index"),
                        index = (positions[song.id] ?: index) + 1,
                        isPlaying = state.nowPlayingSongId == song.id,
                        onMoreClick = { onSongMore(song) },
                    )
                }
                if (state.hasMore) {
                    item(key = "search-scope") {
                        SearchScopeFooter(
                            loadedCount = loadedCount,
                            totalCount = totalCount,
                            loadingMore = state.loadingMore,
                            onLoadMore = onLoadMore,
                        )
                    }
                } else {
                    item(key = "search-end") { ListEnd() }
                }
            }
        }
        val inlineError = state.error
        if (inlineError != null) {
            item(key = "search-error") {
                InlineError(message = inlineError, onRetry = onRetry)
            }
        }
    }
}

/** Tells the user the search only covers loaded tracks and lets them widen that scope. */
@Composable
private fun SearchScopeFooter(
    loadedCount: Int,
    totalCount: Int,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
) {
    val haptics = rememberHaptics()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (loadingMore) {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text(
                text = "正在加载更多歌曲",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = "已显示 $loadedCount 首，共 $totalCount 首",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = {
                    haptics.tap()
                    onLoadMore()
                },
                modifier = Modifier.testTag("playlist-search-load-more"),
            ) {
                Text("加载更多歌曲")
            }
        }
    }
}

@Composable
private fun PlaylistHero(
    topInset: Dp,
    detail: PlaylistDetail,
    expanded: Boolean,
    onToggleDescription: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val wide = LocalWindowWidthClass.current.isAtLeastMedium
    val titleStyle = MaterialTheme.typography.titleLarge.copy(
        fontSize = if (wide) 20.sp else 18.sp,
        lineHeight = if (wide) 27.sp else 24.sp,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("playlist-header")
            .padding(start = 20.dp, end = 20.dp, top = topInset + 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val playlistIcon = if (detail.name.contains("喜欢") || detail.name.contains("Favorite", ignoreCase = true)) {
                Icons.Rounded.Favorite
            } else {
                Icons.AutoMirrored.Rounded.QueueMusic
            }
            CoverArt(
                imageUrl = detail.coverUrl,
                modifier = Modifier.size(if (wide) 104.dp else 88.dp),
                shape = MaterialTheme.shapes.large,
                seed = detail.id.hashCode(),
                contentDescription = null,
                placeholderIcon = playlistIcon,
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail.name,
                    style = titleStyle,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!detail.creatorName.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = detail.creatorName,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${detail.trackCount} 首歌曲，${formatCount(detail.playCount)} 次播放",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                if (!detail.updateFrequency.isNullOrBlank()) {
                    Text(detail.updateFrequency, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
        val description = detail.description
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (description.length > 60) {
                TextButton(
                    onClick = onToggleDescription,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.testTag("playlist-description-toggle"),
                ) {
                    Text(
                        text = if (expanded) "收起" else "展开简介",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistActions(
    state: PlaylistUiState,
    detail: PlaylistDetail,
    onPlayAll: (List<Song>) -> Unit,
    onSubscribeToggle: () -> Unit,
    onHeartbeatMode: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        val haptics = rememberHaptics()
        // Play, subscribe and heartbeat are one ButtonGroup: they sit together at the leading
        // edge, share the expressive press animation, and overflow into the group's menu on narrow
        // windows or at large font scales instead of overlapping or wrapping as stray pills.
        // Let the group wrap its content: forcing fillMaxWidth keeps the parent's full-width
        // minWidth when Material3 shrinks the overflow indicator's maxWidth, which throws as soon
        // as the actions overflow on a narrow window or at a large font scale.
        ButtonGroup(
            overflowIndicator = { menuState -> ButtonGroupDefaults.OverflowIndicator(menuState) },
            modifier = Modifier
                .testTag("playlist-actions"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val playEnabled = state.songs.isNotEmpty() && !state.preparingPlayback
            val heartbeatEnabled = state.songs.isNotEmpty()
            val playNow = {
                haptics.confirm()
                onPlayAll(state.songs)
            }
            val openHeartbeat = {
                haptics.confirm()
                onHeartbeatMode()
            }

            // Keep both primary actions inside one connected capsule. The label stays fixed while
            // the queue is being prepared and the play icon becomes a spinner, so the buttons do
            // not resize, jump or collapse into overflow during a short loading state.
            customItem(
                buttonGroupContent = {
                    Row(
                        modifier = Modifier.testTag("playlist-primary-pair"),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = playNow,
                            enabled = playEnabled,
                            shape = RoundedCornerShape(
                                topStart = 24.dp,
                                bottomStart = 24.dp,
                                topEnd = 8.dp,
                                bottomEnd = 8.dp,
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("playlist-play-all"),
                        ) {
                            if (state.preparingPlayback) {
                                CircularProgressIndicator(
                                    color = LocalContentColor.current,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .semantics { contentDescription = "正在准备队列" },
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("播放全部", maxLines = 1, softWrap = false)
                        }

                        FilledTonalButton(
                            onClick = openHeartbeat,
                            enabled = heartbeatEnabled,
                            shape = RoundedCornerShape(
                                topStart = 8.dp,
                                bottomStart = 8.dp,
                                topEnd = 24.dp,
                                bottomEnd = 24.dp,
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("playlist-heartbeat"),
                        ) {
                            HeartbeatModeIcon(
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("心动模式", maxLines = 1, softWrap = false)
                        }
                    }
                },
                menuContent = { menuState ->
                    DropdownMenuItem(
                        text = { Text("播放全部") },
                        onClick = {
                            menuState.dismiss()
                            playNow()
                        },
                        enabled = playEnabled,
                        leadingIcon = {
                            if (state.preparingPlayback) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("心动模式") },
                        onClick = {
                            menuState.dismiss()
                            openHeartbeat()
                        },
                        enabled = heartbeatEnabled,
                        leadingIcon = {
                            HeartbeatModeIcon(
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                    )
                },
            )

            val toggleSubscribe = {
                haptics.toggle(on = !detail.subscribed)
                onSubscribeToggle()
            }
            val subscribeDescription = if (detail.subscribed) "已收藏歌单" else "收藏歌单"
            customItem(
                buttonGroupContent = {
                    val subscribeInteraction = remember { MutableInteractionSource() }
                    FilledTonalIconButton(
                        onClick = {
                            toggleSubscribe()
                        },
                        modifier = Modifier
                            .testTag("playlist-subscribe")
                            .animateWidth(subscribeInteraction),
                        enabled = !state.subscribing,
                        interactionSource = subscribeInteraction,
                    ) {
                        Icon(
                            imageVector = if (detail.subscribed) {
                                Icons.Rounded.Favorite
                            } else {
                                Icons.Rounded.FavoriteBorder
                            },
                            contentDescription = subscribeDescription,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
                menuContent = { menuState ->
                    DropdownMenuItem(
                        text = { Text(if (detail.subscribed) "已收藏" else "收藏") },
                        onClick = {
                            menuState.dismiss()
                            toggleSubscribe()
                        },
                        enabled = !state.subscribing,
                        leadingIcon = {
                            Icon(
                                imageVector = if (detail.subscribed) {
                                    Icons.Rounded.Favorite
                                } else {
                                    Icons.Rounded.FavoriteBorder
                                },
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                    )
                },
            )
        }
        val subscribeError = state.subscribeError
        if (subscribeError != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = subscribeError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun LoadingMoreRow() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        Text(
            text = "正在加载更多",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ListEnd() {
    Text(
        text = "已显示全部歌曲",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 22.dp),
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
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            haptics.tap()
            onRetry()
        }) { Text("重试") }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

@Preview(name = "歌单详情 · 浅色", showBackground = true)
@Composable
private fun PlaylistScreenLightPreview() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        NocturnBackdrop {
            PlaylistScreen(state = PreviewData.playlistState)
        }
    }
}

@Preview(name = "歌单详情 · 深色", showBackground = true)
@Composable
private fun PlaylistScreenDarkPreview() {
    NocturnTheme(themeMode = ThemeMode.Dark) {
        NocturnBackdrop {
            PlaylistScreen(state = PreviewData.playlistState)
        }
    }
}
