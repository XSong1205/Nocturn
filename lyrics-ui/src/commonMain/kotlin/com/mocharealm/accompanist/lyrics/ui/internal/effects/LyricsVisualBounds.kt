package com.mocharealm.accompanist.lyrics.ui.internal.effects

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp

// Alignment lines propagate through Columns/Boxes with their placement offsets. They describe
// retained drawing space, independently of the shrinking height consumed by list layout.
internal val LyricsVisualTop = HorizontalAlignmentLine(::minOf)
internal val LyricsVisualBottom = HorizontalAlignmentLine(::maxOf)

/**
 * Shared row/caption layer host. [outsetsProvider] lets callers size offscreen padding to the
 * *current* blur radius (zero when sharp) instead of padding every row by a fixed 24 dp on all sides.
 */
internal fun Modifier.lyricsVisualLayer(
    observePaint: () -> Unit,
    outsetsProvider: GraphicsLayerScope.() -> LayerOutsets = { LayerOutsets.Zero },
    block: GraphicsLayerScope.() -> Unit,
): Modifier =
    lyricsLayerPaintObserver(observePaint).layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        layout(child.width, child.height) {
            // Querying descendants during measure can place them before their parent enters
            // Android's RectList. Retained drawing bounds only belong to the placement layer.
            val top =
                child[LyricsVisualTop].let { if (it == AlignmentLine.Unspecified) 0 else minOf(0, it) }
            val bottom =
                child[LyricsVisualBottom].let {
                    if (it == AlignmentLine.Unspecified) child.height else maxOf(child.height, it)
                }
            val baseTopOutset = (-top).toDp()
            val baseBottomOutset = (bottom - child.height).toDp()
            child.placeWithLayer(0, 0) {
                block()
                clip = false
                val extra = outsetsProvider()
                this.outsets =
                    if (extra == LayerOutsets.Zero && baseTopOutset == 0.dp && baseBottomOutset == 0.dp) {
                        LayerOutsets.Zero
                    } else {
                        LayerOutsets(
                            left = extra.left,
                            top = baseTopOutset + extra.top,
                            right = extra.right,
                            bottom = baseBottomOutset + extra.bottom,
                        )
                    }
            }
        }
    }

// Skia records the paint for a layer with outsets in its parent's display list. Observing only
// the child layer's properties leaves that recorded alpha/filter unchanged. Observe those values
// in the parent draw scope too; text rasters and layout remain cached. Android's RenderNode
// applies these properties directly and needs no additional draw observation.
internal expect fun Modifier.lyricsLayerPaintObserver(observePaint: () -> Unit): Modifier
