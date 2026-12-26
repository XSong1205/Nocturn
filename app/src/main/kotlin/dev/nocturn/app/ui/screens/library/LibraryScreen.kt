@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.library

import android.os.SystemClock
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.HeartbeatModeIcon
import dev.nocturn.app.ui.components.LikedCollectionCover
import dev.nocturn.app.ui.components.PlaylistCard
import dev.nocturn.app.ui.components.RecentCollectionCover
import dev.nocturn.app.ui.components.ScreenError
import dev.nocturn.app.ui.components.ScreenLoading
import dev.nocturn.app.ui.components.SectionHeader
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.pressScale
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.LibraryUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.util.formatCount

/**
 * "我的" tab: a single expressive scroll surface that adapts to the session.
 *
 * Signed out it is an invitation: big brand hero, an explicit "third-party client" disclosure and
 * the QR login button, followed by the recent plays entry. Signed in the hero becomes the profile card (avatar, nickname,
 * signature, stats), followed by the liked-songs entry, recent plays entry, the account's playlists and a
 * guarded logout action. Loading, error and retry reuse the shared components so every state looks
 * the same as the rest of the app.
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
    reselectFlow: kotlinx.coroutines.flow.Flow<Unit>? = null,
) {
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
            contentPadding = PaddingValues(top = topPadding + 4.dp, bottom = bottomContentPadding()),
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
                if (state.loggedIn && profile != null) {
                    item(key = "profile") {
                        SignedInHero(profile = profile, stats = state.stats)
                    }
                    item(key = "liked-entry") {
                        LikedSongsEntry(
                            likedCount = state.likedCount,
                            favoritePlaylist = favoritePlaylist,
                            onClick = {
                                if (favoritePlaylist != null) {
                                    onPlaylistClick(favoritePlaylist.id)
                                }
                                onDebouncedLikedClick()
                            },
                            onHeartbeatClick = favoritePlaylist?.let { fav ->
                                { onHeartbeatClick(fav) }
                            },
                        )
                    }
                } else {
                    item(key = "signed-out") { SignedOutHero(onLoginClick = onLoginClick) }
                }

                item(key = "recent-entry") {
                    RecentSongsEntry(
                        recentCount = state.recentSongs.size,
                        onClick = onDebouncedRecentClick,
                    )
                }

                item(key = "downloads-entry") {
                    DownloadsEntry(
                        downloadCount = downloadCount,
                        onClick = onDownloadsClick,
                    )
                }

                if (state.loggedIn && otherPlaylists.isNotEmpty()) {
                    item(key = "playlists-header") {
                        Spacer(Modifier.height(12.dp))
                        SectionHeader(
                            title = "我的歌单",
                            subtitle = "${otherPlaylists.size} 个歌单",
                            modifier = Modifier.testTag("library-playlists"),
                        )
                    }
                    items(
                        otherPlaylists.chunked(2),
                        key = { row -> "playlists-${row.first().id}" },
                    ) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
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
                            if (row.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (state.loggedIn) {
                item(key = "logout") {
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = {
                            haptics.tap()
                            showLogoutDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .height(52.dp)
                            .testTag("library-logout-button"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("退出登录")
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
            .padding(start = 16.dp, end = 16.dp),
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
private fun LikedSongsEntry(
    likedCount: Int?,
    favoritePlaylist: PlaylistSummary?,
    onClick: () -> Unit,
    onHeartbeatClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Surface(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .pressScale(0.97f)
            .testTag("library-liked-entry"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val coverUrl = favoritePlaylist?.coverUrl
            if (!coverUrl.isNullOrBlank()) {
                CoverArt(
                    imageUrl = coverUrl,
                    modifier = Modifier.size(56.dp),
                    shape = MaterialTheme.shapes.medium,
                    seed = favoritePlaylist.id.hashCode(),
                    contentDescription = "我喜欢的音乐",
                    placeholderIcon = Icons.Rounded.Favorite,
                )
            } else {
                LikedCollectionCover(size = 56.dp)
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "我喜欢的音乐",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(2.dp))
                val subtitle = when {
                    favoritePlaylist != null -> {
                        "${favoritePlaylist.trackCount} 首歌曲，${formatCount(favoritePlaylist.playCount)} 次播放"
                    }
                    likedCount != null && likedCount > 0 -> {
                        "$likedCount 首歌曲"
                    }
                    else -> "暂无歌曲"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onHeartbeatClick != null) {
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = {
                        haptics.confirm()
                        onHeartbeatClick()
                    },
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("library-heartbeat-button"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    shape = CircleShape,
                ) {
                    HeartbeatModeIcon(
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        compact = true,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "心动模式",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            } else {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RecentSongsEntry(
    recentCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Surface(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .pressScale(0.97f)
            .testTag("library-recent-entry"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecentCollectionCover(size = 56.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "最近播放",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (recentCount > 0) {
                        "$recentCount 首歌曲"
                    } else {
                        "暂无播放记录"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Library entry for the offline downloads page; the count reflects finished downloads only. */
@Composable
private fun DownloadsEntry(
    downloadCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Surface(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .pressScale(0.97f)
            .testTag("library-downloads-entry"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.DownloadDone,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "我的下载",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (downloadCount > 0) {
                        "$downloadCount 首歌曲，可离线播放"
                    } else {
                        "暂无下载"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
