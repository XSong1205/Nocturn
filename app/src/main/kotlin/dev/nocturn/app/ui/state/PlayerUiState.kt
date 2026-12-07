package dev.nocturn.app.ui.state

import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.playback.RepeatMode
import dev.nocturn.localapi.client.AudioQuality

enum class PlaybackMode {
    Sequence,
    Heartbeat,
    Shuffle,
    SingleCycle,
}

data class MiniPlayerUiState(
    val song: Song? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val progress: Float = 0f,
)

data class PlayerUiState(
    val visible: Boolean = false,
    val song: Song? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val liked: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.Off,
    val playbackMode: PlaybackMode = PlaybackMode.Sequence,
    val heartbeatLoading: Boolean = false,
    val lyrics: Lyrics = Lyrics.EMPTY,
    val lyricsLoading: Boolean = false,
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val qualityLabel: String = "极高",
    val isLoggedIn: Boolean = false,
    val error: String? = null,
    val positionSampledAtNanos: Long = 0L,
    val positionDiscontinuity: Long = 0L,
    val playbackSpeed: Float = 1f,
    /** Manual quality override chosen from the now-playing menu; null follows the network profile. */
    val qualityOverride: AudioQuality? = null,
    /** Remaining time of an active sleep timer; zero when no duration timer is running. */
    val sleepTimerRemainingMs: Long = 0L,
    /** Sleep timer armed to pause after the current track finishes. */
    val sleepTimerEndOfTrack: Boolean = false,
    /** True when the device/ROM exposes 小米妙播 (MiPlay) so the cast entry is actionable. */
    val miPlaySupported: Boolean = false,
    /** True while the system reports an active MiPlay cast (`miplay_audio_cast_state` = 1). */
    val miPlayCasting: Boolean = false,
) {
    val isHeartbeatMode: Boolean
        get() = playbackMode == PlaybackMode.Heartbeat

    val sleepTimerActive: Boolean
        get() = sleepTimerRemainingMs > 0L || sleepTimerEndOfTrack

    val progress: Float
        get() = if (durationMs > 0) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}
