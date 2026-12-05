package dev.nocturn.app.playback

import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import dev.nocturn.app.R
import dev.nocturn.app.data.FavoriteStateSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FavoriteMediaButtonTest {
    @Test
    fun favoriteCommandIsGrantedOnlyToTrustedControllers() {
        val defaults = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS

        assertNull(LikeMediaButton.sessionCommandsForController(defaults, isTrusted = false))
        val trustedCommands = LikeMediaButton.sessionCommandsForController(defaults, isTrusted = true)
        assertTrue(trustedCommands!!.contains(LikeMediaButton.sessionCommand))
        assertFalse(defaults.contains(LikeMediaButton.sessionCommand))
    }

    @Test
    fun heartButtonPublishesFavoriteIconSemanticsWithCustomFallbacks() {
        val unliked = LikeMediaButton.create(isLiked = false, enabled = true)
        val liked = LikeMediaButton.create(isLiked = true, enabled = true)
        val disabled = LikeMediaButton.create(isLiked = false, enabled = false)

        assertEquals(CommandButton.ICON_HEART_UNFILLED, unliked.icon)
        assertEquals(CommandButton.ICON_HEART_FILLED, liked.icon)
        assertEquals(CommandButton.ICON_HEART_UNFILLED, disabled.icon)
        assertEquals(R.drawable.ic_media_heart_outline, unliked.iconResId)
        assertEquals(R.drawable.ic_media_heart_filled, liked.iconResId)
        assertEquals(2, unliked.slots.length())
        assertEquals(CommandButton.SLOT_FORWARD_SECONDARY, unliked.slots.get(0))
        assertEquals(CommandButton.SLOT_OVERFLOW, unliked.slots.get(1))
        assertFalse(disabled.isEnabled)
        assertEquals("收藏", unliked.displayName)
        assertEquals("取消收藏", liked.displayName)
    }

    @Test
    fun heartButtonStaysDisabledUntilFavoriteListIsLoaded() {
        val liked = FavoriteStateSnapshot(
            likedSongIds = setOf(7L),
            loaded = false,
            loggedIn = true,
            accountId = 1L,
        )
        val loaded = liked.copy(loaded = true)
        val anonymous = loaded.copy(loggedIn = false, accountId = null)

        // Before the list loads the icon cannot know the song is liked, so the press must be blocked.
        assertTrue(LikeMediaButton.stateOf(7L, liked).isLiked)
        assertFalse(LikeMediaButton.stateOf(7L, liked).enabled)
        assertTrue(LikeMediaButton.stateOf(7L, loaded).enabled)
        assertFalse(LikeMediaButton.stateOf(7L, anonymous).enabled)
        assertFalse(LikeMediaButton.stateOf(null, loaded).enabled)
        assertFalse(LikeMediaButton.stateOf(null, loaded).isLiked)
    }
}
