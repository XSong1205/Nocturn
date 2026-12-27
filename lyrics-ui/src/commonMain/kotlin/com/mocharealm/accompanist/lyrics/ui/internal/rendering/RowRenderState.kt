package com.mocharealm.accompanist.lyrics.ui.internal.rendering

import androidx.compose.ui.graphics.*
import com.mocharealm.accompanist.lyrics.ui.internal.effects.SmoothSweepInterpolator
import com.mocharealm.accompanist.lyrics.ui.preparation.PreparedRow

/** Mutable draw cursor and reusable paints belong to one rendering host. */
internal class RowRenderState(private val row: PreparedRow) {
    internal var sweepCursor = 0
    internal var previousTime = Int.MIN_VALUE
    internal val layerPaint = Paint()
    private val cursorHolder = intArrayOf(0)
    private val sweep = SmoothSweepInterpolator(
        sweepStarts = row.sweepStarts,
        sweepEnds = row.sweepEnds,
        sweepLeft = row.sweepLeft,
        sweepRight = row.sweepRight,
        sweepFadeWidth = row.sweepFadeWidth,
        rtl = row.rtl,
        fallbackX = row.bounds.left,
    )
    private var cachedMaskAlpha = Float.NaN
    private var cachedMask: Brush? = null

    internal fun mask(unlitAlpha: Float): Brush {
        val alpha = if (unlitAlpha.isFinite()) unlitAlpha.coerceIn(0f, 1f) else FocusedRowUnlitAlpha
        cachedMask?.let { if (cachedMaskAlpha == alpha) return it }
        val brush = Brush.horizontalGradient(
            if (row.rtl) listOf(Color.White.copy(alpha = alpha), Color.White)
            else listOf(Color.White, Color.White.copy(alpha = alpha)),
            startX = -row.sweepFadeWidth / 2f,
            endX = row.sweepFadeWidth / 2f,
        )
        cachedMaskAlpha = alpha
        cachedMask = brush
        return brush
    }

    internal fun sweepCenter(now: Int): Float {
        val position = sweep.positionAt(now, cursorHolder)
        sweepCursor = cursorHolder[0]
        previousTime = now
        return position
    }
}
