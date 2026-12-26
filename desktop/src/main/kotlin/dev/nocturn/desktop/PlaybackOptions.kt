package dev.nocturn.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.util.formatDuration

@Composable
internal fun PlaybackOptions(player: DesktopPlayer, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("播放设置") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("播放速度", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (speed in listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)) {
                        OptionChip("${speed}×", player.speed == speed) { player.setPlaybackSpeed(speed) }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text("定时停止", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (minutes in listOf(15, 30, 60, 90)) {
                        OptionChip("$minutes 分钟", player.sleepMinutes == minutes) { player.sleepIn(minutes) }
                    }
                    if (player.current != null) {
                        OptionChip("播完本首", player.stopAtEnd) { player.sleepAfterSong() }
                    }
                }
                AnimatedVisibility(player.stopAtEnd || player.sleepSeconds > 0) {
                    TextButton(onClick = player::cancelSleep) {
                        Text(if (player.stopAtEnd) "取消定时" else "取消定时 · 剩余 ${formatDuration(player.sleepSeconds * 1000L)}")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("完成") } },
    )
}

@Composable
private fun OptionChip(label: String, selected: Boolean, select: () -> Unit) {
    FilterChip(
        selected = selected, onClick = select, modifier = Modifier.heightIn(min = 48.dp),
        label = { Text(if (selected) "✓ $label" else label) },
    )
}
