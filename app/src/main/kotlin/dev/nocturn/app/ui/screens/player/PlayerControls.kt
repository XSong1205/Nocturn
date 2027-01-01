@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.theme.NocturnText
import dev.nocturn.app.ui.util.formatDuration
import kotlin.math.roundToInt

internal const val SecondaryControlContainerAlpha = 0.10f

/** Visual rhythm of the Now Playing playback dock. */
internal enum class PlayerDockStyle {
    Standard,
    LandscapeCover,
    LandscapeLyrics,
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
    modeButton: @Composable () -> Unit,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit,
    lyricsVisible: Boolean = false,
    onLyricsVisibleChange: ((Boolean) -> Unit)? = null,
    extraAction: (@Composable () -> Unit)? = null,
    supportingPopup: (@Composable () -> Unit)? = null,
    dockStyle: PlayerDockStyle = PlayerDockStyle.Standard,
) {
    val haptics = rememberHaptics()
    val queueButton: @Composable () -> Unit = {
        IconButton(
            onClick = { haptics.tap(); onOpenQueue() },
            modifier = Modifier.size(48.dp).testTag("player-queue"),
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = "播放队列",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("player-dock")) {
        if (dockStyle == PlayerDockStyle.LandscapeLyrics) {
            // Slim single-row transport under the landscape lyrics so it never covers the active line.
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onLyricsVisibleChange != null) {
                        PlayerLyricsAction(lyricsVisible, onLyricsVisibleChange)
                    }
                    PlayerSkipButton(
                        icon = Icons.Rounded.SkipPrevious,
                        description = "上一首",
                        compact = true,
                        onClick = { haptics.step(); onPrevious() },
                        modifier = Modifier.testTag("player-previous"),
                    )
                    PlayerPrimaryButton(
                        playing = playing,
                        compact = true,
                        onClick = onTogglePlay,
                    )
                    PlayerSkipButton(
                        icon = Icons.Rounded.SkipNext,
                        description = "下一首",
                        compact = true,
                        onClick = { haptics.step(); onNext() },
                        modifier = Modifier.testTag("player-next"),
                    )
                    extraAction?.invoke()
                    queueButton()
                }
                supportingPopup?.invoke()
            }
            return@BoxWithConstraints
        }
        if (dockStyle == PlayerDockStyle.LandscapeCover) {
            // Phone landscape follows a wide horizontal dock rhythm: full-width progress bar on
            // top, widely spaced transport in the middle, and ungrouped utility actions below.
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlayerProgressSection(
                    progress = progress,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    inlineTimeline = false,
                    playing = playing,
                    buffering = buffering,
                    seeking = seeking,
                    onSeekPreview = onSeekPreview,
                    onSeekCommit = onSeekCommit,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerSkipButton(
                        icon = Icons.Rounded.SkipPrevious,
                        description = "上一首",
                        compact = true,
                        onClick = { haptics.step(); onPrevious() },
                        modifier = Modifier.testTag("player-previous"),
                    )
                    PlayerPrimaryButton(
                        playing = playing,
                        compact = true,
                        onClick = onTogglePlay,
                    )
                    PlayerSkipButton(
                        icon = Icons.Rounded.SkipNext,
                        description = "下一首",
                        compact = true,
                        onClick = { haptics.step(); onNext() },
                        modifier = Modifier.testTag("player-next"),
                    )
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (extraAction != null) Arrangement.SpaceEvenly else Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onLyricsVisibleChange != null) {
                            PlayerLyricsAction(lyricsVisible, onLyricsVisibleChange)
                        }
                        modeButton()
                        extraAction?.invoke()
                        queueButton()
                    }
                    supportingPopup?.invoke()
                }
            }
            return@BoxWithConstraints
        }
        val compactTransport = compact || maxWidth < 240.dp
        val inlineActions = compact && maxWidth >= 264.dp && extraAction == null
        val inlineTimeline = useInlineTimeline(compact || extraAction != null, maxWidth, LocalDensity.current.fontScale)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                modifier = Modifier.widthIn(max = 344.dp).fillMaxWidth()
                    .padding(top = if (compact) 4.dp else 12.dp),
                horizontalArrangement = if (inlineActions) Arrangement.SpaceBetween else
                    Arrangement.spacedBy(if (compactTransport) 12.dp else 16.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (inlineActions) modeButton()
                PlayerSkipButton(
                    icon = Icons.Rounded.SkipPrevious,
                    description = "上一首",
                    compact = compactTransport,
                    onClick = { haptics.step(); onPrevious() },
                    modifier = Modifier.testTag("player-previous"),
                )
                PlayerPrimaryButton(
                    playing = playing,
                    compact = compactTransport,
                    onClick = onTogglePlay,
                )
                PlayerSkipButton(
                    icon = Icons.Rounded.SkipNext,
                    description = "下一首",
                    compact = compactTransport,
                    onClick = { haptics.step(); onNext() },
                    modifier = Modifier.testTag("player-next"),
                )
                if (inlineActions) queueButton()
            }
            if (!inlineActions) {
                val grouped = !compact || extraAction != null
                val capsule = if (!grouped) Modifier else Modifier
                    .testTag("player-supporting-actions")
                    .background(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = SecondaryControlContainerAlpha),
                        MaterialTheme.shapes.extraLarge,
                    )
                    .padding(horizontal = 12.dp, vertical = if (compact) 2.dp else 8.dp)
                val gap = when {
                    compact -> 4.dp
                    extraAction != null -> 12.dp
                    else -> 24.dp
                }
                Box(Modifier.padding(top = gap), contentAlignment = Alignment.Center) {
                    Row(
                        modifier = capsule,
                        horizontalArrangement = Arrangement.spacedBy(if (grouped) 2.dp else 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onLyricsVisibleChange != null) {
                            PlayerLyricsAction(lyricsVisible, onLyricsVisibleChange)
                        }
                        modeButton()
                        extraAction?.invoke()
                        queueButton()
                    }
                    supportingPopup?.invoke()
                }
            }
        }
    }
}

@Composable
private fun PlayerLyricsAction(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    val colors = MaterialTheme.colorScheme
    IconToggleButton(
        checked = checked,
        onCheckedChange = { haptics.toggle(it); onCheckedChange(it) },
        modifier = Modifier.size(48.dp).testTag("player-toggle-lyrics").semantics {
            contentDescription = if (checked) "收起歌词" else "查看歌词"
        },
    ) {
        Icon(
            if (checked) Icons.Rounded.Lyrics else Icons.Outlined.Lyrics,
            contentDescription = null,
            tint = if (checked) colors.primary else colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlayerPrimaryButton(playing: Boolean, compact: Boolean, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val height = if (compact) 56.dp else 72.dp
    val width = if (compact) 56.dp else 88.dp
    // One spring owns the container shape. Letting Material's icon-button shape animator also
    // re-key on every changing corner value made press and play/pause spring fight each other.
    val corner by animateDpAsState(
        targetValue = if (playing) height / 3 else height / 2,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "play-pause-corner",
    )
    val shape = RoundedCornerShape(corner)
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    Box(
        modifier = Modifier
            .size(width, height)
            .testTag("player-toggle-play")
            .clip(shape)
            .background(colors.primary, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClickLabel = if (playing) "暂停" else "播放",
                onClick = { haptics.confirm(); onClick() },
            )
            .semantics { contentDescription = if (playing) "暂停" else "播放" },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = playing,
            transitionSpec = {
                (fadeIn(effects) + scaleIn(spatial, initialScale = 0.8f)) togetherWith fadeOut(effects)
            },
            label = "play-pause-icon",
        ) { isPlaying ->
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier.size(if (compact) 28.dp else 36.dp),
            )
        }
    }
}

@Composable
private fun PlayerSkipButton(
    icon: ImageVector,
    description: String,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (compact) {
        IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(28.dp))
        }
    } else {
        val colors = MaterialTheme.colorScheme
        FilledTonalIconButton(
            onClick = onClick,
            modifier = modifier.size(56.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = colors.onSurface.copy(alpha = SecondaryControlContainerAlpha),
                contentColor = colors.onSurface,
            ),
        ) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(28.dp))
        }
    }
}

internal fun useInlineTimeline(compact: Boolean, width: Dp, fontScale: Float): Boolean =
    compact && width >= 264.dp && fontScale <= 1.3f

@Composable
internal fun PlayerProgressSection(
    progress: Float,
    positionMs: Long,
    durationMs: Long,
    inlineTimeline: Boolean,
    playing: Boolean,
    buffering: Boolean,
    seeking: Boolean,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: () -> Unit,
    showTimeLabels: Boolean = true,
) {
    val haptics = rememberHaptics()
    val sliderState = rememberSliderState().apply { value = progress }
    val canSeek = durationMs > 0L
    val isWavy = playing && !buffering && !seeking && canSeek
    val colors = MaterialTheme.colorScheme
    val trackHeight = 4.dp
    val trackStroke = Stroke(
        width = with(LocalDensity.current) { trackHeight.toPx() },
        cap = StrokeCap.Round,
    )
    val sliderColors = SliderDefaults.colors(inactiveTrackColor = colors.outline)
    val wavyTrackColors = sliderColors.copy(activeTrackColor = Color.Transparent)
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
        Slider(
            state = sliderState,
            enabled = canSeek,
            onValueChange = onSeekPreview,
            onValueChangeFinished = { haptics.confirm(); onSeekCommit() },
            modifier = modifier.height(48.dp).testTag("player-seek")
                .semantics { contentDescription = "播放进度" },
            colors = sliderColors,
            track = { state ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    SliderDefaults.Track(
                        sliderState = state,
                        modifier = Modifier.height(trackHeight),
                        enabled = canSeek,
                        colors = if (isWavy) wavyTrackColors else sliderColors,
                        drawStopIndicator = null,
                    )
                    if (isWavy) {
                        LinearWavyProgressIndicator(
                            progress = { state.value },
                            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {}.drawWithContent {
                                // The wave's round cap can extend past the slider's pixel-rounded thumb center.
                                val thumbCenter = (size.width * state.value).roundToInt().toFloat()
                                if (layoutDirection == LayoutDirection.Ltr) {
                                    clipRect(right = thumbCenter) { this@drawWithContent.drawContent() }
                                } else {
                                    clipRect(left = size.width - thumbCenter) { this@drawWithContent.drawContent() }
                                }
                            },
                            color = colors.primary,
                            trackColor = Color.Transparent,
                            stroke = trackStroke,
                            trackStroke = trackStroke,
                            stopSize = 0.dp,
                            amplitude = { 0.45f },
                            wavelength = 36.dp,
                            waveSpeed = 10.dp,
                        )
                    }
                }
            },
        )
    }
    if (inlineTimeline) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showTimeLabels) positionLabel()
            seekBar(Modifier.weight(1f))
            if (showTimeLabels) durationLabel()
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
