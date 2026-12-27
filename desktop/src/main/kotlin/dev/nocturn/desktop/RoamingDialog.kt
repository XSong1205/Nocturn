@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.nocturn.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.nocturn.app.data.model.description
import dev.nocturn.app.data.model.label
import dev.nocturn.app.data.model.roamingScenePickerOrder
import dev.nocturn.localapi.client.RoamingMode

/** Desktop presentation of the same private-roaming session owned by [DesktopState]. */
@Composable
internal fun RoamingDialog(ui: DesktopState) {
    val state = ui.roaming
    val current = ui.player.current?.takeIf { state.active && state.songs.any { item -> item.id == it.id } }
    val currentIndex = state.songs.indexOfFirst { it.id == current?.id }
    val upcoming = if (currentIndex >= 0) state.songs.drop(currentIndex + 1) else emptyList()
    val shown = state.pendingPreset ?: state.preset
    Dialog(onDismissRequest = { ui.roamingOpen = false }) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 3.dp) {
            Column(Modifier.width(760.dp).heightIn(max = 720.dp).padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("私人漫游", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            state.pendingPreset?.let { "正在准备 · ${it.label}" }
                                ?: if (state.active) state.preset.label else shown.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = { ui.roamingOpen = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.width(310.dp).verticalScroll(rememberScrollState())) {
                        if (current != null) {
                            Text(current.title, style = MaterialTheme.typography.titleLarge)
                            Text(current.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = {
                                    if (ui.player.durationMs > 0) {
                                        (ui.player.positionMs.toFloat() / ui.player.durationMs).coerceIn(0f, 1f)
                                    } else 0f
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { ui.player.previous() }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一首")
                                }
                                FilledIconButton(onClick = { ui.player.toggle() }, modifier = Modifier.size(56.dp)) {
                                    Icon(
                                        if (ui.player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (ui.player.playing) "暂停" else "播放",
                                    )
                                }
                                IconButton(onClick = { ui.player.next() }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "下一首")
                                }
                            }
                            OutlinedButton(
                                onClick = ui::trashCurrentRoamingSong,
                                enabled = state.trashSongId != current.id,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (state.trashSongId == current.id) "正在移出…" else "不喜欢，移出漫游")
                            }
                        } else {
                            Text(
                                when {
                                    state.pendingPreset != null -> "正在准备歌曲…"
                                    state.error != null -> state.error.orEmpty()
                                    else -> "让下一首继续符合你的口味"
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(12.dp))
                            if (!state.active && state.pendingPreset == null) {
                                Button(onClick = ui::startRoaming, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (state.error == null) "开始漫游" else "重试")
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("想怎么听", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            RoamingMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = shown.mode == mode,
                                    onClick = { if (mode != RoamingMode.Scene) ui.selectRoamingMode(mode) },
                                    label = { Text(mode.label) },
                                    leadingIcon = if (shown.mode == mode) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                    } else null,
                                    enabled = state.pendingPreset == null || shown.mode == mode,
                                )
                            }
                        }
                        Text(
                            shown.mode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        if (shown.mode == RoamingMode.Scene) {
                            Spacer(Modifier.height(8.dp))
                            Text("选择一个场景", style = MaterialTheme.typography.labelLarge)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                roamingScenePickerOrder.forEach { scene ->
                                    FilterChip(
                                        selected = shown.scene == scene,
                                        onClick = { ui.selectRoamingScene(scene) },
                                        label = { Text(scene.label) },
                                        enabled = state.pendingPreset == null,
                                    )
                                }
                            }
                        }
                        if (state.active) {
                            Spacer(Modifier.height(12.dp))
                            when {
                                state.loadingMore -> Text("正在准备下一批歌曲…", style = MaterialTheme.typography.bodySmall)
                                state.nextError != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(state.nextError.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = ui::continueRoaming) { Text("继续漫游") }
                                }
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("接下来", style = MaterialTheme.typography.titleMedium)
                        if (upcoming.isEmpty()) {
                            Text("下一批歌曲准备好后会出现在这里", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                        }
                        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                            items(upcoming, key = { it.id }) { song ->
                                val track = Track.online(song)
                                ListItem(
                                    headlineContent = { Text(track.title, maxLines = 1) },
                                    supportingContent = { Text(track.artist, maxLines = 1) },
                                    modifier = Modifier.clickable {
                                        ui.player.play(track, ui.player.queue)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
