package dev.nocturn.app.playback

import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.TrackLoudness
import kotlinx.coroutines.flow.StateFlow

enum class RepeatMode { Off, All, One }

/** A resolved, playable queue entry. The URL is an HTTP(S) stream produced by `song/url/v1`. */
data class PlayableSong(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val coverUrl: String?,
    val durationMs: Long,
    val url: String,
    val streamRequest: StreamRequest? = null,
    /** Constant gain for this song's volume balance, already capped by any known stream peak. */
    val playbackGainDb: Double? = null,
) {
    companion object {
        fun from(song: Song, url: String, peakLinear: Double? = null) = PlayableSong(
            id = song.id,
            title = song.name,
            artist = song.artistText,
            album = song.album?.name,
            coverUrl = song.cover,
            durationMs = song.durationMs,
            url = url,
            playbackGainDb = song.loudnessGainDb?.let { TrackLoudness.peakSafeGainDb(it, peakLinear) },
        )
    }
}

/** Minimal metadata mirrored from a Media3 queue item so UI can recover after process restart. */
data class PlaybackQueueItem(
    val id: Long,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
)

/** The complete observable state of the media session, mirrored from Media3 callbacks. */
data class PlaybackSnapshot(
    val currentSongId: Long? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val coverUrl: String? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val repeatMode: RepeatMode = RepeatMode.Off,
    val shuffle: Boolean = false,
    val queueIds: List<Long> = emptyList(),
    val queueItems: List<PlaybackQueueItem> = emptyList(),
    val currentIndex: Int = -1,
    val error: String? = null,
    /** Same elapsed-realtime clock used by the lyric renderer; zero means no source timestamp. */
    val positionSampledAtNanos: Long = 0L,
    /** Changes only for Media3 position discontinuities (seek, repeat, item transition). */
    val positionDiscontinuity: Long = 0L,
    val playbackSpeed: Float = 1f,
)

/**
 * Process-wide playback. The production implementation is a [androidx.media3.session.MediaController]
 * bound to the app's [PlaybackService] so playback continues with the app in the background and
 * appears in the system media notification.
 */
interface PlaybackEngine {
    val snapshot: StateFlow<PlaybackSnapshot>

    /** Connects to (or starts) the media session. Idempotent. */
    suspend fun connect()

    /** Replaces the queue and starts the item at [startIndex]. */
    fun setQueue(songs: List<PlayableSong>, startIndex: Int)

    /**
     * Drops every queue item except the song that is currently playing, leaving the active media
     * item, its playback position and its buffered audio untouched. Returns false without changing
     * anything when [expectedSongId] is not the live current item.
     */
    fun keepOnlyCurrentItem(expectedSongId: Long): Boolean = false

    /**
     * Replaces the queue with [songs] while keeping the live media item for [startIndex] intact, so
     * playback position and buffered audio survive the swap. Returns false when the current item
     * cannot be retained, in which case callers fall back to [setQueue].
     */
    fun replaceQueueKeepingCurrent(songs: List<PlayableSong>, startIndex: Int): Boolean = false

    fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean)
    /** Removes one live queue item. Returns false when it is no longer present. */
    fun removeQueueItem(songId: Long): Boolean = false
    fun playQueueItem(songId: Long): Boolean
    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    fun next()

    fun previous()

    fun setRepeatMode(mode: RepeatMode)

    fun setShuffle(enabled: Boolean)

    /** Sets playback rate with pitch correction; 1.0 is normal speed. */
    fun setPlaybackSpeed(speed: Float) {}

    /** Pins the pitch to 1.0 while the rate changes (players already pitch-correct by default). */
    fun clearError()

    fun release()
}
