package dev.nocturn.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** A seek changes the queue index in the idle error state. Preparing then loads the new item. */
@OptIn(UnstableApi::class)
internal class QueueRecoveryPlayer(player: Player) : ForwardingSimpleBasePlayer(player) {
    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val player = getPlayer()
        val previousIndex = player.currentMediaItemIndex
        val recovering = player.playbackState == Player.STATE_IDLE && player.playerError != null
        val seek = if (recovering && seekCommand == Player.COMMAND_SEEK_TO_PREVIOUS && player.hasPreviousMediaItem()) {
            // A failed track cannot rewind and play from the start. Go to the previous track.
            player.seekToPreviousMediaItem()
            Futures.immediateVoidFuture()
        } else {
            super.handleSeek(mediaItemIndex, positionMs, seekCommand)
        }
        if (recovering && player.currentMediaItemIndex != previousIndex) {
            player.prepare()
        }
        return seek
    }
}
