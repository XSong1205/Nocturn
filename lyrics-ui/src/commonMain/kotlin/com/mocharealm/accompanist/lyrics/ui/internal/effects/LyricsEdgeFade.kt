package com.mocharealm.accompanist.lyrics.ui.internal.effects

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsFade
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.lyricsSmoothstep

private val FadeStops = floatArrayOf(0f, 0.15f, 0.3f, 0.5f, 0.7f, 0.85f, 1f)

/** Apply inside an offscreen layer so the masks affect only the lyrics. */
internal fun Modifier.lyricsEdgeFade(top: LyricsFade, bottom: LyricsFade, anchor: Dp) =
    drawWithCache {
        fun LyricsFade.length(): Float = when (this) {
            is LyricsFade.Fixed -> length.toPx()
            is LyricsFade.Fraction -> size.height * fraction
            is LyricsFade.ToAnchor -> (anchor - inset).toPx()
        }.coerceIn(0f, size.height)

        val topLength = top.length()
        val bottomLength = bottom.length()
        // Smoothstep alpha ramps instead of a single linear gradient: zero slope at both ends of
        // each fade band removes the visible seam where a scrolling row suddenly starts fading.
        val topBrush = if (topLength > 0f) Brush.verticalGradient(
            colorStops = Array(FadeStops.size) { i ->
                val t = FadeStops[i]
                t to Color.White.copy(alpha = lyricsSmoothstep(t))
            },
            startY = 0f,
            endY = topLength,
        ) else null
        val bottomBrush = if (bottomLength > 0f) Brush.verticalGradient(
            colorStops = Array(FadeStops.size) { i ->
                val t = FadeStops[i]
                t to Color.White.copy(alpha = 1f - lyricsSmoothstep(t))
            },
            startY = size.height - bottomLength,
            endY = size.height,
        ) else null
        onDrawWithContent {
            drawContent()
            topBrush?.let { drawRect(it, blendMode = BlendMode.DstIn) }
            bottomBrush?.let { drawRect(it, blendMode = BlendMode.DstIn) }
        }
    }
