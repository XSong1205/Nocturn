@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.LikeButton
import dev.nocturn.app.ui.components.PlayPauseButton
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.PlaybackMode
import dev.nocturn.app.ui.theme.NocturnText
import dev.nocturn.app.ui.util.formatDuration
import kotlinx.coroutines.delay

@Suppress("ModifierParameter") // The drag modifier is applied only to the header and artwork, never the lyric viewport.
@Composable
internal fun NowPlayingLayout(
    hasSong: Boolean,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    onCollapse: () -> Unit,
    dismissDrag: Modifier,
    error: String?,
    artwork: @Composable (modifier: Modifier, thumbnail: Boolean, onClick: (() -> Unit)?) -> Unit,
    details: @Composable (Boolean) -> Unit,
    lyrics: @Composable (Modifier) -> Unit,
    captions: (@Composable () -> Unit)?,
    controls: @Composable (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val twoPane = maxWidth >= 840.dp && maxHeight >= 500.dp
        val sideBySide = !twoPane && maxWidth >= 540.dp && maxWidth > maxHeight
        val gutter = when {
            maxWidth < 360.dp -> 16.dp
            maxWidth >= 600.dp -> 28.dp
            else -> 24.dp
        }
        val fontScale = LocalDensity.current.fontScale
        Column(
            modifier = Modifier
                .widthIn(max = 1120.dp)
                .fillMaxSize()
                .padding(horizontal = gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PlayerHeader(
                showModeToggle = hasSong && !twoPane,
                showLyrics = showLyrics,
                onShowLyricsChange = onShowLyricsChange,
                onCollapse = onCollapse,
                modifier = dismissDrag,
            )
            if (error != null) PlayerErrorBanner(error)

            if (!hasSong) {
                PlayerEmptyState(Modifier.weight(1f))
                return@Column
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp)) {
                val compactControls = maxHeight < 450.dp
                when {
                    twoPane -> Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxHeight().testTag("player-playback-pane"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        ) {
                            CoverAndDetails(
                                artwork = artwork,
                                details = details,
                                onArtworkClick = null,
                                modifier = Modifier.weight(1f, fill = false).fillMaxWidth().then(dismissDrag),
                            )
                            controls(compactControls)
                        }
                        Surface(
                            modifier = Modifier.weight(1.12f).fillMaxHeight().testTag("player-lyrics-pane"),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.86f),
                        ) {
                            PlayerLyricsPane(
                                lyrics = lyrics,
                                captions = captions,
                                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        }
                    }

                    sideBySide -> Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerStage(
                            showLyrics = showLyrics,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            cover = {
                                artwork(Modifier.fillMaxSize().then(dismissDrag), false) { onShowLyricsChange(true) }
                            },
                            lyrics = { PlayerLyricsPane(lyrics, captions, Modifier.fillMaxSize()) },
                        )
                        Column(
                            modifier = Modifier.weight(1.1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            details(false)
                            controls(compactControls)
                        }
                    }

                    else -> {
                        // Once the fixed controls would crowd out the stage, scroll the page with a bounded stage.
                        val tightTimeline = useInlineTimeline(compactControls, maxWidth, fontScale)
                        val textScaleExtra = (fontScale - 1f).coerceAtLeast(0f)
                        val minBodyHeight = (if (tightTimeline) 320.dp else 364.dp) + 76.dp * textScaleExtra
                        val scroll = maxHeight < minBodyHeight
                        val dense = tightTimeline && !scroll && maxHeight < 380.dp
                        val stageHeight = 296.dp + 52.dp * textScaleExtra
                        val roomyLyricsHeader = !scroll && maxHeight >= 500.dp
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .widthIn(max = 460.dp)
                                .fillMaxSize()
                                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp, Alignment.CenterVertically),
                        ) {
                            PlayerStage(
                                showLyrics = showLyrics,
                                modifier = Modifier.fillMaxWidth().then(
                                    if (scroll) Modifier.height(stageHeight) else Modifier.weight(1f, fill = false),
                                ),
                                cover = {
                                    CoverAndDetails(
                                        artwork = artwork,
                                        details = details,
                                        onArtworkClick = { onShowLyricsChange(true) },
                                        dense = dense,
                                        modifier = Modifier.fillMaxWidth().then(dismissDrag),
                                    )
                                },
                                lyrics = {
                                    Column(Modifier.fillMaxSize()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().then(dismissDrag)
                                                .padding(start = 16.dp, top = if (roomyLyricsHeader) 12.dp else 0.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            artwork(Modifier.size(if (roomyLyricsHeader) 64.dp else 48.dp), true) {
                                                onShowLyricsChange(false)
                                            }
                                            Box(Modifier.weight(1f)) { details(true) }
                                        }
                                        PlayerLyricsPane(
                                            lyrics = lyrics,
                                            captions = captions,
                                            modifier = Modifier.weight(1f).padding(top = 8.dp),
                                        )
                                    }
                                },
                            )
                            controls(compactControls)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerHeader(
    showModeToggle: Boolean,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = modifier.fillMaxWidth().testTag("player-header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { haptics.step(); onCollapse() },
            modifier = Modifier.size(48.dp).testTag("player-collapse"),
        ) {
            Icon(Icons.Rounded.ExpandMore, contentDescription = "收起播放器", modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.weight(1f))
        if (showModeToggle) {
            PlayerHeaderToggle(
                checked = showLyrics,
                onCheckedChange = onShowLyricsChange,
                description = if (showLyrics) "收起歌词" else "查看歌词",
                modifier = Modifier.testTag("player-toggle-lyrics"),
            ) {
                Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun PlayerLyricsPane(
    lyrics: @Composable (Modifier) -> Unit,
    captions: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        lyrics(Modifier.weight(1f).fillMaxWidth())
        if (captions != null) {
            Row(
                modifier = Modifier.fillMaxWidth().testTag("player-caption-actions"),
                horizontalArrangement = Arrangement.End,
            ) {
                captions()
            }
        }
    }
}

@Composable
private fun PlayerErrorBanner(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlayerStage(
    showLyrics: Boolean,
    modifier: Modifier = Modifier,
    cover: @Composable () -> Unit,
    lyrics: @Composable () -> Unit,
) {
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val size = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val travel = with(LocalDensity.current) { 16.dp.roundToPx() }
    AnimatedContent(
        targetState = showLyrics,
        modifier = modifier,
        transitionSpec = {
            val offset = if (targetState) travel else -travel
            ((fadeIn(effects) + slideInVertically(spatial) { offset }) togetherWith
                (fadeOut(effects) + slideOutVertically(spatial) { -offset })) using
                SizeTransform { _, _ -> size }
        },
        label = "now-playing-stage",
    ) { lyricsShown ->
        Box(
            Modifier.fillMaxWidth().then(
                if (lyricsShown != showLyrics) Modifier.clearAndSetSemantics {} else Modifier,
            ),
        ) {
            if (lyricsShown) lyrics() else cover()
        }
    }
}

@Composable
private fun CoverAndDetails(
    artwork: @Composable (modifier: Modifier, thumbnail: Boolean, onClick: (() -> Unit)?) -> Unit,
    details: @Composable (Boolean) -> Unit,
    onArtworkClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    dense: Boolean = false,
) {
    Column(
        modifier = modifier.padding(top = if (dense) 0.dp else 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (dense) 12.dp else 16.dp, Alignment.CenterVertically),
    ) {
        artwork(Modifier.weight(1f, fill = false).fillMaxWidth(), false, onArtworkClick)
        details(dense)
    }
}

@Composable
internal fun PlayerArtwork(
    song: Song,
    playing: Boolean,
    buffering: Boolean,
    modifier: Modifier,
    thumbnail: Boolean,
    onClick: (() -> Unit)?,
) {
    val haptics = rememberHaptics()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight, 440.dp)
        val shape = if (thumbnail) MaterialTheme.shapes.small else MaterialTheme.shapes.large
        val scale by animateFloatAsState(
            targetValue = if (playing || buffering || thumbnail) 1f else 0.96f,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "artwork-playback-scale",
        )
        val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        val shadow = with(LocalDensity.current) { if (thumbnail) 0f else 12.dp.toPx() }
        AnimatedContent(
            targetState = song,
            contentKey = { it.id },
            modifier = Modifier
                .size(side)
                .testTag(if (thumbnail) "player-cover-thumbnail" else "player-cover")
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.shape = shape
                    shadowElevation = shadow
                }
                .clip(shape)
                .then(
                    if (onClick == null) Modifier else Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = if (thumbnail) "查看封面" else "查看歌词",
                    ) { haptics.tap(); onClick() },
                ),
            transitionSpec = {
                (fadeIn(effects) + scaleIn(spatial, initialScale = 0.975f)) togetherWith fadeOut(effects)
            },
            label = "track-artwork",
        ) { track ->
            CoverArt(
                imageUrl = track.cover,
                modifier = Modifier.fillMaxSize(),
                shape = shape,
                seed = track.id.hashCode(),
                contentDescription = if (onClick != null) "${track.name} 封面".takeIf { track.id == song.id } else null,
            )
        }
    }
}

@Composable
internal fun PlayerSongDetails(song: Song, liked: Boolean, onToggleLike: () -> Unit, compact: Boolean) {
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    Row(
        modifier = Modifier.fillMaxWidth().testTag("player-track-details"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = song,
            contentKey = { it.id },
            modifier = Modifier.weight(1f),
            transitionSpec = { fadeIn(effects) togetherWith fadeOut(effects) },
            label = "track-details",
        ) { track ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    track.name,
                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmallEmphasized,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("player-track-title"),
                )
                Text(
                    track.artistText,
                    style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LikeButton(liked = liked, onToggle = onToggleLike, modifier = Modifier.size(48.dp).testTag("player-like"))
    }
}

@Composable
internal fun PlayerLyricsOptions(
    hasTranslation: Boolean,
    hasRomanization: Boolean,
    showTranslation: Boolean,
    showRomanization: Boolean,
    onShowTranslationChange: (Boolean) -> Unit,
    onShowRomanizationChange: (Boolean) -> Unit,
) {
    if (hasRomanization) {
        PlayerHeaderToggle(
            checked = showRomanization,
            onCheckedChange = onShowRomanizationChange,
            description = if (showRomanization) "隐藏音译" else "显示音译",
            modifier = Modifier.testTag("lyrics-romanization"),
        ) { Text("音", style = MaterialTheme.typography.labelLarge) }
    }
    if (hasTranslation) {
        PlayerHeaderToggle(
            checked = showTranslation,
            onCheckedChange = onShowTranslationChange,
            description = if (showTranslation) "隐藏译文" else "显示译文",
            modifier = Modifier.testTag("lyrics-translation"),
        ) { Text("译", style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
private fun PlayerHeaderToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val haptics = rememberHaptics()
    val colors = MaterialTheme.colorScheme
    val indicator by animateColorAsState(
        targetValue = if (checked) colors.secondaryContainer else colors.secondaryContainer.copy(alpha = 0f),
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "player-header-selection",
    )
    IconToggleButton(
        checked = checked,
        onCheckedChange = { haptics.toggle(it); onCheckedChange(it) },
        modifier = modifier.size(48.dp).semantics { contentDescription = description },
    ) {
        Box(
            modifier = Modifier.size(32.dp).background(indicator, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides if (checked) colors.onSecondaryContainer else colors.onSurfaceVariant,
                content = content,
            )
        }
    }
}

@Composable
internal fun PlayerControls(
    progress: Float,
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    buffering: Boolean,
    seeking: Boolean,
    compact: Boolean,
    playbackMode: PlaybackMode,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val haptics = rememberHaptics()
    val modeButton: @Composable () -> Unit = { PlayerModeButton(playbackMode, onCyclePlaybackMode) }
    val queueButton: @Composable () -> Unit = {
        IconButton(onClick = { haptics.tap(); onOpenQueue() }, modifier = Modifier.size(48.dp).testTag("player-queue")) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "播放队列", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val playSize = if (compact) 56.dp else 64.dp
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("player-dock")) {
        val separateActions = maxWidth < 48.dp * 4 + playSize
        val inlineTimeline = useInlineTimeline(compact, maxWidth, LocalDensity.current.fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            PlayerProgressSection(
                progress = progress,
                positionMs = positionMs,
                durationMs = durationMs,
                inlineTimeline = inlineTimeline,
                playing = playing,
                buffering = buffering,
                seeking = seeking,
                onSeekPreview = onSeekPreview,
                onSeekCommit = onSeekCommit,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!separateActions) modeButton()
                IconButton(onClick = { haptics.step(); onPrevious() }, modifier = Modifier.size(48.dp).testTag("player-previous")) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一首", modifier = Modifier.size(30.dp))
                }
                PlayPauseButton(
                    playing = playing,
                    onClick = onTogglePlay,
                    size = playSize,
                    modifier = Modifier.testTag("player-toggle-play"),
                )
                IconButton(onClick = { haptics.step(); onNext() }, modifier = Modifier.size(48.dp).testTag("player-next")) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "下一首", modifier = Modifier.size(30.dp))
                }
                if (!separateActions) queueButton()
            }
            if (separateActions) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    modeButton()
                    queueButton()
                }
            }
        }
    }
}

@Composable
private fun PlayerModeButton(mode: PlaybackMode, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    val label = when (mode) {
        PlaybackMode.Sequence -> "顺序播放"
        PlaybackMode.Heartbeat -> "心动模式"
        PlaybackMode.Shuffle -> "随机播放"
        PlaybackMode.SingleCycle -> "单曲循环"
    }
    val accessibility = LocalAccessibilityManager.current
    var previousMode by remember { mutableStateOf(mode) }
    var showFeedback by remember { mutableStateOf(false) }
    LaunchedEffect(mode) {
        // Heartbeat can finish asynchronously. Show the label when the applied mode changes.
        if (mode != previousMode) {
            previousMode = mode
            showFeedback = true
            delay(accessibility?.calculateRecommendedTimeoutMillis(1_500L, containsText = true) ?: 1_500L)
            showFeedback = false
        }
    }

    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val offset = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
    val origin = TransformOrigin(pivotFractionX = 0.5f, pivotFractionY = 1f)
    Layout(
        content = {
            IconButton(
                onClick = { haptics.step(); onClick() },
                modifier = Modifier.size(48.dp).testTag("player-mode").semantics {
                    contentDescription = "播放顺序"
                    stateDescription = label
                },
            ) {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        (scaleIn(spatial, initialScale = 0.75f) + fadeIn(effects)) togetherWith
                            (scaleOut(spatial, targetScale = 0.75f) + fadeOut(effects))
                    },
                    label = "playback-mode-icon",
                ) { shown ->
                    val icon = when (shown) {
                        PlaybackMode.Sequence -> Icons.Rounded.Repeat
                        PlaybackMode.Heartbeat -> Icons.Rounded.Favorite
                        PlaybackMode.Shuffle -> Icons.Rounded.Shuffle
                        PlaybackMode.SingleCycle -> Icons.Rounded.RepeatOne
                    }
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (shown == PlaybackMode.Sequence) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }
            AnimatedVisibility(
                visible = showFeedback,
                enter = slideInVertically(offset) { it / 3 } +
                    scaleIn(spatial, initialScale = 0.84f, transformOrigin = origin) + fadeIn(effects),
                exit = slideOutVertically(offset) { it / 5 } +
                    scaleOut(spatial, targetScale = 0.92f, transformOrigin = origin) + fadeOut(effects),
                label = "playback-mode-feedback",
            ) {
                val shape = MaterialTheme.shapes.extraSmall
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .shadow(2.dp, shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, shape)
                        .testTag("player-mode-feedback")
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        },
    ) { measurables, constraints ->
        val button = measurables[0].measure(constraints)
        val feedback = measurables.getOrNull(1)?.measure(Constraints())
        layout(button.width, button.height) {
            button.place(0, 0)
            if (feedback != null) {
                // Keep the overlay out of the dock's layout and within the player's start gutter.
                val start = ((button.width - feedback.width) / 2).coerceAtLeast(-16.dp.roundToPx())
                // Use the top padding of the hit target to leave room for the elapsed time above.
                feedback.placeRelative(start, 10.dp.roundToPx() - feedback.height)
            }
        }
    }
}

private fun useInlineTimeline(compact: Boolean, width: Dp, fontScale: Float): Boolean =
    compact && width >= 264.dp && fontScale <= 1.3f

@Composable
private fun PlayerProgressSection(
    progress: Float,
    positionMs: Long,
    durationMs: Long,
    inlineTimeline: Boolean,
    playing: Boolean,
    buffering: Boolean,
    seeking: Boolean,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: () -> Unit,
) {
    val haptics = rememberHaptics()
    val sliderState = rememberSliderState().apply { value = progress }
    val isWavy = playing && !buffering && !seeking && durationMs > 0L
    val amplitude by animateFloatAsState(
        targetValue = if (isWavy) 0.50f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "seek-amplitude",
    )
    val positionColor by animateColorAsState(
        targetValue = if (seeking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "seek-position-color",
    )
    val positionLabel: @Composable () -> Unit = {
        if (inlineTimeline && buffering) {
            LoadingIndicator(
                modifier = Modifier.size(16.dp).semantics { contentDescription = "正在缓冲" },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(formatDuration(positionMs), style = NocturnText.numeric, color = positionColor)
        }
    }
    val durationLabel: @Composable () -> Unit = {
        Text(formatDuration(durationMs), style = NocturnText.numeric, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val seekBar: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.height(48.dp), contentAlignment = Alignment.Center) {
            LinearWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                amplitude = { amplitude },
                wavelength = 36.dp,
                waveSpeed = if (isWavy) 10.dp else 0.dp,
            )
            Slider(
                state = sliderState,
                enabled = durationMs > 0L,
                onValueChange = onSeekPreview,
                onValueChangeFinished = { haptics.confirm(); onSeekCommit() },
                modifier = Modifier.fillMaxWidth().testTag("player-seek"),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                    disabledActiveTrackColor = Color.Transparent,
                    disabledInactiveTrackColor = Color.Transparent,
                ),
            )
        }
    }
    if (inlineTimeline) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            positionLabel()
            seekBar(Modifier.weight(1f))
            durationLabel()
        }
    } else {
        Column(Modifier.fillMaxWidth()) {
            seekBar(Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                positionLabel()
                if (buffering) {
                    LoadingIndicator(
                        modifier = Modifier.size(16.dp).semantics { contentDescription = "正在缓冲" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                durationLabel()
            }
        }
    }
}

@Composable
private fun PlayerEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(92.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "还没有正在播放的歌",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "去首页挑一首，今晚从这里开始",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
