@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.download.DownloadEntry
import dev.nocturn.app.data.download.DownloadState
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.ui.state.PlaylistPickerUiState
import dev.nocturn.app.ui.state.SongActionsUiState
import dev.nocturn.app.ui.theme.NocturnText
import dev.nocturn.app.ui.util.formatDuration
import dev.nocturn.app.ui.util.formatFileSize

/**
 * The shared "更多" bottom sheet for a single song.
 *
 * Hosted once by the app shell and opened from any track row or from the now-playing actions
 * sheet. The sheet itself only owns presentation: likes, add-to-playlist, downloads, artist and
 * album navigation are all reported through callbacks so no ViewModel is referenced here.
 *
 * @param state current song plus lazily loaded playlist and download snapshots.
 * @param onDismiss called when the sheet or its scrim is dismissed.
 * @param onToggleLike toggles the like state of the current song.
 * @param onRetryPlaylists reloads the account playlists after a failure.
 * @param onAddToPlaylist adds the current song to the chosen playlist.
 * @param onDownload starts a download for the current song.
 * @param onCancelDownload cancels an in-flight download for the current song.
 * @param onRemoveDownload removes a finished download for the current song.
 * @param onOpenArtist navigates to an artist page.
 * @param onOpenAlbum navigates to an album page.
 */
@Composable
fun SongActionsSheet(
    state: SongActionsUiState,
    onDismiss: () -> Unit,
    onToggleLike: (Song) -> Unit,
    onRetryPlaylists: () -> Unit,
    onAddToPlaylist: (song: Song, playlistId: Long) -> Unit,
    onDownload: (Song) -> Unit,
    onCancelDownload: (Song) -> Unit,
    onRemoveDownload: (Song) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onLoginRequested: () -> Unit = {},
    onRemoveFromPlaylist: (song: Song, playlistId: Long) -> Unit = { _, _ -> },
) {
    val song = state.song ?: return
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    GlassModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp)
                .testTag("song-actions-sheet"),
        ) {
            SongActionsHeader(song = song, download = state.download)
            SongActionList(
                state = state,
                onToggleLike = onToggleLike,
                onRetryPlaylists = onRetryPlaylists,
                onAddToPlaylist = onAddToPlaylist,
                onDownload = onDownload,
                onCancelDownload = onCancelDownload,
                onRemoveDownload = onRemoveDownload,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
                onLoginRequested = onLoginRequested,
                onRemoveFromPlaylist = onRemoveFromPlaylist,
            )
        }
    }
}

/**
 * Song action rows shared by [SongActionsSheet] and the now-playing "更多" sheet.
 *
 * Rows are ordered by intent: liking, playlist management, downloading, then navigation into
 * metadata. The playlist picker, song info dialog and artist chooser are internal secondary
 * surfaces owned by this list so both hosts get the full behavior without extra plumbing.
 */
@Composable
fun SongActionList(
    state: SongActionsUiState,
    onToggleLike: (Song) -> Unit,
    onRetryPlaylists: () -> Unit,
    onAddToPlaylist: (song: Song, playlistId: Long) -> Unit,
    onDownload: (Song) -> Unit,
    onCancelDownload: (Song) -> Unit,
    onRemoveDownload: (Song) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onLoginRequested: () -> Unit = {},
    onRemoveFromPlaylist: (song: Song, playlistId: Long) -> Unit = { _, _ -> },
) {
    val song = state.song ?: return
    var playlistPickerOpen by rememberSaveable(song.id) { mutableStateOf(false) }
    var infoDialogOpen by rememberSaveable(song.id) { mutableStateOf(false) }
    var artistChoiceOpen by rememberSaveable(song.id) { mutableStateOf(false) }
    var confirmRemoveDownload by rememberSaveable(song.id) { mutableStateOf(false) }
    val download = state.download
    val album = song.album

    Column(modifier = modifier.fillMaxWidth()) {
        // The shell snackbar sits below the sheet's modal window, so feedback is shown inline.
        state.actionMessage?.takeIf { state.visible }?.let { message -> ActionMessageBanner(message) }

        // 1. Like / unlike.
        SongActionRow(
            icon = if (state.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            title = if (state.liked) "取消收藏" else "收藏",
            subtitle = if (state.liked) {
                "从「我喜欢的音乐」移除"
            } else {
                "添加到「我喜欢的音乐」"
            },
            testTag = "song-action-like",
            iconContainerColor = if (state.liked) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            iconContentColor = if (state.liked) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            hapticEffect = { haptics -> haptics.toggle(on = !state.liked) },
            onClick = { onToggleLike(song) },
        )

        // 2. Add to one of the account playlists.
        SongActionRow(
            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
            title = "添加到歌单",
            subtitle = when {
                !state.loggedIn -> "登录后添加"
                state.playlistsLoading -> "正在加载歌单"
                state.playlistsError != null -> "加载失败，点击重试"
                else -> "选择一个歌单"
            },
            testTag = "song-action-playlist",
            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            onClick = {
                if (state.playlistsError != null) onRetryPlaylists() else playlistPickerOpen = true
            },
        )

        // 2b. Remove from the playlist this sheet was opened from (own editable playlists only).
        val sourcePlaylistId = state.sourcePlaylistId
        if (state.canRemoveFromSource && sourcePlaylistId != null) {
            val sourceName = state.sourcePlaylistName ?: "当前歌单"
            SongActionRow(
                icon = Icons.Rounded.RemoveCircleOutline,
                title = "从歌单移除",
                subtitle = "从「$sourceName」移除",
                testTag = "song-action-remove-from-playlist",
                iconContainerColor = MaterialTheme.colorScheme.errorContainer,
                iconContentColor = MaterialTheme.colorScheme.onErrorContainer,
                onClick = { onRemoveFromPlaylist(song, sourcePlaylistId) },
            )
        }

        // 3. Download lifecycle: start, cancel, or delete the local copy.
        SongActionRow(
            icon = when {
                download?.isActive == true -> Icons.Rounded.Downloading
                download?.isPlayable == true -> Icons.Rounded.DownloadDone
                else -> Icons.Rounded.Download
            },
            title = when {
                download?.isPlayable == true -> "已下载"
                download?.state == DownloadState.Failed -> "重新下载"
                else -> "下载"
            },
            subtitle = when {
                download?.isActive == true -> "${download.statusLabel}，点击取消"
                download?.isPlayable == true -> downloadSubtitle(download)
                download?.state == DownloadState.Failed -> download.statusLabel
                else -> "下载后可离线播放"
            },
            testTag = "song-action-download",
            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            progress = download?.takeIf { it.isActive }?.progress,
            onClick = {
                when {
                    download?.isActive == true -> onCancelDownload(song)
                    download?.isPlayable == true -> confirmRemoveDownload = true
                    else -> onDownload(song)
                }
            },
        )

        SheetGroupDivider()

        // 4. Song metadata.
        SongActionRow(
            icon = Icons.Rounded.Info,
            title = "歌曲信息",
            subtitle = "歌手、专辑与文件信息",
            testTag = "song-action-info",
            onClick = { infoDialogOpen = true },
        )

        // 5. Artist: jump straight when unambiguous, offer a chooser for features.
        SongActionRow(
            icon = Icons.Rounded.Person,
            title = "歌手",
            subtitle = song.artistText,
            testTag = "song-action-artist",
            enabled = song.artists.isNotEmpty(),
            showChevron = true,
            onClick = {
                val onlyArtist = song.artists.singleOrNull()
                if (onlyArtist != null) {
                    onOpenArtist(onlyArtist.id)
                } else {
                    artistChoiceOpen = true
                }
            },
        )

        // 6. Album navigation, disabled when the track has no album metadata.
        SongActionRow(
            icon = Icons.Rounded.Album,
            title = "查看专辑",
            subtitle = album?.name ?: "暂无专辑信息",
            testTag = "song-action-album",
            enabled = album != null,
            showChevron = true,
            onClick = { album?.let { onOpenAlbum(it.id) } },
        )
    }

    GlassSheetHost(Unit.takeIf { playlistPickerOpen }) {
        PlaylistPickerSheet(
            state = state,
            onDismiss = { playlistPickerOpen = false },
            onRetry = onRetryPlaylists,
            onPick = { playlistId ->
                playlistPickerOpen = false
                onAddToPlaylist(song, playlistId)
            },
            onLoginRequested = {
                playlistPickerOpen = false
                onLoginRequested()
            },
        )
    }
    if (infoDialogOpen) {
        SongInfoDialog(
            state = state,
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
            onDismiss = { infoDialogOpen = false },
        )
    }
    if (artistChoiceOpen) {
        ArtistChoiceDialog(
            song = song,
            onDismiss = { artistChoiceOpen = false },
            onSelectArtist = { artistId ->
                artistChoiceOpen = false
                onOpenArtist(artistId)
            },
        )
    }
    if (confirmRemoveDownload) {
        val dialogBlur = rememberDialogBlur()
        AlertDialog(
            onDismissRequest = { dialogBlur.close { confirmRemoveDownload = false } },
            containerColor = glassDialogContainerColor(),
            title = { Text("删除本地下载") },
            text = {
                dialogBlur.Apply()
                Text("删除后需要重新下载才能离线播放。")
            },
            confirmButton = {
                TextButton(onClick = {
                    dialogBlur.close {
                        confirmRemoveDownload = false
                        onRemoveDownload(song)
                    }
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { dialogBlur.close { confirmRemoveDownload = false } }) { Text("取消") }
            },
        )
    }
}

/** Cover, title and "artist · album" identity line above the action rows. */
@Composable
private fun SongActionsHeader(song: Song, download: DownloadEntry?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            imageUrl = song.cover,
            modifier = Modifier.size(64.dp),
            shape = MaterialTheme.shapes.medium,
            seed = song.id.hashCode(),
            contentDescription = null,
            placeholderIcon = Icons.Rounded.MusicNote,
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = song.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (song.isVipOnly) {
                    Spacer(Modifier.width(6.dp))
                    VipTag()
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = song.album?.name
                    ?.takeIf { albumName -> albumName != song.artistText }
                    ?.let { albumName -> "${song.artistText} · $albumName" }
                    ?: song.artistText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetaChip(text = formatDuration(song.durationMs))
                download?.takeIf { it.isPlayable }?.let { entry ->
                    MetaChip(
                        text = entry.quality?.displayName() ?: "已下载",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                if (song.isUnplayable) {
                    MetaChip(
                        text = "版权受限",
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

/** Hairline between the primary action group and the browse group. */
@Composable
private fun SheetGroupDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    )
}

/** Quality and file size for a finished local copy; the title already says it is downloaded. */
private fun downloadSubtitle(entry: DownloadEntry): String = buildString {
    entry.quality?.let { quality -> append(quality.displayName()).append("，") }
    if (entry.sizeBytes > 0L) append(formatFileSize(entry.sizeBytes)).append("，")
    append("点击删除")
}

/** Inline feedback line shown instead of the shell snackbar, which a modal sheet would cover. */
@Composable
private fun ActionMessageBanner(message: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .testTag("song-action-message"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
    Spacer(Modifier.height(4.dp))
}

/**
 * One action row: tonal circular leading icon, title, supporting subtitle and an optional chevron
 * marking a navigation action. All rows keep the 48 dp minimum interactive size through [ListItem].
 */
@Composable
private fun SongActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showChevron: Boolean = false,
    iconContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    iconContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    progress: Float? = null,
    hapticEffect: (NocturnHaptics) -> Unit = { haptics -> haptics.tap() },
) {
    val haptics = rememberHaptics()
    ListItem(
        onClick = {
            hapticEffect(haptics)
            onClick()
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .testTag(testTag),
        enabled = enabled,
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = iconContainerColor,
                contentColor = iconContentColor,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        },
        trailingContent = if (showChevron) {
            {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            null
        },
        supportingContent = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        color = MaterialTheme.colorScheme.tertiary,
                        trackColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f),
                    )
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Playlist chooser opened from the "添加到歌单" row. */
@Composable
internal fun PlaylistPickerSheet(
    state: SongActionsUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onPick: (Long) -> Unit,
    onLoginRequested: () -> Unit = {},
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    GlassModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp)
                .testTag("playlist-picker-sheet"),
        ) {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp)) {
                Text(
                    text = "添加到歌单",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (state.playlists.isEmpty()) {
                        "选择一个歌单"
                    } else {
                        "共 ${state.playlists.size} 个歌单"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            when {
                state.playlistsLoading -> ScreenLoading(label = "正在加载歌单")
                state.playlistsError != null -> EmptyState(
                    title = "加载失败",
                    message = state.playlistsError.orEmpty(),
                    actionLabel = "重试",
                    onAction = onRetry,
                )
                state.playlists.isEmpty() -> EmptyState(
                    title = if (state.loggedIn) "还没有自建歌单" else "需要先登录",
                    message = if (state.loggedIn) {
                        "先在「我的音乐」中创建歌单"
                    } else {
                        "登录后即可把歌曲添加到歌单"
                    },
                    actionLabel = if (state.loggedIn) null else "去登录",
                    onAction = if (state.loggedIn) null else onLoginRequested,
                )
                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    items(state.playlists, key = { it.id }) { playlist ->
                        PlaylistPickerRow(
                            playlist = playlist,
                            onClick = { onPick(playlist.id) },
                        )
                    }
                }
            }
        }
    }
}

/** Batch target chooser opened from playlist multi-select. */
@Composable
internal fun PlaylistBatchPickerSheet(
    state: PlaylistPickerUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onPick: (Long) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val visiblePlaylists = state.playlists.filter { it.id != state.excludedPlaylistId }
    GlassModalBottomSheet(
        onDismissRequest = { if (!state.submitting) onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp)
                .testTag("playlist-batch-picker-sheet"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (visiblePlaylists.isEmpty()) "选择一个歌单" else "共 ${visiblePlaylists.size} 个歌单",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val error = state.error
            if (error != null && visiblePlaylists.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .testTag("playlist-picker-error"),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            when {
                state.loading -> ScreenLoading(label = "正在加载歌单")
                error != null && visiblePlaylists.isEmpty() -> EmptyState(
                    title = "加载失败",
                    message = error,
                    actionLabel = "重试",
                    onAction = onRetry,
                )
                visiblePlaylists.isEmpty() -> EmptyState(
                    title = "没有其他歌单",
                    message = "当前账号没有可添加的其他歌单",
                )
                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    items(visiblePlaylists, key = { it.id }) { playlist ->
                        PlaylistPickerRow(
                            playlist = playlist,
                            enabled = !state.submitting,
                            onClick = { onPick(playlist.id) },
                        )
                    }
                }
            }
        }
    }
}

/** Single selectable playlist row inside the picker. */
@Composable
private fun PlaylistPickerRow(
    playlist: PlaylistSummary,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    ListItem(
        onClick = {
            haptics.tap()
            onClick()
        },
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playlist-picker-${playlist.id}"),
        leadingContent = {
            CoverArt(
                imageUrl = playlist.coverUrl,
                modifier = Modifier.size(40.dp),
                shape = MaterialTheme.shapes.small,
                seed = playlist.id.hashCode(),
                contentDescription = null,
                placeholderIcon = Icons.AutoMirrored.Rounded.QueueMusic,
            )
        },
        supportingContent = {
            Text(
                text = "${playlist.trackCount} 首歌曲",
                style = MaterialTheme.typography.bodySmall,
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) {
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Read-only metadata dialog opened from the "歌曲信息" row. */
@Composable
internal fun SongInfoDialog(
    state: SongActionsUiState,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val song = state.song ?: return
    val album = song.album
    val downloaded = state.download
    val dialogBlur = rememberDialogBlur()
    AlertDialog(
        onDismissRequest = { dialogBlur.close(onDismiss) },
        modifier = Modifier.testTag("song-info-dialog"),
        containerColor = glassDialogContainerColor(),
        title = {
            Text(
                text = "歌曲信息",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            dialogBlur.Apply()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                InfoRow(label = "歌曲名", value = song.name)
                if (song.artists.isEmpty()) {
                    InfoRow(label = "歌手", value = "未知歌手")
                } else {
                    song.artists.forEachIndexed { index, artist ->
                        InfoRow(
                            label = if (index == 0) "歌手" else "",
                            value = artist.name,
                            onClick = { dialogBlur.close { onOpenArtist(artist.id) } },
                        )
                    }
                }
                if (album != null) {
                    InfoRow(
                        label = "专辑",
                        value = album.name,
                        onClick = { dialogBlur.close { onOpenAlbum(album.id) } },
                    )
                } else {
                    InfoRow(label = "专辑", value = "暂无专辑信息")
                }
                InfoRow(
                    label = "时长",
                    value = formatDuration(song.durationMs),
                    valueStyle = NocturnText.numeric,
                )
                InfoRow(
                    label = "歌曲 ID",
                    value = song.id.toString(),
                    valueStyle = NocturnText.numeric,
                )
                if (song.isVipOnly) {
                    InfoNotice(
                        label = "VIP 专属",
                        message = "完整播放需要 VIP 会员",
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                if (song.isUnplayable) {
                    InfoNotice(
                        label = "版权受限",
                        message = "因版权限制，这首歌暂时无法播放",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (downloaded != null) {
                    InfoRow(label = "下载状态", value = downloaded.statusLabel)
                    downloaded.quality?.let { quality ->
                        InfoRow(label = "下载音质", value = quality.displayName())
                    }
                    if (downloaded.sizeBytes > 0L) {
                        InfoRow(label = "文件大小", value = formatFileSize(downloaded.sizeBytes))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { dialogBlur.close(onDismiss) }) { Text("完成") }
        },
    )
}

/** Label/value line used by [SongInfoDialog]; navigation values append a chevron. */
@Composable
private fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    valueStyle: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button) {
                        haptics.tap()
                        onClick()
                    }
                } else {
                    Modifier
                },
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(68.dp),
        )
        Text(
            text = value,
            style = valueStyle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** Short entitlement or playback warning line inside [SongInfoDialog]. */
@Composable
private fun InfoNotice(
    label: String,
    message: String,
    color: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmallEmphasized,
            color = color,
            modifier = Modifier.width(68.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = color,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Artist chooser for songs with more than one credited artist. */
@Composable
internal fun ArtistChoiceDialog(
    song: Song,
    onDismiss: () -> Unit,
    onSelectArtist: (Long) -> Unit,
) {
    val haptics = rememberHaptics()
    val dialogBlur = rememberDialogBlur()
    AlertDialog(
        onDismissRequest = { dialogBlur.close(onDismiss) },
        containerColor = glassDialogContainerColor(),
        title = {
            Text(
                text = "选择歌手",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            dialogBlur.Apply()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                song.artists.forEach { artist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("artist-choice-${artist.id}")
                            .clickable(role = Role.Button) {
                                haptics.tap()
                                dialogBlur.close { onSelectArtist(artist.id) }
                            }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { dialogBlur.close(onDismiss) }) { Text("取消") }
        },
    )
}
