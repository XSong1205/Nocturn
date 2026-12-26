package dev.nocturn.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.ui.screens.player.LyricsView
import dev.nocturn.app.ui.screens.player.PlayerLyricsOptions

@Composable
internal fun DesktopLyricsPanel(
    track: Track,
    player: DesktopPlayer,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.width(320.dp).fillMaxHeight(), color = colors.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("歌词", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                val lines = player.lyrics?.lines
                PlayerLyricsOptions(
                    remember(lines) { lines?.any { !it.translation.isNullOrBlank() } == true },
                    remember(lines) { lines?.any { !it.romanization.isNullOrBlank() } == true },
                    player.showTranslation, player.showRomanization,
                    { player.showTranslation = it }, { player.showRomanization = it },
                )
                ActionIcon(Icons.Rounded.Close, "关闭歌词", onClick = onClose)
            }
            Row(
                Modifier.fillMaxWidth().padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(track, Modifier.size(56.dp).clip(MaterialTheme.shapes.small))
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        track.artist, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            DesktopLyrics(player, track.key)
        }
    }
}

@Composable
internal fun DesktopLyrics(
    player: DesktopPlayer,
    trackKey: String,
    modifier: Modifier = Modifier,
    previewMs: Long? = null,
) {
    LaunchedEffect(player, trackKey) {
        if (player.current?.key == trackKey && player.lyrics == null) player.loadLyrics()
    }
    if (player.lyricsFailed) {
        Column(
            modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("歌词加载失败", style = MaterialTheme.typography.titleMedium)
            TextButton(player::loadLyrics) { Text("重试") }
        }
        return
    }
    val sample = player.progress
    val lyrics = player.lyrics
    key(trackKey) {
        LyricsView(
            lyrics = lyrics ?: Lyrics.EMPTY,
            positionMs = previewMs ?: sample.positionMs,
            loading = lyrics == null,
            modifier = modifier,
            onLineClick = remember(player) { { line -> player.seek(line.startMs) } },
            durationMs = sample.durationMs,
            playing = sample.playing && previewMs == null,
            showTranslation = player.showTranslation,
            showRomanization = player.showRomanization,
            playbackSpeed = sample.speed,
            positionSampledAtNanos = sample.sampledAtNanos,
            positionDiscontinuity = sample.discontinuity,
            positionOverride = previewMs != null,
        )
    }
}
