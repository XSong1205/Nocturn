package dev.nocturn.app.playback

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@OptIn(UnstableApi::class)
class QueueRecoveryPlayerTest {
    @Test
    fun nextAfterFailurePreparesTheSelectedTrackAndPreservesPlayIntent() {
        val player = TestPlayer(startIndex = 0, failed = true, playWhenReady = true)
        val wrapper = QueueRecoveryPlayer(player)

        wrapper.seekToNext()

        assertEquals(listOf(1), player.preparedIndexes)
        assertEquals(Player.STATE_BUFFERING, wrapper.playbackState)
        assertTrue(wrapper.playWhenReady)
    }

    @Test
    fun previousAfterFailureSwitchesTrackAndPreservesPause() {
        val player = TestPlayer(startIndex = 1, failed = true, playWhenReady = false)
        val wrapper = QueueRecoveryPlayer(player)

        wrapper.seekToPrevious()

        assertEquals(listOf(0), player.preparedIndexes)
        assertFalse(wrapper.playWhenReady)
    }

    @Test
    fun nextAtEndOfFailedQueueDoesNotRetryTheSameTrack() {
        val player = TestPlayer(startIndex = 1, failed = true, playWhenReady = true)
        val wrapper = QueueRecoveryPlayer(player)

        wrapper.seekToNext()

        assertTrue(player.preparedIndexes.isEmpty())
        assertEquals(Player.STATE_IDLE, wrapper.playbackState)
    }

    @Test
    fun healthySeekUsesTheNormalPlayerBehavior() {
        val player = TestPlayer(startIndex = 1, failed = false, playWhenReady = true)
        val wrapper = QueueRecoveryPlayer(player)

        wrapper.seekToPrevious()
        assertEquals(1, wrapper.currentMediaItemIndex)
        assertEquals(0L, wrapper.currentPosition)
        assertTrue(player.preparedIndexes.isEmpty())
    }

    private class TestPlayer(startIndex: Int, failed: Boolean, playWhenReady: Boolean) :
        SimpleBasePlayer(Looper.getMainLooper()) {
        val preparedIndexes = mutableListOf<Int>()
        private var state = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(List(2) { index -> MediaItemData.Builder(index).setIsSeekable(true).build() })
            .setCurrentMediaItemIndex(startIndex)
            .setContentPositionMs(10_000L)
            .setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .apply {
                if (failed) {
                    setPlayerError(PlaybackException("Failed", null, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
                } else {
                    setPlaybackState(Player.STATE_READY)
                }
            }
            .build()

        override fun getState(): State = state

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            if (mediaItemIndex >= 0) {
                state = state.buildUpon()
                    .setCurrentMediaItemIndex(mediaItemIndex)
                    .setContentPositionMs(positionMs.coerceAtLeast(0L))
                    .build()
            }
            return Futures.immediateVoidFuture()
        }

        override fun handlePrepare(): ListenableFuture<*> {
            preparedIndexes += currentMediaItemIndex
            state = state.buildUpon().setPlayerError(null).setPlaybackState(Player.STATE_BUFFERING).build()
            return Futures.immediateVoidFuture()
        }
    }
}
