package dev.nocturn.app.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic host-side checks for the ExoPlayer loudness leveller. Signals are synthesized in
 * memory, so the tests exercise the same PCM path as playback without needing an audio device.
 */
class VolumeBalanceAudioProcessorTest {

    @Test
    fun disabledProcessorPassesPcmThroughBitForBit() {
        val processor = configured(enabled = false)
        val input = ShortArray(4_800 * 2) { index ->
            (((index * 7_919) % 65_536) - 32_768).toShort()
        }

        val output = process(processor, input)

        assertTrue("Disabled balance must not touch the samples", input.contentEquals(output))
        assertEquals(1f, processor.currentGainLinear, 0f)
    }

    @Test
    fun quietTrackIsBoostedTowardsTargetLoudnessWithoutClipping() {
        val processor = configured()
        val input = stereoSine(peakAmplitude = 0.1)

        val output = process(processor, input)

        val inputDb = rmsDb(input, fromFrame = 0, toFrame = 48_000)
        val outputDb = rmsDb(output, fromFrame = 60_000, toFrame = 96_000)
        assertTrue("Quiet input should be about -23 dBFS, was $inputDb", inputDb < -22.5)
        assertEquals("Steady signal should settle at the target", -12.0, outputDb, 0.6)
        assertTrue("Boost should be clearly audible", outputDb > inputDb + 9.0)
        assertTrue("Boosted peak must stay under the limiter ceiling", peak(output) <= 0.981f)
    }

    @Test
    fun loudTrackIsReducedTowardsTargetLoudness() {
        val processor = configured()
        val input = stereoSine(peakAmplitude = 0.8)

        val output = process(processor, input)

        val inputDb = rmsDb(input, fromFrame = 0, toFrame = 48_000)
        val outputDb = rmsDb(output, fromFrame = 24_000, toFrame = 48_000)
        assertTrue("Loud input should be about -5 dBFS, was $inputDb", inputDb > -5.5)
        assertEquals("Steady signal should settle at the target", -12.0, outputDb, 1.0)
        assertTrue("Loud material should be quieter after balancing", outputDb < inputDb - 5.0)
    }

    @Test
    fun peakLimiterCapsBoostedTransientsAtTheCeiling() {
        val processor = configured()
        val frames = 48_000 * 3
        val input = ShortArray(frames * CHANNELS) { 0 }
        for (frame in 0 until frames) {
            val sine = sin(2 * PI * 440.0 * frame / SAMPLE_RATE) * 0.08 * 32767
            for (channel in 0 until CHANNELS) {
                val isPeak = frame > 0 && frame % 9_600 == 0 && channel == 0
                input[frame * CHANNELS + channel] = (if (isPeak) 0.70 * 32767 else sine).roundToInt().toShort()
            }
        }

        val output = process(processor, input)

        assertTrue("Peak-limited output must stay under the ceiling", peak(output) <= 0.981f)
        val outputDb = rmsDb(output, fromFrame = 24_000, toFrame = 48_000)
        assertTrue("Quiet background should still receive some gain, was $outputDb dBFS", outputDb > -22.0)
    }

    @Test
    fun suddenFullScalePassageDoesNotOverflowAfterAQuietBoostedPassage() {
        val processor = configured()
        val quiet = stereoSine(peakAmplitude = 0.1, seconds = 1.0)
        // Start the loud passage on a sample peak, so the limiter cannot wait for a zero crossing.
        val loud = ShortArray(SAMPLE_RATE / 50 * CHANNELS) { (0.99 * 32767).roundToInt().toShort() }
        val firstLoudFrame = quiet.size

        val output = ShortArray(quiet.size + loud.size)
        val quietOut = process(processor, quiet)
        assertTrue("Boost must have ramped up before the transient", processor.currentGainLinear > 2.0f)
        quietOut.copyInto(output)
        val loudOut = process(processor, loud)
        loudOut.copyInto(output, destinationOffset = firstLoudFrame)

        val firstLoudSample = output[firstLoudFrame] / 32768f
        val firstInputSample = loud[0] / 32768f
        assertTrue("The transient should not flip polarity or wrap", firstLoudSample * firstInputSample > 0f)
        assertEquals("Full-scale raw peak is kept at unity instead of clipping", firstInputSample, firstLoudSample, 0.002f)
        assertTrue("Full-scale raw peaks are never amplified past their input level", peak(output) <= peak(loud) + 0.0001f)
    }

    @Test
    fun disablingFadesBackToUnityAndStopsProcessing() {
        val processor = configured()
        val boosted = process(processor, stereoSine(peakAmplitude = 0.1, seconds = 1.5))
        val boostedDb = rmsDb(boosted, fromFrame = 48_000, toFrame = 72_000)
        assertTrue("Processor should be boosting before the switch is turned off, was $boostedDb dBFS", boostedDb > -14.0)

        processor.enabled = false
        val tailInput = stereoSine(peakAmplitude = 0.1, seconds = 0.6)
        val tailOutput = process(processor, tailInput)

        val inputDb = rmsDb(tailInput, fromFrame = 19_200, toFrame = 28_800)
        val outputDb = rmsDb(tailOutput, fromFrame = 19_200, toFrame = 28_800)
        assertEquals("Tail should be back at unity after the fade", inputDb, outputDb, 0.05)
    }

    @Test
    fun flushResetsTheGainForASeekOrANewItem() {
        val processor = configured()
        process(processor, stereoSine(peakAmplitude = 0.1, seconds = 1.0))
        assertTrue(processor.currentGainLinear > 2f)

        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        assertEquals(1f, processor.currentGainLinear, 0f)
    }

    @Test
    fun floatPcmUsesTheSameLeveller() {
        val processor = VolumeBalanceAudioProcessor(enabled = true)
        processor.configure(AudioProcessor.AudioFormat(SAMPLE_RATE, CHANNELS, C.ENCODING_PCM_FLOAT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val frames = SAMPLE_RATE * 2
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

        val outputDb = rmsDb(result, fromFrame = 60_000, toFrame = 96_000)
        assertEquals(-12.0, outputDb, 0.6)
    }

    @Test
    fun formatChangeOnlyTakesEffectAfterFlush() {
        val processor = configured()
        val stereoInput = stereoSine(peakAmplitude = 0.1, seconds = 0.01)
        assertEquals(stereoInput.size, process(processor, stereoInput).size)

        // Media3 may still deliver buffers in the old format between configure() and flush().
        processor.configure(AudioProcessor.AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT))
        assertEquals(stereoInput.size, process(processor, stereoInput).size)

        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val monoInput = ShortArray(4_410) { 1_000 }
        val monoBuffer = ByteBuffer.allocateDirect(monoInput.size * 2).order(ByteOrder.nativeOrder())
        for (sample in monoInput) monoBuffer.putShort(sample)
        monoBuffer.flip()
        processor.queueInput(monoBuffer)
        assertEquals(monoInput.size * 2, processor.getOutput().remaining())
    }

    private fun configured(
        enabled: Boolean = true,
        sampleRate: Int = SAMPLE_RATE,
        channels: Int = CHANNELS,
    ): VolumeBalanceAudioProcessor = VolumeBalanceAudioProcessor(enabled).also { processor ->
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

    private fun process(processor: VolumeBalanceAudioProcessor, input: ShortArray): ShortArray {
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
