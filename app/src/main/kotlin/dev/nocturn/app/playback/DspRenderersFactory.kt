package dev.nocturn.app.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * Keeps Media3's stock renderers but routes decoded PCM through the supplied DSP processors
 * before output. Today that chain carries the static per-song gain processor; future effects can
 * be appended here without touching the renderer configuration.
 *
 * Media3 only runs a custom processor chain for integer PCM output, so float output is turned off
 * here. The sink's default chain still adds silence skipping and speed adjustment after the
 * supplied processors.
 */
@OptIn(UnstableApi::class)
internal class DspRenderersFactory(
    context: Context,
    private val audioProcessors: List<AudioProcessor>,
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParameters: Boolean,
    ): AudioSink? = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(false)
        .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParameters)
        .setAudioProcessors(audioProcessors.toTypedArray())
        .build()
}
