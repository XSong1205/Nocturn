package dev.nocturn.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import dev.nocturn.app.data.model.DecoderPreference
import dev.nocturn.app.data.rankedStreams
import java.io.FileNotFoundException
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dev.nocturn.app.MainActivity
import dev.nocturn.app.NocturnApplication
import dev.nocturn.app.R
import dev.nocturn.app.data.FavoriteStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Process-wide audio playback host.
 *
 * Owns the single [ExoPlayer] instance and publishes it through a [MediaSession], so playback
 * continues while the app is in the background, keeps following the system audio focus route, and
 * appears in the media notification. [MediaSessionPlaybackEngine] is the only in-app client and
 * reaches this service through a Media3 `MediaController`.
 *
 * The session also exposes a heart button (see [LikeMediaButton]) whose state mirrors the shared
 * [FavoriteStateStore], so favoriting from the system media controls and from the app stay in sync.
 *
 * The default notification provider is still marked unstable in Media3, hence the explicit opt-in.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val currentMediaId = MutableStateFlow<String?>(null)
    private var favoriteSync: Job? = null
    private var mediaItemListener: Player.Listener? = null
    private var trackGainListener: Player.Listener? = null
    private var volumeBalanceSetting: AutoCloseable? = null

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
        val trackGain = TrackGainAudioProcessor(settings.volumeBalanceEnabled)
        volumeBalanceSetting = settings.observeVolumeBalanceEnabled { trackGain.enabled = it }
        val streamFactory = RefreshingStreamDataSource.Factory(
            upstreamFactory,
            selectStream = { seed ->
                val order = container.qualityProfile.order()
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
        val renderers = DspRenderersFactory(this, listOf(trackGain))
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
        startTrackGainSync(exoPlayer, trackGain)

        val contentIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            SESSION_ACTIVITY_REQUEST_CODE,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val session = MediaSession.Builder(this, QueueRecoveryPlayer(exoPlayer))
            .setSessionActivity(sessionActivity)
            .setCallback(LikeCallback(container.favorites))
            .build()
        mediaSession = session
        startFavoriteSync(session, exoPlayer, container.favorites)
        container.lyriconManager.start()
    }

    /** Feeds each queue item's static balance gain to the DSP chain as playback moves between songs. */
    private fun startTrackGainSync(exoPlayer: ExoPlayer, processor: TrackGainAudioProcessor) {
        processor.setTrackGainDb(MediaItemMapping.playbackGainDbOf(exoPlayer.currentMediaItem))
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                processor.setTrackGainDb(MediaItemMapping.playbackGainDbOf(mediaItem))
            }
        }
        trackGainListener = listener
        exoPlayer.addListener(listener)
    }

    /** Keeps the heart button's icon and enabled state in step with the shared favorite state. */
    private fun startFavoriteSync(session: MediaSession, exoPlayer: ExoPlayer, favorites: FavoriteStateStore) {
        currentMediaId.value = exoPlayer.currentMediaItem?.mediaId
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentMediaId.value = mediaItem?.mediaId
            }
        }
        mediaItemListener = listener
        exoPlayer.addListener(listener)
        favoriteSync = serviceScope.launch {
            combine(favorites.snapshot, currentMediaId) { favorite, mediaId ->
                LikeMediaButton.stateOf(MediaItemMapping.songIdOf(mediaId), favorite)
            }
                .distinctUntilChanged()
                .collect { state ->
                    val buttons = if (state.enabled) {
                        listOf(LikeMediaButton.create(isLiked = state.isLiked, enabled = true))
                    } else {
                        emptyList()
                    }
                    session.setMediaButtonPreferences(buttons)
                }
        }
        val repository = (application as NocturnApplication).container.repository
        serviceScope.launch {
            repository.session.map { it?.id }.distinctUntilChanged().collectLatest {
                favorites.syncAccount()
                try {
                    favorites.ensureLoaded()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The heart stays hidden until a later library refresh loads the list.
                }
            }
        }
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
        favoriteSync?.cancel()
        favoriteSync = null
        volumeBalanceSetting?.close()
        volumeBalanceSetting = null
        trackGainListener?.let { player?.removeListener(it) }
        trackGainListener = null
        mediaItemListener?.let { player?.removeListener(it) }
        mediaItemListener = null
        serviceScope.cancel()
        mediaSession?.let { session ->
            player?.release()
            player = null
            session.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    /** Accepts the favorite command and runs it against the shared [FavoriteStateStore]. */
    private inner class LikeCallback(private val favorites: FavoriteStateStore) : MediaSession.Callback {
        override fun onConnectAsync(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.ConnectionResult> {
            val resultBuilder = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            LikeMediaButton.sessionCommandsForController(
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS,
                controller.isTrusted,
            )?.let(resultBuilder::setAvailableSessionCommands)
            return Futures.immediateFuture(resultBuilder.build())
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (!controller.isTrusted) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            if (customCommand.customAction != LikeMediaButton.ACTION_TOGGLE_LIKE) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            val future = SettableFuture.create<SessionResult>()
            val displayedAccount = favorites.snapshot.value
            serviceScope.launch {
                val code = try {
                    val songId = MediaItemMapping.songIdOf(session.player.currentMediaItem?.mediaId)
                    when {
                        songId == null -> SessionError.ERROR_BAD_VALUE
                        !displayedAccount.loaded || !displayedAccount.loggedIn -> SessionError.ERROR_INVALID_STATE
                        favorites.toggle(songId, displayedAccount.accountId, requireLoaded = true) == null ->
                            SessionError.ERROR_SESSION_AUTHENTICATION_EXPIRED
                        else -> SessionResult.RESULT_SUCCESS
                    }
                } catch (cancelled: CancellationException) {
                    future.cancel(false)
                    throw cancelled
                } catch (_: Exception) {
                    SessionError.ERROR_UNKNOWN
                }
                future.set(SessionResult(code))
            }.invokeOnCompletion { future.cancel(false) }
            return future
        }
    }

    private companion object {
        const val SESSION_ACTIVITY_REQUEST_CODE = 0
    }
}
