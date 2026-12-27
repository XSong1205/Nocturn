package com.mocharealm.accompanist.lyrics.ui.internal.effects

import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode

/**
 * Process-wide, lazily populated cache of sub-pixel quantized [BlurEffect] buckets.
 *
 * Upstream allocated 64 `BlurEffect` entries per `LyricsLineItem` class, per `LyricsReveal`
 * instance and per `RowPaints` instance (both per composed line and per rasterized line). Here all
 * rows, captions and glow layers share one pool of at most 1025 entries at a fixed 0.25 px step.
 * Each `BlurEffect` creates its platform filter at most once, and returning the same instance lets
 * `GraphicsLayer.renderEffect` equality checks skip redundant layer updates.
 *
 * [effect] returns `null` below [MinRadiusPx] (0.5 px) so near-sharp rows and settled captions skip
 * the offscreen blur pass entirely. The first enabled bucket is [MinBucket] whose radius equals
 * [MinRadiusPx], making the transition from `null` continuous.
 */
internal object LyricsBlurCache {
    private const val StepPx = 0.25f
    const val MinRadiusPx = 0.5f
    private const val MinBucket = 2 // MinRadiusPx / StepPx
    private const val MaxBucket = 1024 // 256 px max radius, well above configured limits

    private val supported: Boolean by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        BlurEffect(0f, 0f).isSupported()
    }
    private val entries = arrayOfNulls<RenderEffect>(MaxBucket + 1)

    val isSupported: Boolean get() = supported

    fun shouldBlur(radiusPx: Float): Boolean =
        supported && radiusPx.isFinite() && radiusPx >= MinRadiusPx

    fun effect(radiusPx: Float): RenderEffect? {
        if (!shouldBlur(radiusPx)) return null
        val bucket = (radiusPx / StepPx).toInt().coerceIn(MinBucket, MaxBucket)
        return bucketEffect(bucket)
    }

    /** Glow layers index 0..64 over a fixed 0..10 px sigma span (upstream RowPaints scale). */
    fun glowEffect(shadowIndex: Int): RenderEffect? {
        if (!supported || shadowIndex <= 0) return null
        val radiusPx = 10f * shadowIndex.coerceIn(0, 64) / 64f
        if (radiusPx < MinRadiusPx) return null
        val bucket = (radiusPx / StepPx).toInt().coerceIn(MinBucket, MaxBucket)
        return bucketEffect(bucket)
    }

    private fun bucketEffect(bucket: Int): RenderEffect? {
        entries[bucket]?.let { return it }
        return synchronized(entries) {
            entries[bucket] ?: run {
                val radius = bucket * StepPx
                BlurEffect(radius, radius, TileMode.Decal).also { entries[bucket] = it }
            }
        }
    }
}
