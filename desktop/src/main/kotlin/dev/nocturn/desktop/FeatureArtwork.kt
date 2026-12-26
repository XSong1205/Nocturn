@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.nocturn.app.ui.screens.home.HomeFeature
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Three distinct covers for guests, offline use and the time before network artwork arrives. */
@Composable
internal fun FeatureArtwork(feature: HomeFeature) {
    val colors = MaterialTheme.colorScheme
    val (paper, ink) = when (feature) {
        HomeFeature.Daily -> colors.primaryContainer to colors.onPrimaryContainer
        HomeFeature.Radar -> colors.tertiaryContainer to colors.onTertiaryContainer
        HomeFeature.Roaming -> colors.secondaryContainer to colors.onSecondaryContainer
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(paper)) {
        Canvas(Modifier.matchParentSize()) {
            val unit = size.minDimension
            val anchor = Offset(size.width * 0.63f, size.height * 0.36f)
            when (feature) {
                HomeFeature.Daily -> {
                    for (i in 0..7) {
                        drawCircle(ink.copy(alpha = 0.24f), (0.31f + i * 0.048f) * unit, anchor,
                            style = Stroke(0.006f * unit))
                    }
                    sparkle(Offset(size.width * 0.26f, size.height * 0.31f), unit * 0.075f, colors.tertiary)
                    sparkle(Offset(size.width * 0.32f, size.height * 0.48f), unit * 0.032f, ink)
                }
                HomeFeature.Radar -> {
                    for (i in 1..6) {
                        drawCircle(ink.copy(alpha = 0.28f), unit * 0.099f * i, anchor,
                            style = Stroke(0.007f * unit))
                    }
                    val radius = unit * 0.35f
                    drawArc(ink.copy(alpha = 0.18f), -85f, 59f, true,
                        anchor - Offset(radius, radius), Size(radius * 2, radius * 2))
                    drawCircle(ink, unit * 0.033f, anchor + Offset(unit * 0.25f, -unit * 0.19f))
                    drawCircle(ink, unit * 0.02f, anchor + Offset(-unit * 0.34f, -unit * 0.21f))
                    val levels = listOf(0.07f, 0.14f, 0.24f, 0.12f, 0.32f, 0.44f, 0.21f, 0.34f, 0.15f, 0.07f)
                    for ((i, level) in levels.withIndex()) {
                        val p = anchor + Offset((i - 5) * 0.058f * unit, 0f)
                        val half = Offset(0f, level * unit / 2)
                        drawLine(ink, p - half, p + half, unit * 0.035f, cap = StrokeCap.Round)
                    }
                }
                HomeFeature.Roaming -> {
                    val radius = unit * 0.36f
                    drawCircle(colors.inverseSurface, radius, anchor)
                    for (i in 0..5) {
                        drawCircle(colors.inverseOnSurface.copy(alpha = 0.32f), (0.17f + i * 0.031f) * unit,
                            anchor, style = Stroke(0.005f * unit))
                    }
                    drawCircle(colors.tertiaryContainer, 0.14f * unit, anchor)
                    drawCircle(colors.onTertiaryContainer, 0.03f * unit, anchor)
                    rotate(-23f, anchor) {
                        drawArc(ink, -26f, 232f, false, anchor - Offset(unit * 0.56f, unit * 0.12f),
                            Size(unit * 1.12f, unit * 0.24f), style = Stroke(0.014f * unit, cap = StrokeCap.Round))
                    }
                    sparkle(anchor - Offset(0.4f, 0.13f) * unit, 0.084f * unit, ink)
                    sparkle(anchor + Offset(0.29f, -0.24f) * unit, 0.056f * unit, colors.tertiary)
                }
            }
        }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0.50f to Color.Transparent, 0.76f to paper,
        )))
        if (feature == HomeFeature.Daily) {
            val diameter = minOf(maxWidth, maxHeight) * 0.55f
            Box(
                Modifier.offset(x = maxWidth * 0.63f - diameter / 2, y = maxHeight * 0.36f - diameter / 2)
                    .size(diameter).rotate(10f).background(ink, MaterialShapes.Cookie12Sided.toShape())
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                val numeral = with(androidx.compose.ui.platform.LocalDensity.current) { (diameter * 0.43f).toSp() }
                Text(
                    LocalDate.now().dayOfMonth.toString(), color = paper,
                    style = MaterialTheme.typography.displayMediumEmphasized.copy(fontSize = numeral, lineHeight = numeral),
                )
            }
        }
    }
}

private fun DrawScope.sparkle(center: Offset, radius: Float, color: Color) {
    for (i in 0..3) {
        val angle = i * PI / 4
        val delta = Offset(cos(angle).toFloat(), sin(angle).toFloat()) * radius * if (i % 2 == 0) 1f else 0.58f
        drawLine(color, center - delta, center + delta, radius * 0.24f, cap = StrokeCap.Round)
    }
}
