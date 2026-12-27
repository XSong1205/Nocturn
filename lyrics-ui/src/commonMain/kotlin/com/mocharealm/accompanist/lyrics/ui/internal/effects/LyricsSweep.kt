package com.mocharealm.accompanist.lyrics.ui.internal.effects

/**
 * Monotone piecewise-cubic (PCHIP-style Hermite) sweep position across syllable boundaries.
 *
 * Upstream interpolated each syllable linearly from `left` to `right` and restarted at the next
 * syllable's `left`. That produced both a small backward step (`right[i-1]` → `left[i]`) and a
 * velocity discontinuity at every syllable boundary, amplified for the first and last syllables
 * which also own the extra half-fade travel.
 *
 * Here knots sit at syllable boundaries (midpoint of inter-syllable gap) with strictly increasing
 * times, and interior tangents use harmonic means so position and velocity stay continuous and
 * monotone. Pure Kotlin arrays only; `positionAt(now, cursor)` allocates nothing per frame.
 */
internal class SmoothSweepInterpolator(
    sweepStarts: IntArray,
    sweepEnds: IntArray,
    sweepLeft: FloatArray,
    sweepRight: FloatArray,
    sweepFadeWidth: Float,
    private val rtl: Boolean,
    private val fallbackX: Float = 0f,
) {
    private val knotTimes: IntArray
    private val knotPos: DoubleArray // monotonic coordinate (increases along reading direction)
    private val tangent: DoubleArray // position units per millisecond

    init {
        val n = minOf(sweepStarts.size, sweepEnds.size, sweepLeft.size, sweepRight.size)
        if (n == 0) {
            knotTimes = intArrayOf(0, 1)
            val m = (if (rtl) -fallbackX else fallbackX).toDouble()
            knotPos = doubleArrayOf(m, m)
            tangent = doubleArrayOf(0.0, 0.0)
        } else {
            val halfFade = (sweepFadeWidth.coerceAtLeast(0f) * 0.5f).toDouble()
            // Monotonic coordinate m: increases left-to-right for LTR and right-to-left for RTL.
            val leadM = DoubleArray(n) { i ->
                val lead = if (rtl) sweepRight[i] else sweepLeft[i]
                (if (rtl) -lead else lead).toDouble()
            }
            val trailM = DoubleArray(n) { i ->
                val trail = if (rtl) sweepLeft[i] else sweepRight[i]
                (if (rtl) -trail else trail).toDouble()
            }
            val times = ArrayList<Int>(n + 2)
            val values = ArrayList<Double>(n + 2)

            times.add(sweepStarts[0])
            values.add(leadM[0] - halfFade)

            // Merge boundaries that fall within 16 ms (< one 60 fps frame) of the previous knot
            // instead of compressing a full glyph advance into a 1 ms velocity spike.
            for (i in 0 until n - 1) {
                val rawTime = maxOf(sweepStarts[i + 1], sweepEnds[i])
                if (rawTime < times.last() + MinKnotSpanMs) continue
                val candidate = (trailM[i] + leadM[i + 1]) * 0.5
                val v = maxOf(values.last(), candidate)
                if (v > values.last() + 1e-6) {
                    times.add(rawTime)
                    values.add(v)
                }
            }

            val tEnd = maxOf(sweepEnds[n - 1], times.last() + MinKnotSpanMs)
            times.add(tEnd)
            values.add(maxOf(values.last() + 1e-3, trailM[n - 1] + halfFade))

            knotTimes = times.toIntArray()
            knotPos = values.toDoubleArray()
            tangent = DoubleArray(knotTimes.size)
            computeMonotoneTangents(knotTimes, knotPos, tangent)
        }
    }

    val firstTimeMs: Int get() = knotTimes.first()
    val lastTimeMs: Int get() = knotTimes.last()

    /** Evaluates physical x in row space without heap allocation; `cursor` holds one reusable index. */
    fun positionAt(now: Int, cursor: IntArray): Float {
        val count = knotTimes.size
        if (now <= knotTimes[0]) return posToX(knotPos[0])
        if (now >= knotTimes[count - 1]) return posToX(knotPos[count - 1])

        var i = cursor.getOrElse(0) { 0 }.coerceIn(0, count - 2)
        if (now < knotTimes[i] || now >= knotTimes[i + 1]) {
            i = if (now < knotTimes[i]) binarySegment(now) else {
                var next = i
                while (next < count - 2 && now >= knotTimes[next + 1]) next++
                next
            }
            if (cursor.isNotEmpty()) cursor[0] = i
        }
        val t0 = knotTimes[i]
        val t1 = knotTimes[i + 1]
        val dt = (t1 - t0).coerceAtLeast(1)
        val u = ((now - t0).toDouble() / dt).coerceIn(0.0, 1.0)
        val u2 = u * u
        val u3 = u2 * u
        val h00 = 2.0 * u3 - 3.0 * u2 + 1.0
        val h10 = u3 - 2.0 * u2 + u
        val h01 = -2.0 * u3 + 3.0 * u2
        val h11 = u3 - u2
        val m = h00 * knotPos[i] + h10 * dt * tangent[i] + h01 * knotPos[i + 1] + h11 * dt * tangent[i + 1]
        return posToX(m)
    }

    private fun posToX(m: Double): Float = (if (rtl) -m else m).toFloat()

    private fun binarySegment(now: Int): Int {
        var low = 0
        var high = knotTimes.size - 1
        while (low + 1 < high) {
            val mid = (low + high) ushr 1
            if (knotTimes[mid] <= now) low = mid else high = mid
        }
        return low.coerceIn(0, knotTimes.size - 2)
    }

    private companion object {
        const val MinKnotSpanMs = 16

        fun computeMonotoneTangents(times: IntArray, values: DoubleArray, out: DoubleArray) {
            val n = times.size
            if (n < 2) return
            val h = DoubleArray(n - 1) { i -> (times[i + 1] - times[i]).coerceAtLeast(1).toDouble() }
            val delta = DoubleArray(n - 1) { i -> (values[i + 1] - values[i]) / h[i] }
            out[0] = delta[0]
            out[n - 1] = delta[n - 2]
            for (k in 1 until n - 1) {
                val dPrev = delta[k - 1]
                val dNext = delta[k]
                out[k] = if (dPrev <= 0.0 || dNext <= 0.0) 0.0
                else (2.0 * dPrev * dNext / (dPrev + dNext))
            }
        }
    }
}
