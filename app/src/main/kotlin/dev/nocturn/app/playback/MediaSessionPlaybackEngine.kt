package dev.nocturn.app.playback

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * [PlaybackEngine] backed by a Media3 [MediaController] bound to [PlaybackService].
 *
 * The controller follows the application main looper, so public methods must be called from the
 * main thread. Every player callback is mirrored into [snapshot] as a plain immutable state, which
 * keeps the UI layer free of Media3 types.
 */
class MediaSessionPlaybackEngine(context: Context) : PlaybackEngine {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mutableSnapshot = MutableStateFlow(PlaybackSnapshot())

    override val snapshot: StateFlow<PlaybackSnapshot> = mutableSnapshot.asStateFlow()

    private val connectionMutex = Mutex()

    @Volatile
    private var controller: MediaController? = null

    @Volatile
    private var released = false

    private var progressJob: Job? = null
    private var reconnectJob: Job? = null
    private var positionDiscontinuity = 0L

    private val playerListener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            positionDiscontinuity++
        }

        override fun onEvents(player: Player, events: Player.Events) {
            publishSnapshot(player)
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            if (error == null) mutableSnapshot.update { it.copy(error = null) }
        }

        override fun onPlayerError(error: PlaybackException) {
            mutableSnapshot.update {
                it.copy(
                    playing = false,
                    buffering = false,
                    error = PlaybackSnapshotMapping.playbackErrorMessage(error.errorCode),
                )
            }
        }
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(disconnected: MediaController) {
            if (controller === disconnected) {
                handleControllerDisconnected()
            }
        }
    }

    /**
     * Drops a controller the service tore down and schedules a rebind, so the UI stops claiming
     * healthy playback immediately and reconnects on its own when the session comes back.
     */
    private fun handleControllerDisconnected() {
        progressJob?.cancel()
        progressJob = null
        val disconnected = controller
        controller = null
        disconnected?.removeListener(playerListener)
        mutableSnapshot.value = PlaybackSnapshotMapping.disconnected(mutableSnapshot.value)
        scheduleReconnect()
    }

    private fun scheduleReconnect() {
        if (released || reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            var waitMs = RECONNECT_INITIAL_DELAY_MS
            repeat(MAX_RECONNECT_ATTEMPTS) {
                delay(waitMs)
                if (released || controller != null) return@launch
                try {
                    connect()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The service is still restarting; retry with a longer delay.
                }
                if (controller != null) return@launch
                waitMs = (waitMs * 2).coerceAtMost(RECONNECT_MAX_DELAY_MS)
            }
        }
    }

    override suspend fun connect() {
        connectionMutex.withLock {
            if (released) return
            val existing = controller
            if (existing != null) {
                val stillConnected = withContext(Dispatchers.Main.immediate) {
                    if (existing.isConnected) {
                        publishSnapshot(existing)
                        true
                    } else {
                        releaseController(existing)
                        false
                    }
                }
                if (stillConnected) return
            }
            val connected = withContext(Dispatchers.Main.immediate) { awaitController() }
            if (released) {
                withContext(Dispatchers.Main.immediate) { connected.release() }
                return
            }
            withContext(Dispatchers.Main.immediate) {
                controller = connected
                connected.addListener(playerListener)
                mutableSnapshot.update { previous ->
                    // A stale disconnect error must not outlive the rebind it asked for.
                    if (previous.error == PlaybackSnapshotMapping.NOT_CONNECTED_MESSAGE) {
                        previous.copy(error = null)
                    } else {
                        previous
                    }
                }
                publishSnapshot(connected)
                startProgressUpdates()
            }
        }
    }

    private suspend fun awaitController(): MediaController {
        val sessionToken = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java),
        )
        val future = MediaController.Builder(appContext, sessionToken)
            .setListener(controllerListener)
            .buildAsync()
        return suspendCancellableCoroutine { continuation ->
            future.addListener(
                {
                    when {
                        !continuation.isActive -> MediaController.releaseFuture(future)
                        else -> try {
                            continuation.resume(future.get())
                        } catch (cancelled: CancellationException) {
                            continuation.cancel(cancelled)
                        } catch (error: Throwable) {
                            continuation.resumeWithException(error)
                        }
                    }
                },
                androidx.core.content.ContextCompat.getMainExecutor(appContext),
            )
            continuation.invokeOnCancellation { MediaController.releaseFuture(future) }
        }
    }

    private fun startProgressUpdates() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val current = controller
                if (current == null) break
                val positionMs = current.currentPosition
                val sampledAtNanos = SystemClock.elapsedRealtimeNanos()
                mutableSnapshot.update { previous ->
                    PlaybackSnapshotMapping.withProgress(
                        previous = previous,
                        positionMs = positionMs,
                        durationMs = current.duration,
                        positionSampledAtNanos = if (current.isPlaying || positionMs != previous.positionMs) {
                            sampledAtNanos
                        } else previous.positionSampledAtNanos,
                    )
                }
                delay(PROGRESS_UPDATE_INTERVAL_MS)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun publishSnapshot(player: Player) {
        val positionMs = player.currentPosition
        val sampledAtNanos = SystemClock.elapsedRealtimeNanos()
        val mediaIds = ArrayList<String>(player.mediaItemCount)
        val queueItems = ArrayList<PlaybackQueueItem>(player.mediaItemCount)
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            mediaIds += item.mediaId
            val songId = MediaItemMapping.songIdOf(item.mediaId) ?: continue
            val itemMeta = item.mediaMetadata
            queueItems += PlaybackQueueItem(
                id = songId,
                title = itemMeta.title?.toString()?.takeIf { it.isNotBlank() },
                artist = itemMeta.artist?.toString()?.takeIf { it.isNotBlank() },
                album = itemMeta.albumTitle?.toString()?.takeIf { it.isNotBlank() },
                coverUrl = itemMeta.artworkUri?.toString()?.takeIf { it.isNotBlank() },
                durationMs = PlaybackSnapshotMapping.normalizeDurationMs(itemMeta.durationMs ?: 0L),
            )
        }
        val currentMediaItem = player.currentMediaItem
        val metadata = currentMediaItem?.mediaMetadata ?: player.mediaMetadata
        val title = metadata.title?.toString()?.takeIf { it.isNotBlank() }
        val artist = metadata.artist?.toString()?.takeIf { it.isNotBlank() }
        val album = metadata.albumTitle?.toString()?.takeIf { it.isNotBlank() }
        val coverUrl = metadata.artworkUri?.toString()?.takeIf { it.isNotBlank() }
        mutableSnapshot.update { previous ->
            PlaybackSnapshotMapping.fromPlayer(
                currentIndex = player.currentMediaItemIndex,
                mediaIds = mediaIds,
                isPlaying = player.isPlaying,
                playbackState = player.playbackState,
                positionMs = positionMs,
                durationMs = player.duration,
                playerRepeatMode = player.repeatMode,
                shuffleEnabled = player.shuffleModeEnabled,
                previous = previous,
                positionSampledAtNanos = sampledAtNanos,
                positionDiscontinuity = positionDiscontinuity,
                playbackSpeed = player.playbackParameters.speed,
                title = title,
                artist = artist,
                album = album,
                coverUrl = coverUrl,
                queueItems = queueItems,
            )
        }
    }

    override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {
        val current = controller
        if (current == null) {
            mutableSnapshot.update { it.copy(error = PlaybackSnapshotMapping.NOT_CONNECTED_MESSAGE) }
            return
        }
        if (songs.isEmpty()) {
            current.clearMediaItems()
            mutableSnapshot.value = PlaybackSnapshot(
                repeatMode = mutableSnapshot.value.repeatMode,
                shuffle = mutableSnapshot.value.shuffle,
                error = PlaybackSnapshotMapping.EMPTY_QUEUE_MESSAGE,
            )
            return
        }
        val resolved = MediaItemMapping.resolveQueue(songs, startIndex)
        if (resolved.items.isEmpty()) {
            current.clearMediaItems()
            mutableSnapshot.value = PlaybackSnapshot(
                repeatMode = mutableSnapshot.value.repeatMode,
                shuffle = mutableSnapshot.value.shuffle,
                error = PlaybackSnapshotMapping.INVALID_SOURCE_MESSAGE,
            )
            return
        }
        mutableSnapshot.update {
            it.copy(
                error = if (resolved.skipped > 0) {
                    PlaybackSnapshotMapping.SKIPPED_SOURCES_MESSAGE
                } else {
                    null
                },
            )
        }
        current.setMediaItems(resolved.items, resolved.startIndex, 0L)
        current.prepare()
        publishSnapshot(current)
    }

    override fun keepOnlyCurrentItem(expectedSongId: Long): Boolean {
        val current = controller ?: return false
        val currentIndex = current.currentMediaItemIndex
        if (currentIndex !in 0 until current.mediaItemCount) return false
        val currentId = MediaItemMapping.songIdOf(current.getMediaItemAt(currentIndex).mediaId)
        if (currentId != expectedSongId) return false
        val count = current.mediaItemCount
        // Remove only the surrounding items. The current item is never replaced, so ExoPlayer keeps
        // its position, decoder and buffered media instead of restarting the song.
        if (count > currentIndex + 1) current.removeMediaItems(currentIndex + 1, count)
        if (currentIndex > 0) current.removeMediaItems(0, currentIndex)
        publishSnapshot(current)
        return true
    }

    override fun replaceQueueKeepingCurrent(songs: List<PlayableSong>, startIndex: Int): Boolean {
        val current = controller ?: return false
        if (songs.isEmpty()) return false
        val resolved = MediaItemMapping.resolveQueue(songs, startIndex)
        if (resolved.items.isEmpty() || resolved.startIndex !in resolved.items.indices) return false
        val currentIndex = current.currentMediaItemIndex
        if (currentIndex !in 0 until current.mediaItemCount) return false
        val currentId = MediaItemMapping.songIdOf(current.getMediaItemAt(currentIndex).mediaId) ?: return false
        val anchorId = MediaItemMapping.songIdOf(resolved.items[resolved.startIndex].mediaId) ?: return false
        if (currentId != anchorId) return false
        val count = current.mediaItemCount
        if (count > currentIndex + 1) current.removeMediaItems(currentIndex + 1, count)
        if (currentIndex > 0) current.removeMediaItems(0, currentIndex)
        // The surviving item is now at index 0; rebuild around it without replacing it.
        val after = resolved.items.subList(resolved.startIndex + 1, resolved.items.size)
        val before = resolved.items.subList(0, resolved.startIndex)
        if (after.isNotEmpty()) current.addMediaItems(1, after)
        if (before.isNotEmpty()) current.addMediaItems(0, before)
        mutableSnapshot.update {
            it.copy(
                error = if (resolved.skipped > 0) {
                    PlaybackSnapshotMapping.SKIPPED_SOURCES_MESSAGE
                } else {
                    null
                },
            )
        }
        publishSnapshot(current)
        return true
    }

    override fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean) {
        val current = controller ?: return
        val items = songs.mapNotNull(MediaItemMapping::buildMediaItem)
        current.addMediaItems(if (prepend) 0 else current.mediaItemCount, items)
    }

    override fun removeQueueItem(songId: Long): Boolean {
        val current = controller ?: return false
        val mediaId = MediaItemMapping.mediaIdFor(songId)
        val index = (0 until current.mediaItemCount).firstOrNull {
            current.getMediaItemAt(it).mediaId == mediaId
        } ?: return false
        current.removeMediaItem(index)
        publishSnapshot(current)
        return true
    }

    override fun playQueueItem(songId: Long): Boolean {
        val current = controller ?: return false
        val mediaId = MediaItemMapping.mediaIdFor(songId)
        val index = (0 until current.mediaItemCount).firstOrNull { current.getMediaItemAt(it).mediaId == mediaId }
            ?: return false
        current.seekTo(index, 0L)
        play()
        return true
    }

    override fun play() {
        val current = controller ?: return
        if (current.playerError != null) {
            // A failed item leaves the player in the error state; prepare() retries it.
            mutableSnapshot.update { it.copy(error = null) }
            current.prepare()
        }
        current.play()
    }

    override fun pause() {
        controller?.pause()
    }

    override fun seekTo(positionMs: Long) {
        val current = controller ?: return
        val duration = current.duration
        val target = if (duration > 0L) {
            positionMs.coerceIn(0L, duration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        current.seekTo(target)
    }

    override fun next() {
        controller?.seekToNext()
    }

    override fun previous() {
        controller?.seekToPrevious()
    }

    override fun setRepeatMode(mode: RepeatMode) {
        val current = controller ?: return
        current.repeatMode = PlaybackSnapshotMapping.repeatModeToPlayer(mode)
        publishSnapshot(current)
    }

    override fun setShuffle(enabled: Boolean) {
        val current = controller ?: return
        current.shuffleModeEnabled = enabled
        publishSnapshot(current)
    }

    override fun setPlaybackSpeed(speed: Float) {
        val current = controller ?: return
        val clamped = speed.takeIf { it.isFinite() }?.coerceIn(MIN_SPEED, MAX_SPEED) ?: 1f
        current.playbackParameters = PlaybackParameters(clamped)
        publishSnapshot(current)
    }

    override fun clearError() {
        mutableSnapshot.update { it.copy(error = null) }
    }

    override fun release() {
        if (released) return
        released = true
        progressJob?.cancel()
        progressJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        if (Looper.myLooper() == Looper.getMainLooper()) {
            releaseController()
        } else {
            mainHandler.post { releaseController() }
        }
        scope.cancel()
    }

    private fun releaseController(target: MediaController? = controller) {
        if (controller === target) controller = null
        target?.removeListener(playerListener)
        target?.release()
    }

    private companion object {
        const val PROGRESS_UPDATE_INTERVAL_MS = 500L
        const val RECONNECT_INITIAL_DELAY_MS = 500L
        const val RECONNECT_MAX_DELAY_MS = 10_000L
        const val MAX_RECONNECT_ATTEMPTS = 6
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 4f
    }
}
