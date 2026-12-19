package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun Modifier.lyricEdgeFeather(target: Dp): Modifier {
    val height = animateDpAsState(target, tween(300), label = "lyric-edge-height")
    if (target == 0.dp && height.value == 0.dp) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val band = height.value.toPx().coerceAtMost(size.height)
        val mask = if (band > 0f) Brush.verticalGradient(
            listOf(Color.Black, Color.Transparent), startY = size.height - band, endY = size.height,
        ) else null
        onDrawWithContent {
            drawContent()
            if (mask != null) drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }
}
