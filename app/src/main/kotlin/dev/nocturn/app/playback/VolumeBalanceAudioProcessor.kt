package dev.nocturn.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Real-time loudness levelling for ExoPlayer's PCM audio pipeline.
 *
 * Decoded frames are analysed in 10 ms blocks and an RMS target is tracked with a fast attack and
 * a slow release, so quiet passages are lifted without pumping and loud passages are eased down.
 * A zero-latency peak limiter sits after the leveller: the gain is never allowed to push a peak
 * above [PEAK_CEILING], and it never attenuates a passage below its original unity gain. This
 * keeps boosted tracks from clipping on transducers without changing the stream format or adding
 * audio/video delay.
 *
 * The processor is always active once configured (it passes audio through at unity when disabled)
 * so the user-facing switch can take effect immediately, with a short fade, instead of requiring
 * ExoPlayer to tear down and rebuild its audio sink.
 *
 * This is an experimental real-time leveller kept for future DSP work. The shipped volume balance
 * uses the per-song static gain in [TrackGainAudioProcessor] instead.
 */
@OptIn(UnstableApi::class)
internal class VolumeBalanceAudioProcessor(enabled: Boolean = true) : BaseAudioProcessor() {

    @Volatile
    var enabled: Boolean = enabled

    private var sampleRate = 0
    private var channelCount = 0
    private var bytesPerSample = 0
    private var floatInput = false

    private var pendingSampleRate = 0
    private var pendingChannelCount = 0
    private var pendingBytesPerSample = 0
    private var pendingFloatInput = false
    private var hasPendingConfiguration = false

    private var framesPerBlock = 0
    private var analysedFrames = 0
    private var blockPowerSum = 0.0

    private var attackCoefficient = 0f
    private var releaseCoefficient = 0f
    private var disableCoefficient = 0f
    private var peakDecay = 0f

    /** Smoothed command from the RMS leveller, in dB relative to unity. */
    private var gainDb = 0f
    private var gainLinear = 1f

    /** Decaying peak envelope, used to keep the applied gain inside the available headroom. */
    private var peakEnvelope = 0f

    private var frameSamples = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val pendingBytes = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                pendingFloatInput = false
                2
            }
            C.ENCODING_PCM_FLOAT -> {
                pendingFloatInput = true
                4
            }
            else -> throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        if (inputAudioFormat.sampleRate <= 0 || inputAudioFormat.channelCount <= 0) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        // The new format only becomes active on flush. Until then Media3 may still hand us
        // buffers in the previous configuration, which must keep using the previous coefficients.
        pendingSampleRate = inputAudioFormat.sampleRate
        pendingChannelCount = inputAudioFormat.channelCount
        pendingBytesPerSample = pendingBytes
        hasPendingConfiguration = true
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        if (!hasPendingConfiguration) return
        sampleRate = pendingSampleRate
        channelCount = pendingChannelCount
        bytesPerSample = pendingBytesPerSample
        floatInput = pendingFloatInput
        frameSamples = FloatArray(channelCount)

        val blockSeconds = ANALYSIS_BLOCK_MS / 1000.0
        framesPerBlock = (sampleRate * blockSeconds).roundToInt().coerceAtLeast(1)
        attackCoefficient = smoothingCoefficient(blockSeconds, ATTACK_MS / 1000.0)
        releaseCoefficient = smoothingCoefficient(blockSeconds, RELEASE_MS / 1000.0)
        disableCoefficient = smoothingCoefficient(blockSeconds, DISABLE_FADE_MS / 1000.0)
        peakDecay = exp(-1.0 / (sampleRate * PEAK_RELEASE_MS / 1000.0)).toFloat()
        // A seek or a new item must not inherit the previous position's gain.
        resetState()
    }

    override fun onReset() {
        sampleRate = 0
        channelCount = 0
        bytesPerSample = 0
        floatInput = false
        pendingSampleRate = 0
        pendingChannelCount = 0
        pendingBytesPerSample = 0
        pendingFloatInput = false
        hasPendingConfiguration = false
        framesPerBlock = 0
        frameSamples = FloatArray(0)
        resetState()
    }

    private fun resetState() {
        analysedFrames = 0
        blockPowerSum = 0.0
        gainDb = 0f
        gainLinear = 1f
        peakEnvelope = 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        check(sampleRate > 0) { "Audio processor must be configured and flushed before queueing input." }
        val frameSize = channelCount * bytesPerSample
        val remaining = inputBuffer.remaining()
        check(remaining % frameSize == 0) { "Queued an incomplete frame." }
        val output = replaceOutputBuffer(remaining)

        while (inputBuffer.remaining() >= frameSize) {
            var framePeak = 0f
            var framePower = 0.0
            for (channel in 0 until channelCount) {
                val sample = if (floatInput) inputBuffer.float else inputBuffer.short / 32768f
                frameSamples[channel] = sample
                framePower += sample.toDouble() * sample
                val magnitude = abs(sample)
                if (magnitude > framePeak) framePeak = magnitude
            }
            framePower /= channelCount
            blockPowerSum += framePower
            analysedFrames++
            if (analysedFrames >= framesPerBlock) {
                updateGain()
            }

            // The peak envelope is updated with the current frame before applying gain, so the
            // first sample of a transient is already inside the headroom-limited gain.
            if (framePeak > peakEnvelope) {
                peakEnvelope = framePeak
            } else {
                peakEnvelope *= peakDecay
            }
            val headroomGain = max(1f, PEAK_CEILING / max(peakEnvelope, MIN_ENVELOPE))
            val appliedGain = if (gainLinear < headroomGain) gainLinear else headroomGain

            for (channel in 0 until channelCount) {
                val value = frameSamples[channel] * appliedGain
                if (floatInput) {
                    output.putFloat(value.coerceIn(-1f, 1f))
                } else {
                    output.putShort(
                        (value * 32768f).roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort(),
                    )
                }
            }
        }
        output.flip()
    }

    /** Consumes one completed analysis block and moves the smoothed gain towards its target. */
    private fun updateGain() {
        val meanPower = blockPowerSum / analysedFrames
        blockPowerSum = 0.0
        analysedFrames = 0

        val targetDb: Double
        if (!enabled) {
            targetDb = 0.0
        } else {
            val rmsDb = 10.0 * log10(meanPower + POWER_FLOOR)
            if (rmsDb < NOISE_GATE_DB) {
                // Holds the current gain through breaths and fades instead of releasing it to
                // maximum boost on near-silence, which would pump and amplify the noise floor.
                return
            }
            targetDb = (TARGET_RMS_DB - rmsDb).coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        }

        val currentDb = gainDb.toDouble()
        val coefficient = when {
            !enabled -> disableCoefficient
            targetDb < currentDb -> attackCoefficient
            else -> releaseCoefficient
        }
        gainDb = (currentDb + (targetDb - currentDb) * coefficient).toFloat()
        gainLinear = 10.0.pow(gainDb / 20.0).toFloat()
    }

    private fun smoothingCoefficient(blockSeconds: Double, timeConstantSeconds: Double): Float =
        (1.0 - exp(-blockSeconds / timeConstantSeconds)).toFloat()

    /** Current un-limited leveller gain; exposed for deterministic DSP tests. */
    internal val currentGainLinear: Float
        get() = gainLinear

    internal companion object {
        /** Roughly the RMS level of a loud, modern master; close to NetEase's normalised output. */
        const val TARGET_RMS_DB = -12.0
        const val MAX_GAIN_DB = 12.0
        const val MIN_GAIN_DB = -12.0
        const val NOISE_GATE_DB = -55.0
        const val PEAK_CEILING = 0.98f
        const val ATTACK_MS = 30.0
        const val RELEASE_MS = 350.0
        const val DISABLE_FADE_MS = 50.0
        const val PEAK_RELEASE_MS = 120.0
        const val ANALYSIS_BLOCK_MS = 10.0
        private const val MIN_ENVELOPE = 1e-5f
        private const val POWER_FLOOR = 1e-12
    }
}
