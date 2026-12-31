@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.library

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.adaptive.WindowWidthClass
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.EmptyState
import dev.nocturn.app.ui.components.GlassModalBottomSheet
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.HeartbeatModeIcon
import dev.nocturn.app.ui.components.PlaylistCard
import dev.nocturn.app.ui.components.ScreenError
import dev.nocturn.app.ui.components.ScreenLoading
import dev.nocturn.app.ui.components.SectionHeader
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.LibraryUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.util.formatCount

/**
 * "我的" tab: a single expressive scroll surface that adapts to the session.
 *
 * Rhythm follows three tiers: a calm identity + membership card (with the 黑胶 VIP/SVIP marks in a
 * dedicated strip), one grouped quick-entry list (liked, recent, downloads), and the playlist grid.
 * On Medium and Expanded windows the identity and quick-entry blocks sit side by side so both are
 * visible above the fold. All callbacks, debounce guards and the guarded logout dialog stay intact.
 */
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    modifier: Modifier = Modifier,
    onLoginClick: () -> Unit = {},
    onLogout: () -> Unit = {},
    onLikedSongsClick: () -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onHeartbeatClick: (PlaylistSummary) -> Unit = {},
    onRecentSongsClick: () -> Unit = {},
    onDownloadsClick: () -> Unit = {},
    downloadCount: Int = 0,
    onSettingsClick: () -> Unit = {},
    onSongClick: (Song, List<Song>) -> Unit = { _, _ -> },
    onRetry: () -> Unit = {},
    onCreatePlaylistClick: () -> Unit = {},
    onDismissCreatePlaylist: () -> Unit = {},
    onCreatePlaylist: (name: String, privatePlaylist: Boolean) -> Unit = { _, _ -> },
    reselectFlow: kotlinx.coroutines.flow.Flow<Unit>? = null,
) {
    var newPlaylistName by rememberSaveable { mutableStateOf("") }
    var newPlaylistPrivate by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.createPlaylistVisible) {
        if (state.createPlaylistVisible) {
            newPlaylistName = ""
            newPlaylistPrivate = false
        }
    }
    var showLogoutDialog by rememberSaveable { mutableStateOf(false) }
    var lastLikedClickTime by remember { mutableLongStateOf(0L) }
    var lastRecentClickTime by remember { mutableLongStateOf(0L) }
    val onDebouncedLikedClick = {
        val now = SystemClock.elapsedRealtime()
        if (lastLikedClickTime == 0L || now - lastLikedClickTime >= 500L) {
            lastLikedClickTime = now
            onLikedSongsClick()
        }
    }
    val onDebouncedRecentClick = {
        val now = SystemClock.elapsedRealtime()
        if (lastRecentClickTime == 0L || now - lastRecentClickTime >= 500L) {
            lastRecentClickTime = now
            onRecentSongsClick()
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(reselectFlow) {
        reselectFlow?.collect {
            listState.animateScrollToItem(0)
        }
    }
    val scrolled by remember { derivedStateOf { listState.canScrollBackward } }
    val haptics = rememberHaptics()
    val windowWidthClass = LocalWindowWidthClass.current
    val density = LocalDensity.current
    val screenWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    // Guard with actual width so narrow split-windows never squeeze into two cramped panes.
    val isWide = windowWidthClass.isAtLeastMedium && screenWidth >= 600.dp
    val playlistColumns = when {
        screenWidth < 600.dp -> 2
        screenWidth < 840.dp -> 3
        else -> 4
    }

    GlassScaffold(
        modifier = modifier,
        topBar = {
            GlassTopBar(scrolled = scrolled) {
                LibraryBarTitle()
                IconButton(
                    onClick = {
                        haptics.tap()
                        onSettingsClick()
                    },
                    modifier = Modifier.testTag("library-settings-button"),
                ) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "设置",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
    ) { topPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("library-screen"),
            contentPadding = PaddingValues(top = topPadding + 8.dp, bottom = bottomContentPadding()),
        ) {
            if (state.loading) {
                item(key = "loading") {
                    ScreenLoading(
                        label = "正在加载音乐库",
                        modifier = Modifier.testTag("library-loading"),
                    )
                }
            } else {
                val errorMessage = state.error
                if (errorMessage != null) {
                    item(key = "error") {
                        ScreenError(
                            message = errorMessage.orEmpty(),
                            onRetry = onRetry,
                            modifier = Modifier.testTag("library-error"),
                        )
                    }
                }
                val favoritePlaylist = state.playlists.firstOrNull {
                    it.specialType == 5 || it.name == "我喜欢的音乐" || it.name.endsWith("喜欢的音乐")
                }
                val otherPlaylists = if (favoritePlaylist != null) {
                    state.playlists.filter { it.id != favoritePlaylist.id }
                } else {
                    state.playlists
                }
                val profile = state.profile
                val showLiked = state.loggedIn && profile != null

                val quickEntriesContent: @Composable (Modifier) -> Unit = { groupModifier ->
                    QuickEntriesGroup(
                        showLiked = showLiked,
                        likedCount = state.likedCount,
                        favoritePlaylist = favoritePlaylist,
                        onLikedClick = {
                            if (favoritePlaylist != null) {
                                onPlaylistClick(favoritePlaylist.id)
                            }
                            onDebouncedLikedClick()
                        },
                        onHeartbeatClick = favoritePlaylist?.let { fav ->
                            { onHeartbeatClick(fav) }
                        },
                        recentCount = state.recentSongs.size,
                        onRecentClick = onDebouncedRecentClick,
                        downloadCount = downloadCount,
                        onDownloadsClick = onDownloadsClick,
                        modifier = groupModifier,
                    )
                }

                if (isWide) {
                    item(key = "overview-wide") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (state.loggedIn && profile != null) {
                                    SignedInHero(
                                        profile = profile,
                                        stats = state.stats,
                                        membership = state.membership,
                                    )
                                } else {
                                    SignedOutHero(onLoginClick = onLoginClick)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                quickEntriesContent(Modifier.fillMaxWidth())
                            }
                        }
                    }
                } else {
                    item(key = "overview-identity") {
                        if (state.loggedIn && profile != null) {
                            SignedInHero(
                                profile = profile,
                                stats = state.stats,
                                membership = state.membership,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            )
                        } else {
                            SignedOutHero(
                                onLoginClick = onLoginClick,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        }
                    }
                    item(key = "overview-entries") {
                        Spacer(Modifier.height(if (showLiked) 16.dp else 4.dp))
                        quickEntriesContent(Modifier.padding(horizontal = 20.dp))
                    }
                }

                if (state.loggedIn) {
                    item(key = "playlists-header") {
                        Spacer(Modifier.height(20.dp))
                        SectionHeader(
                            title = "我的歌单",
                            subtitle = if (otherPlaylists.isEmpty()) {
                                "还没有歌单"
                            } else {
                                "${otherPlaylists.size} 个歌单"
                            },
                            actionLabel = "新建歌单",
                            onAction = onCreatePlaylistClick,
                            modifier = Modifier
                                .testTag("library-playlists")
                                .semantics { heading() },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    if (otherPlaylists.isEmpty()) {
                        item(key = "playlists-empty") {
                            EmptyState(
                                title = "还没有自建歌单",
                                message = "创建歌单，把喜欢的歌曲整理到一起",
                                actionLabel = "新建歌单",
                                onAction = onCreatePlaylistClick,
                                modifier = Modifier.testTag("library-playlists-empty"),
                            )
                        }
                    }
                    items(
                        otherPlaylists.chunked(playlistColumns),
                        key = { row -> "playlists-${row.first().id}" },
                    ) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { playlist ->
                                PlaylistCard(
                                    playlist = playlist,
                                    onClick = { onPlaylistClick(playlist.id) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("library-playlist"),
                                    showCreator = true,
                                )
                            }
                            repeat(playlistColumns - row.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (state.loggedIn) {
                item(key = "logout") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = {
                                haptics.tap()
                                showLogoutDialog = true
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("library-logout-button"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("退出登录", style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    if (state.createPlaylistVisible) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        GlassModalBottomSheet(
            onDismissRequest = { if (!state.creatingPlaylist) onDismissCreatePlaylist() },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
                    .testTag("create-playlist-dialog"),
            ) {
                Text(
                    text = "新建歌单",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { if (it.length <= 40) newPlaylistName = it },
                    label = { Text("歌单名称") },
                    singleLine = true,
                    enabled = !state.creatingPlaylist,
                    supportingText = {
                        Text("${newPlaylistName.trim().length}/40")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create-playlist-name"),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "隐私歌单",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "开启后仅自己可见",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = newPlaylistPrivate,
                        onCheckedChange = { newPlaylistPrivate = it },
                        enabled = !state.creatingPlaylist,
                        modifier = Modifier.testTag("create-playlist-private"),
                    )
                }
                val error = state.createPlaylistError
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("create-playlist-error"),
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
                            onDismissCreatePlaylist()
                        },
                        enabled = !state.creatingPlaylist,
                    ) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            haptics.confirm()
                            onCreatePlaylist(newPlaylistName.trim(), newPlaylistPrivate)
                        },
                        enabled = !state.creatingPlaylist && newPlaylistName.trim().isNotEmpty(),
                        modifier = Modifier.testTag("create-playlist-confirm"),
                    ) {
                        if (state.creatingPlaylist) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Text("创建")
                        }
                    }
                }
            }
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
            title = { Text("退出登录") },
            text = { Text("退出后需重新登录。") },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.confirm()
                        showLogoutDialog = false
                        onLogout()
                    },
                    modifier = Modifier.testTag("library-logout-confirm"),
                ) {
                    Text("退出登录")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.tap()
                    showLogoutDialog = false
                }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun RowScope.LibraryBarTitle() {
    Column(
        modifier = Modifier
            .weight(1f)
            .padding(start = 12.dp, end = 12.dp),
    ) {
        Text(
            text = "我的",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "账号、收藏与播放记录",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun QuickEntriesGroup(
    showLiked: Boolean,
    likedCount: Int?,
    favoritePlaylist: PlaylistSummary?,
    onLikedClick: () -> Unit,
    onHeartbeatClick: (() -> Unit)?,
    recentCount: Int,
    onRecentClick: () -> Unit,
    downloadCount: Int,
    onDownloadsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column {
            if (showLiked) {
                val likedSubtitle = when {
                    favoritePlaylist != null -> {
                        "${favoritePlaylist.trackCount} 首歌曲，${formatCount(favoritePlaylist.playCount)} 次播放"
                    }
                    likedCount != null && likedCount > 0 -> "$likedCount 首歌曲"
                    else -> "暂无歌曲"
                }
                QuickEntryRow(
                    title = "我喜欢的音乐",
                    subtitle = likedSubtitle,
                    onClick = {
                        haptics.tap()
                        onLikedClick()
                    },
                    leading = {
                        val coverUrl = favoritePlaylist?.coverUrl
                        if (!coverUrl.isNullOrBlank()) {
                            CoverArt(
                                imageUrl = coverUrl,
                                modifier = Modifier.size(48.dp),
                                shape = MaterialTheme.shapes.medium,
                                seed = favoritePlaylist.id.hashCode(),
                                contentDescription = null,
                                placeholderIcon = Icons.Rounded.Favorite,
                            )
                        } else {
                            EntryIconTile(Icons.Rounded.Favorite)
                        }
                    },
                    trailing = {
                        if (onHeartbeatClick != null) {
                            FilledTonalIconButton(
                                onClick = {
                                    haptics.confirm()
                                    onHeartbeatClick()
                                },
                                modifier = Modifier.testTag("library-heartbeat-button"),
                            ) {
                                HeartbeatModeIcon(
                                    contentDescription = "心动模式",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        } else {
                            QuickEntryChevron()
                        }
                    },
                    modifier = Modifier.testTag("library-liked-entry"),
                )
                QuickEntryDivider()
            }

            QuickEntryRow(
                title = "最近播放",
                subtitle = if (recentCount > 0) "$recentCount 首歌曲" else "暂无播放记录",
                onClick = {
                    haptics.tap()
                    onRecentClick()
                },
                leading = { EntryIconTile(Icons.Rounded.History) },
                trailing = { QuickEntryChevron() },
                modifier = Modifier.testTag("library-recent-entry"),
            )
            QuickEntryDivider()

            QuickEntryRow(
                title = "我的下载",
                subtitle = if (downloadCount > 0) "$downloadCount 首歌曲，可离线播放" else "暂无下载",
                onClick = {
                    haptics.tap()
                    onDownloadsClick()
                },
                leading = { EntryIconTile(Icons.Rounded.DownloadDone) },
                trailing = { QuickEntryChevron() },
                modifier = Modifier.testTag("library-downloads-entry"),
            )
        }
    }
}

@Composable
private fun EntryIconTile(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun QuickEntryRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun QuickEntryChevron() {
    Icon(
        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
    )
}

/** Divider aligned with the title's leading edge (16 dp inset + 48 dp icon + 16 dp gap). */
@Composable
private fun QuickEntryDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 80.dp),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------
@Preview(name = "我的 · 未登录 · 浅色", showBackground = true)
@Composable
private fun LibrarySignedOutPreviewLight() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        LibraryScreen(state = PreviewData.libraryAnonymous)
    }
}

@Preview(name = "我的 · 已登录 · 深色", showBackground = true)
@Composable
private fun LibrarySignedInPreviewDark() {
    NocturnTheme(themeMode = ThemeMode.Dark) {
        LibraryScreen(state = PreviewData.libraryLoggedIn.copy(themeMode = ThemeMode.Dark))
    }
}
