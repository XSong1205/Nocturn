package dev.nocturn.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import dev.nocturn.app.data.model.SongTitle
import dev.nocturn.app.data.model.SongTitleParts

/** Default relative size of bracketed annotations compared with the main title. */
const val SongTitleSuffixScale: Float = 0.84f

/**
 * Song title with NetEase-style recognition of bracketed annotations.
 *
 * The full title stays one [Text] so ellipsis, line breaking, font scaling and semantics all keep
 * working exactly like a plain title: the main name keeps the caller's [style] and [color], while
 * a recognised trailing suffix ("(Live)", "（翻唱）", "[Remastered]"…) is drawn at a smaller size,
 * normal weight and [suffixColor]. Because the suffix derives its size from [style], it scales
 * with the typography role (list row, player headline, compact player) and with the system font
 * scale instead of using fixed dp/sp values.
 *
 * With [marquee] the title renders through [MarqueeText] instead: a single line that stays still
 * when it fits and auto scrolls like the Apple Music player when it overflows, so overlong titles
 * are never cut with an ellipsis. [maxLines] and [overflow] don't apply in that mode; the suffix
 * styling rides along unchanged.
 */
@Composable
fun SongTitleText(
    title: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    suffixColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    suffixScale: Float = SongTitleSuffixScale,
    suffixWeight: FontWeight = FontWeight.Normal,
    marquee: Boolean = false,
) {
    val parts = remember(title) { SongTitle.parse(title) }
    val display = styledTitle(title, parts, style, suffixColor, suffixScale, suffixWeight)
    if (marquee) {
        MarqueeText(text = display, style = style, color = color, modifier = modifier)
        return
    }
    Text(
        text = display,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        style = style,
    )
}

/** Title as one string: plain titles pass through, recognised suffixes get the smaller style. */
@Composable
private fun styledTitle(
    title: String,
    parts: SongTitleParts,
    style: TextStyle,
    suffixColor: Color,
    suffixScale: Float,
    suffixWeight: FontWeight,
): AnnotatedString {
    if (!parts.hasSuffix) return remember(title) { AnnotatedString(title) }
    val suffixSize = remember(style.fontSize, suffixScale) {
        // Unspecified sizes report NaN, which never compares greater than zero.
        if (style.fontSize.value > 0f) style.fontSize * suffixScale else style.fontSize
    }
    return remember(title, parts.suffixStart, suffixColor, suffixWeight, suffixSize) {
        buildAnnotatedString {
            append(title)
            addStyle(
                SpanStyle(
                    color = suffixColor,
                    fontWeight = suffixWeight,
                    fontSize = suffixSize,
                ),
                start = parts.suffixStart.coerceAtLeast(0),
                end = title.length,
            )
        }
    }
}
