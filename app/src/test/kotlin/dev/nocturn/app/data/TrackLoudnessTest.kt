package dev.nocturn.app.data

import kotlin.math.log10
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure checks for the per-song gain formulas derived from NetEase loudness metadata. */
class TrackLoudnessTest {

    @Test
    fun vdIsConvertedToGainToTheMinusFourteenLufsTarget() {
        assertEquals(9.5615, TrackLoudness.gainDbFromVd(95_615L)!!, 1e-9)
        assertEquals(-6.7229, TrackLoudness.gainDbFromVd(-67_229L)!!, 1e-9)
        assertEquals(0.0, TrackLoudness.gainDbFromVd(0L)!!, 0.0)
        assertNull(TrackLoudness.gainDbFromVd(null))
    }

    @Test
    fun erroneousVdMagnitudesAreClampedToTheSupportedGainRange() {
        assertEquals(TrackLoudness.MAX_GAIN_DB, TrackLoudness.gainDbFromVd(99_999_999L)!!, 0.0)
        assertEquals(TrackLoudness.MIN_GAIN_DB, TrackLoudness.gainDbFromVd(-99_999_999L)!!, 0.0)
    }

    @Test
    fun knownPeakHeadroomCapsOnlyPositiveGain() {
        val peak = 0.7162
        val headroomDb = 20.0 * log10(TrackLoudness.PEAK_CEILING / peak)
        assertEquals(headroomDb, TrackLoudness.peakSafeGainDb(9.5615, peak), 1e-9)
        assertEquals(0.0, TrackLoudness.peakSafeGainDb(9.5615, 1.0), 1e-9)
        assertEquals(-6.7229, TrackLoudness.peakSafeGainDb(-6.7229, 0.3), 0.0)
    }

    @Test
    fun unknownPeakLeavesKnownGainForTheLimiterToGuard() {
        assertEquals(9.5615, TrackLoudness.peakSafeGainDb(9.5615, null), 0.0)
        assertEquals(9.5615, TrackLoudness.peakSafeGainDb(9.5615, 0.0), 0.0)
        assertEquals(0.0, TrackLoudness.peakSafeGainDb(null, 0.8), 0.0)
    }
}
