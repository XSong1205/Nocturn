package dev.nocturn.app.ui.screens.player.lyricsshare

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Immutable after preparation. Preview and PNG draw the very same StaticLayouts. */
internal class LyricsShareRenderer(
    private val context: Context,
    private val cover: Bitmap?,
    private val background: LyricsShareBackground,
    val layout: LyricsShareLayout,
) {
    init {
        for (block in layout.text) {
            block.layout.paint.color = Color.WHITE
            block.layout.paint.alpha = background.alphaFor(
                block.top, block.layout.height, layout.height, block.alpha,
            )
        }
    }

    suspend fun render(preview: Boolean): Bitmap {
        val runtime = Runtime.getRuntime()
        val available = runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())
        val budget = minOf(40L * 1024 * 1024, runtime.maxMemory() / 5, available / 2)
        val width = if (preview) {
            val affordable = sqrt(budget.coerceAtLeast(0L).toDouble() * DesignWidth / layout.height / 4).toInt()
            minOf(900, 4096 * DesignWidth / layout.height, affordable)
        } else {
            exportWidth(layout.height, budget)
        }
        val height = (layout.height.toDouble() * width / DesignWidth).roundToInt()
        if (width < 144 || width.toLong() * height * 4L > budget) {
            throw ArtworkException("可用内存不足，请减少歌词行数后重试")
        }
        currentCoroutineContext().ensureActive()
        val output = try {
            createBitmap(width, height)
        } catch (_: OutOfMemoryError) {
            throw ArtworkException("内存不足，请减少歌词行数后重试")
        }
        try {
            val canvas = Canvas(output)
            canvas.scale(width.toFloat() / DesignWidth, height.toFloat() / layout.height)
            background.draw(canvas, layout)
            for (block in layout.text) {
                currentCoroutineContext().ensureActive()
                canvas.withTranslation(Margin.toFloat(), block.top.toFloat()) {
                    block.layout.draw(this)
                }
            }
            cover?.let { canvas.drawCover(it) }
            canvas.drawNocturnBrand(
                context, layout.brandTop,
                background.alphaFor(layout.brandTop, BrandHeight, layout.height, 164),
            )
            return output
        } catch (failure: Throwable) {
            output.recycle()
            throw failure
        }
    }

    private fun Canvas.drawCover(bitmap: Bitmap) {
        val x = (DesignWidth - Margin - CoverSize).toFloat()
        val y = layout.coverTop.toFloat()
        val rect = RectF(x, y, x + CoverSize, y + CoverSize)
        val scale = CoverSize.toFloat() / minOf(bitmap.width, bitmap.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate(rect.centerX() - bitmap.width * scale / 2, rect.centerY() - bitmap.height * scale / 2)
            })
        }
        drawRoundRect(rect, 16f, 16f, paint)
    }
}

internal fun exportWidth(designHeight: Int, budget: Long): Int {
    for (width in intArrayOf(1440, DesignWidth, 900, 720)) {
        val height = (designHeight.toLong() * width + DesignWidth - 1) / DesignWidth
        if (height <= 16_384 && height * width * 4 <= budget) return width
    }
    throw ArtworkException("图片过长或可用内存不足，请减少歌词行数后重试")
}
