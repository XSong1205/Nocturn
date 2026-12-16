package dev.nocturn.app

import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.SettingsStore
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.DefaultSearchKeyword
import dev.nocturn.app.data.model.HomeFeed
import dev.nocturn.app.data.model.Lyrics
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
import dev.nocturn.app.playback.PlaybackQueueItem
import dev.nocturn.app.playback.PlaybackSnapshot
import dev.nocturn.app.playback.RepeatMode
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackRecoveryViewModelTest {

    private fun createViewModel(
        repository: MusicRepository = StubMusicRepository(),
        playback: PlaybackEngine,
    ): NocturnViewModel {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        app.container = object : AppContainer(app) {
            override val settings = SettingsStore(app)
            override val repository: MusicRepository = repository
            override val playback: PlaybackEngine = playback
        }
        return NocturnViewModel(app)
    }

    @Test
    fun initConnectsAndRecoversMiniPlayerAndExternalPlayPauseEvents() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val activeSnapshot = PlaybackSnapshot(
                currentSongId = 101L,
                title = "夜曲",
                artist = "周杰伦",
                playing = true,
                positionMs = 45_000L,
                durationMs = 226_000L,
                queueIds = listOf(101L, 102L),
                currentIndex = 0,
            )
            val engine = ExternalSessionPlaybackEngine(snapshotOnConnect = activeSnapshot)
            val model = createViewModel(playback = engine)
            runCurrent()

            assertEquals(1, engine.connectCalls)
            val miniSong = model.miniPlayer.value.song
            assertNotNull("Mini player should recover current song", miniSong)
            assertEquals(101L, miniSong?.id)
            assertEquals("夜曲", miniSong?.name)
            assertEquals("周杰伦", miniSong?.artistText)
            assertTrue(model.miniPlayer.value.playing)
            assertTrue(model.player.value.playing)
            assertEquals(listOf(101L, 102L), model.player.value.queue.map { it.id })
            assertEquals(0, model.player.value.currentIndex)
            assertEquals(101L, model.home.value.nowPlayingSongId)

            // Subsequent external pause and resume events stay in sync with UI.
            engine.emit(activeSnapshot.copy(playing = false, positionMs = 48_000L))
            runCurrent()
            assertFalse(model.miniPlayer.value.playing)
            assertFalse(model.player.value.playing)
            assertEquals(48_000L, model.player.value.positionMs)

            // External track switch to another song in the queue updates UI immediately.
            engine.emit(
                activeSnapshot.copy(
                    currentSongId = 102L,
                    title = "枫",
                    artist = "周杰伦",
                    playing = true,
                    positionMs = 1_000L,
                    durationMs = 275_000L,
                    currentIndex = 1,
                ),
            )
            runCurrent()
            assertEquals(102L, model.miniPlayer.value.song?.id)
            assertEquals("枫", model.miniPlayer.value.song?.name)
            assertEquals(1, model.player.value.currentIndex)
            assertTrue(model.miniPlayer.value.playing)

            // In-app play/pause and queue selection reliably control the recovered session.
            model.togglePlayback()
            runCurrent()
            assertEquals(1, engine.pauseCalls)
            assertFalse(model.miniPlayer.value.playing)

            model.playQueueIndex(0)
            runCurrent()
            assertEquals(101L, model.player.value.song?.id)
            assertTrue(model.player.value.playing)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun recoveredQueueHydratesWithSongDetailsWithoutLosingPlaybackState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val detailsGate = CompletableDeferred<List<Song>>()
            val richSong1 = Song(
                id = 201L,
                name = "七里香",
                artists = listOf(ArtistRef(id = 6452L, name = "周杰伦")),
                album = AlbumRef(id = 18918L, name = "七里香", coverUrl = "https://example.com/qlx.jpg"),
                durationMs = 299_000L,
                coverUrl = "https://example.com/qlx.jpg",
            )
            val richSong2 = Song(
                id = 202L,
                name = "搁浅",
                artists = listOf(ArtistRef(id = 6452L, name = "周杰伦")),
                album = AlbumRef(id = 18918L, name = "七里香", coverUrl = "https://example.com/qlx.jpg"),
                durationMs = 240_000L,
                coverUrl = "https://example.com/qlx.jpg",
            )
            val repo = object : StubMusicRepository() {
                override suspend fun songDetails(ids: List<Long>): List<Song> = detailsGate.await()
            }
            val snapshot = PlaybackSnapshot(
                currentSongId = 201L,
                title = "七里香",
                artist = "周杰伦",
                album = "七里香",
                coverUrl = "https://example.com/thumb.jpg",
                playing = true,
                positionMs = 12_000L,
                durationMs = 299_000L,
                queueIds = listOf(201L, 202L),
                queueItems = listOf(
                    PlaybackQueueItem(
                        id = 201L,
                        title = "七里香",
                        artist = "周杰伦",
                        album = "七里香",
                        coverUrl = "https://example.com/thumb.jpg",
                        durationMs = 299_000L,
                    ),
                    PlaybackQueueItem(
                        id = 202L,
                        title = "搁浅",
                        artist = "周杰伦",
                        album = "七里香",
                        coverUrl = "https://example.com/thumb.jpg",
                        durationMs = 240_000L,
                    ),
                ),
                currentIndex = 0,
            )
            val engine = ExternalSessionPlaybackEngine(snapshotOnConnect = snapshot)
            val model = createViewModel(repository = repo, playback = engine)
            runCurrent()

            // Immediately usable before songDetails completes.
            assertEquals("七里香", model.miniPlayer.value.song?.name)
            assertEquals("https://example.com/thumb.jpg", model.miniPlayer.value.song?.cover)
            assertEquals(0L, model.player.value.song?.artists?.firstOrNull()?.id)

            // Once songDetails finishes, full domain metadata replaces placeholders.
            detailsGate.complete(listOf(richSong1, richSong2))
            runCurrent()

            assertEquals(6452L, model.player.value.song?.artists?.firstOrNull()?.id)
            assertEquals(18918L, model.player.value.song?.album?.id)
            assertEquals("https://example.com/qlx.jpg", model.miniPlayer.value.song?.cover)
            assertEquals(listOf(richSong1, richSong2), model.player.value.queue)
            assertTrue(model.miniPlayer.value.playing)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun placeholderIsNotRecordedAsRecentlyPlayedUntilSongDetailsArrive() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val profile = AccountProfile(id = 88L, nickname = "Tester", avatarUrl = null, vipLevel = 0)
            val detailsGate = CompletableDeferred<List<Song>>()
            val richSong = Song(
                id = 301L,
                name = "晴天",
                artists = listOf(ArtistRef(id = 6452L, name = "周杰伦")),
                album = AlbumRef(id = 18918L, name = "叶惠美", coverUrl = "https://example.com/yhm.jpg"),
                durationMs = 269_000L,
                coverUrl = "https://example.com/yhm.jpg",
            )
            val repo = object : StubMusicRepository(profile) {
                override suspend fun songDetails(ids: List<Long>): List<Song> = detailsGate.await()
            }
            val snapshot = PlaybackSnapshot(
                currentSongId = 301L,
                title = "晴天",
                artist = "周杰伦",
                playing = true,
                positionMs = 5_000L,
                durationMs = 269_000L,
                queueIds = listOf(301L),
                queueItems = listOf(
                    PlaybackQueueItem(
                        id = 301L,
                        title = "晴天",
                        artist = "周杰伦",
                        album = "叶惠美",
                        coverUrl = "https://example.com/thumb.jpg",
                        durationMs = 269_000L,
                    ),
                ),
                currentIndex = 0,
            )
            val engine = ExternalSessionPlaybackEngine(snapshotOnConnect = snapshot)
            val model = createViewModel(repository = repo, playback = engine)
            runCurrent()

            assertTrue(model.library.value.loggedIn)
            assertEquals("晴天", model.player.value.song?.name)
            assertTrue(
                "Placeholder metadata must not reach recently played",
                model.library.value.recentSongs.none { it.id == 301L },
            )

            detailsGate.complete(listOf(richSong))
            runCurrent()

            assertEquals(listOf(301L), model.library.value.recentSongs.map { it.id })
            assertEquals(6452L, model.library.value.recentSongs.first().artists.firstOrNull()?.id)
            assertEquals(301L, model.player.value.song?.id)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun externalQueueReorderIsMirroredEvenWhenCurrentTrackIsAlreadyInQueue() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val first = Song(
                id = 401L,
                name = "夜曲",
                artists = listOf(ArtistRef(id = 6452L, name = "周杰伦")),
                album = AlbumRef(id = 18918L, name = "十一月的萧邦", coverUrl = "https://example.com/a.jpg"),
                durationMs = 226_000L,
                coverUrl = "https://example.com/a.jpg",
            )
            val second = Song(
                id = 402L,
                name = "枫",
                artists = listOf(ArtistRef(id = 6452L, name = "周杰伦")),
                album = AlbumRef(id = 18918L, name = "十一月的萧邦", coverUrl = "https://example.com/b.jpg"),
                durationMs = 275_000L,
                coverUrl = "https://example.com/b.jpg",
            )
            val repo = object : StubMusicRepository() {
                override suspend fun songDetails(ids: List<Long>): List<Song> =
                    listOf(first, second).filter { it.id in ids }
            }
            val item401 = PlaybackQueueItem(id = 401L, title = "夜曲", artist = "周杰伦", durationMs = 226_000L)
            val item402 = PlaybackQueueItem(id = 402L, title = "枫", artist = "周杰伦", durationMs = 275_000L)
            val snapshot = PlaybackSnapshot(
                currentSongId = 401L,
                title = "夜曲",
                artist = "周杰伦",
                playing = true,
                positionMs = 10_000L,
                durationMs = 226_000L,
                queueIds = listOf(401L, 402L),
                queueItems = listOf(item401, item402),
                currentIndex = 0,
            )
            val engine = ExternalSessionPlaybackEngine(snapshotOnConnect = snapshot)
            val model = createViewModel(repository = repo, playback = engine)
            runCurrent()
            assertEquals(listOf(401L, 402L), model.player.value.queue.map { it.id })

            // Another controller reorders the session queue while the same track keeps playing.
            engine.emit(
                snapshot.copy(
                    queueIds = listOf(402L, 401L),
                    queueItems = listOf(item402, item401),
                    currentIndex = 1,
                    positionMs = 12_000L,
                ),
            )
            runCurrent()

            assertEquals(listOf(402L, 401L), model.player.value.queue.map { it.id })
            assertEquals(1, model.player.value.currentIndex)
            assertEquals(401L, model.player.value.song?.id)
            assertEquals("夜曲", model.player.value.song?.name)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class ExternalSessionPlaybackEngine(
        private val snapshotOnConnect: PlaybackSnapshot,
    ) : PlaybackEngine {
        private val state = MutableStateFlow(PlaybackSnapshot())
        override val snapshot: StateFlow<PlaybackSnapshot> = state
        var connectCalls = 0
        var playCalls = 0
        var pauseCalls = 0

        override suspend fun connect() {
            connectCalls += 1
            if (state.value.currentSongId == null) {
                state.value = snapshotOnConnect
            }
        }

        fun emit(next: PlaybackSnapshot) {
            state.value = next
        }

        override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {}
        override fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean) {}

        override fun playQueueItem(songId: Long): Boolean {
            val idx = state.value.queueIds.indexOf(songId)
            if (idx < 0) return false
            state.value = state.value.copy(currentSongId = songId, currentIndex = idx, playing = true)
            return true
        }

        override fun play() {
            playCalls += 1
            state.value = state.value.copy(playing = true)
        }

        override fun pause() {
            pauseCalls += 1
            state.value = state.value.copy(playing = false)
        }

        override fun seekTo(positionMs: Long) {}
        override fun next() {}
        override fun previous() {}
        override fun setRepeatMode(mode: RepeatMode) {}
        override fun setShuffle(enabled: Boolean) {}
        override fun clearError() {}
        override fun release() {}
    }

    private open class StubMusicRepository(
        private val profile: AccountProfile? = null,
    ) : MusicRepository {
        override val session: StateFlow<AccountProfile?> = MutableStateFlow(profile)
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
        override suspend fun restoreSession(): AccountProfile? = profile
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
