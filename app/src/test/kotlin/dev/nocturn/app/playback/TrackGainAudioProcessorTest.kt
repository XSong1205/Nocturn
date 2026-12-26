package dev.nocturn.app.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Host-side checks for the static per-song gain processor installed by PlaybackService. */
class TrackGainAudioProcessorTest {

    @Test
    fun positiveTrackGainIsConstantFromTheFirstBlock() {
        val processor = configured()
        processor.setTrackGainDb(6.0)
        val input = stereoSine(peakAmplitude = 0.1)

        val output = process(processor, input)

        val inputDb = rmsDb(input, fromFrame = 0, toFrame = 4_800)
        val firstBlockDb = rmsDb(output, fromFrame = 0, toFrame = 4_800)
        val laterDb = rmsDb(output, fromFrame = 48_000, toFrame = 96_000)
        assertEquals("Gain must not ramp up like an AGC", 6.0, firstBlockDb - inputDb, 0.02)
        assertEquals("Gain must stay constant for the whole song", 6.0, laterDb - inputDb, 0.02)
        assertTrue("Known low peaks must not trigger the fallback limiter", peak(output) < 0.25f)
    }

    @Test
    fun negativeTrackGainTurnsLoudSongsDownWithoutLimitingThem() {
        val processor = configured()
        processor.setTrackGainDb(-6.0)
        val input = stereoSine(peakAmplitude = 0.8)

        val output = process(processor, input)

        val inputDb = rmsDb(input, fromFrame = 0, toFrame = 48_000)
        val outputDb = rmsDb(output, fromFrame = 0, toFrame = 48_000)
        assertEquals(-6.0, outputDb - inputDb, 0.02)
        assertEquals(0.8f * 10.0.pow(-6.0 / 20.0).toFloat(), peak(output), 0.001f)
    }

    @Test
    fun disabledProcessorIgnoresTrackGainAndPassesPcmThrough() {
        val processor = configured(enabled = false)
        processor.setTrackGainDb(9.5)
        val input = ShortArray(4_800 * CHANNELS) { index ->
            (((index * 7_919) % 65_536) - 32_768).toShort()
        }

        assertTrue(input.contentEquals(process(processor, input)))

        processor.enabled = true
        val enabledOutput = process(processor, stereoSine(peakAmplitude = 0.1, seconds = 0.1))
        assertTrue("Turning the switch back on reapplies the current song's gain", peak(enabledOutput) > 0.28f)
    }

    @Test
    fun unknownPeakPositiveGainIsPeakLimitedInsteadOfClipping() {
        val processor = configured()
        processor.setTrackGainDb(6.0)
        val input = stereoSine(peakAmplitude = 0.8)

        val output = process(processor, input)

        assertTrue("Output peaks must remain under the limiter ceiling", peak(output) <= 0.981f)
        val inputDb = rmsDb(input, fromFrame = 0, toFrame = 48_000)
        val outputDb = rmsDb(output, fromFrame = 0, toFrame = 48_000)
        assertTrue("Fallback limiter should still leave the track louder than raw", outputDb > inputDb + 0.5)
    }

    @Test
    fun changingTracksReplacesTheWholeSongGainImmediately() {
        val processor = configured()
        processor.setTrackGainDb(6.0)
        val quiet = process(processor, stereoSine(peakAmplitude = 0.1, seconds = 0.5))
        val quietGainDb = rmsDb(quiet, 0, 24_000) - rmsDb(stereoSine(peakAmplitude = 0.1, seconds = 0.5), 0, 24_000)
        assertEquals(6.0, quietGainDb, 0.02)

        processor.setTrackGainDb(-5.0)
        val nextInput = stereoSine(peakAmplitude = 0.5, seconds = 0.5)
        val nextOutput = process(processor, nextInput)
        val nextGainDb = rmsDb(nextOutput, 0, 24_000) - rmsDb(nextInput, 0, 24_000)
        assertEquals("The next song must not inherit the previous song's gain", -5.0, nextGainDb, 0.02)
    }

    @Test
    fun missingMetadataFallsBackToUnity() {
        val processor = configured()
        processor.setTrackGainDb(6.0)
        processor.setTrackGainDb(null)
        val input = stereoSine(peakAmplitude = 0.2, seconds = 0.2)

        assertTrue("A track without loudness metadata must play at unity gain", input.contentEquals(process(processor, input)))
    }

    @Test
    fun flushKeepsTheSongGainButClearsTheLimiterEnvelope() {
        val processor = configured()
        processor.setTrackGainDb(6.0)
        process(processor, stereoSine(peakAmplitude = 0.8, seconds = 0.2))

        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val quiet = stereoSine(peakAmplitude = 0.1, seconds = 0.1)
        val output = process(processor, quiet)

        val gainDb = rmsDb(output, 0, 4_800) - rmsDb(quiet, 0, 4_800)
        assertEquals("Seeking must keep the per-song gain", 6.0, gainDb, 0.02)
    }

    @Test
    fun floatPcmUsesTheSameStaticGain() {
        val processor = TrackGainAudioProcessor(enabled = true)
        processor.setTrackGainDb(3.0)
        processor.configure(AudioProcessor.AudioFormat(SAMPLE_RATE, CHANNELS, C.ENCODING_PCM_FLOAT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val frames = SAMPLE_RATE / 10
        val input = ByteBuffer.allocateDirect(frames * CHANNELS * 4).order(ByteOrder.nativeOrder())
        for (frame in 0 until frames) {
            val sample = (sin(2 * PI * 440.0 * frame / SAMPLE_RATE) * 0.1).toFloat()
            repeat(CHANNELS) { input.putFloat(sample) }
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput()
        val result = FloatArray(frames * CHANNELS)
        output.order(ByteOrder.nativeOrder()).asFloatBuffer().get(result)

        val outputDb = rmsDb(result, 0, frames)
        assertEquals("Static gain must apply to float PCM too", -23.0103 + 3.0, outputDb, 0.05)
    }

    private fun configured(
        enabled: Boolean = true,
        sampleRate: Int = SAMPLE_RATE,
        channels: Int = CHANNELS,
    ): TrackGainAudioProcessor = TrackGainAudioProcessor(enabled).also { processor ->
        processor.configure(AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
    }

    private fun stereoSine(peakAmplitude: Double, seconds: Double = 2.0): ShortArray {
        val frames = (SAMPLE_RATE * seconds).toInt()
        return ShortArray(frames * CHANNELS) { index ->
            val frame = index / CHANNELS
            (sin(2 * PI * 440.0 * frame / SAMPLE_RATE) * peakAmplitude * 32767.0).roundToInt().toShort()
        }
    }

    private fun process(processor: TrackGainAudioProcessor, input: ShortArray): ShortArray {
        val buffer = ByteBuffer.allocateDirect(input.size * 2).order(ByteOrder.nativeOrder())
        for (sample in input) buffer.putShort(sample)
        buffer.flip()
        processor.queueInput(buffer)
        val output = processor.getOutput()
        val result = ShortArray(output.remaining() / 2)
        output.order(ByteOrder.nativeOrder()).asShortBuffer().get(result)
        return result
    }

    private fun peak(samples: ShortArray): Float = samples.maxOf { abs(it.toInt()) } / 32768f

    private fun rmsDb(samples: ShortArray, fromFrame: Int, toFrame: Int): Double {
        var sum = 0.0
        var count = 0
        for (frame in fromFrame until toFrame) {
            for (channel in 0 until CHANNELS) {
                val sample = samples[frame * CHANNELS + channel] / 32768.0
                sum += sample * sample
                count++
            }
        }
        return 10.0 * log10(sum / count)
    }

    private fun rmsDb(samples: FloatArray, fromFrame: Int, toFrame: Int): Double {
        var sum = 0.0
        var count = 0
        for (frame in fromFrame until toFrame) {
            for (channel in 0 until CHANNELS) {
                val sample = samples[frame * CHANNELS + channel].toDouble()
                sum += sample * sample
                count++
            }
        }
        return 10.0 * log10(sum / count)
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val CHANNELS = 2
    }
}
