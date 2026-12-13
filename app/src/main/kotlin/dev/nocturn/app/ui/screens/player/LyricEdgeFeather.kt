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

/** Apply the feather outside the oversized lyric canvas, in visible viewport coordinates. */
@Composable
internal fun Modifier.lyricEdgeFeather(target: Dp): Modifier {
    val height = animateDpAsState(target, tween(300), label = "lyric-edge-height")
    if (target == 0.dp && height.value == 0.dp) return this
    if (Build.VERSION.SDK_INT >= 33 && LocalView.current.isHardwareAccelerated) {
        return progressiveLyricFeather { height.value }
    }
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val band = height.value.toPx().coerceAtMost(size.height)
            val mask = if (band > 0f) Brush.verticalGradient(
                colors = listOf(Color.Black, Color.Transparent),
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
private fun Modifier.progressiveLyricFeather(height: () -> Dp): Modifier {
    val shader = remember { RuntimeShader(LyricEdgeShader) }
    return graphicsLayer {
        val band = height().toPx().coerceAtMost(size.height)
        renderEffect = if (band > 0f) {
            shader.setFloatUniform("bottom", size.height)
            shader.setFloatUniform("band", band)
            shader.setFloatUniform("radius", 3.dp.toPx())
            RenderEffect.createRuntimeShaderEffect(shader, "lyrics").asComposeRenderEffect()
        } else null
    }
}

// Only pixels in the feather band need the weighted blur samples. Scale premultiplied
// color and alpha together so the player's existing background shows through the edge.
private const val LyricEdgeShader = """
    uniform shader lyrics;
    uniform float bottom;
    uniform float band;
    uniform float radius;
    half4 main(float2 p) {
        half4 center = lyrics.eval(p);
        if (p.y <= bottom - band) return center;
        float fade = smoothstep(bottom - band, bottom, p.y);
        float r = radius * fade;
        float2 dx = float2(r, 0);
        float2 dy = float2(0, r);
        half4 sides = lyrics.eval(p-dx) + lyrics.eval(p+dx) + lyrics.eval(p-dy) + lyrics.eval(p+dy);
        half4 corners = lyrics.eval(p-dx-dy) + lyrics.eval(p+dx-dy) + lyrics.eval(p-dx+dy) + lyrics.eval(p+dx+dy);
        return (4.0 * center + 2.0 * sides + corners) * ((1.0 - fade) / 16.0);
    }
"""
