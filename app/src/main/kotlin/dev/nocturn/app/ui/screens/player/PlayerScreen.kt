@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.player

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.GlassMaterials
import dev.nocturn.app.ui.components.GlassSheetHost
import dev.nocturn.app.ui.components.LocalShellBackdrop
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.components.PlayerMonetBackdrop
import dev.nocturn.app.ui.components.SongTitleText
import dev.nocturn.app.ui.components.glass
import dev.nocturn.app.ui.components.glassHairlineColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.unit.Dp
import dev.nocturn.app.ui.components.pressScale
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.player.lyricsshare.LyricsShareSheet
import dev.nocturn.app.ui.screens.player.lyricsshare.LyricsShareState
import dev.nocturn.app.ui.state.MiniPlayerUiState
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Full-screen player. The shell owns playback and the sheet transition. */
@Composable
fun PlayerScreen(
    state: PlayerUiState,
    modifier: Modifier = Modifier,
    onCollapse: () -> Unit = {},
    onTogglePlay: () -> Unit = {},
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    onToggleLike: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onCyclePlaybackMode: () -> Unit = onCycleRepeat,
    onQueueSongClick: (Int) -> Unit = {},
    onOpenMore: () -> Unit = {},
    onSongMore: (Song) -> Unit = {},
    initialLyricsVisible: Boolean = false,
    isActive: Boolean = true,
    sheetDrag: PlayerSheetDrag? = null,
    artworkColorEngine: ColorEngine = ColorEngine.Default,
    artworkDynamicVariant: DynamicVariant = artworkColorEngine.defaultVariant,
) {
    var showLyrics by rememberSaveable { mutableStateOf(initialLyricsVisible) }
    var queueVisible by rememberSaveable { mutableStateOf(false) }
    var showTranslation by rememberSaveable { mutableStateOf(true) }
    var showRomanization by rememberSaveable { mutableStateOf(false) }
    val hasTranslation = remember(state.lyrics) { state.lyrics.lines.any { !it.translation.isNullOrBlank() } }
    val hasRomanization = remember(state.lyrics) { state.lyrics.lines.any { !it.romanization.isNullOrBlank() } }
    val song = state.song
    val artwork = rememberPlayerArtworkState(song)
    // One shared conveyor for the whole track unit (cover + title + artist): the same spring
    // phase drives every surface, so a track change glides as a single widget everywhere.
    val swap = rememberPlayerSwapEngine(song)
    val sheetMorph = LocalPlayerMorphBridge.current
    SideEffect {
        sheetMorph?.updatePlayerMeta(lyricsVisible = showLyrics, coverBitmap = artwork.presentation?.image)
    }
    var sharing by retain { mutableStateOf<LyricsShareState?>(null) }
    val lyrics = state.lyrics
    val onLyricLineLongClick: ((Int) -> Unit)? = remember(song, lyrics, showTranslation, showRomanization, artwork) {
        if (song == null) null else { sourceIndex ->
            if (sharing == null) {
                sharing = LyricsShareState.open(
                    song, lyrics, sourceIndex, showTranslation, showRomanization, artwork.presentation,
                )
            }
        }
    }
    var seekPreview by remember(song?.id) { mutableStateOf<Float?>(null) }
    val immersion = rememberLyricsImmersion(
        active = isActive && showLyrics && song != null,
        blocked = queueVisible || sharing != null || seekPreview != null,
    )
    val displayedProgress = (seekPreview ?: state.progress).coerceIn(0f, 1f)
    val displayedPositionMs = seekPreview?.let { (it * state.durationMs).toLong() } ?: state.positionMs
    val onLyricLineClick: ((LyricLine) -> Unit)? = remember(state.durationMs, onSeek) {
        val duration = state.durationMs
        if (duration > 0L) {
            { line -> onSeek((line.startMs.toFloat() / duration).coerceIn(0f, 1f)) }
        } else null
    }

    // Swipe-down-to-dismiss on the header and cover. Inside the shell the drag drives the sheet
    // morph back into the mini player ([sheetDrag]); standalone, the surface follows the finger,
    // shrinks and rounds, and either collapses or springs back on release.
    val haptics = rememberHaptics()
    val dismissThreshold = with(LocalDensity.current) { 140.dp.toPx() }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var pastThreshold by remember { mutableStateOf(false) }
    val latestSheetDrag by rememberUpdatedState(sheetDrag)
    val dragState = rememberDraggableState { delta ->
        val sheet = latestSheetDrag
        if (sheet != null) {
            sheet.onDrag(delta)
            return@rememberDraggableState
        }
        dragOffset = (dragOffset + delta).coerceAtLeast(0f)
        val past = dragOffset > dismissThreshold
        if (past && !pastThreshold) haptics.threshold()
        pastThreshold = past
    }
    val dismissDrag = Modifier.draggable(
        state = dragState,
        orientation = Orientation.Vertical,
        onDragStarted = { latestSheetDrag?.onDragStart() },
        onDragStopped = { velocity ->
            val sheet = latestSheetDrag
            if (sheet != null) {
                sheet.onDragEnd(velocity)
            } else if (dragOffset > dismissThreshold || velocity > 2_000f) {
                haptics.release()
                onCollapse()
            } else {
                animate(
                    initialValue = dragOffset,
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                ) { value, _ -> dragOffset = value }
            }
            pastThreshold = false
        },
    )

    Surface(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                if (dragOffset <= 0f) return@graphicsLayer
                val fraction = (dragOffset / (size.height * 0.5f)).coerceIn(0f, 1f)
                translationY = dragOffset
                val scale = 1f - 0.06f * fraction
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0f)
                shape = RoundedCornerShape((32f * fraction).dp)
                clip = true
            },
        color = Color.Transparent,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            PlayerMonetBackdrop(
                seed = artwork.presentation?.seed ?: Color.Unspecified,
                engine = artworkColorEngine,
                variant = artworkDynamicVariant,
            )
            NowPlayingLayout(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                hasSong = song != null,
                showLyrics = showLyrics,
                onShowLyricsChange = { immersion.reveal(); showLyrics = it },
                immersion = immersion,
                onCollapse = onCollapse,
                dismissDrag = dismissDrag,
                error = state.error,
                artwork = { artworkModifier, thumbnail, onClick ->
                    if (song != null) {
                        PlayerArtwork(
                            song = song,
                            artwork = artwork,
                            swap = swap,
                            playing = state.playing,
                            buffering = state.buffering,
                            modifier = artworkModifier,
                            thumbnail = thumbnail,
                            onClick = onClick,
                        )
                    }
                },
                details = { compact ->
                    if (song != null) {
                        PlayerSongDetails(
                            liked = state.liked,
                            onToggleLike = onToggleLike,
                            compact = compact,
                            swap = swap,
                            onMore = onOpenMore,
                        )
                    }
                },
                lyrics = { lyricsModifier ->
                    LyricsView(
                        lyrics = state.lyrics,
                        positionMs = displayedPositionMs,
                        loading = state.lyricsLoading,
                        durationMs = state.durationMs,
                        playing = state.playing && !state.buffering && seekPreview == null,
                        positionSampledAtNanos = state.positionSampledAtNanos,
                        positionDiscontinuity = state.positionDiscontinuity,
                        playbackSpeed = state.playbackSpeed,
                        positionOverride = seekPreview != null,
                        showTranslation = showTranslation,
                        showRomanization = showRomanization,
                        modifier = if (state.lyrics.isEmpty) Modifier.fillMaxSize() else Modifier.fillMaxSize().then(lyricsModifier),
                        onLineClick = onLyricLineClick,
                        onLineLongClick = onLyricLineLongClick,
                        songId = song?.id,
                    )
                },
                captions = if (hasTranslation || hasRomanization) {
                    {
                        PlayerLyricsOptions(
                            hasTranslation = hasTranslation,
                            hasRomanization = hasRomanization,
                            showTranslation = showTranslation,
                            showRomanization = showRomanization,
                            onShowTranslationChange = { immersion.reveal(); showTranslation = it },
                            onShowRomanizationChange = { immersion.reveal(); showRomanization = it },
                        )
                    }
                } else null,
                controls = { compact, showLyricsToggle, dockStyle ->
                    PlayerControls(
                        progress = displayedProgress,
                        positionMs = displayedPositionMs,
                        durationMs = state.durationMs,
                        playing = state.playing,
                        buffering = state.buffering,
                        seeking = seekPreview != null,
                        modeButton = {
                            PlayerModeButton(state.playbackMode, state.heartbeatLoading) {
                                immersion.reveal()
                                onCyclePlaybackMode()
                            }
                        },
                        compact = compact,
                        dockStyle = dockStyle,
                        onSeekPreview = { immersion.reveal(); seekPreview = it },
                        onSeekCommit = {
                            seekPreview?.let(onSeek)
                            seekPreview = null
                            immersion.reveal()
                        },
                        onPrevious = { immersion.reveal(); swap.expectDirection(-1); onPrevious() },
                        onTogglePlay = { immersion.reveal(); onTogglePlay() },
                        onNext = { immersion.reveal(); swap.expectDirection(1); onNext() },
                        onOpenQueue = { immersion.reveal(); queueVisible = true },
                        lyricsVisible = showLyrics,
                        onLyricsVisibleChange = if (showLyricsToggle) {
                            { immersion.reveal(); showLyrics = it }
                        } else null,
                    )
                },
            )
        }
    }

    sharing?.let { editor -> LyricsShareSheet(editor, onDismiss = { sharing = null }) }
    GlassSheetHost(state.takeIf { queueVisible && song != null }) { queueState ->
        PlayerQueueSheet(
            state = queueState,
            onDismiss = { queueVisible = false },
            onSongClick = { index ->
                val current = state.currentIndex
                if (current >= 0) swap.expectDirection(if (index >= current) 1 else -1)
                queueVisible = false
                onQueueSongClick(index)
            },
            onSongMore = { track ->
                queueVisible = false
                onSongMore(track)
            },
        )
    }
}

/**
 * Compact player docked above the navigation bar. The shell supplies the [modifier] (width,
 * horizontal padding and the backing scrim) so the capsule lines up exactly with the app chrome;
 * the component itself never consumes navigation-bar insets.
 *
 * Gestures: tap or swipe up opens the full player; swipe towards the start edge skips to the next
 * song and towards the end edge goes back one. The song block follows the finger and the next track
 * slides in from the side it was flung to.
 */
@Composable
fun MiniPlayer(
    state: MiniPlayerUiState,
    modifier: Modifier = Modifier,
    onExpand: () -> Unit = {},
    onTogglePlay: () -> Unit = {},
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    sheetDrag: PlayerSheetDrag? = null,
) {
    val song = state.song ?: return
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val skipThreshold = with(density) { 64.dp.toPx() }
    val expandThreshold = with(density) { 36.dp.toPx() }
    val swipeX = remember { Animatable(0f) }
    val exitOffset = remember { Animatable(0f) }
    var exitSongId by remember { mutableStateOf<Long?>(null) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    // +1 after "next", -1 after "previous", 0 when the song changed from elsewhere.
    var skipDirection by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val currentOnExpand by rememberUpdatedState(onExpand)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    val currentSheetDrag by rememberUpdatedState(sheetDrag)
    val morph = LocalPlayerMorphBridge.current
    val miniCoverShape = MaterialTheme.shapes.small
    val miniCoverCornerPx = remember(miniCoverShape, density) {
        with(density) {
            val sidePx = 44.dp.toPx()
            val outline = miniCoverShape.createOutline(Size(sidePx, sidePx), LayoutDirection.Ltr, density)
            (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 14.dp.toPx()
        }
    }

    LaunchedEffect(song.id) {
        if (exitSongId != null) {
            delay(220)
            exitSongId = null
            exitOffset.snapTo(0f)
            skipDirection = 0
        } else {
            skipDirection = 0
        }
    }

    // The axis is decided once, when the drag passes touch slop: horizontal skips tracks, vertical
    // pulls the now-playing sheet up with the finger (or, standalone, opens it past a threshold).
    val swipeModifier = Modifier.pointerInput(rtl) {
        var dragX = 0f
        var dragY = 0f
        var armed = false
        // 0 = undecided, 1 = horizontal skip, 2 = vertical sheet drag.
        var axis = 0
        val velocity = VelocityTracker()
        detectDragGestures(
            onDragStart = {
                dragX = 0f
                dragY = 0f
                armed = false
                axis = 0
                velocity.resetTracking()
                settleJob?.cancel()
                exitSongId = null
                scope.launch {
                    exitOffset.snapTo(0f)
                    swipeX.snapTo(0f)
                }
            },
            onDragCancel = {
                if (axis == 2) currentSheetDrag?.onDragEnd(0f)
                exitSongId = null
                settleJob?.cancel()
                settleJob = scope.launch {
                    swipeX.animateTo(
                        0f,
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                    )
                }
            },
            onDragEnd = {
                when {
                    axis == 1 && abs(dragX) > skipThreshold -> {
                        // Swiping towards the start edge advances, mirrored in RTL.
                        val forward = if (rtl) dragX > 0 else dragX < 0
                        skipDirection = if (forward) 1 else -1
                        exitSongId = song.id
                        val currentSwipe = swipeX.value
                        haptics.release()
                        if (forward) currentOnNext() else currentOnPrevious()
                        settleJob?.cancel()
                        settleJob = scope.launch {
                            exitOffset.snapTo(currentSwipe)
                            swipeX.snapTo(0f)
                            delay(350)
                            if (exitSongId == song.id) {
                                exitOffset.animateTo(
                                    0f,
                                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                                )
                                exitSongId = null
                            }
                        }
                    }
                    axis == 2 -> {
                        val sheet = currentSheetDrag
                        if (sheet != null) {
                            sheet.onDragEnd(velocity.calculateVelocity().y)
                        } else if (-dragY > expandThreshold) {
                            currentOnExpand()
                        }
                    }
                    else -> {
                        exitSongId = null
                        settleJob?.cancel()
                        settleJob = scope.launch {
                            swipeX.animateTo(
                                0f,
                                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                            )
                        }
                    }
                }
            },
        ) { change, amount ->
            change.consume()
            velocity.addPosition(change.uptimeMillis, change.position)
            dragX += amount.x
            dragY += amount.y
            var justLockedVertical = false
            if (axis == 0) {
                when {
                    abs(dragY) > abs(dragX) * AXIS_LOCK_BIAS -> {
                        axis = 2
                        justLockedVertical = true
                    }
                    abs(dragX) > abs(dragY) * AXIS_LOCK_BIAS -> axis = 1
                }
                if (axis == 2) currentSheetDrag?.onDragStart()
            }
            if (axis == 1) {
                scope.launch { swipeX.snapTo(dragX * 0.6f) }
                val past = abs(dragX) > skipThreshold
                if (past && !armed) haptics.threshold()
                armed = past
            } else if (axis == 2) {
                currentSheetDrag?.onDrag(if (justLockedVertical) dragY else amount.y)
            }
        }
    }

    // Over the shell the capsule is frosted glass sampling the page behind it; a shadow under a
    // translucent surface would read as a dark halo, so only the opaque fallback casts one.
    val backdrop = LocalShellBackdrop.current
    val capsule = GlassMaterials.capsule()
    val capsuleShape = RoundedCornerShape(28.dp)
    Box(modifier = modifier) {
        Surface(
            onClick = {
                haptics.tap()
                onExpand()
            },
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(0.98f)
                .then(swipeModifier)
                .then(if (backdrop != null) Modifier.glass(backdrop, capsuleShape, capsule) else Modifier)
                .testTag("mini-player"),
            shape = capsuleShape,
            border = BorderStroke(Dp.Hairline, glassHairlineColor()),
            color = if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = if (backdrop != null) 0.dp else 4.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, top = 8.dp, end = 4.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedContent(
                        targetState = song,
                        contentKey = { it.id },
                        modifier = Modifier.weight(1f),
                        transitionSpec = {
                            val sign = (if (rtl) -1 else 1) * skipDirection
                            if (sign == 0) {
                                (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 3 }) togetherWith
                                    fadeOut(tween(120))
                            } else {
                                (slideInHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) { sign * it / 2 } +
                                    fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(180)) { -sign * it / 3 } + fadeOut(tween(140)))
                            }.using(SizeTransform(clip = false))
                        },
                        label = "mini-player-song",
                    ) { shown ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.graphicsLayer {
                                val offset = if (shown.id == exitSongId) exitOffset.value else swipeX.value
                                translationX = offset
                                alpha = 1f - (abs(offset) / (size.width * 0.6f)).coerceIn(0f, 0.6f)
                            },
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .then(
                                        if (morph != null) {
                                            Modifier.onGloballyPositioned {
                                                morph.reportMiniCover(it.boundsInRoot(), miniCoverCornerPx)
                                            }
                                        } else {
                                            Modifier
                                        },
                                    ),
                            ) {
                                CoverArt(
                                    imageUrl = shown.cover,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .graphicsLayer { alpha = morph?.coverSlotAlpha() ?: 1f },
                                    shape = MaterialTheme.shapes.small,
                                    seed = shown.id.hashCode(),
                                    contentDescription = null,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .graphicsLayer { alpha = morph?.miniContentAlpha() ?: 1f },
                            ) {
                                SongTitleText(
                                    title = shown.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    text = shown.artistText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            haptics.confirm()
                            onTogglePlay()
                        },
                        modifier = Modifier
                            .testTag("mini-player-toggle-play")
                            .graphicsLayer { alpha = morph?.miniContentAlpha() ?: 1f },
                    ) {
                        AnimatedContent(
                            targetState = state.playing,
                            transitionSpec = {
                                (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith
                                    (scaleOut(targetScale = 0.6f) + fadeOut())
                            },
                            label = "mini-player-play",
                        ) { playing ->
                            Icon(
                                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playing) "暂停" else "播放",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                LinearWavyProgressIndicator(
                    progress = { state.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = morph?.miniContentAlpha() ?: 1f }
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    amplitude = { 0f },
                )
            }
        }
    }
}

/** A diagonal gesture must lean clearly toward one axis before it locks out the other. */
private const val AXIS_LOCK_BIAS = 1.15f

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

@Preview(name = "播放器 · 浅色", widthDp = 412, heightDp = 915, showBackground = true)
@Preview(
    name = "播放器 · 深色",
    widthDp = 412,
    heightDp = 915,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(name = "播放器 · 小窗", widthDp = 320, heightDp = 480, showBackground = true)
@Preview(name = "播放器 · 横向小窗", widthDp = 680, heightDp = 340, showBackground = true)
@Preview(name = "播放器 · 手机横屏", widthDp = 844, heightDp = 390, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PlayerScreenPreview() {
    NocturnTheme(themeMode = ThemeMode.System) {
        PlayerScreen(state = PreviewData.playerState)
    }
}

@Preview(name = "迷你播放器 · 浅色", widthDp = 412, heightDp = 120, showBackground = true)
@Preview(
    name = "迷你播放器 · 深色",
    widthDp = 412,
    heightDp = 120,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun MiniPlayerPreview() {
    NocturnTheme(themeMode = ThemeMode.System) {
        NocturnBackdrop {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                MiniPlayer(state = PreviewData.miniPlayerState)
            }
        }
    }
}

@Preview(
    name = "播放器 · 歌词模式 · 深色",
    widthDp = 412,
    heightDp = 915,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PlayerScreenLyricsPreview() {
    NocturnTheme(themeMode = ThemeMode.System) {
        PlayerScreen(
            state = PreviewData.bilingualPlayerState.copy(positionMs = 115_000),
            initialLyricsVisible = true,
        )
    }
}

@Preview(
    name = "播放器 · 大屏双栏 · 深色",
    widthDp = 1024,
    heightDp = 768,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(
    name = "播放器 · 大屏双栏 · 浅色",
    widthDp = 1024,
    heightDp = 768,
    showBackground = true,
)
@Composable
private fun PlayerScreenTabletPreview() {
    NocturnTheme(themeMode = ThemeMode.System) {
        PlayerScreen(state = PreviewData.bilingualPlayerState.copy(positionMs = 115_000))
    }
}
