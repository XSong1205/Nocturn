package dev.nocturn.app

import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.SettingsStore
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.AlbumDetail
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
import dev.nocturn.app.playback.PlaybackSnapshot
import dev.nocturn.app.playback.RepeatMode
import dev.nocturn.app.ui.components.SnackbarMessage
import dev.nocturn.app.ui.state.AppTab
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeRefreshUndoViewModelTest {

    private fun playlist(id: Long, name: String) = PlaylistSummary(id = id, name = name)

    private fun song(id: Long, name: String) = Song(
        id = id,
        name = name,
        artists = listOf(ArtistRef(id = 1L, name = "歌手")),
        album = null,
        durationMs = 200_000L,
    )

    private fun createViewModel(repository: MusicRepository): NocturnViewModel {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        app.container = object : AppContainer(app) {
            override val settings = SettingsStore(app)
            override val repository: MusicRepository = repository
            override val playback: PlaybackEngine = NoopPlaybackEngine()
        }
        return NocturnViewModel(app)
    }

    @Test
    fun startupLoadsHomeOnceAfterSessionResolution() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            for (profile in listOf(null, AccountProfile(id = 77L, nickname = "Tester", avatarUrl = null, vipLevel = 1))) {
                val repo = ScriptedHomeRepository(feeds = ArrayDeque(), restoredProfile = profile)
                val model = createViewModel(repo)
                runCurrent()
                assertEquals(listOf(profile?.id), repo.homeAccounts)
                model.refreshLibrary()
                runCurrent()
                assertEquals(listOf(profile?.id), repo.homeAccounts)
                model.refreshHome()
                runCurrent()
                assertEquals(listOf(profile?.id, profile?.id), repo.homeAccounts)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun loginAfterGuestStartupOffersUndoAndRedo() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val initialFeed = HomeFeed(
                playlists = listOf(playlist(1L, "首屏歌单 A")),
                personalizedSongs = listOf(song(10L, "首屏歌曲 A")),
                isLoggedIn = false,
            )
            val refreshedFeed = HomeFeed(
                playlists = listOf(playlist(2L, "登录后推荐歌单 B")),
                dailySongs = listOf(song(20L, "每日推荐歌曲 B")),
                personalizedSongs = listOf(song(21L, "登录后歌曲 B")),
                isLoggedIn = true,
            )
            val repo = ScriptedHomeRepository(feeds = ArrayDeque(listOf(initialFeed, refreshedFeed)))
            val model = createViewModel(repo)
            val received = mutableListOf<SnackbarMessage>()
            val collector = launch { model.messages.collect { received += it } }

            // First cold-start load fills Home without showing an undo snackbar.
            runCurrent()
            assertEquals(listOf(1L), model.home.value.recommendedPlaylists.map { it.id })
            assertTrue("Initial load must not show undo snackbar", received.isEmpty())

            // Session restores in the background -> triggers loadHome(refresh = true).
            repo.emitSession(AccountProfile(id = 77L, nickname = "Tester", avatarUrl = null, vipLevel = 1))
            runCurrent()

            assertEquals(listOf(2L), model.home.value.recommendedPlaylists.map { it.id })
            assertEquals(1, received.size)
            assertEquals("主页推荐已更新", received.last().message)
            assertEquals("撤销", received.last().actionLabel)

            // Invoking undo restores initial recommendations while keeping live login state.
            received.last().onAction?.invoke()
            runCurrent()

            assertEquals(listOf(1L), model.home.value.recommendedPlaylists.map { it.id })
            assertEquals(listOf(10L), model.home.value.personalizedSongs.map { it.id })
            assertFalse(model.home.value.songsFromAccount)
            assertTrue(model.home.value.isLoggedIn)
            assertTrue(model.home.value.isVip)
            assertEquals("已恢复之前的推荐", received.last().message)
            assertEquals("恢复新内容", received.last().actionLabel)

            // Invoking redo switches back to the refreshed recommendations.
            received.last().onAction?.invoke()
            runCurrent()

            assertEquals(listOf(2L), model.home.value.recommendedPlaylists.map { it.id })
            assertEquals(listOf(20L), model.home.value.dailySongs.map { it.id })
            assertEquals(listOf(21L), model.home.value.personalizedSongs.map { it.id })
            assertTrue(model.home.value.songsFromAccount)
            assertEquals("主页推荐已更新", received.last().message)
            assertEquals("撤销", received.last().actionLabel)

            collector.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun manualRefreshWithUnchangedContentDoesNotEmitUndoSnackbar() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val sameFeed = HomeFeed(playlists = listOf(playlist(1L, "稳定歌单")))
            val repo = ScriptedHomeRepository(feeds = ArrayDeque(listOf(sameFeed, sameFeed)))
            val model = createViewModel(repo)
            val received = mutableListOf<SnackbarMessage>()
            val collector = launch { model.messages.collect { received += it } }

            runCurrent()
            model.refreshHome()
            runCurrent()

            assertTrue("Unchanged refresh must not emit snackbar", received.isEmpty())
            collector.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun leavingAccountClearsPicksEvenIfTheNextRefreshFails() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val profile = AccountProfile(id = 77L, nickname = "Tester", avatarUrl = null, vipLevel = 0)
            val feed = HomeFeed(
                personalizedSongs = listOf(song(21L, "账号推荐")),
                dailySongs = listOf(song(22L, "每日推荐")),
                isLoggedIn = true,
            )
            val repo = ScriptedHomeRepository(profile, ArrayDeque(listOf(feed)))
            val model = createViewModel(repo)
            runCurrent()
            assertTrue(model.home.value.songsFromAccount)
            repo.offline = true
            repo.emitSession(profile.copy(id = 78L))
            runCurrent()
            model.undoHomeRefresh()
            assertTrue(model.home.value.error != null)
            assertTrue(model.home.value.personalizedSongs.isEmpty())
            assertTrue(model.home.value.dailySongs.isEmpty())
            assertFalse(model.home.value.songsFromAccount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun logoutClearsUndoSnapshotAndDoesNotOfferUndo() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val profile = AccountProfile(id = 77L, nickname = "Tester", avatarUrl = null, vipLevel = 0)
            val loggedInFeed = HomeFeed(
                playlists = listOf(playlist(10L, "登录推荐")),
                dailySongs = listOf(song(100L, "私密日推")),
                personalizedSongs = listOf(song(101L, "账号推荐")),
                isLoggedIn = true,
            )
            val guestFeed = HomeFeed(
                playlists = listOf(playlist(20L, "游客推荐")),
                isLoggedIn = false,
            )
            val repo = ScriptedHomeRepository(
                initialSession = profile,
                feeds = ArrayDeque(listOf(loggedInFeed, guestFeed)),
            )
            val model = createViewModel(repo)
            val received = mutableListOf<SnackbarMessage>()
            val collector = launch { model.messages.collect { received += it } }

            runCurrent()
            received.clear()

            model.logout()
            runCurrent()

            assertEquals(listOf(20L), model.home.value.recommendedPlaylists.map { it.id })
            assertTrue(model.home.value.personalizedSongs.isEmpty())
            assertTrue(received.none { it.actionLabel == "撤销" })
            // Calling undoHomeRefresh after logout must be a no-op.
            model.undoHomeRefresh()
            runCurrent()
            assertEquals(listOf(20L), model.home.value.recommendedPlaylists.map { it.id })

            collector.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun refreshWhileOnAnotherTabDoesNotInterruptWithHomeSnackbar() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val feedA = HomeFeed(playlists = listOf(playlist(1L, "歌单 A")))
            val feedB = HomeFeed(playlists = listOf(playlist(2L, "歌单 B")))
            val repo = ScriptedHomeRepository(feeds = ArrayDeque(listOf(feedA, feedB)))
            val model = createViewModel(repo)
            val received = mutableListOf<SnackbarMessage>()
            val collector = launch { model.messages.collect { received += it } }

            runCurrent()
            model.selectTab(AppTab.Library)
            model.refreshHome()
            runCurrent()

            assertEquals(listOf(2L), model.home.value.recommendedPlaylists.map { it.id })
            assertNull(received.firstOrNull { it.actionLabel == "撤销" })

            collector.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class ScriptedHomeRepository(
        initialSession: AccountProfile? = null,
        private val feeds: ArrayDeque<HomeFeed>,
        private val restoredProfile: AccountProfile? = initialSession,
    ) : MusicRepository {
        private val sessionState = MutableStateFlow(initialSession)
        override val session: StateFlow<AccountProfile?> = sessionState

        fun emitSession(profile: AccountProfile?) {
            sessionState.value = profile
        }

        val homeAccounts = mutableListOf<Long?>()
        var offline = false

        override suspend fun homeFeed(): HomeFeed {
            homeAccounts += session.value?.id
            if (offline) throw java.io.IOException("offline")
            return if (feeds.size > 1) feeds.removeFirst() else feeds.firstOrNull() ?: HomeFeed()
        }

        override suspend fun restoreSession(): AccountProfile? {
            sessionState.value = restoredProfile
            return restoredProfile
        }
        override suspend fun logout() {
            sessionState.value = null
        }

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

    private class NoopPlaybackEngine : PlaybackEngine {
        override val snapshot: StateFlow<PlaybackSnapshot> = MutableStateFlow(PlaybackSnapshot())
        override suspend fun connect() {}
        override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {}
        override fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean) {}
        override fun playQueueItem(songId: Long): Boolean = false
        override fun play() {}
        override fun pause() {}
        override fun seekTo(positionMs: Long) {}
        override fun next() {}
        override fun previous() {}
        override fun setRepeatMode(mode: RepeatMode) {}
        override fun setShuffle(enabled: Boolean) {}
        override fun clearError() {}
        override fun release() {}
    }
}
