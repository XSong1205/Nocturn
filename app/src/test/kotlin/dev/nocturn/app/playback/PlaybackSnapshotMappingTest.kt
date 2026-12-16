package dev.nocturn.app.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM coverage for the player-state to [PlaybackSnapshot] mapping. These tests never start a
 * [PlaybackService] or create a MediaController.
 */
class PlaybackSnapshotMappingTest {
    @Test
    fun mirrorsPlayerStateIntoSnapshot() {
        val snapshot = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = 1,
            mediaIds = listOf("7", "8", "9"),
            isPlaying = true,
            playbackState = Player.STATE_READY,
            positionMs = 61_000L,
            durationMs = 245_000L,
            playerRepeatMode = Player.REPEAT_MODE_ALL,
            shuffleEnabled = true,
        )

        assertEquals(8L, snapshot.currentSongId)
        assertEquals(listOf(7L, 8L, 9L), snapshot.queueIds)
        assertEquals(1, snapshot.currentIndex)
        assertTrue(snapshot.playing)
        assertFalse(snapshot.buffering)
        assertEquals(61_000L, snapshot.positionMs)
        assertEquals(245_000L, snapshot.durationMs)
        assertEquals(RepeatMode.All, snapshot.repeatMode)
        assertTrue(snapshot.shuffle)
        assertNull(snapshot.error)
    }

    @Test
    fun bufferingStateAndUnsetValuesAreNormalised() {
        val snapshot = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = -1,
            mediaIds = emptyList(),
            isPlaying = false,
            playbackState = Player.STATE_BUFFERING,
            positionMs = -5L,
            durationMs = C.TIME_UNSET,
            playerRepeatMode = Player.REPEAT_MODE_OFF,
            shuffleEnabled = false,
        )

        assertNull(snapshot.currentSongId)
        assertEquals(emptyList<Long>(), snapshot.queueIds)
        assertEquals(-1, snapshot.currentIndex)
        assertFalse(snapshot.playing)
        assertTrue(snapshot.buffering)
        assertEquals(0L, snapshot.positionMs)
        assertEquals(0L, snapshot.durationMs)
        assertEquals(RepeatMode.Off, snapshot.repeatMode)
    }

    @Test
    fun keepsErrorWhileIdleAndClearsItWhenPlaybackRecovers() {
        val failed = PlaybackSnapshot(error = "网络连接不稳定")

        val idle = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = 0,
            mediaIds = listOf("7"),
            isPlaying = false,
            playbackState = Player.STATE_IDLE,
            positionMs = 0L,
            durationMs = C.TIME_UNSET,
            playerRepeatMode = Player.REPEAT_MODE_OFF,
            shuffleEnabled = false,
            previous = failed,
        )
        assertEquals("网络连接不稳定", idle.error)

        val playing = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = 0,
            mediaIds = listOf("7"),
            isPlaying = true,
            playbackState = Player.STATE_READY,
            positionMs = 1_000L,
            durationMs = 245_000L,
            playerRepeatMode = Player.REPEAT_MODE_OFF,
            shuffleEnabled = false,
            previous = failed,
        )
        assertNull(playing.error)
    }

    @Test
    fun mirrorsTitleAndArtistIntoSnapshot() {
        val snapshot = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = 0,
            mediaIds = listOf("42"),
            isPlaying = true,
            playbackState = Player.STATE_READY,
            positionMs = 10_000L,
            durationMs = 180_000L,
            playerRepeatMode = Player.REPEAT_MODE_OFF,
            shuffleEnabled = false,
            title = "夜曲",
            artist = "周杰伦",
        )

        assertEquals(42L, snapshot.currentSongId)
        assertEquals("夜曲", snapshot.title)
        assertEquals("周杰伦", snapshot.artist)
    }

    @Test
    fun fallbackPreservesTitleAndArtistForSameSongWhenNull() {
        val previous = PlaybackSnapshot(
            currentSongId = 42L,
            title = "夜曲",
            artist = "周杰伦",
            playing = true,
        )

        val updated = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = 0,
            mediaIds = listOf("42"),
            isPlaying = true,
            playbackState = Player.STATE_READY,
            positionMs = 12_000L,
            durationMs = 180_000L,
            playerRepeatMode = Player.REPEAT_MODE_OFF,
            shuffleEnabled = false,
            previous = previous,
            title = null,
            artist = null,
        )

        assertEquals("夜曲", updated.title)
        assertEquals("周杰伦", updated.artist)
    }

    @Test
    fun changingSongClearsStaleTitleAndArtistWhenNewMetadataIsNull() {
        val previous = PlaybackSnapshot(
            currentSongId = 42L,
            title = "夜曲",
            artist = "周杰伦",
            playing = true,
        )

        val nextSong = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = 1,
            mediaIds = listOf("42", "43"),
            isPlaying = true,
            playbackState = Player.STATE_READY,
            positionMs = 0L,
            durationMs = 200_000L,
            playerRepeatMode = Player.REPEAT_MODE_OFF,
            shuffleEnabled = false,
            previous = previous,
            title = null,
            artist = null,
        )

        assertEquals(43L, nextSong.currentSongId)
        assertNull(nextSong.title)
        assertNull(nextSong.artist)
    }

    @Test
    fun mirrorsAlbumCoverAndQueueItemsAndPreservesSameSongMetadata() {
        val items = listOf(
            PlaybackQueueItem(
                id = 42L,
                title = "夜曲",
                artist = "周杰伦",
                album = "十一月的萧邦",
                coverUrl = "https://example.com/42.jpg",
                durationMs = 226_000L,
            ),
            PlaybackQueueItem(
                id = 43L,
                title = "枫",
                artist = "周杰伦",
                album = "十一月的萧邦",
                coverUrl = "https://example.com/43.jpg",
                durationMs = 275_000L,
            ),
        )
        val initial = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = 0,
            mediaIds = listOf("42", "43"),
            isPlaying = true,
            playbackState = Player.STATE_READY,
            positionMs = 15_000L,
            durationMs = 226_000L,
            playerRepeatMode = Player.REPEAT_MODE_OFF,
            shuffleEnabled = false,
            title = "夜曲",
            artist = "周杰伦",
            album = "十一月的萧邦",
            coverUrl = "https://example.com/42.jpg",
            queueItems = items,
        )
        assertEquals("十一月的萧邦", initial.album)
        assertEquals("https://example.com/42.jpg", initial.coverUrl)
        assertEquals(items, initial.queueItems)

        val sameSongNullMeta = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = 0,
            mediaIds = listOf("42", "43"),
            isPlaying = true,
            playbackState = Player.STATE_READY,
            positionMs = 20_000L,
            durationMs = 226_000L,
            playerRepeatMode = Player.REPEAT_MODE_OFF,
            shuffleEnabled = false,
            previous = initial,
        )
        assertEquals("十一月的萧邦", sameSongNullMeta.album)
        assertEquals("https://example.com/42.jpg", sameSongNullMeta.coverUrl)

        val nextSongNullMeta = PlaybackSnapshotMapping.fromPlayer(
            currentIndex = 1,
            mediaIds = listOf("42", "43"),
            isPlaying = true,
            playbackState = Player.STATE_READY,
            positionMs = 0L,
            durationMs = 275_000L,
            playerRepeatMode = Player.REPEAT_MODE_OFF,
            shuffleEnabled = false,
            previous = initial,
        )
        assertNull(nextSongNullMeta.album)
        assertNull(nextSongNullMeta.coverUrl)
    }

    @Test
    fun disconnectedStopsClaimingHealthyPlaybackWhileKeepingTrackIdentity() {
        val previous = PlaybackSnapshot(
            currentSongId = 42L,
            title = "夜曲",
            artist = "周杰伦",
            playing = true,
            buffering = true,
            positionMs = 45_000L,
            durationMs = 226_000L,
            queueIds = listOf(42L, 43L),
            currentIndex = 0,
        )

        val disconnected = PlaybackSnapshotMapping.disconnected(previous)

        assertFalse(disconnected.playing)
        assertFalse(disconnected.buffering)
        assertEquals(PlaybackSnapshotMapping.NOT_CONNECTED_MESSAGE, disconnected.error)
        assertEquals(42L, disconnected.currentSongId)
        assertEquals("夜曲", disconnected.title)
        assertEquals(45_000L, disconnected.positionMs)
        assertEquals(listOf(42L, 43L), disconnected.queueIds)
    }

    @Test
    fun progressUpdatesOnlyTouchPositionAndDuration() {
        val previous = PlaybackSnapshot(
            currentSongId = 8L,
            title = "枫",
            artist = "周杰伦",
            playing = true,
            positionMs = 1_000L,
            durationMs = 245_000L,
            repeatMode = RepeatMode.One,
            shuffle = true,
            queueIds = listOf(7L, 8L, 9L),
            currentIndex = 1,
            error = "播放失败",
        )

        val progressed = PlaybackSnapshotMapping.withProgress(
            previous = previous,
            positionMs = 30_000L,
            durationMs = -1L,
        )

        assertEquals(30_000L, progressed.positionMs)
        assertEquals(0L, progressed.durationMs)
        assertEquals(previous.currentSongId, progressed.currentSongId)
        assertEquals("枫", progressed.title)
        assertEquals("周杰伦", progressed.artist)
        assertEquals(previous.queueIds, progressed.queueIds)
        assertEquals(previous.currentIndex, progressed.currentIndex)
        assertEquals(RepeatMode.One, progressed.repeatMode)
        assertTrue(progressed.shuffle)
        assertEquals("播放失败", progressed.error)
    }

    @Test
    fun repeatModesRoundTripThroughPlayerConstants() {
        assertEquals(Player.REPEAT_MODE_OFF, PlaybackSnapshotMapping.repeatModeToPlayer(RepeatMode.Off))
        assertEquals(Player.REPEAT_MODE_ALL, PlaybackSnapshotMapping.repeatModeToPlayer(RepeatMode.All))
        assertEquals(Player.REPEAT_MODE_ONE, PlaybackSnapshotMapping.repeatModeToPlayer(RepeatMode.One))

        assertEquals(RepeatMode.Off, PlaybackSnapshotMapping.repeatModeFromPlayer(Player.REPEAT_MODE_OFF))
        assertEquals(RepeatMode.All, PlaybackSnapshotMapping.repeatModeFromPlayer(Player.REPEAT_MODE_ALL))
        assertEquals(RepeatMode.One, PlaybackSnapshotMapping.repeatModeFromPlayer(Player.REPEAT_MODE_ONE))
        assertEquals(RepeatMode.Off, PlaybackSnapshotMapping.repeatModeFromPlayer(Player.REPEAT_MODE_ALL + 99))
    }

    @Test
    fun errorMessagesAreChineseAndSpecificToTheFailureCategory() {
        val network = PlaybackSnapshotMapping.playbackErrorMessage(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        )
        val unavailableSource = PlaybackSnapshotMapping.playbackErrorMessage(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        )
        val unsupportedFormat = PlaybackSnapshotMapping.playbackErrorMessage(
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        )
        val audioOutput = PlaybackSnapshotMapping.playbackErrorMessage(
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        )
        val generic = PlaybackSnapshotMapping.playbackErrorMessage(
            PlaybackException.ERROR_CODE_UNSPECIFIED,
        )

        listOf(network, unavailableSource, unsupportedFormat, audioOutput, generic).forEach { message ->
            assertTrue("error message must not be blank", message.isNotBlank())
        }
        assertTrue(network.contains("网络"))
        assertTrue(unavailableSource.contains("音源"))
        assertTrue(unsupportedFormat.contains("音频格式"))
        assertTrue(audioOutput.contains("音频输出"))
        assertTrue(generic.contains("播放失败"))
        assertEquals(
            5,
            setOf(network, unavailableSource, unsupportedFormat, audioOutput, generic).size,
        )
    }
}
