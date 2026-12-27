package com.mocharealm.accompanist.lyrics.ui.composable.lyrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TransformOrigin
import com.mocharealm.accompanist.lyrics.ui.internal.effects.LyricsBlurCache
import com.mocharealm.accompanist.lyrics.ui.internal.effects.lyricsVisualLayer

/**
 * Animated opacity of the row layer that owns the current composition. Per-word alpha is drawn
 * inside this layer, so it has to be divided by this value to keep the effective opacity continuous
 * while the layer fades between focused and inactive states.
 */
internal val LocalLyricsRowAlpha = staticCompositionLocalOf<() -> Float> { { 1f } }

/**
 * One lyric row. Interface defaults (`activeAlpha`, `inactiveAlpha`, `modifier`, etc.) stay
 * compatible with upstream; motion curves and blur pooling are tuned via [motionConfig].
 */
@Composable
fun LyricsLineItem(
    isFocused: Boolean,
    isRightAligned: Boolean,
    onLineClicked: () -> Unit,
    onLinePressed: () -> Unit,
    blurRadius: () -> Float,
    modifier: Modifier = Modifier,
    activeAlpha: Float = 1f,
    inactiveAlpha: Float = 0.4f,
    blendMode: BlendMode = BlendMode.SrcOver,
    isInteractive: Boolean = true,
    interaction: (@Composable (() -> Unit) -> Modifier)? = null,
    motionConfig: LyricsMotionConfig = LocalLyricsMotionConfig.current,
    content: @Composable () -> Unit,
) {
    val scaleState by animateFloatAsState(
        targetValue = if (isFocused) motionConfig.focusedScale else motionConfig.unfocusedScale,
        animationSpec = motionConfig.scaleAnimationSpec(isFocused),
        label = "scale",
    )

    val alphaState by animateFloatAsState(
        targetValue = if (isFocused) activeAlpha else inactiveAlpha,
        animationSpec = motionConfig.alphaAnimationSpec(isFocused),
        label = "alpha",
    )

    Box(
        modifier =
            modifier.fillMaxWidth().lyricsVisualLayer(
                observePaint = {
                    alphaState
                    blurRadius()
                },
                outsetsProvider = {
                    val radius = blurRadius().takeIf { it.isFinite() && it > 0f } ?: 0f
                    if (LyricsBlurCache.shouldBlur(radius)) {
                        val o = (radius * motionConfig.blurOutsetMultiplier).toDp()
                        LayerOutsets(o, o, o, o)
                    } else {
                        LayerOutsets.Zero
                    }
                },
            ) {
                scaleX = scaleState
                scaleY = scaleState
                alpha = alphaState
                transformOrigin = TransformOrigin(if (isRightAligned) 1f else 0f, 1f)
                this.blendMode = blendMode
                compositingStrategy = CompositingStrategy.Auto

                val radius = blurRadius().takeIf { it.isFinite() } ?: 0f
                renderEffect = LyricsBlurCache.effect(radius)
            },
    ) {
        CompositionLocalProvider(LocalLyricsRowAlpha provides { alphaState }) {
            // Clip the ripple, never the lyrics that can draw beyond their animated layout height.
            if (isInteractive)
                Box(
                    Modifier.matchParentSize()
                        .clip(MaterialTheme.shapes.small)
                        .then(
                            interaction?.invoke(onLineClicked)
                                ?: Modifier.combinedClickable(
                                    onClick = onLineClicked,
                                    onLongClick = onLinePressed,
                                ),
                        ),
                )
            content()
        }
    }
}
