@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.playlist

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.components.BarBackButton
import dev.nocturn.app.ui.components.BarTitle
import dev.nocturn.app.ui.components.EmptyState
import dev.nocturn.app.ui.components.GlassModalBottomSheet
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.HeartbeatModeIcon
import dev.nocturn.app.ui.components.LocalBottomChromePadding
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.components.ScreenError
import dev.nocturn.app.ui.components.ScreenLoading
import dev.nocturn.app.ui.components.SongRow
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.components.songListColumns
import dev.nocturn.app.ui.components.songListItems
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.PlaylistUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import java.text.Collator
import java.util.Locale

/**
 * 歌单 / 排行榜详情页（Material 3 Expressive）。
 *
 * - Hero：大封面、强调标题、创建者与播放量、标签与可展开简介。
 * - 动作层级：Filled 主按钮「播放全部」（ButtonShapes 按压形变）+ FilledTonal 次动作「心动模式」
 *   与订阅开关；窄屏 / 大字体下自动切换紧凑排列，绝不把「播放全部」塞进溢出菜单。
 * - 驻留「全部播放」：内联动作区随 Hero 滚出视口后，顶栏下方出现毛玻璃驻留操作条，提供
 *   「播放全部」、随机播放与心动模式；顶栏本身保留搜索与歌单菜单。
 * - 列表工具：默认 / 倒序 / 歌名 / 歌手排序、随机播放、下拉刷新、歌单内搜索与触底分页。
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
    onRefresh: () -> Unit = onRetry,
    onSubscribeToggle: () -> Unit = {},
    onHeartbeatMode: () -> Unit = {},
    onShufflePlay: (() -> Unit)? = null,
    onNotify: (String) -> Unit = {},
    onDeletePlaylist: () -> Unit = {},
    onOpenPlaylistEditor: () -> Unit = {},
    onClosePlaylistEditor: () -> Unit = {},
    onSavePlaylistEdit: (name: String, description: String, tags: List<String>) -> Unit = { _, _, _ -> },
    onSelectionModeChange: (Boolean) -> Unit = {},
    onToggleSongSelection: (Long) -> Unit = {},
    onSelectAllSongs: (Boolean) -> Unit = {},
    onRemoveSelectedSongs: (List<Long>) -> Unit = {},
    onBatchAddToPlaylist: (List<Long>) -> Unit = {},
    onEnterReorder: () -> Unit = {},
    onMoveSong: (Long, Int) -> Unit = { _, _ -> },
    onSavePlaylistOrder: () -> Unit = {},
    onCancelPlaylistReorder: () -> Unit = {},
    onDismissPlaylistError: () -> Unit = {},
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
                        actionLabel = "重试",
                        onAction = onRetry,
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
        onRefresh = onRefresh,
        onSubscribeToggle = onSubscribeToggle,
        onHeartbeatMode = onHeartbeatMode,
        onShufflePlay = onShufflePlay,
        onNotify = onNotify,
        onDeletePlaylist = onDeletePlaylist,
        onOpenPlaylistEditor = onOpenPlaylistEditor,
        onClosePlaylistEditor = onClosePlaylistEditor,
        onSavePlaylistEdit = onSavePlaylistEdit,
        onSelectionModeChange = onSelectionModeChange,
        onToggleSongSelection = onToggleSongSelection,
        onSelectAllSongs = onSelectAllSongs,
        onRemoveSelectedSongs = onRemoveSelectedSongs,
        onBatchAddToPlaylist = onBatchAddToPlaylist,
        onEnterReorder = onEnterReorder,
        onMoveSong = onMoveSong,
        onSavePlaylistOrder = onSavePlaylistOrder,
        onCancelPlaylistReorder = onCancelPlaylistReorder,
        onDismissPlaylistError = onDismissPlaylistError,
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
    onRefresh: () -> Unit,
    onSubscribeToggle: () -> Unit,
    onHeartbeatMode: () -> Unit,
    onShufflePlay: (() -> Unit)?,
    onNotify: (String) -> Unit,
    onDeletePlaylist: () -> Unit,
    onOpenPlaylistEditor: () -> Unit,
    onClosePlaylistEditor: () -> Unit,
    onSavePlaylistEdit: (name: String, description: String, tags: List<String>) -> Unit,
    onSelectionModeChange: (Boolean) -> Unit,
    onToggleSongSelection: (Long) -> Unit,
    onSelectAllSongs: (Boolean) -> Unit,
    onRemoveSelectedSongs: (List<Long>) -> Unit,
    onBatchAddToPlaylist: (List<Long>) -> Unit,
    onEnterReorder: () -> Unit,
    onMoveSong: (Long, Int) -> Unit,
    onSavePlaylistOrder: () -> Unit,
    onCancelPlaylistReorder: () -> Unit,
    onDismissPlaylistError: () -> Unit,
    searchBackEnabled: Boolean,
) {
    val listState = rememberLazyListState()
    var descriptionExpanded by rememberSaveable(detail.id) { mutableStateOf(false) }

    // In-page search. It only filters this playlist's own tracks and never hands control to the
    // global search tab, so leaving it always lands back on this page.
    var searchActive by rememberSaveable(detail.id) { mutableStateOf(false) }
    var query by rememberSaveable(detail.id) { mutableStateOf("") }
    var sortOrderName by rememberSaveable(detail.id) { mutableStateOf(PlaylistSortOrder.Default.name) }
    val sortOrder = PlaylistSortOrder.entries.firstOrNull { it.name == sortOrderName }
        ?: PlaylistSortOrder.Default

    val searchFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }

    val exitSearch = {
        searchActive = false
        query = ""
    }

    BackHandler(
        enabled = (searchActive || state.selectionMode || (state.reorderMode && !state.reorderSaving)) &&
            searchBackEnabled,
    ) {
        haptics.tap()
        when {
            searchActive -> exitSearch()
            state.selectionMode -> onSelectionModeChange(false)
            state.reorderMode -> onCancelPlaylistReorder()
        }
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

    val collator = remember {
        runCatching { Collator.getInstance(Locale.CHINA) }.getOrElse { null }
    }
    val displayedSongs = remember(state.songs, sortOrder, collator) {
        sortSongs(state.songs, sortOrder, collator)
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
        if (!searchActive && !state.reorderMode && shouldLoadMore && state.hasMore &&
            !state.loadingMore && state.error == null
        ) {
            onLoadMore()
        }
    }

    // Sticky "Play all" appears once the inline action row has scrolled under the top bar.
    val density = LocalDensity.current
    var topBarBottomPx by remember { mutableIntStateOf(0) }
    val actionsPinned by remember(listState, topBarBottomPx) {
        derivedStateOf {
            val info = listState.layoutInfo
            val actionItem = info.visibleItemsInfo.firstOrNull { it.key == "actions" }
            if (actionItem != null) {
                actionItem.offset + actionItem.size <= topBarBottomPx
            } else {
                listState.firstVisibleItemIndex >= 2
            }
        }
    }
    val heroScrolledAway by listState.scrolledPast(140)

    val shuffleAction = {
        haptics.confirm()
        if (onShufflePlay != null) onShufflePlay() else onPlayAll(displayedSongs.shuffled())
    }
    val sharePlaylist = {
        haptics.tap()
        val displayName = detail.displayName
        val link = playlistWebLink(detail.id)
        val text = "$displayName · 歌单\n$link"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, displayName)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val shared = runCatching {
            context.startActivity(Intent.createChooser(intent, "分享歌单"))
        }.isSuccess
        if (!shared) {
            clipboard?.setPrimaryClip(ClipData.newPlainText("歌单链接", link))
            onNotify("未找到分享应用，已复制歌单链接")
        }
    }
    val copyLink = {
        haptics.tap()
        clipboard?.setPrimaryClip(ClipData.newPlainText("歌单链接", playlistWebLink(detail.id)))
        onNotify("已复制歌单链接")
    }
    val toggleSubscribe = {
        haptics.toggle(on = !detail.subscribed)
        onSubscribeToggle()
    }
    val totalCount = detail.trackCount.coerceAtLeast(state.songs.size)
    val widthClassColumns = songListColumns()
    val refreshState = rememberPullToRefreshState()
    var confirmDelete by rememberSaveable(detail.id) { mutableStateOf(false) }
    var confirmRemoveSelection by rememberSaveable(detail.id) { mutableStateOf(false) }
    val modeActive = state.selectionMode || state.reorderMode
    val allSelected = displayedSongs.isNotEmpty() && state.selectedIds.size == displayedSongs.size

    GlassScaffold(
        modifier = modifier,
        topBar = {
            Column {
                if (searchActive) {
                    GlassTopBar(scrolled = true) {
                        IconButton(
                            onClick = {
                                haptics.tap()
                                exitSearch()
                            },
                            modifier = Modifier.size(48.dp).testTag("playlist-search-close"),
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
                } else if (state.selectionMode) {
                    GlassTopBar(scrolled = true) {
                        IconButton(
                            onClick = {
                                haptics.tap()
                                onSelectionModeChange(false)
                            },
                            modifier = Modifier.size(48.dp).testTag("playlist-selection-close"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "退出多选")
                        }
                        Text(
                            text = "已选 ${state.selectedIds.size} 首",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("playlist-selection-count"),
                        )
                        TextButton(
                            onClick = {
                                haptics.tap()
                                onSelectAllSongs(!allSelected)
                            },
                            enabled = displayedSongs.isNotEmpty() && !state.tracksBusy,
                            modifier = Modifier.testTag("playlist-select-all"),
                        ) {
                            Text(if (allSelected) "取消全选" else "全选")
                        }
                    }
                } else if (state.reorderMode) {
                    GlassTopBar(scrolled = true) {
                        IconButton(
                            onClick = {
                                haptics.tap()
                                onCancelPlaylistReorder()
                            },
                            enabled = !state.reorderSaving,
                            modifier = Modifier.size(48.dp).testTag("playlist-reorder-cancel"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "取消调整顺序")
                        }
                        Text(
                            text = "调整歌曲顺序",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.reorderSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    .size(20.dp)
                                    .semantics { contentDescription = "正在保存歌曲顺序" },
                                strokeWidth = 2.dp,
                            )
                        } else {
                            TextButton(
                                onClick = {
                                    haptics.confirm()
                                    onSavePlaylistOrder()
                                },
                                enabled = state.songs.isNotEmpty() && !state.tracksBusy && !state.reorderPreparing,
                                modifier = Modifier.testTag("playlist-reorder-save"),
                            ) {
                                Text("保存")
                            }
                        }
                    }
                } else {
                    GlassTopBar(
                        scrolled = heroScrolledAway || actionsPinned,
                        modifier = Modifier.onSizeChanged { topBarBottomPx = it.height },
                    ) {
                        BarBackButton(onBack = onBack, testTag = "playlist-back")
                        BarTitle(text = detail.displayName, visible = heroScrolledAway || actionsPinned)
                        IconButton(
                            onClick = {
                                haptics.tap()
                                query = ""
                                searchActive = true
                            },
                            modifier = Modifier.size(48.dp).testTag("playlist-search"),
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "搜索歌单",
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        PlaylistOverflowMenu(
                            detail = detail,
                            canManage = state.canManage,
                            loggedIn = state.isLoggedIn,
                            hasSongs = state.songs.isNotEmpty(),
                            reorderPreparing = state.reorderPreparing,
                            onShuffle = shuffleAction,
                            onRefresh = {
                                haptics.tap()
                                onRefresh()
                            },
                            onShare = sharePlaylist,
                            onCopyLink = copyLink,
                            onSubscribeToggle = toggleSubscribe,
                            onEdit = onOpenPlaylistEditor,
                            onSelectSongs = {
                                haptics.tap()
                                onSelectionModeChange(true)
                            },
                            onReorder = {
                                haptics.tap()
                                onEnterReorder()
                            },
                            onDelete = {
                                haptics.tap()
                                confirmDelete = true
                            },
                        )
                    }
                    AnimatedVisibility(
                        visible = actionsPinned && !modeActive,
                        enter = fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()) +
                            expandVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()),
                        exit = fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()) +
                            shrinkVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()),
                    ) {
                        PinnedPlaylistActions(
                            state = state,
                            totalCount = totalCount,
                            sortOrder = sortOrder,
                            onPlayAll = { onPlayAll(displayedSongs) },
                            onShuffle = shuffleAction,
                            onHeartbeatMode = {
                                haptics.confirm()
                                onHeartbeatMode()
                            },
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
                columns = widthClassColumns,
                onPlayResults = { onPlayAll(results) },
                onSongClick = onSongClick,
                onSongMore = onSongMore,
                onLoadMore = onLoadMore,
                onRetry = onRetry,
            )
            return@GlassScaffold
        }
        Box(modifier = Modifier.fillMaxSize()) {
            // Immersive: the hero runs under the frosted bar and draws its own topInset; once the
            // sticky action strip is shown it sits in the same frosted header stack.
            PullToRefreshBox(
                isRefreshing = state.refreshing && !modeActive,
                onRefresh = {
                    if (!modeActive && !state.reorderSaving) onRefresh()
                },
                modifier = Modifier.fillMaxSize(),
                state = refreshState,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = refreshState,
                        isRefreshing = state.refreshing && !modeActive,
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
                        .testTag("playlist-list"),
                    contentPadding = PaddingValues(
                        bottom = bottomContentPadding(32.dp) + if (state.selectionMode) 88.dp else 0.dp,
                    ),
                ) {
                    if (!modeActive) {
                        item(key = "hero") {
                            PlaylistHero(
                                // The animated strip must never move the row that triggers it.
                                topInset = if (topBarBottomPx == 0) topPadding else with(density) { topBarBottomPx.toDp() },
                                detail = detail,
                                wide = LocalWindowWidthClass.current.isAtLeastMedium,
                                expanded = descriptionExpanded,
                                onToggleDescription = { descriptionExpanded = !descriptionExpanded },
                            )
                        }
                        item(key = "actions") {
                            PlaylistActions(
                                state = state,
                                detail = detail,
                                onPlayAll = { onPlayAll(displayedSongs) },
                                onSubscribeToggle = toggleSubscribe,
                                onHeartbeatMode = onHeartbeatMode,
                            )
                        }
                        item(key = "tracks-header") {
                            PlaylistTracksHeader(
                                sortOrder = sortOrder,
                                onSortSelected = { option ->
                                    sortOrderName = option.name
                                },
                                totalCount = totalCount,
                                loadedCount = state.songs.size,
                                hasMore = state.hasMore,
                                sortOrderLabel = sortOrder.shortLabel,
                                onShuffle = shuffleAction,
                                shuffleEnabled = state.songs.isNotEmpty(),
                            )
                        }
                    } else {
                        item(key = "mode-header") {
                            PlaylistModeHeader(
                                state = state,
                                totalCount = totalCount,
                                topPadding = topPadding,
                            )
                        }
                    }
                    val tracksError = state.tracksError
                    if (tracksError != null) {
                        item(key = "tracks-error") {
                            PlaylistErrorBanner(
                                message = tracksError,
                                onDismiss = onDismissPlaylistError,
                                modifier = Modifier.testTag("playlist-tracks-error"),
                            )
                        }
                    }
                    when {
                        state.songs.isEmpty() && state.loading -> item(key = "tracks-loading") {
                            ScreenLoading(label = "正在加载歌曲", modifier = Modifier.padding(top = 16.dp))
                        }

                        state.songs.isEmpty() && !state.loading && !state.reorderPreparing -> item(key = "empty-tracks") {
                            EmptyState(
                                title = "歌单是空的",
                                message = "这个歌单里还没有歌曲",
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    }
                    when {
                        state.reorderMode -> {
                            if (state.reorderPreparing) {
                                item(key = "reorder-preparing") {
                                    ScreenLoading(label = "正在加载全部歌曲", modifier = Modifier.padding(top = 16.dp))
                                }
                            } else {
                                songListItems(
                                    items = state.songs,
                                    columns = widthClassColumns,
                                    key = { if (widthClassColumns <= 1) "reorder-${it.id}" else "reorder-pair-${it.id}" },
                                ) { song, index, rowModifier ->
                                    SongRow(
                                        song = song,
                                        onClick = {},
                                        modifier = rowModifier.testTag("playlist-song-$index"),
                                        index = index + 1,
                                        isPlaying = state.nowPlayingSongId == song.id,
                                        trailing = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = { onMoveSong(song.id, -1) },
                                                    enabled = index > 0 && !state.reorderSaving && !state.tracksBusy,
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .testTag("playlist-move-up-$index"),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.KeyboardArrowUp,
                                                        contentDescription = "上移 ${song.name}",
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onMoveSong(song.id, 1) },
                                                    enabled = index < state.songs.lastIndex &&
                                                        !state.reorderSaving && !state.tracksBusy,
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .testTag("playlist-move-down-$index"),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.KeyboardArrowDown,
                                                        contentDescription = "下移 ${song.name}",
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        state.selectionMode -> {
                            songListItems(
                                items = displayedSongs,
                                columns = widthClassColumns,
                                key = { if (widthClassColumns <= 1) "select-${it.id}" else "select-pair-${it.id}" },
                            ) { song, index, rowModifier ->
                                val selected = song.id in state.selectedIds
                                SongRow(
                                    song = song,
                                    onClick = { onToggleSongSelection(song.id) },
                                    modifier = rowModifier.testTag("playlist-song-$index"),
                                    index = index + 1,
                                    isPlaying = state.nowPlayingSongId == song.id,
                                    trailing = {
                                        Checkbox(
                                            checked = selected,
                                            onCheckedChange = { onToggleSongSelection(song.id) },
                                            enabled = !state.tracksBusy,
                                            modifier = Modifier.testTag("playlist-select-${song.id}"),
                                        )
                                    },
                                )
                            }
                        }

                        else -> songListItems(
                            songs = displayedSongs,
                            keyPrefix = "playlist-song",
                            nowPlayingSongId = state.nowPlayingSongId,
                            onSongClick = onSongClick,
                            onSongMore = onSongMore,
                            columns = widthClassColumns,
                            itemTag = { _, index -> "playlist-song-$index" },
                        )
                    }
                    if (state.loadingMore) {
                        item(key = "loading-more") { LoadingMoreRow() }
                    } else if (!state.hasMore && state.songs.isNotEmpty() && !state.reorderMode) {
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
            if (state.selectionMode) {
                PlaylistSelectionBar(
                    selectedCount = state.selectedIds.size,
                    busy = state.tracksBusy,
                    canRemove = state.canManage,
                    onAddToPlaylist = { onBatchAddToPlaylist(state.selectedIds.toList()) },
                    onRemove = { confirmRemoveSelection = true },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = LocalBottomChromePadding.current + 12.dp),
                )
            }
        }
    }

    if (state.editDialogVisible) {
        PlaylistEditDialog(
            detail = detail,
            saving = state.editSaving,
            error = state.editError,
            onDismiss = onClosePlaylistEditor,
            onSave = onSavePlaylistEdit,
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            modifier = Modifier.testTag("playlist-delete-dialog"),
            title = { Text("删除歌单") },
            text = {
                Text("删除「${detail.displayName}」后无法恢复，歌单内的歌曲不会被删除。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.confirm()
                        confirmDelete = false
                        onDeletePlaylist()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier.testTag("playlist-delete-confirm"),
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.tap()
                    confirmDelete = false
                }) {
                    Text("取消")
                }
            },
        )
    }
    if (confirmRemoveSelection) {
        val selectedCount = state.selectedIds.size
        AlertDialog(
            onDismissRequest = { confirmRemoveSelection = false },
            modifier = Modifier.testTag("playlist-remove-dialog"),
            title = { Text("移除歌曲") },
            text = {
                Text("将从歌单移除 $selectedCount 首歌曲，此操作无法撤销。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.confirm()
                        confirmRemoveSelection = false
                        onRemoveSelectedSongs(state.selectedIds.toList())
                    },
                    enabled = selectedCount > 0 && !state.tracksBusy,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier.testTag("playlist-remove-confirm"),
                ) {
                    Text("移除")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.tap()
                    confirmRemoveSelection = false
                }) {
                    Text("取消")
                }
            },
        )
    }
}

internal enum class PlaylistSortOrder(val label: String, val shortLabel: String) {
    Default("默认顺序", "默认"),
    Reverse("倒序排列", "倒序"),
    Title("按歌名排序", "歌名"),
    Artist("按歌手排序", "歌手"),
}

internal fun sortSongs(
    songs: List<Song>,
    order: PlaylistSortOrder,
    collator: Collator? = runCatching { Collator.getInstance(Locale.CHINA) }.getOrNull(),
): List<Song> {
    val compare: (String, String) -> Int = { a, b ->
        collator?.compare(a, b) ?: a.compareTo(b, ignoreCase = true)
    }
    return when (order) {
        PlaylistSortOrder.Default -> songs
        PlaylistSortOrder.Reverse -> songs.asReversed()
        PlaylistSortOrder.Title -> songs.sortedWith { a, b -> compare(a.name, b.name) }
        PlaylistSortOrder.Artist -> songs.sortedWith { a, b ->
            val byArtist = compare(a.artistText, b.artistText)
            if (byArtist != 0) byArtist else compare(a.name, b.name)
        }
    }
}

private fun playlistWebLink(playlistId: Long): String = "https://music.163.com/playlist?id=$playlistId"

// ---------------------------------------------------------------------------------------------
// Top bar menus and pinned actions
// ---------------------------------------------------------------------------------------------

@Composable
private fun PlaylistOverflowMenu(
    detail: PlaylistDetail,
    canManage: Boolean,
    loggedIn: Boolean,
    hasSongs: Boolean,
    reorderPreparing: Boolean,
    onShuffle: () -> Unit,
    onRefresh: () -> Unit,
    onShare: () -> Unit,
    onCopyLink: () -> Unit,
    onSubscribeToggle: () -> Unit,
    onEdit: () -> Unit,
    onSelectSongs: () -> Unit,
    onReorder: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(48.dp).testTag("playlist-more"),
        ) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "歌单更多操作")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.testTag("playlist-more-menu"),
        ) {
            DropdownMenuItem(
                text = { Text("随机播放") },
                leadingIcon = { Icon(Icons.Rounded.Shuffle, contentDescription = null) },
                onClick = {
                    expanded = false
                    onShuffle()
                },
                modifier = Modifier.testTag("playlist-menu-shuffle"),
            )
            DropdownMenuItem(
                text = { Text("刷新歌单") },
                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                onClick = {
                    expanded = false
                    onRefresh()
                },
                modifier = Modifier.testTag("playlist-menu-refresh"),
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("分享歌单") },
                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                onClick = {
                    expanded = false
                    onShare()
                },
                modifier = Modifier.testTag("playlist-menu-share"),
            )
            DropdownMenuItem(
                text = { Text("复制歌单链接") },
                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                onClick = {
                    expanded = false
                    onCopyLink()
                },
                modifier = Modifier.testTag("playlist-menu-copy-link"),
            )
            if (detail.canSubscribe) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(if (detail.subscribed) "取消收藏歌单" else "收藏歌单") },
                    leadingIcon = {
                        Icon(
                            if (detail.subscribed) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSubscribeToggle()
                    },
                    modifier = Modifier.testTag("playlist-menu-subscribe"),
                )
            }
            if (loggedIn && hasSongs) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("多选歌曲") },
                    leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onSelectSongs()
                    },
                    modifier = Modifier.testTag("playlist-menu-select"),
                )
            }
            if (canManage) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("编辑歌单") },
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onEdit()
                    },
                    modifier = Modifier.testTag("playlist-menu-edit"),
                )
                DropdownMenuItem(
                    text = { Text(if (reorderPreparing) "正在准备排序…" else "调整歌曲顺序") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null) },
                    enabled = hasSongs && !reorderPreparing,
                    onClick = {
                        expanded = false
                        onReorder()
                    },
                    modifier = Modifier.testTag("playlist-menu-reorder"),
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("删除歌单", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        expanded = false
                        onDelete()
                    },
                    modifier = Modifier.testTag("playlist-menu-delete"),
                )
            }
        }
    }
}

@Composable
private fun PlaylistModeHeader(
    state: PlaylistUiState,
    totalCount: Int,
    topPadding: Dp,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = topPadding + 12.dp, bottom = 6.dp),
    ) {
        Text(
            text = if (state.selectionMode) "选择歌曲" else "调整歌曲顺序",
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = when {
                state.selectionMode -> "已选 ${state.selectedIds.size} 首 · 共 $totalCount 首"
                state.reorderPreparing -> "正在加载全部歌曲…"
                else -> "使用右侧箭头移动歌曲，完成后点击保存"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlaylistErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    haptics.tap()
                    onDismiss()
                },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("知道了")
            }
        }
    }
}

@Composable
private fun PlaylistSelectionBar(
    selectedCount: Int,
    busy: Boolean,
    canRemove: Boolean,
    onAddToPlaylist: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val enabled = selectedCount > 0 && !busy
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("playlist-selection-bar"),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = if (busy) "正在处理…" else "已选 $selectedCount 首",
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        haptics.tap()
                        onAddToPlaylist()
                    },
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("playlist-selection-add"),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("添加到歌单", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = {
                        haptics.tap()
                        onRemove()
                    },
                    enabled = enabled && canRemove,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("playlist-selection-remove"),
                ) {
                    Icon(
                        Icons.Rounded.RemoveCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("移除", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun PlaylistEditDialog(
    detail: PlaylistDetail,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, tags: List<String>) -> Unit,
) {
    var name by remember(detail.id, detail.name) { mutableStateOf(detail.name) }
    var description by remember(detail.id, detail.description) { mutableStateOf(detail.description.orEmpty()) }
    var tagsText by remember(detail.id, detail.tags) { mutableStateOf(detail.tags.joinToString(" ")) }
    val haptics = rememberHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    GlassModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
                .testTag("playlist-edit-dialog"),
        ) {
            Text(
                text = "编辑歌单",
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 40) name = it },
                label = { Text("歌单名称") },
                singleLine = true,
                enabled = !saving,
                supportingText = { Text("${name.trim().length}/40") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist-edit-name"),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = description,
                onValueChange = { if (it.length <= 1000) description = it },
                label = { Text("歌单简介") },
                minLines = 2,
                maxLines = 4,
                enabled = !saving,
                supportingText = { Text("${description.length}/1000，留空可清除简介") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist-edit-desc"),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it.take(200) },
                label = { Text("标签") },
                singleLine = true,
                enabled = !saving,
                supportingText = { Text("用空格或逗号分隔，最多 3 个") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist-edit-tags"),
            )
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("playlist-edit-error"),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        haptics.tap()
                        onDismiss()
                    },
                    enabled = !saving,
                ) {
                    Text("取消")
                }
                Button(
                    onClick = {
                        haptics.confirm()
                        val tags = tagsText.split(Regex("[\\s,，;；]+"))
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        onSave(name.trim(), description, tags)
                    },
                    enabled = !saving && name.trim().isNotEmpty(),
                    modifier = Modifier.testTag("playlist-edit-save"),
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text("保存")
                    }
                }
            }
        }
    }
}

/**
 * Frosted strip pinned directly under the top bar once the hero's inline actions leave the screen.
 * Keeps "播放全部" (primary Button), shuffle and heartbeat reachable anywhere in the list.
 */
@Composable
private fun PinnedPlaylistActions(
    state: PlaylistUiState,
    totalCount: Int,
    sortOrder: PlaylistSortOrder,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onHeartbeatMode: () -> Unit,
) {
    val haptics = rememberHaptics()
    val playEnabled = state.songs.isNotEmpty() && !state.preparingPlayback
    GlassTopBar(
        scrolled = true,
        windowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.testTag("playlist-pinned-bar"),
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = {
                    haptics.confirm()
                    onPlayAll()
                },
                enabled = playEnabled,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .padding(start = 4.dp)
                    .heightIn(min = 48.dp)
                    .testTag("playlist-play-all-pinned"),
            ) {
                if (state.preparingPlayback) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .size(18.dp)
                            .semantics { contentDescription = "正在准备队列" },
                    )
                } else {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text("播放全部", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (sortOrder == PlaylistSortOrder.Default) "共 $totalCount 首" else "${sortOrder.shortLabel} · $totalCount 首",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        IconButton(
            onClick = onShuffle,
            enabled = state.songs.isNotEmpty(),
            modifier = Modifier.size(48.dp).testTag("playlist-shuffle-pinned"),
        ) {
            Icon(
                Icons.Rounded.Shuffle,
                contentDescription = "随机播放",
                modifier = Modifier.size(22.dp),
            )
        }
        IconButton(
            onClick = onHeartbeatMode,
            enabled = state.songs.isNotEmpty(),
            modifier = Modifier.size(48.dp).testTag("playlist-heartbeat-pinned"),
        ) {
            HeartbeatModeIcon(
                contentDescription = "心动模式",
                modifier = Modifier.size(22.dp),
            )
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
        modifier = modifier.heightIn(min = 52.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(start = 16.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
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
                    // Default IconButton touch target is 48x48 dp (never shrink to 36 dp).
                    modifier = Modifier.size(48.dp).testTag("playlist-search-clear"),
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "清空搜索",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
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
    columns: Int,
    onPlayResults: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // A new keyword starts from the top of its own results. Pages that arrive for the same
    // keyword only append below the viewport, so they must never re-anchor the user's scroll.
    var scrolledForQuery by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        if (scrolledForQuery != query) {
            scrolledForQuery = query
            listState.scrollToItem(0)
        }
    }
    // Searching covers the whole playlist without a manual "load more" tap: while a keyword is
    // active, pull the next playlist page as long as one exists. A failed page waits for an
    // explicit retry so a transient error can never turn into a request loop.
    LaunchedEffect(query, state.hasMore, state.loadingMore, state.error, state.songs.size) {
        if (query.isNotEmpty() && state.hasMore && !state.loadingMore && state.error == null) {
            onLoadMore()
        }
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (query.isEmpty()) "搜索这个歌单" else "搜索结果",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (query.isEmpty()) {
                            "已加载 $loadedCount 首，共 $totalCount 首"
                        } else {
                            "「$query」找到 ${results.size} 首"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (query.isNotEmpty() && results.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            onPlayResults()
                        },
                        modifier = Modifier.testTag("playlist-search-play"),
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("播放结果", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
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
                    val canWiden = state.hasMore && state.error == null
                    EmptyState(
                        title = if (canWiden) "正在继续搜索" else "没有找到相关歌曲",
                        message = when {
                            canWiden -> "已加载范围内没有匹配，正在自动扩大搜索范围…"
                            state.hasMore -> "加载更多歌曲失败，可重试后继续搜索"
                            else -> "已搜索全部歌曲，换个关键词试试"
                        },
                        actionLabel = if (state.hasMore && !state.loadingMore) "加载更多" else null,
                        onAction = if (state.hasMore && !state.loadingMore) onLoadMore else null,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (state.loadingMore) LoadingMoreRow()
                }
            }

            else -> {
                songListItems(
                    items = results,
                    columns = columns,
                    key = { "search-${it.id}" },
                ) { song, index, rowModifier ->
                    SongRow(
                        song = song,
                        onClick = { onSongClick(song, results) },
                        modifier = rowModifier.testTag("playlist-search-result-$index"),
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
                            autoLoading = state.error == null,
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
                // A paging failure retries the next page instead of throwing away the songs
                // already loaded (and with them the user's search scope and position).
                InlineError(
                    message = inlineError,
                    onRetry = if (state.hasMore) onLoadMore else onRetry,
                )
            }
        }
    }
}

/** Reports paging progress while search keeps widening its scope; also a manual retry path. */
@Composable
private fun SearchScopeFooter(
    loadedCount: Int,
    totalCount: Int,
    loadingMore: Boolean,
    autoLoading: Boolean,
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
            LoadingIndicator(modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                text = "正在加载更多歌曲",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = "搜索范围：已加载 $loadedCount 首 / 共 $totalCount 首",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (autoLoading) "正在自动加载更多歌曲" else "加载更多歌曲以继续搜索",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = {
                    haptics.tap()
                    onLoadMore()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("playlist-search-load-more"),
            ) {
                Text("加载更多歌曲")
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Action area and track toolbar
// ---------------------------------------------------------------------------------------------

@Composable
private fun PlaylistActions(
    state: PlaylistUiState,
    detail: PlaylistDetail,
    onPlayAll: () -> Unit,
    onSubscribeToggle: () -> Unit,
    onHeartbeatMode: () -> Unit,
) {
    val haptics = rememberHaptics()
    val openHeartbeat = {
        haptics.confirm()
        onHeartbeatMode()
    }
    val wide = LocalWindowWidthClass.current.isAtLeastMedium
    Column(
        modifier = Modifier.then(if (wide) Modifier.widthIn(max = 640.dp) else Modifier).fillMaxWidth(),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // Below this width (or extreme font scale) a three-part row would squeeze labels;
            // switch to a compact row that still never puts "播放全部" into an overflow menu.
            val fontScale = LocalDensity.current.fontScale
            val compact = maxWidth < 280.dp || fontScale > 1.35f
            if (compact) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .testTag("playlist-actions"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlaylistPrimaryPlayButton(
                        state = state,
                        onPlayAll = onPlayAll,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalIconButton(
                        onClick = openHeartbeat,
                        enabled = state.songs.isNotEmpty(),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("playlist-heartbeat-compact"),
                    ) {
                        HeartbeatModeIcon(contentDescription = "心动模式", modifier = Modifier.size(20.dp))
                    }
                    if (detail.canSubscribe) {
                        SubscribeToggle(
                            detail = detail,
                            state = state,
                            onToggle = onSubscribeToggle,
                            compact = true,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .testTag("playlist-actions"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlaylistPrimaryPlayButton(
                        state = state,
                        onPlayAll = onPlayAll,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = openHeartbeat,
                        enabled = state.songs.isNotEmpty(),
                        shapes = ButtonDefaults.shapesFor(56.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier
                            .heightIn(min = 56.dp)
                            .testTag("playlist-heartbeat"),
                    ) {
                        HeartbeatModeIcon(
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "心动模式",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (detail.canSubscribe) {
                        SubscribeToggle(
                            detail = detail,
                            state = state,
                            onToggle = onSubscribeToggle,
                            compact = false,
                        )
                    }
                }
            }
        }
        val subscribeError = state.subscribeError
        if (subscribeError != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp)
                    .testTag("playlist-subscribe-error"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Text(
                    text = subscribeError,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistPrimaryPlayButton(
    state: PlaylistUiState,
    onPlayAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Button(
        onClick = {
            haptics.confirm()
            onPlayAll()
        },
        enabled = state.songs.isNotEmpty() && !state.preparingPlayback,
        shapes = ButtonDefaults.shapesFor(56.dp),
        contentPadding = PaddingValues(horizontal = 18.dp),
        modifier = modifier
            .heightIn(min = 56.dp)
            .testTag("playlist-play-all"),
    ) {
        if (state.preparingPlayback) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.4.dp,
                modifier = Modifier
                    .size(20.dp)
                    .semantics { contentDescription = "正在准备队列" },
            )
        } else {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            "播放全部",
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SubscribeToggle(
    detail: PlaylistDetail,
    state: PlaylistUiState,
    onToggle: () -> Unit,
    compact: Boolean,
) {
    val description = if (detail.subscribed) "已收藏歌单" else "收藏歌单"
    FilledTonalIconToggleButton(
        checked = detail.subscribed,
        onCheckedChange = { onToggle() },
        enabled = !state.subscribing,
        shape = CircleShape,
        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = Modifier
            .size(if (compact) 48.dp else 56.dp)
            .testTag("playlist-subscribe"),
    ) {
        Icon(
            imageVector = if (detail.subscribed) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = description,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun PlaylistTracksHeader(
    sortOrder: PlaylistSortOrder,
    onSortSelected: (PlaylistSortOrder) -> Unit,
    totalCount: Int,
    loadedCount: Int,
    hasMore: Boolean,
    sortOrderLabel: String,
    onShuffle: () -> Unit,
    shuffleEnabled: Boolean,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 4.dp)
            .testTag("playlist-tracks-header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "歌曲列表",
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = if (hasMore) "已加载 $loadedCount / $totalCount 首" else "共 $totalCount 首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(
            onClick = onShuffle,
            enabled = shuffleEnabled,
            modifier = Modifier.size(48.dp).testTag("playlist-shuffle"),
        ) {
            Icon(
                Icons.Rounded.Shuffle,
                contentDescription = "随机播放",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            TextButton(
                onClick = { sortMenuOpen = true },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("playlist-sort"),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Sort,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(sortOrderLabel, style = MaterialTheme.typography.labelLarge)
            }
            DropdownMenu(
                expanded = sortMenuOpen,
                onDismissRequest = { sortMenuOpen = false },
            ) {
                PlaylistSortOrder.entries.forEach { option ->
                    val selected = option == sortOrder
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        trailingIcon = {
                            if (selected) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        onClick = {
                            sortMenuOpen = false
                            onSortSelected(option)
                        },
                        modifier = Modifier.testTag("playlist-sort-${option.name}"),
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingMoreRow() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        LoadingIndicator(modifier = Modifier.size(32.dp))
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
            .padding(vertical = 24.dp),
    )
}

@Composable
private fun InlineError(message: String, onRetry: () -> Unit) {
    val haptics = rememberHaptics()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.CloudOff,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    haptics.tap()
                    onRetry()
                },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("重试") }
        }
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
