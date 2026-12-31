@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.download.DownloadEntry
import dev.nocturn.app.data.download.DownloadState
import dev.nocturn.app.data.download.DownloadStorageLocation
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.components.BarBackButton
import dev.nocturn.app.ui.components.BarTitle
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.EmptyState
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.LargeTitle
import dev.nocturn.app.ui.components.MetaChip
import dev.nocturn.app.ui.components.SongRow
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.theme.NocturnText
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.util.formatDuration
import dev.nocturn.app.ui.util.formatFileSize
import dev.nocturn.localapi.client.AudioQuality

/**
 * Offline downloads library ("我的下载").
 *
 * One calm scroll surface orders the life cycle by urgency: in-flight downloads (queued or
 * downloading) come first with inline progress and a cancel action, failed entries follow with
 * retry/delete recovery, and completed tracks reuse the shared [SongRow] with a quality chip,
 * duration and delete action. A storage card above the list shows where new payloads are written
 * (the app-private directory or a user-picked folder) and opens the system folder picker; the
 * header summarises the completed library by track count and disk usage and offers "全部播放"
 * only when there is something to play. Every action is delegated to the caller so the screen
 * stays a pure function of [entries], [storage] and [nowPlayingSongId].
 */
@Composable
fun DownloadsScreen(
    entries: List<DownloadEntry>,
    modifier: Modifier = Modifier,
    storage: DownloadStorageLocation = DownloadStorageLocation(),
    nowPlayingSongId: Long? = null,
    onBack: () -> Unit = {},
    onPlayAll: () -> Unit = {},
    onSongClick: (Song) -> Unit = {},
    onDeleteClick: (Song) -> Unit = {},
    onCancelClick: (Song) -> Unit = {},
    onRetryClick: (Song) -> Unit = {},
    onChooseLocation: () -> Unit = {},
    onResetLocation: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    val collapsed by listState.scrolledPast(200)
    val inFlight = entries.filter { it.isActive }
    val failed = entries.filter { it.state == DownloadState.Failed }
    val completed = entries.filter { it.state == DownloadState.Completed }
    val completedBytes = completed.sumOf { it.sizeBytes }
    GlassScaffold(
        modifier = modifier,
        topBar = {
            GlassTopBar(scrolled = collapsed) {
                BarBackButton(onBack = onBack, testTag = "downloads-back")
                // The empty page has no hero title, so the bar carries the page name permanently.
                BarTitle(text = "我的下载", visible = entries.isEmpty() || collapsed)
            }
        },
    ) { topPadding ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .testTag("downloads-screen"),
                contentPadding = PaddingValues(
                    top = topPadding,
                    bottom = bottomContentPadding(32.dp),
                ),
            ) {
                if (entries.isEmpty()) {
                    item(key = "downloads-storage") {
                        StorageLocationCard(
                            storage = storage,
                            onChooseLocation = onChooseLocation,
                            onResetLocation = onResetLocation,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .padding(top = 12.dp, bottom = 8.dp),
                        )
                    }
                    item(key = "downloads-empty") {
                        EmptyState(
                            title = "还没有下载的歌曲",
                            message = "在歌曲菜单中选择「下载」即可离线收听",
                            modifier = Modifier.testTag("downloads-empty"),
                        )
                    }
                } else {
                    item(key = "downloads-header") {
                        DownloadsHeader(
                            completedCount = completed.size,
                            totalBytes = completedBytes,
                            onPlayAll = onPlayAll,
                        )
                    }
                    item(key = "downloads-storage") {
                        StorageLocationCard(
                            storage = storage,
                            onChooseLocation = onChooseLocation,
                            onResetLocation = onResetLocation,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .padding(bottom = 4.dp),
                        )
                    }
                    if (inFlight.isNotEmpty()) {
                        item(key = "downloads-active-header") {
                            DownloadSectionHeader(title = "正在下载", count = inFlight.size)
                        }
                        items(items = inFlight, key = { "active-${it.song.id}" }) { entry ->
                            ActiveDownloadRow(entry = entry, onCancelClick = onCancelClick)
                        }
                    }
                    if (failed.isNotEmpty()) {
                        item(key = "downloads-failed-header") {
                            DownloadSectionHeader(title = "下载失败", count = failed.size)
                        }
                        items(items = failed, key = { "failed-${it.song.id}" }) { entry ->
                            FailedDownloadRow(
                                entry = entry,
                                onDeleteClick = onDeleteClick,
                                onRetryClick = onRetryClick,
                            )
                        }
                    }
                    if (completed.isNotEmpty()) {
                        item(key = "downloads-completed-header") {
                            DownloadSectionHeader(title = "已完成", count = completed.size)
                        }
                        items(items = completed, key = { "completed-${it.song.id}" }) { entry ->
                            CompletedDownloadRow(
                                entry = entry,
                                nowPlayingSongId = nowPlayingSongId,
                                onSongClick = onSongClick,
                                onDeleteClick = onDeleteClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Large title, count/disk summary and the "全部播放" action. */
@Composable
private fun DownloadsHeader(
    completedCount: Int,
    totalBytes: Long,
    onPlayAll: () -> Unit,
) {
    val isWide = LocalWindowWidthClass.current.isAtLeastMedium
    Column(modifier = Modifier.fillMaxWidth()) {
        LargeTitle(
            text = "我的下载",
            subtitle = "$completedCount 首歌曲，共 ${formatFileSize(totalBytes)}",
        )
        PlayAllButton(
            enabled = completedCount > 0,
            onClick = onPlayAll,
            modifier = if (isWide) {
                Modifier
                    .padding(horizontal = 20.dp)
                    .testTag("downloads-play-all")
            } else {
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("downloads-play-all")
            },
        )
        Spacer(Modifier.height(12.dp))
    }
}

/** Shows the active payload folder and lets the user pick a different SAF tree or restore default. */
@Composable
private fun StorageLocationCard(
    storage: DownloadStorageLocation,
    onChooseLocation: () -> Unit,
    onResetLocation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.testTag("downloads-storage-card"),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "保存位置",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = storage.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = storage.path,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(4.dp))
                TextButton(
                    onClick = {
                        haptics.tap()
                        onChooseLocation()
                    },
                    modifier = Modifier.testTag("downloads-change-location"),
                ) {
                    Text(if (storage.isCustom) "更改" else "选择")
                }
            }
            if (storage.isCustom) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 30.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "新下载将保存到所选文件夹",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            haptics.tap()
                            onResetLocation()
                        },
                        modifier = Modifier.testTag("downloads-reset-location"),
                    ) {
                        Text("恢复默认")
                    }
                }
            }
        }
    }
}

/** Small grouped heading between the in-flight, failed and completed sections. */
@Composable
private fun DownloadSectionHeader(title: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(8.dp))
        MetaChip(text = "$count 首")
    }
}

/** Secondary action that queues the whole completed library for offline playback. */
@Composable
private fun PlayAllButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    FilledTonalButton(
        onClick = {
            haptics.confirm()
            onClick()
        },
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("全部播放")
    }
}

/** Completed track: shared [SongRow] plus quality chip, duration text and delete action. */
@Composable
private fun CompletedDownloadRow(
    entry: DownloadEntry,
    nowPlayingSongId: Long?,
    onSongClick: (Song) -> Unit,
    onDeleteClick: (Song) -> Unit,
) {
    val haptics = rememberHaptics()
    SongRow(
        song = entry.song,
        onClick = { onSongClick(entry.song) },
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .testTag("download-song-${entry.song.id}"),
        isPlaying = entry.song.id == nowPlayingSongId,
        showDuration = false,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                entry.quality?.let { quality ->
                    MetaChip(text = quality.displayName())
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = formatDuration(entry.song.durationMs),
                    style = NocturnText.numeric,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                IconButton(
                    onClick = {
                        haptics.tap()
                        onDeleteClick(entry.song)
                    },
                    modifier = Modifier.testTag("download-delete-${entry.song.id}"),
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "删除下载",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

/** Queued/downloading track with inline progress, transfer size and a cancel action. */
@Composable
private fun ActiveDownloadRow(
    entry: DownloadEntry,
    onCancelClick: (Song) -> Unit,
) {
    val haptics = rememberHaptics()
    val sizeDetail = when {
        entry.totalBytes > 0L ->
            "${formatFileSize(entry.sizeBytes)} / ${formatFileSize(entry.totalBytes)}"
        entry.sizeBytes > 0L -> formatFileSize(entry.sizeBytes)
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag("download-active-${entry.song.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            imageUrl = entry.song.cover,
            modifier = Modifier.size(48.dp),
            shape = MaterialTheme.shapes.small,
            seed = entry.song.id.hashCode(),
            contentDescription = null,
            placeholderIcon = Icons.Rounded.MusicNote,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.song.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = entry.statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sizeDetail != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = sizeDetail,
                        style = NocturnText.numeric,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            if (entry.state == DownloadState.Queued) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 4.dp),
                )
            } else {
                LinearProgressIndicator(
                    progress = { entry.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 4.dp),
                )
            }
        }
        IconButton(
            onClick = {
                haptics.tap()
                onCancelClick(entry.song)
            },
            modifier = Modifier.testTag("download-cancel-${entry.song.id}"),
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "取消下载")
        }
    }
}

/** Failed track with an error label and retry/delete recovery actions. */
@Composable
private fun FailedDownloadRow(
    entry: DownloadEntry,
    onDeleteClick: (Song) -> Unit,
    onRetryClick: (Song) -> Unit,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag("download-failed-${entry.song.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            imageUrl = entry.song.cover,
            modifier = Modifier.size(48.dp),
            shape = MaterialTheme.shapes.small,
            seed = entry.song.id.hashCode(),
            contentDescription = null,
            placeholderIcon = Icons.Rounded.MusicNote,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.song.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = entry.statusLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(
            onClick = {
                haptics.tap()
                onRetryClick(entry.song)
            },
            modifier = Modifier.testTag("download-retry-${entry.song.id}"),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = "重新下载")
        }
        IconButton(
            onClick = {
                haptics.tap()
                onDeleteClick(entry.song)
            },
            modifier = Modifier.testTag("download-delete-${entry.song.id}"),
        ) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "删除下载",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

private fun previewSong(id: Long, name: String, durationMs: Long = 225_000): Song = Song(
    id = id,
    name = name,
    artists = listOf(ArtistRef(id = id + 1, name = "预览歌手")),
    album = AlbumRef(id = id + 2, name = "预览专辑", coverUrl = null),
    durationMs = durationMs,
    coverUrl = null,
)

private fun previewDownloads(): List<DownloadEntry> = listOf(
    DownloadEntry(
        song = previewSong(9_000_001, "正在下载的歌"),
        state = DownloadState.Downloading,
        progress = 0.42f,
        sizeBytes = 3_500_000,
        totalBytes = 8_388_608,
    ),
    DownloadEntry(
        song = previewSong(9_000_002, "等待下载的歌"),
        quality = AudioQuality.Lossless,
        state = DownloadState.Queued,
    ),
    DownloadEntry(
        song = previewSong(9_000_003, "下载失败的歌"),
        state = DownloadState.Failed,
        error = "网络中断",
    ),
    DownloadEntry(
        song = previewSong(9_000_004, "已下载的歌"),
        quality = AudioQuality.Exhigh,
        filePath = "downloads/9000004.flac",
        sizeBytes = 8_388_608,
        createdAt = 1_700_000_000_000,
        state = DownloadState.Completed,
    ),
)

@Preview(name = "我的下载 · 深色", showBackground = true)
@Composable
private fun DownloadsPreviewDark() {
    NocturnTheme(themeMode = ThemeMode.Dark) {
        DownloadsScreen(entries = previewDownloads())
    }
}

@Preview(name = "我的下载 · 自选文件夹 · 浅色", showBackground = true)
@Composable
private fun DownloadsCustomStoragePreviewLight() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        DownloadsScreen(
            entries = previewDownloads(),
            storage = DownloadStorageLocation(
                treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FNocturn",
                name = "Nocturn",
                path = "内部存储/Music/Nocturn",
            ),
        )
    }
}

@Preview(name = "我的下载 · 空 · 浅色", showBackground = true)
@Composable
private fun DownloadsEmptyPreviewLight() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        DownloadsScreen(entries = emptyList())
    }
}
