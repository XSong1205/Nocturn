package dev.nocturn.app

import android.content.Context
import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.SettingsStore
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.DefaultSearchKeyword
import dev.nocturn.app.data.model.HomeFeed
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.PlaybackMode
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.PlaylistSongsPage
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.QrChallenge
import dev.nocturn.app.data.model.QrPollResult
import dev.nocturn.app.data.model.SearchAlbumsPage
import dev.nocturn.app.data.model.SearchArtistsPage
import dev.nocturn.app.data.model.SearchPlaylistsPage
import dev.nocturn.app.data.model.SearchSongsPage
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.playback.PlayableSong
import dev.nocturn.app.playback.PlaybackEngine
import dev.nocturn.app.playback.PlaybackSnapshot
import dev.nocturn.app.playback.RepeatMode
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackModePersistenceTest {

    private lateinit var app: NocturnApplication

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication() as NocturnApplication
        app.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun createViewModel(
        engine: PlaybackEngine = StatefulPlaybackEngine(),
        repo: MusicRepository = StubRepo(),
    ): NocturnViewModel {
        app.container = object : AppContainer(app) {
            override val settings = SettingsStore(app)
            override val repository: MusicRepository = repo
            override val playback: PlaybackEngine = engine
        }
        return NocturnViewModel(app)
    }

    @Test
    fun coldStartRestoresPersistedShuffleAndSingleCycleToUiAndEngine() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            SettingsStore(app).playbackMode = PlaybackMode.Shuffle
            val shuffleEngine = StatefulPlaybackEngine()
            val shuffleModel = createViewModel(engine = shuffleEngine)
            runCurrent()

            assertEquals(PlaybackMode.Shuffle, shuffleModel.player.value.playbackMode)
            assertTrue(shuffleModel.player.value.shuffle)
            assertEquals(RepeatMode.All, shuffleModel.player.value.repeatMode)
            assertTrue(shuffleEngine.snapshot.value.shuffle)
            assertEquals(RepeatMode.All, shuffleEngine.snapshot.value.repeatMode)

            SettingsStore(app).playbackMode = PlaybackMode.SingleCycle
            val repeatOneEngine = StatefulPlaybackEngine()
            val repeatOneModel = createViewModel(engine = repeatOneEngine)
            runCurrent()

            assertEquals(PlaybackMode.SingleCycle, repeatOneModel.player.value.playbackMode)
            assertFalse(repeatOneModel.player.value.shuffle)
            assertEquals(RepeatMode.One, repeatOneModel.player.value.repeatMode)
            assertFalse(repeatOneEngine.snapshot.value.shuffle)
            assertEquals(RepeatMode.One, repeatOneEngine.snapshot.value.repeatMode)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cyclingModesPersistsAcrossViewModelRecreationAndSkipsHeartbeat() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val song = Song(1L, "测试歌曲", emptyList(), null, 180_000L)
            val rec = Song(2L, "心动歌曲", emptyList(), null, 180_000L)
            val repo = object : StubRepo() {
                override suspend fun streamUrls(
                    ids: List<Long>,
                    quality: AudioQuality,
                    immerseType: ImmerseType?,
                    unblock: Boolean,
                ): Map<Long, String?> = ids.associateWith { "https://example.com/$it.mp3" }

                override suspend fun intelligenceList(
                    songId: Long,
                    playlistId: Long,
                    startSongId: Long?,
                ): List<Song> = listOf(song, rec)
            }
            val engine = StatefulPlaybackEngine()
            val model = createViewModel(engine = engine, repo = repo)
            model.playSongs(listOf(song), 0)
            runCurrent()

            // Sequence -> Heartbeat: Heartbeat is transient and must not overwrite persisted Sequence.
            model.cyclePlaybackMode()
            runCurrent()
            assertEquals(PlaybackMode.Heartbeat, model.player.value.playbackMode)
            assertEquals(PlaybackMode.Sequence, SettingsStore(app).playbackMode)

            // Heartbeat -> Shuffle: persisted as Shuffle.
            model.cyclePlaybackMode()
            runCurrent()
            assertEquals(PlaybackMode.Shuffle, model.player.value.playbackMode)
            assertEquals(PlaybackMode.Shuffle, SettingsStore(app).playbackMode)

            // Shuffle -> SingleCycle: persisted as SingleCycle.
            model.cyclePlaybackMode()
            runCurrent()
            assertEquals(PlaybackMode.SingleCycle, model.player.value.playbackMode)
            assertEquals(PlaybackMode.SingleCycle, SettingsStore(app).playbackMode)

            // Fresh cold start restores SingleCycle and applies it when starting a new queue.
            val freshEngine = StatefulPlaybackEngine()
            val recreated = createViewModel(engine = freshEngine, repo = repo)
            runCurrent()
            assertEquals(PlaybackMode.SingleCycle, recreated.player.value.playbackMode)
            recreated.playSongs(listOf(song), 0)
            runCurrent()
            assertEquals(PlaybackMode.SingleCycle, recreated.player.value.playbackMode)
            assertEquals(RepeatMode.One, freshEngine.snapshot.value.repeatMode)
            assertFalse(freshEngine.snapshot.value.shuffle)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun desktopToggleShuffleAndCycleRepeatModePersistCorrectly() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val model = createViewModel()
            runCurrent()

            model.toggleShuffle()
            assertEquals(PlaybackMode.Shuffle, model.player.value.playbackMode)
            assertEquals(PlaybackMode.Shuffle, SettingsStore(app).playbackMode)

            model.toggleShuffle()
            assertEquals(PlaybackMode.Sequence, model.player.value.playbackMode)
            assertEquals(PlaybackMode.Sequence, SettingsStore(app).playbackMode)

            // Sequence starts at RepeatMode.All -> cycling goes to RepeatMode.One (SingleCycle).
            model.cycleRepeatMode()
            assertEquals(RepeatMode.One, model.player.value.repeatMode)
            assertEquals(PlaybackMode.SingleCycle, model.player.value.playbackMode)
            assertEquals(PlaybackMode.SingleCycle, SettingsStore(app).playbackMode)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun activeExternalSessionModeIsNotOverwrittenOnReconnect() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            // Stored preference says SingleCycle, but an already-running MediaSession is in Shuffle.
            SettingsStore(app).playbackMode = PlaybackMode.SingleCycle
            val activeSnapshot = PlaybackSnapshot(
                currentSongId = 101L,
                title = "夜曲",
                artist = "周杰伦",
                playing = true,
                shuffle = true,
                repeatMode = RepeatMode.All,
                queueIds = listOf(101L, 102L),
                currentIndex = 0,
            )
            val engine = StatefulPlaybackEngine(snapshotOnConnect = activeSnapshot)
            val model = createViewModel(engine = engine)
            runCurrent()

            assertEquals(PlaybackMode.Shuffle, model.player.value.playbackMode)
            assertTrue(engine.snapshot.value.shuffle)
            assertEquals(RepeatMode.All, engine.snapshot.value.repeatMode)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class StatefulPlaybackEngine(
        private val snapshotOnConnect: PlaybackSnapshot? = null,
    ) : PlaybackEngine {
        private val state = MutableStateFlow(PlaybackSnapshot())
        override val snapshot: StateFlow<PlaybackSnapshot> = state

        override suspend fun connect() {
            if (snapshotOnConnect != null && state.value.currentSongId == null) {
                state.value = snapshotOnConnect
            }
        }

        override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {
            state.value = state.value.copy(
                currentSongId = songs[startIndex].id,
                currentIndex = startIndex,
                queueIds = songs.map { it.id },
                durationMs = songs[startIndex].durationMs,
            )
        }

        override fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean) {}
        override fun playQueueItem(songId: Long): Boolean = false
        override fun play() {
            state.value = state.value.copy(playing = true)
        }

        override fun pause() {
            state.value = state.value.copy(playing = false)
        }

        override fun seekTo(positionMs: Long) {
            state.value = state.value.copy(positionMs = positionMs)
        }

        override fun next() {}
        override fun previous() {}

        override fun setRepeatMode(mode: RepeatMode) {
            state.value = state.value.copy(repeatMode = mode)
        }

        override fun setShuffle(enabled: Boolean) {
            state.value = state.value.copy(shuffle = enabled)
        }

        override fun clearError() {}
        override fun release() {}
    }

    private open class StubRepo : MusicRepository {
        override val session: StateFlow<AccountProfile?> = MutableStateFlow(null)
        override suspend fun homeFeed(): HomeFeed = HomeFeed()
        override suspend fun playlistDetail(id: Long): PlaylistDetail = error("Not needed")
        override suspend fun playlistSongs(id: Long, offset: Int, limit: Int): PlaylistSongsPage = error("Not needed")
        override suspend fun searchSongs(keyword: String, offset: Int, limit: Int): SearchSongsPage = error("Not needed")
        override suspend fun searchPlaylists(keyword: String, offset: Int, limit: Int): SearchPlaylistsPage = error("Not needed")
        override suspend fun searchAlbums(keyword: String, offset: Int, limit: Int): SearchAlbumsPage = error("Not needed")
        override suspend fun searchArtists(keyword: String, offset: Int, limit: Int): SearchArtistsPage = error("Not needed")
        override suspend fun searchSuggestions(keyword: String): List<String> = emptyList()
        override suspend fun hotSearches(): List<String> = emptyList()
        override suspend fun defaultKeyword(): DefaultSearchKeyword? = null
        override suspend fun albumDetail(id: Long): AlbumDetail = error("Not needed")
        override suspend fun artistDetail(id: Long): ArtistDetail = error("Not needed")
        override suspend fun lyrics(songId: Long): Lyrics = Lyrics.EMPTY
        override suspend fun streamUrls(
            ids: List<Long>,
            quality: AudioQuality,
            immerseType: ImmerseType?,
            unblock: Boolean,
        ): Map<Long, String?> = emptyMap()
        override suspend fun createQrChallenge(): QrChallenge = error("Not needed")
        override suspend fun pollQrLogin(key: String): QrPollResult = error("Not needed")
        override suspend fun sendLoginCode(phone: String, countryCode: String) {}
        override suspend fun loginWithCode(phone: String, captcha: String, countryCode: String): AccountProfile = error("Not needed")
        override suspend fun loginWithPassword(phone: String, password: String, countryCode: String): AccountProfile = error("Not needed")
        override suspend fun restoreSession(): AccountProfile? = null
        override suspend fun logout() {}
        override suspend fun accountStats(): AccountStats = AccountStats(0, 0, 0)
        override suspend fun userPlaylists(): List<PlaylistSummary> = emptyList()
        override suspend fun likedSongIds(): Set<Long> = emptySet()
        override suspend fun setLiked(songId: Long, liked: Boolean, accountId: Long): Boolean = false
        override suspend fun likedSongs(): List<Song> = emptyList()
        override suspend fun dailySongs(): List<Song> = emptyList()
        override suspend fun personalizedSongs(): List<Song> = emptyList()
        override suspend fun recentSongs(): List<Song> = emptyList()
        override suspend fun setPlaylistSubscribed(playlistId: Long, subscribed: Boolean): Boolean = false
        override fun close() {}
    }
}
