package dev.nocturn.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Stillness before every forward pass, so the reader can take the title in first.
internal val MarqueeStillMillis = 4_000L
// Rest at the far edge after a completed pass, before the text glides back to the origin.
internal val MarqueeRestMillis = 4_000L
// Fixed accelerate/decelerate ramps at both ends of a pass; the middle travels at cruise speed.
internal const val MarqueeRampMillis = 1_000f
// Cruise speed of a pass; the ramps blend into it so velocity never jumps at the joins.
internal val MarqueeVelocity = 30.dp // per second
// Width of the leading/trailing feather that dissolves clipped glyphs at the viewport edges.
internal val MarqueeFadeWidth = 16.dp
// Overhangs smaller than this stay static: a couple of clipped pixels read as nothing.
internal val MarqueeOverflowThreshold = 2.dp
internal const val MarqueeMinPassMillis = 1_200L
internal const val MarqueeMaxPassMillis = 20_000L

/**
 * Single-line text that scrolls itself like the Apple Music player when it overflows, and sits
 * perfectly still when it fits. The text rests [MarqueeStillMillis], then glides one full pass
 * with a nonlinear acceleration and an eased stop at the far edge, rests, glides back and
 * repeats. Leading and trailing feather masks fade the glyphs at the viewport edges so the clip
 * never looks cut. Re-composition, song change or viewport resize restarts the cadence from the
 * resting position.
 *
 * Nothing here is Android-specific: the desktop target compiles this file verbatim.
 */
@Composable
fun MarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    MarqueeText(text = remember(text) { AnnotatedString(text) }, style = style, color = color, modifier = modifier)
}

@Composable
fun MarqueeText(
    text: AnnotatedString,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var viewportWidth by remember { mutableIntStateOf(0) }
    var textWidth by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val threshold = remember(density) { with(density) { MarqueeOverflowThreshold.toPx() } }
    val distance = (textWidth - viewportWidth).coerceAtLeast(0)
    val scrolling = viewportWidth > 0 && distance > threshold
    val scroll = remember { Animatable(0f) }

    LaunchedEffect(scrolling, distance, text) {
        if (!scrolling) {
            scroll.snapTo(0f)
            return@LaunchedEffect
        }
        val (passMillis, easing) = marqueePassSpec(distance.toFloat(), density)
        val pass = tween<Float>(passMillis, easing = easing)
        while (true) {
            scroll.snapTo(0f)
            delay(MarqueeStillMillis)
            scroll.animateTo(distance.toFloat(), pass)
            delay(MarqueeRestMillis)
            scroll.animateTo(0f, pass)
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { viewportWidth = it.width }
            .clipToBounds()
            .then(if (scrolling) Modifier.marqueeFeather(MarqueeFadeWidth) else Modifier),
    ) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            // Visible keeps the whole line drawn so the translation can reveal the tail;
            // the surrounding box owns the clipping. size.width only mirrors the viewport
            // constraint, so the real overflow comes from the last line's right edge.
            overflow = TextOverflow.Visible,
            onTextLayout = { result ->
                textWidth = if (result.lineCount > 0) result.getLineRight(result.lineCount - 1).roundToInt() else 0
            },
            modifier = Modifier.graphicsLayer { translationX = -scroll.value },
        )
    }
}

/**
 * Duration and easing of one direction of the scroll over [distancePx]. Pass time = distance at
 * cruise speed plus one ramp; both ends ease over [MarqueeRampMillis], the middle glides. Short
 * distances never reach cruise speed, so they use a single ease-in-out arc instead.
 */
internal fun marqueePassSpec(distancePx: Float, density: Density): Pair<Int, Easing> {
    if (distancePx <= 0f) return Pair(MarqueeMinPassMillis.toInt(), FastOutSlowInEasing)
    val cruisePxPerMillis = with(density) { MarqueeVelocity.toPx() } / 1000f
    val passMillis = (distancePx / cruisePxPerMillis + MarqueeRampMillis)
        .roundToLong()
        .coerceIn(MarqueeMinPassMillis, MarqueeMaxPassMillis)
    val easing = if (passMillis > 2f * MarqueeRampMillis) {
        marqueePassEasing(distancePx, distancePx / (passMillis - MarqueeRampMillis), passMillis.toFloat())
    } else {
        FastOutSlowInEasing
    }
    return Pair(passMillis.toInt(), easing)
}

/**
 * Pass easing over the whole distance: quadratic accelerate from rest to cruise speed, linear
 * cruise, quadratic decelerate back to rest. Velocity is continuous across both joins, which is
 * what keeps the glide from snapping at the phase boundaries.
 */
private fun marqueePassEasing(distancePx: Float, cruisePxPerMillis: Float, totalMillis: Float): Easing {
    val cruiseMillis = totalMillis - 2f * MarqueeRampMillis
    val rampFraction = MarqueeRampMillis / totalMillis
    if (cruiseMillis <= 0f || rampFraction <= 0f || rampFraction >= 1f) return FastOutSlowInEasing
    val edgeDistance = cruisePxPerMillis * MarqueeRampMillis / 2f
    val edgeFraction = (edgeDistance / distancePx).coerceIn(0f, 0.5f)
    // The Easing lambda maps TIME FRACTION (0..1 of the whole pass), so the cruise segment
    // divides by the fraction of the pass, not by its millisecond length.
    val cruiseFraction = cruiseMillis / totalMillis
    val cruiseDistance = (distancePx - 2f * edgeDistance) / distancePx
    return Easing { fraction ->
        when {
            fraction < rampFraction -> edgeFraction * square(fraction / rampFraction)
            fraction > 1f - rampFraction -> 1f - edgeFraction * square((1f - fraction) / rampFraction)
            else -> edgeFraction + (fraction - rampFraction) / cruiseFraction * cruiseDistance
        }
    }
}

private fun square(value: Float) = value * value

/** Alpha feather on both horizontal edges; [BlendMode.DstIn] keeps the background untouched. */
private fun Modifier.marqueeFeather(fade: Dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (size.width <= 0f) return@drawWithContent
            val band = (fade.toPx() / size.width).coerceIn(0f, 0.5f)
            if (band <= 0f) return@drawWithContent
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    band to Color.Black,
                    1f - band to Color.Black,
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
