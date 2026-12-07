package dev.nocturn.app.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Observable sleep-timer state; exactly one of the two modes is active at a time. */
data class SleepTimerState(
    /** Remaining countdown time; zero when no duration timer is armed. */
    val remainingMs: Long = 0L,
    /** Armed to pause after the current track finishes. */
    val endOfTrack: Boolean = false,
) {
    val active: Boolean get() = remainingMs > 0L || endOfTrack
}

/**
 * Process-scoped sleep timer.
 *
 * Lives next to [PlaybackEngine] in the application container instead of the Activity-scoped view
 * model: playback survives the Activity, and a "stop after 30 minutes" promise must survive with it.
 *
 * End-of-track mode pauses only when the armed track really finished. A track change that happened
 * away from the end of the song (a notification/headset skip, a new queue) leaves the timer armed
 * for the newly selected track, while a natural advance or a repeat-one loop pauses immediately.
 */
class SleepTimerController(private val playback: PlaybackEngine) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableState = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = mutableState.asStateFlow()

    private var countdownJob: Job? = null
    private var lastSongId: Long? = null
    private var lastPositionMs: Long = 0L
    private var lastDurationMs: Long = 0L
    private var lastDiscontinuity: Long = 0L

    init {
        scope.launch {
            playback.snapshot.collect { snapshot -> onSnapshot(snapshot) }
        }
    }

    /** Starts a countdown timer; playback pauses when it elapses. */
    fun start(minutes: Int) {
        val safeMinutes = minutes.coerceIn(1, MAX_MINUTES)
        countdownJob?.cancel()
        countdownJob = null
        val totalMs = safeMinutes * 60_000L
        mutableState.value = SleepTimerState(remainingMs = totalMs)
        countdownJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0L) {
                delay(TICK_MS)
                remaining = (remaining - TICK_MS).coerceAtLeast(0L)
                mutableState.value = SleepTimerState(remainingMs = remaining)
            }
            if (playback.snapshot.value.playing) playback.pause()
            mutableState.value = SleepTimerState()
        }
    }

    /** Arms the timer to pause once the current track finishes. */
    fun startEndOfTrack() {
        countdownJob?.cancel()
        countdownJob = null
        mutableState.value = SleepTimerState(endOfTrack = true)
    }

    /** Cancels either mode; returns true when a timer was actually armed. */
    fun cancel(): Boolean {
        val wasActive = mutableState.value.active
        countdownJob?.cancel()
        countdownJob = null
        mutableState.value = SleepTimerState()
        return wasActive
    }

    /**
     * Drops an armed end-of-track timer because the user deliberately started other playback.
     * Returns true when a timer was armed and has been cancelled.
     */
    fun onDeliberateTrackChange(): Boolean {
        if (!mutableState.value.endOfTrack) return false
        mutableState.value = SleepTimerState()
        return true
    }

    fun close() {
        scope.cancel()
    }

    private fun onSnapshot(snapshot: PlaybackSnapshot) {
        val state = mutableState.value
        if (state.endOfTrack) {
            val naturalEnd = lastDurationMs > 0L && lastPositionMs >= lastDurationMs - END_TOLERANCE_MS
            val songChanged = snapshot.currentSongId != null && lastSongId != null &&
                snapshot.currentSongId != lastSongId
            val repeated = snapshot.positionDiscontinuity != lastDiscontinuity &&
                snapshot.positionMs <= RESTART_TOLERANCE_MS && naturalEnd && snapshot.durationMs > 0L
            when {
                songChanged && naturalEnd -> finishEndOfTrack()
                repeated -> finishEndOfTrack()
                // A mid-track jump means the listener chose a new song: stay armed for it.
                songChanged -> Unit
                !snapshot.playing && naturalEnd -> finishEndOfTrack()
            }
        }
        lastSongId = snapshot.currentSongId
        lastPositionMs = snapshot.positionMs
        lastDurationMs = snapshot.durationMs
        lastDiscontinuity = snapshot.positionDiscontinuity
    }

    private fun finishEndOfTrack() {
        mutableState.value = SleepTimerState()
        if (playback.snapshot.value.playing) playback.pause()
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val MAX_MINUTES = 24 * 60
        /** How close to the item duration counts as "the track really finished". */
        const val END_TOLERANCE_MS = 2_000L
        /** Position considered "started over" after a repeat discontinuity. */
        const val RESTART_TOLERANCE_MS = 1_500L
    }
}
