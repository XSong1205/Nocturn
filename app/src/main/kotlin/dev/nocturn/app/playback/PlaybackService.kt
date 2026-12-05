package dev.nocturn.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import dev.nocturn.app.data.model.DecoderPreference
import dev.nocturn.app.data.rankedStreams
import java.io.FileNotFoundException
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.nocturn.app.MainActivity
import dev.nocturn.app.NocturnApplication
import dev.nocturn.app.R

/**
 * Process-wide audio playback host.
 *
 * Owns the single [ExoPlayer] instance and publishes it through a [MediaSession], so playback
 * continues while the app is in the background, keeps following the system audio focus route, and
 * appears in the media notification. [MediaSessionPlaybackEngine] is the only client and reaches
 * this service through a Media3 `MediaController`.
 *
 * The default notification provider is still marked unstable in Media3 1.8.0, hence the explicit
 * opt-in.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        // Must be configured before the session starts publishing playback state.
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider(this).apply {
                setSmallIcon(R.drawable.ic_stat_nocturn)
            },
        )

        val container = (application as NocturnApplication).container
        val upstreamFactory = DefaultDataSource.Factory(this)
        val settings = container.settings
        val streamFactory = RefreshingStreamDataSource.Factory(
            upstreamFactory,
            selectStream = { seed ->
                val order = settings.qualityOrder(settings.activeStreamingNetwork())
                val immerse = settings.immerseType
                val unblock = settings.unblockEnabled
                if (order == seed.order && immerse == seed.immerseType && unblock == seed.unblock) null
                else {
                    val stream = container.repository.rankedStreams(listOf(seed.songId), order, immerse, unblock)[seed.songId]
                        ?: throw FileNotFoundException("No stream available for the active network profile")
                    seed.copy(quality = stream.reportedQuality ?: stream.requestedQuality, immerseType = immerse,
                        unblock = unblock, requestedAtMs = SystemClock.elapsedRealtime(), order = order,
                        reportedQuality = stream.reportedQuality) to stream.url
                }
            },
            onOpened = { container.openedStreams.put(it.songId, it) },
        ) { request ->
            container.repository.streamCandidates(listOf(request.songId), request.quality, request.immerseType, request.unblock)
                .get(request.songId)?.takeIf { request.reportedQuality == null || it.reportedQuality == request.reportedQuality }?.url
        }
        val selector = when (settings.decoderPreference) {
            DecoderPreference.System -> MediaCodecSelector.DEFAULT
            DecoderPreference.Software -> MediaCodecSelector.PREFER_SOFTWARE
            DecoderPreference.Hardware -> MediaCodecSelector { mime, secure, tunneling ->
                MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling).sortedByDescending { it.hardwareAccelerated }
            }
        }
        val renderers = DefaultRenderersFactory(this)
            .setMediaCodecSelector(selector)
            .setEnableDecoderFallback(settings.decoderFallback)
        val exoPlayer = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(streamFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            // Pause instead of blasting music from the phone speaker when headphones unplug.
            .setHandleAudioBecomingNoisy(true)
            // Keep the CPU alive for network streaming while the screen is off.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player = exoPlayer

        val contentIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            SESSION_ACTIVITY_REQUEST_CODE,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        mediaSession = MediaSession.Builder(this, QueueRecoveryPlayer(exoPlayer))
            .setSessionActivity(sessionActivity)
            .build()
        container.lyriconManager.start()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val sessionPlayer = player
        val isIdle = sessionPlayer == null ||
            sessionPlayer.mediaItemCount == 0 ||
            !sessionPlayer.playWhenReady
        if (isIdle) {
            // Nothing is playing any more: let the system tear the service down with the task.
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        (application as NocturnApplication).container.lyriconManager.stop()
        mediaSession?.let { session ->
            player?.release()
            player = null
            session.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private companion object {
        const val SESSION_ACTIVITY_REQUEST_CODE = 0
    }
}
