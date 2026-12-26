package dev.nocturn.app.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * Keeps Media3's stock renderers but routes decoded PCM through [audioProcessor] before output.
 *
 * Media3 only runs a custom processor chain for integer PCM output, so float output is turned off
 * here. The sink's default chain still adds silence skipping and speed adjustment after the
 * supplied processor.
 */
@OptIn(UnstableApi::class)
internal class VolumeBalanceRenderersFactory(
    context: Context,
    private val audioProcessor: AudioProcessor,
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParameters: Boolean,
    ): AudioSink? = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(false)
        .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParameters)
        .setAudioProcessors(arrayOf(audioProcessor))
        .build()
}
