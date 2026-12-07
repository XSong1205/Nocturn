@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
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
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.data.model.selectableQualities
import dev.nocturn.app.ui.components.SongActionList
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.state.SongActionsUiState
import dev.nocturn.app.ui.util.formatCountdown
import dev.nocturn.localapi.client.AudioQuality
import kotlin.math.abs
import kotlinx.coroutines.launch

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
 * The now-playing "更多" bottom sheet: playback quality, speed, sleep timer, 小米妙播 and the shared
 * song actions.
 *
 * The sheet is presentational only — every mutation is reported through a callback, and the song
 * action rows reuse [SongActionList] so the now-playing menu and the track-row menu stay in sync.
 *
 * @param state current playback snapshot: quality, speed, timer and cast availability.
 * @param songActions shared song state forwarded to [SongActionList].
 * @param onDismiss dismisses the sheet.
 * @param onSetQuality switches the stream quality; `null` follows the network profile.
 * @param onSetSpeed sets the playback speed multiplier.
 * @param onStartSleepTimer starts a duration sleep timer in minutes.
 * @param onStartSleepTimerEndOfTrack pauses playback after the current track.
 * @param onCancelSleepTimer cancels the active sleep timer.
 * @param onOpenMiPlay opens 小米妙播 (MiPlay) casting.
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
    /** Last action feedback; the shell snackbar is covered by this sheet's dialog window. */
    message: String? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var qualityExpanded by rememberSaveable { mutableStateOf(false) }
    // Dismiss through the sheet animation instead of popping the dialog out instantly.
    val hideSheet: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (sheetState.currentValue == SheetValue.Hidden) onDismiss()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player-more-sheet"),
        ) {
            // Sticky-looking header: sheet title, now-playing identity and an explicit close.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "更多",
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = state.song?.name ?: "当前没有正在播放的歌曲",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = {
                        haptics.tap()
                        hideSheet()
                    },
                    modifier = Modifier.testTag("player-more-close"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭更多菜单",
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            message?.let { text ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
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
                item(key = "quality-divider") { SectionDivider() }
                item(key = "speed") {
                    SpeedSection(state = state, onSetSpeed = onSetSpeed)
                }
                item(key = "speed-divider") { SectionDivider() }
                item(key = "sleep") {
                    SleepTimerSection(
                        state = state,
                        onStartSleepTimer = onStartSleepTimer,
                        onStartSleepTimerEndOfTrack = onStartSleepTimerEndOfTrack,
                        onCancelSleepTimer = onCancelSleepTimer,
                    )
                }
                item(key = "sleep-divider") { SectionDivider() }
                item(key = "miplays") {
                    MiPlaySection(state = state, onOpenMiPlay = onOpenMiPlay)
                }
                if (songActions.song != null) {
                    item(key = "song-divider") { SectionDivider() }
                    item(key = "song") {
                        MoreSectionTitle("歌曲")
                        SongActionList(
                            state = songActions,
                            onToggleLike = onToggleLike,
                            onRetryPlaylists = onRetryPlaylists,
                            onAddToPlaylist = onAddToPlaylist,
                            onDownload = onDownload,
                            onCancelDownload = onCancelDownload,
                            onRemoveDownload = onRemoveDownload,
                            onOpenArtist = onOpenArtist,
                            onOpenAlbum = onOpenAlbum,
                            onLoginRequested = onLoginRequested,
                        )
                    }
                }
            }
        }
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
    val haptics = rememberHaptics()
    val overrideName = state.qualityOverride?.displayName()
    val supporting = when {
        // A downloaded track plays from disk: the network profile or a manual pick does not apply.
        state.qualityLabel == "已下载" -> "本地文件播放"
        overrideName == null -> state.qualityLabel
        // The reported stream label and the override often coincide; avoid printing it twice.
        overrideName == state.qualityLabel -> "${state.qualityLabel} · 手动选择"
        else -> "${state.qualityLabel} · ${overrideName} · 手动选择"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            onClick = {
                haptics.step()
                onToggleExpanded()
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player-more-quality"),
            leadingContent = {
                TonalIcon(
                    icon = Icons.Rounded.GraphicEq,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            },
            trailingContent = {
                Icon(
                    imageVector = if (expanded) {
                        Icons.Rounded.KeyboardArrowUp
                    } else {
                        Icons.Rounded.KeyboardArrowDown
                    },
                    contentDescription = if (expanded) "收起音质选项" else "展开音质选项",
                )
            },
            supportingContent = {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.qualityOverride != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Text(
                text = "音质",
                style = MaterialTheme.typography.titleMedium,
            )
        }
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
}

/** Radio row inside the expanded quality list. */
@Composable
private fun QualityOptionRow(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = modifier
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
            .padding(start = 24.dp, end = 20.dp),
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

/** Speed choices; wrapped so every offered rate is visible without horizontal scrolling. */
@Composable
private fun SpeedSection(
    state: PlayerUiState,
    onSetSpeed: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        MoreSectionTitle("倍速播放")
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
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

/**
 * Sleep timer choices.
 *
 * Only the "关闭" and "播完当前歌曲" chips have a knowable selected state; the duration chips are
 * stateless because the remaining time cannot be mapped back to the originally chosen duration.
 * The active timer is surfaced as a caption below the row instead.
 */
@Composable
private fun SleepTimerSection(
    state: PlayerUiState,
    onStartSleepTimer: (Int) -> Unit,
    onStartSleepTimerEndOfTrack: () -> Unit,
    onCancelSleepTimer: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        MoreSectionTitle("定时播放")
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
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
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        if (state.sleepTimerEndOfTrack) {
            Text(
                text = "将在当前歌曲播完后暂停",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
    }
}

/** 小米妙播 casting entry, enabled only when the ROM exposes the service. */
@Composable
private fun MiPlaySection(
    state: PlayerUiState,
    onOpenMiPlay: () -> Unit,
) {
    val haptics = rememberHaptics()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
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
                TonalIcon(
                    icon = Icons.Rounded.Cast,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            },
            supportingContent = {
                Text(
                    text = when {
                        !state.miPlaySupported -> "当前设备不支持，可在系统控制中心尝试投射"
                        state.miPlayCasting -> "正在投射到其他设备"
                        else -> "投射到小米音箱 / 电视"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Text(
                text = "小米妙播",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Text(
            text = "需搭载小米澎湃 OS 的设备和局域网",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
    }
}

/** Small section heading reused by the speed and sleep groups. */
@Composable
private fun MoreSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMediumEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

/** Hairline divider between playback sections. */
@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/**
 * Selectable chip with a check icon for the selected state so selection never relies on color
 * alone.
 */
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

/** 40 dp tonal circular container for a single leading icon. */
@Composable
private fun TonalIcon(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        modifier = Modifier.size(40.dp),
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
