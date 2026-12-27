package com.mocharealm.accompanist.lyrics.ui.internal.effects

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.constrainHeight
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LocalLyricsMotionConfig
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsMotionConfig
import kotlin.math.roundToInt

/** Captions own their transition lifetime independently of playback follow requests. */
internal class LyricsCaptionTransitions {
    val states = mutableStateMapOf<Any, MutableTransitionState<Boolean>>()
    val idle get() = states.values.all { it.isIdle }
}

internal val LocalLyricsCaptionTransitions = staticCompositionLocalOf<LyricsCaptionTransitions?> { null }

/**
 * Transition owns size and effects together, so exit content survives until both have settled.
 * Reveal blur uses the shared sub-pixel cache and fades out on its own smoothstep curve so text is
 * crisp before reaching full opacity (no opaque-but-blurred phase, no per-instance 64 BlurEffects).
 */
@Composable
internal fun LyricsReveal(
    visible: Boolean,
    animateInitial: Boolean = false,
    keepContent: Boolean = false,
    origin: TransformOrigin = TransformOrigin.Center,
    motionConfig: LyricsMotionConfig = LocalLyricsMotionConfig.current,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val maxBlurPx = with(density) { motionConfig.revealMaxBlur.toPx() }
    val visibility = remember { MutableTransitionState(if (animateInitial) false else visible) }
    visibility.targetState = visible
    val captionTransitions = LocalLyricsCaptionTransitions.current
    if (keepContent && captionTransitions != null) {
        DisposableEffect(captionTransitions, visibility) {
            captionTransitions.states[visibility] = visibility
            onDispose { captionTransitions.states.remove(visibility) }
        }
    }
    val transition = rememberTransition(visibility, label = "lyricsVisibility")
    val progress =
        transition.animateFloat(
            transitionSpec = { motionConfig.revealAnimationSpec() },
            label = "lyricsReveal",
        ) {
            if (it) 1f else 0f
        }
    // Retain the fixed-size content until this same progress has completely settled.
    if (keepContent || visibility.currentState || visibility.targetState) {
        Box(
            Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0))
                    val height =
                        constraints.constrainHeight(
                            (placeable.height * progress.value.coerceIn(0f, 1f)).roundToInt()
                        )
                    val offset = ((height - placeable.height) * origin.pivotFractionY).roundToInt()
                    val visualLines = mutableMapOf<AlignmentLine, Int>(
                        LyricsVisualTop to offset,
                        LyricsVisualBottom to placeable.height + offset,
                    )
                    layout(
                        placeable.width,
                        height,
                        visualLines,
                    ) {
                        // Alignment queries can force child placement. Do them after this
                        // parent is placed, when Android's spatial index knows the parent.
                        val top = placeable[LyricsVisualTop].let {
                            if (it == AlignmentLine.Unspecified) 0 else minOf(0, it)
                        }
                        val bottom = placeable[LyricsVisualBottom].let {
                            if (it == AlignmentLine.Unspecified) placeable.height
                            else maxOf(placeable.height, it)
                        }
                        val hidden = progress.value <= 0f
                        visualLines[LyricsVisualTop] = if (hidden) 0 else top + offset
                        visualLines[LyricsVisualBottom] = if (hidden) 0 else bottom + offset
                        placeable.place(0, offset)
                    }
                }
                .lyricsVisualLayer(
                    observePaint = { progress.value },
                    outsetsProvider = {
                        val r = motionConfig.revealBlurRadiusPx(progress.value, maxBlurPx)
                        if (LyricsBlurCache.shouldBlur(r)) {
                            val o = (r * motionConfig.blurOutsetMultiplier).toDp()
                            LayerOutsets(o, o, o, o)
                        } else {
                            LayerOutsets.Zero
                        }
                    },
                ) {
                    val value = progress.value
                    transformOrigin = origin
                    scaleX = motionConfig.revealScale(value)
                    scaleY = scaleX
                    alpha = motionConfig.revealAlpha(value)
                    val r = motionConfig.revealBlurRadiusPx(value, maxBlurPx)
                    renderEffect = LyricsBlurCache.effect(r)
                }
        ) {
            content()
        }
    }
}
