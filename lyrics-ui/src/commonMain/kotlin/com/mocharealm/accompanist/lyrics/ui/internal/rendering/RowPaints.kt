package com.mocharealm.accompanist.lyrics.ui.internal.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*

internal const val FocusedRowUnlitAlpha = 0.2f

/** Color-dependent paints are cached; glow blur effects come from the shared LyricsBlurCache. */
internal class RowPaints(color: Color) {
    val shadows =
        Array(65) { index ->
            val strength = index / 64f
            Shadow(color.copy(alpha = color.alpha * 0.4f * strength), Offset.Zero, 10f * strength)
        }
    val phoneticColor = color
    val debugStroke = Stroke(1f)
}
