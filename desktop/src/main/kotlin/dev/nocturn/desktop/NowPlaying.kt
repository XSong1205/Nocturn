package dev.nocturn.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.screens.player.*
import kotlin.math.roundToLong

/** The Android playback stage owns layout, transitions, the wave slider and transport. */
@Composable
internal fun NowPlaying(ui: DesktopState, track: Track) {
    val player = ui.player
    val song = remember(track, player.trial) {
        Song(
            id = track.id ?: -(track.key.hashCode().toLong() and 0xffffffffL) - 1,
            name = track.title, artists = listOf(ArtistRef(0L, (if (player.trial) "试听 · " else "") + track.artist)),
            album = null, durationMs = track.durationMs, fee = track.fee, coverUrl = track.cover,
        )
    }
    var lyrics by remember { mutableStateOf(false) }
    var preview by remember(track.key) { mutableStateOf<Float?>(null) }
    var menu by remember(track.key) { mutableStateOf(false) }
    val lines = player.lyrics?.lines
    val translated = remember(lines) { lines?.any { !it.translation.isNullOrBlank() } == true }
    val romanized = remember(lines) { lines?.any { !it.romanization.isNullOrBlank() } == true }
    val immersion = rememberLyricsImmersion(lyrics, ui.queueOpen || preview != null || menu)
    val collapse = { ui.fullPlayer = false }
    val artworkState = rememberPlayerArtworkState(song)
    val threshold = with(LocalDensity.current) { 140.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    val dismiss = Modifier.draggable(
        state = rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) },
        orientation = Orientation.Vertical, onDragStarted = { drag = 0f },
        onDragStopped = { velocity -> if (drag > threshold || velocity > 2000f) collapse() },
    )
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val wide = maxWidth >= 840.dp && maxHeight >= 500.dp
        track.cover?.let {
            AsyncImage(it + (if ('?' in it) "&" else "?") + "param=128y128", null,
                Modifier.matchParentSize().blur(76.dp), alpha = 0.16f, contentScale = ContentScale.Crop)
        }
        NowPlayingLayout(
            hasSong = true, showLyrics = lyrics,
            onShowLyricsChange = { immersion.reveal(); lyrics = it },
            immersion = immersion, onCollapse = collapse, dismissDrag = dismiss, error = null,
            artwork = { modifier, thumbnail, onClick ->
                PlayerArtwork(song, artworkState, player.playing, player.loading, modifier, thumbnail, onClick)
            },
            details = { compact ->
                SongMenu(ui, track, menu, { menu = it }) {
                    PlayerSongDetails(song, ui.liked(track), { ui.like(track) }, compact, onMore = { menu = true })
                }
            },
            lyrics = { modifier ->
                DesktopLyrics(
                    player, track.key, modifier, previewMs = preview?.let { (it * player.durationMs).roundToLong() },
                )
            },
            captions = if (translated || romanized) {
                {
                    PlayerLyricsOptions(translated, romanized, player.showTranslation, player.showRomanization,
                        { immersion.reveal(); player.showTranslation = it }, { immersion.reveal(); player.showRomanization = it })
                }
            } else null,
            controls = { compact, showLyricsToggle ->
                val duration = player.durationMs
                val position = preview?.let { (it * duration).roundToLong() } ?: player.positionMs
                PlayerControls(
                    progress = (position.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f),
                    positionMs = position, durationMs = duration, playing = player.playing,
                    buffering = player.loading, seeking = preview != null, compact = compact,
                    modeButton = { ModeMenu(player) },
                    onSeekPreview = { immersion.reveal(); preview = it },
                    onSeekCommit = {
                        preview?.let { player.seek((it * duration).roundToLong()) }
                        preview = null
                        immersion.reveal()
                    },
                    onPrevious = { immersion.reveal(); player.previous() },
                    onTogglePlay = { immersion.reveal(); player.toggle() },
                    onNext = { immersion.reveal(); player.next() },
                    onOpenQueue = { immersion.reveal(); ui.queueOpen = true },
                    lyricsVisible = lyrics,
                    onLyricsVisibleChange = if (showLyricsToggle) {
                        { immersion.reveal(); lyrics = it }
                    } else null,
                )
            },
        )
        Box(Modifier.align(Alignment.TopStart)) {
            ActionIcon(Icons.Outlined.KeyboardArrowDown, "收起播放器  Esc", onClick = collapse)
        }
        if (wide) Row(Modifier.align(Alignment.TopEnd).padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically) { Volume(player, true) }
    }
}
