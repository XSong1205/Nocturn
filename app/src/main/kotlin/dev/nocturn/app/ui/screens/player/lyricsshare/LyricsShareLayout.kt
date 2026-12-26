package dev.nocturn.app.ui.screens.player.lyricsshare

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.MetricAffectingSpan
import androidx.core.content.res.ResourcesCompat
import dev.nocturn.app.R
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt

internal const val DesignWidth = 1080
internal const val Margin = 80
internal const val CoverSize = 156
internal const val FooterGap = 60
private const val LyricsWidth = DesignWidth - 2 * Margin
private const val GroupGap = 44
// Text boxes already include the descender of the original and the cap-height gap of the caption.
private const val CaptionGap = 4

// StaticLayout supports BALANCED from API 23 (Layout.BREAK_STRATEGY_BALANCED). SDK 37's
// @IntDef accepts only the renamed LineBreaker constant. Both inline the same integer.
@Suppress("InlinedApi")
private const val Balanced = LineBreaker.BREAK_STRATEGY_BALANCED

internal class ArtworkException(val reason: String, val suggestAuto: Boolean = false) : Exception(reason)

internal data class ArtworkText(
    val layout: StaticLayout,
    val top: Int,
    val alpha: Int,
)

internal data class LyricsShareLayout(
    val height: Int,
    val text: List<ArtworkText>,
    val footerTop: Int,
    val brandTop: Int,
    val coverTop: Int,
)

/** All measurements are in design pixels. Only the destination canvas ever changes scale. */
internal suspend fun measureLyricsShare(
    context: Context,
    snapshot: LyricsShareSnapshot,
    lines: List<ShareLine>,
    options: ArtworkOptions,
    hasCover: Boolean,
): LyricsShareLayout {
    require(lines.size in 1..MaxSharedLyrics)
    val blocks = mutableListOf<ArtworkText>()
    var cursor = 0
    fun add(text: String, size: Int, weight: Int, alpha: Int, gap: Int = 0) {
        if (text.length > 16_384) throw ArtworkException("单句歌词过长，请选择其他歌词")
        val layout = context.typeset(text, LyricsWidth, size, weight)
        cursor += gap
        blocks += ArtworkText(layout, cursor, alpha)
        cursor += layout.height
        if (cursor > 24_000) throw ArtworkException("图片过长，请减少选择的歌词")
    }
    for ((index, line) in lines.withIndex()) {
        currentCoroutineContext().ensureActive()
        add(line.original, 70, 700, 252, if (index == 0) 0 else GroupGap)
        if (options.translation) line.translation?.let { add(it, 41, 550, 168, CaptionGap) }
        if (options.romanization) line.romanization?.let { add(it, 36, 500, 164, CaptionGap) }
    }

    val infoWidth = if (hasCover) LyricsWidth - CoverSize - 36 else LyricsWidth
    val title = context.typeset(snapshot.title, infoWidth, 48, 700, maxLines = 3)
    val artist = context.typeset(snapshot.artist, infoWidth, 40, 550, maxLines = 2)
    val infoHeight = title.height + 6 + artist.height + 16 + BrandHeight
    val footerHeight = maxOf(264, infoHeight + 96)
    val required = 100 + cursor + FooterGap + footerHeight
    val fixed = options.ratio.height
    if (fixed != null && required > fixed) {
        throw ArtworkException("当前画幅无法容纳全部歌词，请切换为自适应长图", suggestAuto = true)
    }
    val height = fixed ?: maxOf(
        required,
        when (lines.size) {
            1 -> 1080
            2 -> 1200
            else -> 1380
        },
    )
    val footerTop = height - footerHeight
    val top = 100 + ((height - required) * 0.44f).roundToInt()
    val infoTop = footerTop + (footerHeight - infoHeight) / 2
    val text = blocks.map { it.copy(top = it.top + top) } + listOf(
        ArtworkText(title, infoTop, 243),
        ArtworkText(artist, infoTop + title.height + 6, 181),
    )
    return LyricsShareLayout(
        height, text, footerTop,
        brandTop = infoTop + infoHeight - BrandHeight,
        coverTop = footerTop + (footerHeight - CoverSize) / 2,
    )
}

private val EnglishRun = Regex("[A-Za-z][A-Za-z '’]*")

// Apply the same face during line breaking and drawing, including on Android 7 and 8.
private class EnglishSpan(private val face: Typeface) : MetricAffectingSpan() {
    override fun updateMeasureState(text: TextPaint) {
        text.typeface = face
        text.textScaleX = 1f
    }

    override fun updateDrawState(text: TextPaint) = updateMeasureState(text)
}

private fun Context.styleEnglish(text: String, weight: Int): CharSequence {
    val first = EnglishRun.find(text) ?: return text
    val font = when (weight) {
        700 -> R.font.google_sans_english_700
        550 -> R.font.google_sans_english_550
        else -> R.font.google_sans_english_500
    }
    val face = ResourcesCompat.getFont(this, font) ?: return text
    val styled = SpannableString(text)
    for (match in generateSequence(first) { it.next() }) {
        styled.setSpan(EnglishSpan(face), match.range.first, match.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return styled
}

private fun Context.typeset(
    text: String,
    width: Int,
    size: Int,
    weight: Int,
    maxLines: Int? = null,
): StaticLayout {
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = size.toFloat()
        typeface = if (Build.VERSION.SDK_INT >= 28) {
            Typeface.create(Typeface.SANS_SERIF, weight, false)
        } else if (weight >= 650) {
            Typeface.DEFAULT_BOLD
        } else {
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        if (text.all { it.code < 0x300 }) {
            letterSpacing = -0.012f
            textScaleX = 1.035f
        }
    }
    val extra = (size * 1.2f - (paint.descent() - paint.ascent())).coerceAtLeast(0f)
    return StaticLayout.Builder.obtain(styleEnglish(text, weight), 0, text.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setTextDirection(TextDirectionHeuristics.LTR)
        .setIncludePad(false)
        .setLineSpacing(extra, 1f)
        .setBreakStrategy(Balanced)
        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
        .apply {
            // Some fallback fonts have tall marks outside a standard 1.2 em line box.
            if (Build.VERSION.SDK_INT >= 28 && text.any { it.code in 0x590..0x1FFF || it.isSurrogate() }) {
                setUseLineSpacingFromFallbacks(true)
            }
            if (maxLines != null) {
                setMaxLines(maxLines)
                setEllipsize(TextUtils.TruncateAt.END)
            }
        }.build()
}
