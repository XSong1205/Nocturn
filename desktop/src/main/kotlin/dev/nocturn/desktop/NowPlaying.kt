package dev.nocturn.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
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
import dev.nocturn.app.ui.screens.player.*
import kotlin.math.roundToLong

/** The Android playback stage owns layout, transitions, the wave slider and transport. */
@Composable
internal fun NowPlaying(ui: DesktopState, track: Track) {
    val player = ui.player
    val song = remember(track, player.trial) {
        if (!player.trial) track.song
        else track.song.copy(artists = listOf(ArtistRef(0L, "试听 · " + track.artist)))
    }
    var lyrics by remember { mutableStateOf(false) }
    var preview by remember(track.key) { mutableStateOf<Float?>(null) }
    var menu by remember(track.key) { mutableStateOf(false) }
    val lines = player.lyrics?.lines
    val translated = remember(lines) { lines?.any { !it.translation.isNullOrBlank() } == true }
    val romanized = remember(lines) { lines?.any { !it.romanization.isNullOrBlank() } == true }
    val immersion = rememberLyricsImmersion(lyrics, ui.queueOpen || ui.volumeOpen || preview != null || menu)
    val collapse = { ui.volumeOpen = false; ui.fullPlayer = false }
    DisposableEffect(ui) { onDispose { ui.volumeOpen = false } }
    val artworkState = rememberPlayerArtworkState(song)
    val swap = rememberPlayerSwapEngine(song)
    val threshold = with(LocalDensity.current) { 140.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    val dismiss = Modifier.draggable(
        state = rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) },
        orientation = Orientation.Vertical, onDragStarted = { drag = 0f },
        onDragStopped = { velocity -> if (drag > threshold || velocity > 2000f) collapse() },
    )
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        track.cover?.let {
            AsyncImage(it + (if ('?' in it) "&" else "?") + "param=128y128", null,
                Modifier.matchParentSize().blur(76.dp), alpha = 0.16f, contentScale = ContentScale.Crop)
        }
        NowPlayingLayout(
            hasSong = true, showLyrics = lyrics,
            onShowLyricsChange = { immersion.reveal(); lyrics = it },
            immersion = immersion, onCollapse = collapse, dismissDrag = dismiss, error = null,
            artwork = { modifier, thumbnail, onClick ->
                PlayerArtwork(song, artworkState, swap, player.playing, player.loading, modifier, thumbnail, onClick)
            },
            details = { compact ->
                SongMenu(ui, track, menu, { menu = it }) {
                    PlayerSongDetails(
                        liked = ui.liked(track), onToggleLike = { ui.like(track) },
                        compact = compact, swap = swap, onMore = { menu = true },
                    )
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
            controls = { compact, showLyricsToggle, dockStyle ->
                val duration = player.durationMs
                val position = preview?.let { (it * duration).roundToLong() } ?: player.positionMs
                // Preserve room for the popover below the capsule, even in a maximised window.
                // Opening it must not resize the cover or displace the transport under the mouse.
                val bottomRoom = if (dockStyle == PlayerDockStyle.LandscapeCover) 24.dp else 56.dp
                Column(Modifier.fillMaxWidth().padding(bottom = bottomRoom)) {
                    PlayerControls(
                        progress = (position.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f),
                        positionMs = position, durationMs = duration, playing = player.playing,
                        buffering = player.loading, seeking = preview != null, compact = compact,
                        dockStyle = dockStyle,
                        modeButton = { ModeMenu(player) },
                        extraAction = {
                            ActionIcon(player.volumeIcon, "调节音量") {
                                immersion.reveal()
                                ui.volumeOpen = !ui.volumeOpen
                            }
                        },
                        supportingPopup = {
                            if (ui.volumeOpen) VolumePopup(player) {
                                ui.volumeOpen = false
                                immersion.reveal()
                            }
                        },
                        onSeekPreview = { immersion.reveal(); preview = it },
                        onSeekCommit = {
                            preview?.let { player.seek((it * duration).roundToLong()) }
                            preview = null
                            immersion.reveal()
                        },
                        onPrevious = { immersion.reveal(); swap.expectDirection(-1); player.previous() },
                        onTogglePlay = { immersion.reveal(); player.toggle() },
                        onNext = { immersion.reveal(); swap.expectDirection(1); player.next() },
                        onOpenQueue = { immersion.reveal(); ui.queueOpen = true },
                        lyricsVisible = lyrics,
                        onLyricsVisibleChange = if (showLyricsToggle) {
                            { immersion.reveal(); lyrics = it }
                        } else null,
                    )
                }
            },
        )
        Box(Modifier.align(Alignment.TopStart)) {
            ActionIcon(Icons.Outlined.KeyboardArrowDown, "收起播放器  Esc", onClick = collapse)
        }
    }
}

internal class BelowPlayerActions(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(
        x = (anchorBounds.center.x - popupContentSize.width / 2)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
        y = anchorBounds.bottom + gap,
    )
}

@Composable
private fun VolumePopup(player: DesktopPlayer, dismiss: () -> Unit) {
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val provider = remember(gap) { BelowPlayerActions(gap) }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = dismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shadowElevation = 4.dp, modifier = Modifier.testTag("now-playing-volume"),
        ) {
            VolumeAdjustment(player)
        }
    }
}
