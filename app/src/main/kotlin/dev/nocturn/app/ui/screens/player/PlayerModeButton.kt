@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.HeartbeatModeIcon
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.PlaybackMode
import kotlinx.coroutines.delay

@Composable
internal fun PlayerModeButton(mode: PlaybackMode, heartbeatLoading: Boolean, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    val label = when (mode) {
        PlaybackMode.Sequence -> "顺序播放"
        PlaybackMode.Heartbeat -> if (heartbeatLoading) "心动模式开启中" else "心动模式"
        PlaybackMode.Shuffle -> "随机播放"
        PlaybackMode.SingleCycle -> "单曲循环"
    }
    val accessibility = LocalAccessibilityManager.current
    var previousMode by remember { mutableStateOf(mode) }
    var showFeedback by remember { mutableStateOf(false) }
    LaunchedEffect(mode, heartbeatLoading) {
        if (mode != previousMode || (mode == PlaybackMode.Heartbeat && heartbeatLoading)) {
            previousMode = mode
            showFeedback = true
            if (!heartbeatLoading) {
                delay(accessibility?.calculateRecommendedTimeoutMillis(1_500L, containsText = true) ?: 1_500L)
                showFeedback = false
            }
        } else if (showFeedback) {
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
                    val tint = if (shown == PlaybackMode.Sequence) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    if (shown == PlaybackMode.Heartbeat) {
                        HeartbeatModeIcon(contentDescription = null, tint = tint)
                    } else {
                        val icon = when (shown) {
                            PlaybackMode.Sequence -> Icons.Rounded.Repeat
                            PlaybackMode.Shuffle -> Icons.Rounded.Shuffle
                            PlaybackMode.SingleCycle -> Icons.Rounded.RepeatOne
                            PlaybackMode.Heartbeat -> error("Handled above")
                        }
                        Icon(icon, contentDescription = null, tint = tint)
                    }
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
                // Anchor the label over the icon without changing the row height.
                val start = ((button.width - feedback.width) / 2).coerceAtLeast(-16.dp.roundToPx())
                feedback.placeRelative(start, 10.dp.roundToPx() - feedback.height)
            }
        }
    }
}
