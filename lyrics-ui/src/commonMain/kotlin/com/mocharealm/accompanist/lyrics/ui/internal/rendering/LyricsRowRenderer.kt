package com.mocharealm.accompanist.lyrics.ui.internal.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.drawText
import com.mocharealm.accompanist.lyrics.ui.internal.diagnostics.traceLyrics
import com.mocharealm.accompanist.lyrics.ui.internal.effects.highlightGlowEnvelope
import com.mocharealm.accompanist.lyrics.ui.internal.effects.revealAlpha
import com.mocharealm.accompanist.lyrics.ui.preparation.LineVariantBinding
import com.mocharealm.accompanist.lyrics.ui.preparation.PreparedRow

/**
 * Per-unit blend between the two geometries of one line. Units that keep their row slide towards
 * their compact x; units whose row changes are painted by both copies with complementary reveal.
 */
internal class UnitBlend(
    private val binding: LineVariantBinding,
    private val alignment: Float,
    /** True when this draw paints the aligned geometry of the row. */
    private val alignedCopy: Boolean,
) {
    private fun reveal(unit: Int): Float =
        revealAlpha(if (alignedCopy) alignment else 1f - alignment, alphaEndFraction = 1f)

    fun visible(unit: Int): Boolean = alignedCopy || !binding.slides(unit)

    fun alpha(unit: Int): Float = if (binding.slides(unit)) 1f else reveal(unit)

    fun scale(unit: Int): Float = 1f

    fun dx(unit: Int): Float =
        if (alignedCopy && binding.slides(unit)) binding.slideOffset(unit, alignment) else 0f
}

internal fun DrawScope.drawPreparedRow(
    row: PreparedRow,
    time: Int,
    state: RowRenderState,
    color: Color,
    paints: RowPaints,
    debug: Boolean,
    layers: PreparedRowLayers? = null,
    glows: RowGlowLayers? = null,
    drawOriginal: Boolean = true,
    drawPhonetics: Boolean = true,
    blend: UnitBlend? = null,
    dimUnlit: Boolean = true,
    unlitAlpha: Float = FocusedRowUnlitAlpha,
    layerAlpha: () -> Float = { 1f },
) {
    traceLyrics(if (drawOriginal) "Lyrics.drawRow" else "Lyrics.drawPhonetics") {
        val canvas = drawContext.canvas
        // Non-focused rows are dimmed once by their row layer (inactiveAlpha); multiplying unlit
        // syllables by a second alpha made upcoming karaoke rows render near-invisible (~0.08 alpha).
        val unlit = inactiveWord(row, time) && dimUnlit
        // The enclosing [LyricsLineItem] fades its layer from inactiveAlpha to 1 while the row
        // becomes focused. Word alpha lives inside that layer; applying unlitAlpha uncompensated
        // made an upcoming row drop to inactiveAlpha × unlitAlpha for a frame (a visible blink)
        // before the layer animation caught up. Divide it out so effective opacity is continuous.
        val layerOpacity = layerAlpha()
        val maskUnlitAlpha = compensatedUnlitAlpha(layerOpacity, unlitAlpha, dimUnlit = true)
        val effectiveUnlitAlpha = if (dimUnlit) maskUnlitAlpha else unlitAlpha
        val alpha = if (unlit) effectiveUnlitAlpha else 1f
        val drawColor = if (unlit) color.copy(alpha = color.alpha * alpha) else color
        val phoneticColor =
            if (unlit) paints.phoneticColor.copy(alpha = paints.phoneticColor.alpha * alpha)
            else paints.phoneticColor
        val masked = row.animated && time >= row.start && time < row.sweepEnd
        if (masked) {
            // Pronunciation has no glow or lift. Its separate reveal only needs a caption-sized
            // sweep layer, rather than another buffer covering the entire original text row.
            val bounds = if (drawOriginal) row.bounds else row.bounds.copy(
                top = row.top + row.height - row.phoneticHeight - 2f,
                bottom = row.top + row.height + 2f,
            )
            canvas.saveLayer(bounds, state.layerPaint)
        }
        try {
            var flat = row.unitStart
            if (drawOriginal) for (runIndex in row.runs.indices) {
                val run = row.runs[runIndex]
                for (groupIndex in run.groups.indices) {
                    val group = run.groups[groupIndex]
                    val groupUnitStart = flat
                    flat += group.units.size
                    val cachedGroup = layers?.runs?.get(runIndex)?.get(groupIndex)
                    val staticText = group.staticText
                    if (
                        !debug &&
                            blend == null &&
                            staticText != null &&
                            (!row.animated ||
                                time < group.sourceStart ||
                                time >= group.effectsEnd ||
                                (!group.awesome && group.commonSource))
                    ) {
                        val progress =
                            if (!row.animated) 1f
                            else
                                ((time.toDouble() - group.sourceStart) / 700f)
                                    .toFloat()
                                    .coerceIn(0f, 1f)
                        val lift =
                            if (time >= group.effectsEnd || !row.animated) 0f
                            else if (group.effects.lift) 4f * (1f - progress) * (1f - progress)
                            else 0f
                        translate(group.staticPosition.x, group.staticPosition.y + lift) {
                            if (cachedGroup?.combined != null)
                                with(cachedGroup.combined) { draw(alpha) }
                            else with(run.profile) { draw(staticText, drawColor, Shadow.None) }
                        }
                        continue
                    }
                    val groupShadowIndex =
                        if (group.effects.glow && group.effects.glowAsGroup) {
                            val progress =
                                if (!row.animated) 1f
                                else
                                    ((time.toDouble() - group.start) / group.animationDuration)
                                        .toFloat()
                                        .coerceIn(0f, 1f)
                            (highlightGlowEnvelope(progress) * 64f).toInt()
                        } else 0
                    for (unitIndex in group.units.indices) {
                        val unit = group.units[unitIndex]
                        val slot = groupUnitStart + unitIndex
                        if (blend != null && !blend.visible(slot)) continue
                        val progress =
                            if (!row.animated) 1f
                            else
                                ((time.toDouble() - unit.animationStart) / group.animationDuration)
                                    .toFloat()
                                    .coerceIn(0f, 1f)
                        val liftProgress =
                            if (!row.animated) 1f
                            else
                                ((time.toDouble() - unit.animation.timing.start) / 700f)
                                    .toFloat()
                                    .coerceIn(0f, 1f)
                        val lift =
                            if (group.effects.lift) 4f * (1f - liftProgress) * (1f - liftProgress)
                            else 0f
                        val scale =
                            if (group.effects.scale) 1f + group.swell.transform(progress) else 1f
                        val shadowIndex =
                            when {
                                !group.effects.glow -> 0
                                group.effects.glowAsGroup -> groupShadowIndex
                                else -> (highlightGlowEnvelope(progress) * 64f).toInt()
                            }
                        val unitAlpha = blend?.alpha(slot) ?: 1f
                        val unitScale = blend?.scale(slot) ?: 1f
                        val unitDx = blend?.dx(slot) ?: 0f
                        withTransform({
                            // The reveal scales about the unit itself; the group swell keeps its
                            // own pivot, so both are applied as separate uniform scales.
                            if (unitScale != 1f)
                                scale(
                                    unitScale,
                                    unitScale,
                                    Offset(
                                        unit.position.x + unitDx + unit.width / 2f,
                                        unit.position.y - row.top + lift + unit.text.height / 2f,
                                    ),
                                )
                            scale(scale, scale, group.pivot)
                            translate(unit.position.x + unitDx, unit.position.y + lift)
                        }) {
                            val cached = cachedGroup?.units?.get(unitIndex)
                            if (cached != null)
                                drawUnit(
                                    cached,
                                    if (shadowIndex > 0)
                                        glows?.glow(runIndex, groupIndex, unitIndex)
                                    else null,
                                    shadowIndex,
                                    alpha * unitAlpha,
                                    paints,
                                )
                            else
                                with(run.profile) {
                                    draw(
                                        unit.text,
                                        if (unitAlpha >= 1f) drawColor
                                        else drawColor.copy(alpha = drawColor.alpha * unitAlpha),
                                        if (shadowIndex == 0) Shadow.None
                                        else paints.shadows[shadowIndex],
                                    )
                                }
                            if (debug)
                                drawRect(
                                    Color.Green,
                                    size = Size(unit.width, unit.text.height),
                                    style = paints.debugStroke,
                                )
                        }
                    }
                }
            }
            // Phonetics stay anchored below their source group. The row-level sweep mask below
            // still reveals them with playback progress, while text lift/scale effects do not.
            if (drawPhonetics) for (runIndex in row.runs.indices) {
                val run = row.runs[runIndex]
                for (groupIndex in run.groups.indices) {
                    val group = run.groups[groupIndex]
                    val cachedGroup = layers?.runs?.get(runIndex)?.get(groupIndex)
                    for (unitIndex in group.phoneticIndices) {
                        val unit = group.units[unitIndex]
                        val layout = unit.phonetic ?: continue
                        translate(
                            unit.position.x + unit.phoneticPosition.x,
                            unit.position.y + unit.phoneticPosition.y,
                        ) {
                            val cached = cachedGroup?.units?.get(unitIndex)?.phonetic
                            if (cached != null) with(cached) { draw(alpha) }
                            else drawText(layout, phoneticColor)
                        }
                    }
                }
            }
            if (masked) {
                val center = state.sweepCenter(time)
                // A canvas translation reuses the fixed-width shader on both Android and Skia.
                translate(left = center) {
                    drawRect(
                        // The timeline can begin a row's sweep one frame before composition
                        // delivers its new focused flag. Compensate the mask against the layer that
                        // is actually on screen so that handoff frame never flashes darker.
                        state.mask(maskUnlitAlpha),
                        Offset(row.bounds.left - center, row.bounds.top),
                        row.bounds.size,
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
        } finally {
            if (masked) canvas.restore()
        }
    }
}

private fun inactiveWord(row: PreparedRow, time: Int): Boolean = row.animated && time < row.start

/**
 * Per-word opacity for unsung syllables, compensating for the row layer's animated opacity.
 * Without focus dimming the caller keeps [unlitAlpha] unchanged. With dimming, the effective
 * opacity becomes `min(layerAlpha, unlitAlpha)`, so a row entering focus fades smoothly from
 * inactiveAlpha instead of flashing darker for one frame.
 */
internal fun compensatedUnlitAlpha(layerAlpha: Float, unlitAlpha: Float, dimUnlit: Boolean): Float {
    if (!dimUnlit) return unlitAlpha
    val layer = layerAlpha.takeIf { it.isFinite() }?.coerceIn(MinLayerAlpha, 1f) ?: 1f
    return (unlitAlpha.coerceIn(0f, 1f) / layer).coerceIn(0f, 1f)
}

private const val MinLayerAlpha = 0.001f
