@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.download.DownloadEntry
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.data.model.selectableQualities
import dev.nocturn.app.ui.components.ArtistChoiceDialog
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.GlassModalBottomSheet
import dev.nocturn.app.ui.components.GlassSheetHost
import dev.nocturn.app.ui.components.PlaylistPickerSheet
import dev.nocturn.app.ui.components.SongInfoDialog
import dev.nocturn.app.ui.components.VipTag
import dev.nocturn.app.ui.components.glassDialogContainerColor
import dev.nocturn.app.ui.components.rememberDialogBlur
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.state.SongActionsUiState
import dev.nocturn.app.ui.util.formatCountdown
import dev.nocturn.localapi.client.AudioQuality
import kotlin.math.abs

/** Playback speeds offered by the now-playing menu, in ascending order with their labels. */
private val PlaybackSpeedOptions = listOf(
    0.5f to "0.5×",
    0.75f to "0.75×",
    1f to "1.0×",
    1.25f to "1.25×",
    1.5f to "1.5×",
    2f to "2.0×",
)

/** Sleep timer durations offered by the now-playing menu. */
private val SleepTimerMinutes = listOf(15, 30, 60, 90)

/**
 * The now-playing "更多" sheet.
 *
 * Follows the information architecture of mature music apps: the current track's identity and a
 * primary like action at the top, a row of quick song actions, then calm grouped rows for metadata
 * and playback settings that expand in place. The shared song sheet opened from list rows stays
 * untouched; this screen only owns the now-playing surface.
 */
@Composable
fun PlayerMoreSheet(
    state: PlayerUiState,
    songActions: SongActionsUiState,
    onDismiss: () -> Unit,
    onSetQuality: (AudioQuality?) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onStartSleepTimerEndOfTrack: () -> Unit,
    onCancelSleepTimer: () -> Unit,
    onOpenMiPlay: () -> Unit,
    onToggleLike: (Song) -> Unit,
    onRetryPlaylists: () -> Unit,
    onAddToPlaylist: (song: Song, playlistId: Long) -> Unit,
    onDownload: (Song) -> Unit,
    onCancelDownload: (Song) -> Unit,
    onRemoveDownload: (Song) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onLoginRequested: () -> Unit = {},
    message: String? = null,
    modifier: Modifier = Modifier,
) {
    val song = state.song ?: return
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var qualityExpanded by rememberSaveable { mutableStateOf(false) }
    var speedExpanded by rememberSaveable { mutableStateOf(false) }
    var sleepExpanded by rememberSaveable { mutableStateOf(false) }
    var playlistPickerOpen by rememberSaveable(song.id) { mutableStateOf(false) }
    var infoDialogOpen by rememberSaveable(song.id) { mutableStateOf(false) }
    var artistChoiceOpen by rememberSaveable(song.id) { mutableStateOf(false) }
    var confirmRemoveDownload by rememberSaveable(song.id) { mutableStateOf(false) }
    val download = songActions.download

    GlassModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player-more-sheet"),
        ) {
            TrackHeader(
                song = song,
                liked = state.liked,
                onToggleLike = { onToggleLike(song) },
            )
            message?.let { text ->
                InlineMessage(text = text)
            }
            QuickActions(
                song = song,
                download = download,
                onAddToPlaylist = { playlistPickerOpen = true },
                onDownload = {
                    when {
                        download?.isActive == true -> onCancelDownload(song)
                        download?.isPlayable == true -> confirmRemoveDownload = true
                        else -> onDownload(song)
                    }
                },
                onSongInfo = { infoDialogOpen = true },
                onArtist = {
                    val onlyArtist = song.artists.singleOrNull()
                    if (onlyArtist != null) onOpenArtist(onlyArtist.id) else artistChoiceOpen = true
                },
                onAlbum = { song.album?.let { onOpenAlbum(it.id) } },
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .testTag("player-more-list"),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item(key = "quality") {
                    QualitySection(
                        state = state,
                        expanded = qualityExpanded,
                        onToggleExpanded = { qualityExpanded = !qualityExpanded },
                        onSetQuality = onSetQuality,
                    )
                }
                item(key = "speed") {
                    SettingRow(
                        icon = Icons.Rounded.Speed,
                        label = "倍速播放",
                        value = formatSpeed(state.playbackSpeed),
                        expanded = speedExpanded,
                        testTag = "player-more-speed",
                        onClick = { speedExpanded = !speedExpanded },
                    )
                    AnimatedVisibility(visible = speedExpanded) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PlaybackSpeedOptions.forEach { (speed, label) ->
                                ChoiceChip(
                                    label = label,
                                    selected = abs(state.playbackSpeed - speed) < 0.01f,
                                    testTag = "player-more-speed-$label",
                                    onClick = { onSetSpeed(speed) },
                                )
                            }
                        }
                    }
                }
                item(key = "sleep") {
                    SettingRow(
                        icon = Icons.Rounded.Timer,
                        label = "定时播放",
                        value = sleepTimerValue(state),
                        expanded = sleepExpanded,
                        testTag = "player-more-sleep",
                        onClick = { sleepExpanded = !sleepExpanded },
                    )
                    AnimatedVisibility(visible = sleepExpanded) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ChoiceChip(
                                    label = "关闭",
                                    selected = !state.sleepTimerActive,
                                    testTag = "player-more-sleep-off",
                                    onClick = onCancelSleepTimer,
                                )
                                SleepTimerMinutes.forEach { minutes ->
                                    ChoiceChip(
                                        label = "$minutes 分钟",
                                        selected = false,
                                        testTag = "player-more-sleep-$minutes",
                                        onClick = { onStartSleepTimer(minutes) },
                                    )
                                }
                                ChoiceChip(
                                    label = "播完当前歌曲",
                                    selected = state.sleepTimerEndOfTrack,
                                    testTag = "player-more-sleep-end-track",
                                    onClick = onStartSleepTimerEndOfTrack,
                                )
                            }
                            if (state.sleepTimerRemainingMs > 0L) {
                                Text(
                                    text = "剩余 ${formatCountdown(state.sleepTimerRemainingMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                )
                            }
                            if (state.sleepTimerEndOfTrack) {
                                Text(
                                    text = "将在当前歌曲播完后暂停",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
                item(key = "miplays") {
                    MiPlayRow(state = state, onOpenMiPlay = onOpenMiPlay)
                }
            }
        }
    }

    GlassSheetHost(Unit.takeIf { playlistPickerOpen }) {
        PlaylistPickerSheet(
            state = songActions.copy(visible = true),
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
            state = songActions.copy(visible = true, song = song),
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
                Text("将删除《${song.name}》已下载的音频文件，之后需要重新下载才能离线播放。")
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

/** Cover, title (with VIP mark), artist and the primary like pill. */
@Composable
private fun TrackHeader(
    song: Song,
    liked: Boolean,
    onToggleLike: () -> Unit,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            imageUrl = song.cover,
            modifier = Modifier.size(56.dp),
            shape = MaterialTheme.shapes.small,
            seed = song.id.hashCode(),
            contentDescription = null,
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = song.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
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
                text = song.artistText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        OutlinedButton(
            onClick = {
                haptics.toggle(on = !liked)
                onToggleLike()
            },
            shape = CircleShape,
            modifier = Modifier.testTag("player-more-like"),
        ) {
            Icon(
                imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(if (liked) "已收藏" else "收藏")
        }
    }
}

/** Inline feedback line; the shell snackbar sits below this sheet's modal window. */
@Composable
private fun InlineMessage(text: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .testTag("player-more-message"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/** Primary song actions in one row: download, playlist, info, artist and album. */
@Composable
private fun QuickActions(
    song: Song,
    download: DownloadEntry?,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onSongInfo: () -> Unit,
    onArtist: () -> Unit,
    onAlbum: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        QuickAction(
            icon = when {
                download?.isActive == true -> Icons.Rounded.Downloading
                download?.isPlayable == true -> Icons.Rounded.DownloadDone
                else -> Icons.Rounded.Download
            },
            label = when {
                download?.isActive == true -> "取消下载"
                download?.isPlayable == true -> "已下载"
                else -> "下载"
            },
            testTag = "player-more-action-download",
            active = download?.isPlayable == true,
            onClick = onDownload,
        )
        QuickAction(
            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
            label = "添加到歌单",
            testTag = "player-more-action-playlist",
            onClick = onAddToPlaylist,
        )
        QuickAction(
            icon = Icons.Rounded.Info,
            label = "歌曲信息",
            testTag = "player-more-action-info",
            onClick = onSongInfo,
        )
        QuickAction(
            icon = Icons.Rounded.Person,
            label = "歌手",
            testTag = "player-more-action-artist",
            onClick = onArtist,
        )
        QuickAction(
            icon = Icons.Rounded.Album,
            label = "专辑",
            testTag = "player-more-action-album",
            enabled = song.album != null,
            onClick = onAlbum,
        )
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    active: Boolean = false,
) {
    val haptics = rememberHaptics()
    Column(
        modifier = Modifier.widthIn(min = 52.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconButton(
            onClick = {
                haptics.tap()
                onClick()
            },
            enabled = enabled,
            modifier = Modifier.size(48.dp).testTag(testTag),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    active -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Expandable playback setting row with its current value. */
@Composable
private fun SettingRow(
    icon: ImageVector,
    label: String,
    value: String,
    expanded: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) {
                haptics.step()
                onClick()
            }
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = "$label：",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (expanded) "收起$label" else "展开$label",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Stream quality row that expands into a single-select list of quality options. */
@Composable
private fun QualitySection(
    state: PlayerUiState,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSetQuality: (AudioQuality?) -> Unit,
) {
    val overrideName = state.qualityOverride?.displayName()
    val value = when {
        // A downloaded track plays from disk: the network profile or a manual pick does not apply.
        state.qualityLabel == "已下载" -> "本地文件"
        overrideName == null -> state.qualityLabel
        overrideName == state.qualityLabel -> "${state.qualityLabel} · 手动"
        else -> "${state.qualityLabel} · ${overrideName} · 手动"
    }
    SettingRow(
        icon = Icons.Rounded.GraphicEq,
        label = "音质",
        value = value,
        expanded = expanded,
        testTag = "player-more-quality",
        onClick = onToggleExpanded,
    )
    AnimatedVisibility(visible = expanded) {
        Column(modifier = Modifier.fillMaxWidth().selectableGroup()) {
            QualityOptionRow(
                label = "跟随网络设置",
                selected = state.qualityOverride == null,
                testTag = "player-more-quality-follow",
                onClick = { onSetQuality(null) },
            )
            selectableQualities.forEach { quality ->
                QualityOptionRow(
                    label = quality.displayName(),
                    selected = state.qualityOverride == quality,
                    testTag = "player-more-quality-${quality.name}",
                    onClick = { onSetQuality(quality) },
                )
            }
        }
    }
}

/** Radio row inside the expanded quality list. */
@Composable
private fun QualityOptionRow(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = {
                    haptics.step()
                    onClick()
                },
            )
            .heightIn(min = 48.dp)
            .padding(start = 32.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 小米妙播 casting entry, enabled only when the ROM exposes the service. */
@Composable
private fun MiPlayRow(
    state: PlayerUiState,
    onOpenMiPlay: () -> Unit,
) {
    val haptics = rememberHaptics()
    Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            onClick = {
                haptics.tap()
                onOpenMiPlay()
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player-more-miplays"),
            enabled = state.miPlaySupported,
            leadingContent = {
                Icon(
                    imageVector = Icons.Rounded.Cast,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            },
            supportingContent = {
                Text(
                    text = when {
                        !state.miPlaySupported -> "当前设备不支持，可在系统控制中心尝试投射"
                        state.miPlayCasting -> "正在投射到其他设备"
                        else -> "投射到小米音箱 / 电视，需搭载小米澎湃 OS 的设备"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingContent = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Text(
                text = "小米妙播",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Thin divider between logical groups inside the sheet. */
@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** Compact chip used by the speed and sleep-timer groups. */
@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    FilterChip(
        selected = selected,
        onClick = {
            haptics.step()
            onClick()
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
            )
        },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
        modifier = Modifier.testTag(testTag),
    )
}

private fun formatSpeed(speed: Float): String = when {
    abs(speed - speed.toInt()) < 0.01f -> "${speed.toInt()}.0×"
    else -> "$speed×"
}

private fun sleepTimerValue(state: PlayerUiState): String = when {
    state.sleepTimerRemainingMs > 0L -> "剩余 ${formatCountdown(state.sleepTimerRemainingMs)}"
    state.sleepTimerEndOfTrack -> "播完当前"
    else -> "关闭"
}
