@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.PlayPauseButton
import dev.nocturn.app.ui.screens.player.PlayerProgressSection
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
internal fun DesktopPlayerBar(
    player: DesktopPlayer,
    lyricsOpen: Boolean,
    onLyrics: () -> Unit,
    liked: Boolean,
    onLike: () -> Unit,
    onQueue: () -> Unit,
    onExpand: () -> Unit,
) {
    Surface(Modifier.fillMaxWidth().testTag("desktop-player-bar"), color = MaterialTheme.colorScheme.surfaceContainer) {
        BoxWithConstraints {
            val wide = maxWidth >= 840.dp
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val showDetails = maxWidth >= 580.dp + 80.dp * (fontScale - 1f)
            val showMode = maxWidth >= 680.dp
            val inlineVolume = maxWidth >= 1100.dp
            // Reserve stable slots so playback and seek targets stay put when a track starts.
            val summaryWidth = when {
                wide -> (maxWidth * 0.18f).coerceIn(216.dp, 320.dp) + 80.dp * (fontScale - 1f)
                showDetails -> 160.dp + 80.dp * (fontScale - 1f)
                else -> 48.dp
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = if (wide) 20.dp else 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 6.dp),
            ) {
                Row(Modifier.width(summaryWidth), verticalAlignment = Alignment.CenterVertically) {
                    val current = player.current
                    TrackSummary(player, wide, showDetails, Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                        .clickable(enabled = current != null, onClickLabel = "展开播放器", onClick = onExpand)
                        .semantics {
                            if (!showDetails) contentDescription = current?.let { "${it.title} · ${it.artist}" } ?: "尚未播放"
                        })
                    if (wide && current != null) LikeAction(liked, onLike)
                }
                Transport(player)
                Timeline(player, Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showMode) ModeMenu(player)
                    Volume(player, inlineVolume)
                    LyricsButton(lyricsOpen, player.current != null, onLyrics)
                    ActionIcon(Icons.AutoMirrored.Outlined.QueueMusic, "播放队列", onClick = onQueue)
                }
            }
        }
    }
}

@Composable
private fun LikeAction(liked: Boolean, onLike: () -> Unit) {
    ActionIcon(if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
        if (liked) "取消喜欢" else "喜欢", onClick = onLike)
}

@Composable
private fun LyricsButton(open: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconToggleButton(checked = open, enabled = enabled, onCheckedChange = { onClick() },
        modifier = Modifier.size(48.dp)) {
        Icon(if (open) Icons.Filled.Lyrics else Icons.Outlined.Lyrics, if (open) "收起歌词" else "显示歌词")
    }
}

private val PlayMode.icon: ImageVector get() = when (this) {
    PlayMode.Order -> Icons.AutoMirrored.Outlined.PlaylistPlay
    PlayMode.Loop -> Icons.Outlined.Repeat
    PlayMode.Single -> Icons.Outlined.RepeatOne
    PlayMode.Shuffle -> Icons.Outlined.Shuffle
}

@Composable
internal fun ModeMenu(player: DesktopPlayer) {
    var open by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    if (options) PlaybackOptions(player) { options = false }
    Box {
        ActionIcon(player.mode.icon, "播放模式 · " + player.mode.label) { open = true }
        DropdownMenu(open, { open = false }) {
            PlayMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(mode.label) },
                    leadingIcon = { Icon(mode.icon, null) },
                    trailingIcon = { if (player.mode == mode) Icon(Icons.Outlined.Check, "当前模式") },
                    onClick = { player.mode = mode; open = false },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("倍速与定时停止") },
                leadingIcon = { Icon(Icons.Outlined.Speed, null) },
                onClick = { open = false; options = true },
            )
        }
    }
}

@Composable
private fun TrackSummary(player: DesktopPlayer, wide: Boolean, showDetails: Boolean, modifier: Modifier) {
    val current = player.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip {
                Text(current?.let { "${it.title} · ${it.artist}" } ?: "选择一首歌曲")
            }
        },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        Crossfade(current, label = "track-summary") { track ->
            TrackLabel(track, wide, showDetails, player.trial)
        }
    }
}

@Composable
private fun TrackLabel(track: Track?, wide: Boolean, showDetails: Boolean, trial: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (track == null) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(Icons.Outlined.MusicNote, null, Modifier.size(if (wide) 56.dp else 48.dp).padding(12.dp))
            }
        } else Cover(track, Modifier.size(if (wide) 56.dp else 48.dp).clip(MaterialTheme.shapes.small))
        if (showDetails) Column(Modifier.weight(1f)) {
            Text(
                track?.title ?: "尚未播放",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    track == null -> "选择一首歌曲"
                    trial -> "试听 · ${track.artist}"
                    else -> track.artist
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Transport(player: DesktopPlayer) {
    val canSkip = player.queue.size > 1
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ActionIcon(Icons.Filled.SkipPrevious, "上一首", canSkip, player::previous)
        if (player.loading) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp).semantics { contentDescription = "正在加载音频" })
            }
        } else {
            PlayPauseButton(playing = player.playing, onClick = player::toggle, size = 52.dp)
        }
        ActionIcon(Icons.Filled.SkipNext, "下一首", canSkip, player::next)
    }
}

@Composable
private fun Timeline(player: DesktopPlayer, modifier: Modifier) {
    val duration = player.durationMs
    val fraction = if (duration > 0) (player.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    var scrub by remember(player.current) { mutableStateOf<Float?>(null) }
    BoxWithConstraints(modifier) {
        val labelSpace = if (duration >= 3_600_000L) 144.dp else 96.dp
        PlayerProgressSection(
            progress = scrub ?: fraction,
            positionMs = scrub?.let { (it * duration).roundToLong() } ?: player.positionMs,
            durationMs = duration, inlineTimeline = true, playing = player.playing,
            buffering = player.loading, seeking = scrub != null,
            showTimeLabels = maxWidth >= 80.dp + labelSpace * LocalDensity.current.fontScale,
            onSeekPreview = { scrub = it },
            onSeekCommit = {
                scrub?.let { player.seek((it * duration).roundToLong()) }
                scrub = null
            },
        )
    }
}

internal val DesktopPlayer.volumeIcon: ImageVector get() = when {
    muted -> Icons.AutoMirrored.Outlined.VolumeOff
    volume < 0.5f -> Icons.AutoMirrored.Outlined.VolumeDown
    else -> Icons.AutoMirrored.Outlined.VolumeUp
}

@Composable
private fun Volume(player: DesktopPlayer, inline: Boolean) {
    if (inline) {
        ActionIcon(player.volumeIcon, if (player.muted) "取消静音" else "静音", onClick = player::toggleMute)
        VolumeSlider(player, Modifier.width(100.dp))
    } else {
        var expanded by remember { mutableStateOf(false) }
        Box {
            ActionIcon(player.volumeIcon, "调节音量") { expanded = true }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                VolumeAdjustment(player)
            }
        }
    }
}

@Composable
internal fun VolumeAdjustment(player: DesktopPlayer, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(start = 6.dp, end = 16.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ActionIcon(player.volumeIcon, if (player.muted) "取消静音" else "静音", onClick = player::toggleMute)
        VolumeSlider(player, Modifier.width(148.dp))
        val level = if (player.muted) 0 else (player.volume * 100).roundToInt()
        Text("$level%", style = dev.nocturn.app.ui.theme.NocturnText.numeric,
            modifier = Modifier.widthIn(min = 36.dp), maxLines = 1)
    }
}

@Composable
private fun VolumeSlider(player: DesktopPlayer, modifier: Modifier) {
    val level = if (player.muted) 0f else player.volume
    val slider = rememberSliderState(value = level)
    SideEffect { slider.value = level }
    Slider(
        state = slider,
        onValueChange = player::setVolume,
        track = { state -> SliderDefaults.Track(state, Modifier.height(6.dp), drawStopIndicator = null) },
        modifier = modifier.heightIn(min = 48.dp).semantics {
            contentDescription = "音量"
            stateDescription = "${(level * 100).roundToInt()}%"
        },
    )
}
