package dev.nocturn.app.ui.screens.player.lyricsshare

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

internal data class ArtworkPalette(val primary: Int, val tertiary: Int, val surface: Int)

private const val Side = 112
private const val Area = Side * Side

/** A session retains just one small, blurred color field, independent of length and captions. */
internal class LyricsShareBackground private constructor(
    private val field: Bitmap,
    private val opacityFloor: IntArray,
) {
    fun draw(canvas: Canvas, layout: LyricsShareLayout) {
        // A very tall poster should still sample color from both sides of the sleeve.
        val width = (Side * DesignWidth / layout.height).coerceIn(Side * 3 / 4, Side)
        val left = (Side - width) / 2
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(
            field, Rect(left, 0, left + width, Side),
            Rect(0, 0, DesignWidth, layout.height), paint,
        )
        val start = layout.footerTop - 280f
        paint.shader = LinearGradient(
            0f, start, 0f, layout.height.toFloat(),
            intArrayOf(Color.TRANSPARENT, Color.argb(48, 0, 0, 0), Color.argb(156, 0, 0, 0), Color.argb(188, 0, 0, 0)),
            floatArrayOf(0f, 0.31f, 0.68f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, start, DesignWidth.toFloat(), layout.height.toFloat(), paint)
    }

    /** Only brighten supporting type over the bright parts of the image. Include filter neighbors. */
    fun alphaFor(top: Int, extent: Int, height: Int, base: Int): Int {
        val first = (top * Side / height - 1).coerceAtLeast(0)
        val last = ((top + extent) * Side / height + 1).coerceAtMost(Side - 1)
        var alpha = base
        for (row in first..last) alpha = maxOf(alpha, opacityFloor[row])
        return alpha
    }

    companion object {
        suspend fun create(cover: Bitmap?, palette: ArtworkPalette): LyricsShareBackground {
            val field = createBitmap(Side, Side)
            val canvas = Canvas(field)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            // Transparent artwork, absent covers and near-monochrome sleeves retain some depth.
            paint.shader = LinearGradient(
                0f, 0f, Side * 0.42f, Side.toFloat(),
                intArrayOf(palette.tertiary, palette.surface, palette.primary),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawPaint(paint)
            val colors = IntArray(Area)
            field.getPixels(colors, 0, Side, 0, 0, Side, Side)
            if (cover != null) {
                val side = minOf(cover.width, cover.height)
                val x = (cover.width - side) / 2
                val y = (cover.height - side) / 2
                paint.shader = null
                canvas.drawBitmap(cover, Rect(x, y, x + side, y + side), Rect(0, 0, Side, Side), paint)
            }

            val pixels = IntArray(Area)
            field.getPixels(pixels, 0, Side, 0, 0, Side, Side)
            val channels = Array(5) { FloatArray(Area) }
            for (i in pixels.indices) {
                val r = Color.red(pixels[i])
                val g = Color.green(pixels[i])
                val b = Color.blue(pixels[i])
                // Give chromatic pixels more influence than small patches of white sleeve type.
                val chroma = (maxOf(r, g, b) - minOf(r, g, b)) / 90f
                val weight = 0.35f + chroma * chroma
                channels[0][i] = weight * r
                channels[1][i] = weight * g
                channels[2][i] = weight * b
                channels[3][i] = weight
                // Keep an unbiased luminance channel. Warm highlights can dominate their dark
                // surroundings in the color channels without filling in all the sleeve's shadows.
                channels[4][i] = r * 0.299f + g * 0.587f + b * 0.114f
            }
            val scratch = FloatArray(Area)
            for (channel in channels) {
                currentCoroutineContext().ensureActive()
                // Three separable box passes approximate a large Gaussian with clamped edges.
                for (radius in 6..8) {
                    blurAndTranspose(channel, scratch, radius)
                    blurAndTranspose(scratch, channel, radius)
                }
            }

            val opacity = IntArray(Side)
            for (row in 0 until Side) {
                currentCoroutineContext().ensureActive()
                val y = row.toFloat() / (Side - 1)
                for (x in 0 until Side) {
                    val i = row * Side + x
                    val w = channels[3][i]
                    val r = channels[0][i] / w
                    val g = channels[1][i] / w
                    val b = channels[2][i] / w
                    val gray = r * 0.299f + g * 0.587f + b * 0.114f
                    // Preserve dark pockets and the hue of low-chroma illustrations after blurring.
                    val spread = maxOf(r, g, b) - minOf(r, g, b)
                    val saturation = 1.68f + 1.05f * (1f - spread / 92f).coerceIn(0f, 1f)
                    val light = channels[4][i]
                    val depth = 0.82f + 0.24f * ((light - 112f) / 96f).coerceIn(-1f, 1f)
                    val exposure = depth * (1f - 0.52f * (1f - y).pow(3)) *
                        ((light + 16f) / (gray + 16f)).coerceIn(0.45f, 1.1f)
                    val peak = gray + (maxOf(r, g, b) - gray) * saturation
                    val gain = minOf(exposure, 255f / peak.coerceAtLeast(1f))
                    fun enrich(channel: Float) = ((gray + (channel - gray) * saturation) * gain)
                        .roundToInt().coerceIn(0, 255)
                    var color = Color.rgb(enrich(r), enrich(g), enrich(b))
                    if (cover != null) {
                        val neutral = (1f - spread / 20f).coerceIn(0f, 1f)
                        // Floating-point interpolation can round even two opaque alphas to 254.
                        color = ColorUtils.setAlphaComponent(
                            ColorUtils.blendARGB(color, colors[i], neutral * 0.09f), 255,
                        )
                    }
                    // Roll off local highlights instead of placing a uniform dark veil over shadows.
                    val luminance = ColorUtils.calculateLuminance(color)
                    if (luminance > 0.05) {
                        val target = 0.05 + 0.105 * (1 - exp(-(luminance - 0.05) / 0.105))
                        val factor = (target / luminance).pow(1.0 / 2.2)
                        color = Color.rgb(
                            (Color.red(color) * factor).roundToInt(),
                            (Color.green(color) * factor).roundToInt(),
                            (Color.blue(color) * factor).roundToInt(),
                        )
                    }
                    pixels[i] = color
                    val floor = ColorUtils.calculateMinimumAlpha(Color.WHITE, color, 4.55f)
                    opacity[row] = maxOf(opacity[row], if (floor < 0) 255 else floor)
                }
            }
            field.setPixels(pixels, 0, Side, 0, 0, Side, Side)
            return LyricsShareBackground(field, opacity)
        }
    }
}

private fun blurAndTranspose(input: FloatArray, output: FloatArray, radius: Int) {
    for (y in 0 until Side) {
        val start = y * Side
        var sum = input[start] * radius
        for (x in 0..radius) sum += input[start + x]
        for (x in 0 until Side) {
            output[x * Side + y] = sum / (radius * 2 + 1)
            sum += input[start + (x + radius + 1).coerceAtMost(Side - 1)]
            sum -= input[start + (x - radius).coerceAtLeast(0)]
        }
    }
}
