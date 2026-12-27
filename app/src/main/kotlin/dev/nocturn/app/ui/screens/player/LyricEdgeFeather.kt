package dev.nocturn.app.ui.screens.player

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Progressive bottom blur + alpha feather outside the oversized lyric canvas.
 * Timing and curve follow the dock/layout immersion transition so the edge never lags or snaps.
 * [maxBlurRadius] is the peak blur sigma at the extreme bottom edge; it shrinks smoothly to zero
 * as the feather band closes.
 */
@Composable
internal fun Modifier.lyricEdgeFeather(target: Dp, maxBlurRadius: Dp = 2.5.dp): Modifier {
    val height = animateDpAsState(
        target,
        tween(durationMillis = if (target == 0.dp) 400 else 300, easing = ImmersionEasing),
        label = "lyric-edge-height",
    )
    val openBand = remember { arrayOf(if (target > 0.dp) target else 32.dp) }
    if (target > 0.dp) openBand[0] = target
    if (target == 0.dp && height.value <= 0.05.dp) return this

    val openPx = openBand[0].coerceAtLeast(1.dp)
    if (Build.VERSION.SDK_INT >= 33 && LocalView.current.isHardwareAccelerated) {
        return progressiveLyricFeather(height::value, openPx, maxBlurRadius)
    }
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val band = height.value.toPx().coerceAtMost(size.height)
            val mask = if (band > 0.5f) Brush.verticalGradient(
                colorStops = featherAlphaStops(),
                startY = size.height - band,
                endY = size.height,
            ) else null
            onDrawWithContent {
                drawContent()
                if (mask != null) drawRect(mask, blendMode = BlendMode.DstIn)
            }
        }
}

@RequiresApi(33)
@Composable
private fun Modifier.progressiveLyricFeather(
    height: () -> Dp,
    openPx: Dp,
    maxBlurRadius: Dp,
): Modifier {
    val shader = remember { RuntimeShader(LyricEdgeShader) }
    return graphicsLayer {
        val currentDp = height()
        val band = currentDp.toPx().coerceAtMost(size.height)
        val openness = (currentDp / openPx).coerceIn(0f, 1f)
        if (band > 0.5f && openness > 0f) {
            shader.setFloatUniform("bottom", size.height)
            shader.setFloatUniform("band", band)
            // Radius decays with openness so both band and blur reach 0 together.
            val peakPx = maxBlurRadius.toPx() * openness
            shader.setFloatUniform("radius", peakPx)
            renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "lyrics").asComposeRenderEffect()
        } else {
            renderEffect = null
        }
    }
}

private fun featherAlphaStops() = arrayOf(
    0.0f to Color.Black,
    0.25f to Color.Black.copy(alpha = 0.96f),
    0.5f to Color.Black.copy(alpha = 0.75f),
    0.75f to Color.Black.copy(alpha = 0.3f),
    1.0f to Color.Transparent,
)

// Only pixels in the feather band need the weighted blur samples. Scale premultiplied
// color and alpha together so the player's existing background shows through the edge.
// Quadratic fade² on blur radius keeps the upper half of the band clear enough to read;
// blur concentrates at the bottom where alpha is already dissolving.
private const val LyricEdgeShader = """
    uniform shader lyrics;
    uniform float bottom;
    uniform float band;
    uniform float radius;
    half4 main(float2 p) {
        half4 center = lyrics.eval(p);
        if (p.y <= bottom - band) return center;
        float fade = smoothstep(bottom - band, bottom, p.y);
        float r = radius * fade * fade;
        if (r < 0.05) return center * (1.0 - fade);
        float2 dx = float2(r, 0);
        float2 dy = float2(0, r);
        half4 sides = lyrics.eval(p-dx) + lyrics.eval(p+dx) + lyrics.eval(p-dy) + lyrics.eval(p+dy);
        half4 corners = lyrics.eval(p-dx-dy) + lyrics.eval(p+dx-dy) + lyrics.eval(p-dx+dy) + lyrics.eval(p+dx+dy);
        return (4.0 * center + 2.0 * sides + corners) * ((1.0 - fade) / 16.0);
    }
"""
