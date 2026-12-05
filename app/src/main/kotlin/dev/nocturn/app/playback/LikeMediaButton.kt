package dev.nocturn.app.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import dev.nocturn.app.R
import dev.nocturn.app.data.FavoriteStateSnapshot

/** Publishes favorite icon semantics with small, centered vector fallbacks for system controls. */
@OptIn(UnstableApi::class)
internal object LikeMediaButton {
    const val ACTION_TOGGLE_LIKE = "dev.nocturn.app.action.TOGGLE_LIKE"

    val sessionCommand = SessionCommand(ACTION_TOGGLE_LIKE, Bundle.EMPTY)

    /** The heart icon state for the current media item. */
    data class FavoriteButtonState(val isLiked: Boolean, val enabled: Boolean)

    /**
     * Maps the shared favorite state onto the heart button of [songId]. The button stays disabled
     * until the favorite list is loaded, otherwise an already-liked song would show an enabled
     * outline heart and the press would unlike it.
     */
    fun stateOf(songId: Long?, favorite: FavoriteStateSnapshot): FavoriteButtonState =
        FavoriteButtonState(
            isLiked = songId != null && songId in favorite.likedSongIds,
            enabled = songId != null && favorite.loggedIn && favorite.loaded,
        )

    fun sessionCommandsForController(
        defaultSessionCommands: SessionCommands,
        isTrusted: Boolean,
    ): SessionCommands? = if (isTrusted) {
        defaultSessionCommands.buildUpon().add(sessionCommand).build()
    } else {
        null
    }

    fun create(isLiked: Boolean, enabled: Boolean): CommandButton =
        CommandButton.Builder(if (isLiked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setCustomIconResId(
                if (isLiked) R.drawable.ic_media_heart_filled else R.drawable.ic_media_heart_outline,
            )
            .setSessionCommand(sessionCommand)
            .setDisplayName(if (isLiked) "取消收藏" else "收藏")
            .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .setEnabled(enabled)
            .build()
}
