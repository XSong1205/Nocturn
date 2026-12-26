package dev.nocturn.app.ui.screens.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nocturn.app.R
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.util.formatCountdown
import dev.nocturn.localapi.client.AudioQuality
import kotlin.math.abs

internal enum class PlaybackSetting(val title: String) {
    Quality("音质"),
    Speed("倍速播放"),
    Sleep("定时播放"),
}

private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private val timerMinutes = listOf(15, 30, 60, 90)

@Composable
internal fun PlaybackChoices(
    setting: PlaybackSetting,
    state: PlayerUiState,
    onBack: () -> Unit,
    onSetQuality: (AudioQuality?) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onStartSleepTimerEndOfTrack: () -> Unit,
    onCancelSleepTimer: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { paneTitle = setting.title }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("player-more-back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回更多")
            }
            Text(setting.title, style = MaterialTheme.typography.titleLarge)
            if (setting == PlaybackSetting.Quality) {
                QualityMembership(state.membership, state.isLoggedIn, Modifier.padding(start = 10.dp))
            }
        }
        if (setting == PlaybackSetting.Quality) {
            Text(
                text = if (state.qualityLabel == "已下载") {
                    "当前播放本地文件，所选音质仅用于在线播放"
                } else {
                    "当前播放 · ${state.qualityLabel}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        } else if (setting == PlaybackSetting.Sleep && state.sleepTimerRemainingMs > 0L) {
            Text(
                "剩余 ${formatCountdown(state.sleepTimerRemainingMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        val haptics = rememberHaptics()
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup().padding(vertical = 12.dp),
            maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            @Composable
            fun Choice(
                label: String,
                selected: Boolean,
                tag: String,
                fullWidth: Boolean = false,
                action: () -> Unit,
            ) {
                Row(
                    modifier = (if (fullWidth) Modifier.fillMaxWidth() else Modifier.weight(1f))
                        .testTag("player-more-$tag")
                        .selectable(selected = selected, role = Role.RadioButton) {
                            haptics.step()
                            onBack()
                            action()
                        }
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected, onClick = null)
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            when (setting) {
                PlaybackSetting.Quality -> {
                    Choice(
                        label = "跟随网络设置",
                        selected = state.qualityOverride == null,
                        tag = "quality-follow",
                        fullWidth = state.membership.qualities.size % 2 == 0,
                    ) { onSetQuality(null) }
                    state.membership.qualities.forEach { quality ->
                        Choice(quality.displayName(), state.qualityOverride == quality, "quality-${quality.name}") {
                            onSetQuality(quality)
                        }
                    }
                }
                PlaybackSetting.Speed -> speeds.forEach { speed ->
                    val label = "$speed×"
                    Choice(label, abs(state.playbackSpeed - speed) < 0.01f, "speed-$label") { onSetSpeed(speed) }
                }
                PlaybackSetting.Sleep -> {
                    Choice("关闭", !state.sleepTimerActive, "sleep-off", action = onCancelSleepTimer)
                    Choice("播完当前歌曲", state.sleepTimerEndOfTrack, "sleep-end-track", action = onStartSleepTimerEndOfTrack)
                    timerMinutes.forEach { minutes ->
                        Choice("$minutes 分钟", false, "sleep-$minutes") { onStartSleepTimer(minutes) }
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityMembership(membership: MusicMembership, loggedIn: Boolean, modifier: Modifier = Modifier) {
    when (membership) {
        MusicMembership.Free -> Text(
            text = if (loggedIn) "非会员" else "游客",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
        MusicMembership.Vip -> Image(
            bitmap = ImageBitmap.imageResource(R.drawable.netease_vip),
            filterQuality = FilterQuality.Medium,
            contentDescription = "当前身份：黑胶 VIP",
            modifier = modifier.size(width = 40.dp, height = 22.dp),
        )
        MusicMembership.Svip -> Image(
            bitmap = ImageBitmap.imageResource(R.drawable.netease_svip),
            filterQuality = FilterQuality.Medium,
            contentDescription = "当前身份：黑胶 SVIP",
            modifier = modifier.size(width = 40.dp, height = 25.dp),
        )
    }
}
