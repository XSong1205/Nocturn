package dev.nocturn.app.playback

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Process-scoped sleep timer: countdown, natural end, repeat loop and deliberate skips. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SleepTimerControllerTest {

    private class FakeEngine : PlaybackEngine {
        private val state = MutableStateFlow(PlaybackSnapshot())
        override val snapshot: StateFlow<PlaybackSnapshot> = state
        var pauses = 0

        override suspend fun connect() {}

        override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {
            state.value = state.value.copy(currentSongId = songs[startIndex].id, playing = true)
        }

        override fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean) {}
        override fun playQueueItem(songId: Long): Boolean = false

        override fun play() {
            state.value = state.value.copy(playing = true)
        }

        override fun pause() {
            pauses += 1
            state.value = state.value.copy(playing = false)
        }

        override fun next() {}
        override fun previous() {}
        override fun seekTo(positionMs: Long) {}
        override fun setRepeatMode(mode: RepeatMode) {}
        override fun setShuffle(enabled: Boolean) {}
        override fun clearError() {}
        override fun release() {}

        fun emit(snapshot: PlaybackSnapshot) {
            state.value = snapshot
        }
    }

    @Test
    fun countdownPausesPlaybackWhenItElapses() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val engine = FakeEngine()
            val controller = SleepTimerController(engine)
            runCurrent()
            engine.play()
            controller.start(1)
            assertEquals(60_000L, controller.state.value.remainingMs)

            advanceTimeBy(61_000L)
            runCurrent()

            assertEquals(1, engine.pauses)
            assertFalse(controller.state.value.active)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun armedTrackPausesOnNaturalAdvance() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val engine = FakeEngine()
            val controller = SleepTimerController(engine)
            runCurrent()
            engine.emit(PlaybackSnapshot(currentSongId = 1L, playing = true, durationMs = 200_000L, positionMs = 10_000L))
            runCurrent()
            controller.startEndOfTrack()

            engine.emit(PlaybackSnapshot(currentSongId = 1L, playing = true, durationMs = 200_000L, positionMs = 198_500L))
            runCurrent()
            engine.emit(
                PlaybackSnapshot(
                    currentSongId = 2L,
                    playing = true,
                    durationMs = 200_000L,
                    positionMs = 0L,
                    positionDiscontinuity = 1L,
                ),
            )
            runCurrent()

            assertEquals(1, engine.pauses)
            assertFalse(controller.state.value.endOfTrack)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun repeatOneLoopPausesWhenTheTrackStartsOver() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val engine = FakeEngine()
            val controller = SleepTimerController(engine)
            runCurrent()
            engine.emit(PlaybackSnapshot(currentSongId = 1L, playing = true, durationMs = 200_000L, positionMs = 199_000L))
            runCurrent()
            controller.startEndOfTrack()

            engine.emit(
                PlaybackSnapshot(
                    currentSongId = 1L,
                    playing = true,
                    durationMs = 200_000L,
                    positionMs = 0L,
                    positionDiscontinuity = 1L,
                ),
            )
            runCurrent()

            assertEquals(1, engine.pauses)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun midTrackSkipKeepsTheTimerArmedForTheNewTrack() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val engine = FakeEngine()
            val controller = SleepTimerController(engine)
            runCurrent()
            engine.emit(PlaybackSnapshot(currentSongId = 1L, playing = true, durationMs = 200_000L, positionMs = 30_000L))
            runCurrent()
            controller.startEndOfTrack()

            engine.emit(PlaybackSnapshot(currentSongId = 2L, playing = true, durationMs = 200_000L, positionMs = 0L))
            runCurrent()

            assertEquals(0, engine.pauses)
            assertTrue(controller.state.value.endOfTrack)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun deliberateTrackChangeCancelsTheEndOfTrackTimer() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val controller = SleepTimerController(FakeEngine())
            runCurrent()
            controller.startEndOfTrack()
            assertTrue(controller.onDeliberateTrackChange())
            assertFalse(controller.state.value.endOfTrack)
            assertFalse(controller.onDeliberateTrackChange())
        } finally {
            Dispatchers.resetMain()
        }
    }
}
