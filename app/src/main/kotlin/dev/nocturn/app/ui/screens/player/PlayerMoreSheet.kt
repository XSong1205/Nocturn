@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.nocturn.app.data.download.DownloadEntry
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.ui.components.ArtistChoiceDialog
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.GlassModalBottomSheet
import dev.nocturn.app.ui.components.GlassSheetHost
import dev.nocturn.app.ui.components.PlaylistPickerSheet
import dev.nocturn.app.ui.components.SongInfoDialog
import dev.nocturn.app.ui.components.SongTitleText
import dev.nocturn.app.ui.components.VipTag
import dev.nocturn.app.ui.components.glassDialogContainerColor
import dev.nocturn.app.ui.components.rememberDialogBlur
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.state.SongActionsUiState
import dev.nocturn.app.ui.util.formatCountdown
import dev.nocturn.localapi.client.AudioQuality

private data object SettingBackInfo : NavigationEventInfo()

/** The track and playback settings share one sheet. Back returns to the actions first. */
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
    message: String? = null,
    onOpenMediaOutput: () -> Boolean = rememberMediaOutputLauncher(),
    roamingActive: Boolean = false,
    roamingBusy: Boolean = false,
    onRemoveFromRoaming: () -> Unit = {},
) {
    val song = state.song ?: return
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var setting by rememberSaveable(song.id) { mutableStateOf<PlaybackSetting?>(null) }
    var playlistPickerOpen by rememberSaveable(song.id) { mutableStateOf(false) }
    var infoDialogOpen by rememberSaveable(song.id) { mutableStateOf(false) }
    var artistChoiceOpen by rememberSaveable(song.id) { mutableStateOf(false) }
    var confirmRemoveDownload by rememberSaveable(song.id) { mutableStateOf(false) }
    val download = songActions.download

    GlassModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = setting == null),
    ) {
        NavigationBackHandler(
            state = rememberNavigationEventState(currentInfo = SettingBackInfo),
            isBackEnabled = setting != null,
            onBackCompleted = { setting = null },
        )
        AnimatedContent(
            targetState = setting,
            modifier = Modifier.fillMaxWidth().testTag("player-more-sheet"),
            label = "player-more-setting",
        ) { page ->
            if (page != null) {
                PlaybackChoices(
                    setting = page,
                    state = state,
                    onBack = { setting = null },
                    onSetQuality = onSetQuality,
                    onSetSpeed = onSetSpeed,
                    onStartSleepTimer = onStartSleepTimer,
                    onStartSleepTimerEndOfTrack = onStartSleepTimerEndOfTrack,
                    onCancelSleepTimer = onCancelSleepTimer,
                )
                return@AnimatedContent
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().testTag("player-more-list"),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item {
                    TrackHeader(
                        song = song,
                        liked = state.liked,
                        onToggleLike = { onToggleLike(song) },
                    )
                    message?.let { InlineMessage(text = it) }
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
                    if (roamingActive) {
                        OutlinedButton(
                            onClick = onRemoveFromRoaming,
                            enabled = !roamingBusy,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("player-more-roaming-dislike"),
                        ) {
                            Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (roamingBusy) "正在移出漫游…" else "不喜欢，移出私人漫游")
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                item {
                    SettingRow(Icons.Rounded.GraphicEq, "音质", qualityValue(state), "player-more-quality") {
                        setting = PlaybackSetting.Quality
                    }
                }
                item {
                    SettingRow(Icons.Rounded.Speed, "倍速播放", "${state.playbackSpeed}×", "player-more-speed") {
                        setting = PlaybackSetting.Speed
                    }
                }
                item {
                    SettingRow(Icons.Rounded.Timer, "定时播放", sleepTimerValue(state), "player-more-sleep") {
                        setting = PlaybackSetting.Sleep
                    }
                }
                item { MediaOutputRow(onOpenMediaOutput) }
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
                SongTitleText(
                    title = song.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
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
    FlowRow(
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
        modifier = Modifier
            .widthIn(min = 52.dp)
            .testTag(testTag)
            .clickable(enabled = enabled, role = Role.Button) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(32.dp).padding(4.dp),
            tint = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                active -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SettingRow(
    icon: ImageVector,
    label: String,
    value: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(role = Role.Button) {
                haptics.step()
                onClick()
            }
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 8.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun qualityValue(state: PlayerUiState): String {
    val actual = state.qualityLabel
    val preferred = state.qualityOverride?.displayName()
    return when {
        actual == "已下载" -> "本地文件"
        preferred == null -> "$actual · 自动"
        preferred == actual -> "$actual · 手动"
        else -> "$actual · 首选$preferred"
    }
}

private fun sleepTimerValue(state: PlayerUiState): String = when {
    state.sleepTimerRemainingMs > 0L -> "剩余 ${formatCountdown(state.sleepTimerRemainingMs)}"
    state.sleepTimerEndOfTrack -> "播完这首歌"
    else -> "关闭"
}
