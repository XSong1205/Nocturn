package dev.nocturn.app.data

import kotlin.math.log10

/**
 * Per-track loudness metadata used for static volume balancing.
 *
 * NetEase stores each quality rendition's loudness adjustment in its `vd` field (units of
 * 0.0001 dB). Measured against full renders, `loudness = -14 - vd / 10000` LUFS, so
 * `gainDb = vd / 10000` brings the track to a common -14 LUFS target without touching its
 * dynamics. This is deliberately not a live AGC: one constant gain is chosen per song.
 */
internal object TrackLoudness {
    const val TARGET_LUFS = -14.0
    const val MIN_GAIN_DB = -24.0
    const val MAX_GAIN_DB = 24.0
    const val PEAK_CEILING = 0.98
    private const val VD_PER_DB = 10_000.0

    /** Returns the gain-to-target encoded by NetEase's `vd`, or null when it was not provided. */
    fun gainDbFromVd(vd: Long?): Double? {
        if (vd == null) return null
        val gainDb = vd.toDouble() / VD_PER_DB
        if (!gainDb.isFinite()) return null
        return gainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
    }

    /**
     * Keeps a positive gain inside the headroom of the delivered stream.
     *
     * `peakLinear` is the linear sample peak reported alongside the resolved stream URL. When it
     * is unavailable the desired gain is kept and the audio processor's peak limiter guards it.
     * Negative gains (turning loud tracks down) are always kept in full.
     */
    fun peakSafeGainDb(desiredDb: Double?, peakLinear: Double?): Double {
        if (desiredDb == null || !desiredDb.isFinite()) return 0.0
        val desired = desiredDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        if (desired <= 0.0) return desired
        val peak = peakLinear?.takeIf { it.isFinite() && it > 0.0 } ?: return desired
        val headroomDb = 20.0 * log10(PEAK_CEILING / peak)
        return minOf(desired, maxOf(0.0, headroomDb))
    }
}
