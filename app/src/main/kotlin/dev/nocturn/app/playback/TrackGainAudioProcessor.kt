package dev.nocturn.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import dev.nocturn.app.data.TrackLoudness
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Applies one fixed gain per song, derived from NetEase's loudness metadata.
 *
 * Unlike the experimental [VolumeBalanceAudioProcessor], this processor never measures or
 * follows the signal level. [PlaybackService] sets the gain for the current media item when the
 * queue moves to another song, so every track gets its own constant gain and its dynamics stay
 * untouched. A zero-latency peak limiter is still used for positive gains when the stream did not
 * report a usable peak; tracks with known peak metadata are capped up front instead.
 */
@OptIn(UnstableApi::class)
internal class TrackGainAudioProcessor(enabled: Boolean = true) : BaseAudioProcessor() {

    @Volatile
    var enabled: Boolean = enabled

    @Volatile
    private var trackGainDb = 0f

    @Volatile
    private var resetPeakEnvelope = true

    private var sampleRate = 0
    private var channelCount = 0
    private var bytesPerSample = 0
    private var floatInput = false

    private var pendingSampleRate = 0
    private var pendingChannelCount = 0
    private var pendingBytesPerSample = 0
    private var pendingFloatInput = false
    private var hasPendingConfiguration = false

    private var peakDecay = 0f
    private var peakEnvelope = 0f
    private var frameSamples = FloatArray(0)

    /** Sets the static gain for the current song. Null means no loudness metadata was available. */
    fun setTrackGainDb(gainDb: Double?) {
        trackGainDb = if (gainDb == null || !gainDb.isFinite()) {
            0f
        } else {
            gainDb.coerceIn(TrackLoudness.MIN_GAIN_DB, TrackLoudness.MAX_GAIN_DB).toFloat()
        }
        resetPeakEnvelope = true
    }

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
        peakDecay = exp(-1.0 / (sampleRate * PEAK_RELEASE_MS / 1000.0)).toFloat()
        peakEnvelope = 0f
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
        peakDecay = 0f
        peakEnvelope = 0f
        frameSamples = FloatArray(0)
        resetPeakEnvelope = true
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        check(sampleRate > 0) { "Audio processor must be configured and flushed before queueing input." }
        val frameSize = channelCount * bytesPerSample
        val remaining = inputBuffer.remaining()
        check(remaining % frameSize == 0) { "Queued an incomplete frame." }
        val output = replaceOutputBuffer(remaining)

        val gainDb = if (enabled) trackGainDb else 0f
        val desiredGain = 10.0.pow(gainDb / 20.0).toFloat()
        val needsLimiter = desiredGain > 1f
        if (resetPeakEnvelope) {
            peakEnvelope = 0f
            resetPeakEnvelope = false
        }

        while (inputBuffer.remaining() >= frameSize) {
            var framePeak = 0f
            for (channel in 0 until channelCount) {
                val sample = if (floatInput) inputBuffer.float else inputBuffer.short / 32768f
                frameSamples[channel] = sample
                val magnitude = abs(sample)
                if (magnitude > framePeak) framePeak = magnitude
            }

            val appliedGain = if (needsLimiter) {
                if (framePeak > peakEnvelope) peakEnvelope = framePeak else peakEnvelope *= peakDecay
                val headroomGain = max(1f, PEAK_CEILING / max(peakEnvelope, MIN_ENVELOPE))
                if (desiredGain < headroomGain) desiredGain else headroomGain
            } else {
                desiredGain
            }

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

    private companion object {
        const val PEAK_CEILING = 0.98f
        const val PEAK_RELEASE_MS = 120.0
        const val MIN_ENVELOPE = 1e-5f
    }
}
