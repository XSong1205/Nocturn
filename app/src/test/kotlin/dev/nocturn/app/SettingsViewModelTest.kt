package dev.nocturn.app

import android.content.Context
import android.os.Looper
import dev.nocturn.app.data.model.StreamingNetwork
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.AudioStream
import dev.nocturn.app.data.rankedStreams
import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.SettingsStore
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.DefaultSearchKeyword
import dev.nocturn.app.data.model.FreeListenRights
import dev.nocturn.app.data.model.HomeFeed
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.PlaylistEditResult
import dev.nocturn.app.data.model.PlaylistSongsPage
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.QrChallenge
import dev.nocturn.app.data.model.QrPollResult
import dev.nocturn.app.data.model.SearchAlbumsPage
import dev.nocturn.app.data.model.SearchArtistsPage
import dev.nocturn.app.data.model.SearchPlaylistsPage
import dev.nocturn.app.data.model.SearchSongsPage
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.playback.PlayableSong
import dev.nocturn.app.playback.PlaybackEngine
import dev.nocturn.app.playback.PlaybackSnapshot
import dev.nocturn.app.playback.RepeatMode
import dev.nocturn.app.ui.state.AppTab
import dev.nocturn.app.ui.state.Screen
import dev.nocturn.app.ui.state.PlaybackMode
import dev.nocturn.app.ui.util.formatFileSize
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsViewModelTest {

    private fun createViewModel(
        fixtureRepository: MusicRepository = FakeMusicRepository(),
        fixturePlayback: PlaybackEngine = FakePlaybackEngine(),
    ): NocturnViewModel {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        app.container = object : AppContainer(app) {
            override val settings = SettingsStore(app)
            override val repository: MusicRepository = fixtureRepository
            override val playback: PlaybackEngine = fixturePlayback
        }
        return NocturnViewModel(app)
    }

    @Test
    fun formatFileSizeFormatsBytesUnitsCorrectly() {
        assertEquals("0 B", formatFileSize(0L))
        assertEquals("0 B", formatFileSize(-10L))
        assertEquals("512 B", formatFileSize(512L))
        assertEquals("1.0 KB", formatFileSize(1024L))
        assertEquals("1.5 KB", formatFileSize(1536L))
        assertEquals("10.0 MB", formatFileSize(10L * 1024L * 1024L))
        assertEquals("1.50 GB", formatFileSize((1.5 * 1024L * 1024L * 1024L).toLong()))
    }

    @Test
    fun navigationMethodsPushSettingsAndSubMenuScreens() {
        val model = createViewModel()

        assertEquals(emptyList<Screen>(), model.navigation.value.stack)

        model.openSettings()
        assertEquals(listOf(Screen.Settings), model.navigation.value.stack)

        model.openSettingsPlayback()
        assertEquals(listOf(Screen.Settings, Screen.SettingsPlayback), model.navigation.value.stack)

        model.back()
        assertEquals(listOf(Screen.Settings), model.navigation.value.stack)

        model.openSettingsAppearance()
        assertEquals(listOf(Screen.Settings, Screen.SettingsAppearance), model.navigation.value.stack)

        model.back()
        model.openSettingsGeneral()
        assertEquals(listOf(Screen.Settings, Screen.SettingsGeneral), model.navigation.value.stack)

        model.back()
        model.openSettingsStorage()
        assertEquals(listOf(Screen.Settings, Screen.SettingsStorage), model.navigation.value.stack)

        model.back()
        model.openSettingsAbout()
        assertEquals(listOf(Screen.Settings, Screen.SettingsAbout), model.navigation.value.stack)
    }

    @Test
    fun navigationMethodsDeduplicateConsecutivePushes() {
        val model = createViewModel()

        model.openSettings()
        model.openSettings()
        assertEquals(listOf(Screen.Settings), model.navigation.value.stack)

        model.openSettingsPlayback()
        model.openSettingsPlayback()
        assertEquals(listOf(Screen.Settings, Screen.SettingsPlayback), model.navigation.value.stack)

        model.back()
        model.openSettingsAppearance()
        model.openSettingsAppearance()
        assertEquals(listOf(Screen.Settings, Screen.SettingsAppearance), model.navigation.value.stack)

        model.back()
        model.openSettingsGeneral()
        model.openSettingsGeneral()
        assertEquals(listOf(Screen.Settings, Screen.SettingsGeneral), model.navigation.value.stack)

        model.back()
        model.openSettingsStorage()
        model.openSettingsStorage()
        assertEquals(listOf(Screen.Settings, Screen.SettingsStorage), model.navigation.value.stack)

        model.back()
        model.openSettingsAbout()
        model.openSettingsAbout()
        assertEquals(listOf(Screen.Settings, Screen.SettingsAbout), model.navigation.value.stack)
    }

    @Test
    fun selectTabWhenSameTabResetsBackStack() {
        val model = createViewModel()
        model.openLikedSongs()
        assertEquals(listOf(Screen.LikedSongs), model.navigation.value.stack)
        model.selectTab(AppTab.Home)
        assertEquals(AppTab.Home, model.navigation.value.tab)
        assertEquals(emptyList<Screen>(), model.navigation.value.stack)

        model.selectTab(AppTab.Library)
        model.openLikedSongs()
        assertEquals(listOf(Screen.LikedSongs), model.navigation.value.stack)
        // Selecting same tab with non-empty stack pops to root
        model.selectTab(AppTab.Library)
        assertEquals(AppTab.Library, model.navigation.value.tab)
        assertEquals(emptyList<Screen>(), model.navigation.value.stack)
    }

    @Test
    fun openLikedSongsRedirectsToPlaylistWhenFavoriteExists() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val favPlaylist = PlaylistSummary(id = 8888L, name = "我喜欢的音乐", specialType = 5)
        val profile = AccountProfile(id = 1L, nickname = "User", avatarUrl = null, vipLevel = 0)
        app.container = object : AppContainer(app) {
            override val settings = SettingsStore(app)
            override val repository: MusicRepository = object : FakeMusicRepository() {
                override val session: StateFlow<AccountProfile?> = MutableStateFlow(profile)
                override suspend fun restoreSession(): AccountProfile? = profile
                override suspend fun userPlaylists(): List<PlaylistSummary> = listOf(favPlaylist)
                override suspend fun playlistDetail(id: Long): PlaylistDetail =
                    PlaylistDetail(id = id, name = "我喜欢的音乐", coverUrl = null)
                override suspend fun playlistSongs(id: Long, offset: Int, limit: Int): PlaylistSongsPage =
                    PlaylistSongsPage(songs = emptyList(), total = 0, nextOffset = null)
            }
            override val playback: PlaybackEngine = FakePlaybackEngine()
        }
        val model = NocturnViewModel(app)
        model.refreshLibrary().join()
        model.openLikedSongs()
        assertEquals(listOf(Screen.Playlist(8888L)), model.navigation.value.stack)
    }

    @Test
    fun reselectingActiveTabWhenAtRootEmitsReselectEvent() {
        val model = createViewModel()
        assertEquals(AppTab.Home, model.navigation.value.tab)
        assertEquals(emptyList<Screen>(), model.navigation.value.stack)

        var reselectCount = 0
        var reselectedTab: AppTab? = null
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            model.tabReselectEvents.collect {
                reselectCount++
                reselectedTab = it
            }
        }
        try {
            model.selectTab(AppTab.Home)
            assertEquals(1, reselectCount)
            assertEquals(AppTab.Home, reselectedTab)
        } finally {
            job.cancel()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun membershipRefreshTracksTheActiveUserAndInvalidatesUnavailableChoices() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val account = MutableStateFlow<AccountProfile?>(null)
            var checks = 0
            var tier = MusicMembership.Svip
            val repository = object : FakeMusicRepository() {
                override val session = account
                override suspend fun restoreSession() = account.value
                override suspend fun musicMembership(): MusicMembership {
                    checks++
                    return tier
                }
            }
            val model = createViewModel(repository)
            runCurrent()
            assertEquals(0, checks)
            model.setPlaybackQuality(AudioQuality.Lossless)
            assertEquals(null, model.player.value.qualityOverride)
            account.value = AccountProfile(7, "User", null)
            runCurrent()
            assertEquals(1, checks)
            assertTrue(model.player.value.isLoggedIn)
            assertEquals(MusicMembership.Svip, model.player.value.membership)
            model.setPlaybackQuality(AudioQuality.Jymaster)
            assertEquals(AudioQuality.Jymaster, model.player.value.qualityOverride)
            tier = MusicMembership.Vip
            advanceTimeBy(15 * 60 * 1000L)
            runCurrent()
            assertEquals(2, checks)
            assertEquals(MusicMembership.Vip, model.settingsUi.value.membership)
            assertEquals(null, model.player.value.qualityOverride)
            assertEquals(
                setOf(AudioQuality.Standard, AudioQuality.Exhigh, AudioQuality.Lossless, AudioQuality.Hires, AudioQuality.Jyeffect),
                model.player.value.membership.qualities.toSet(),
            )
            model.setPlaybackQuality(AudioQuality.Standard)
            account.value = AccountProfile(8, "Other", null)
            runCurrent()
            assertEquals(3, checks)
            assertEquals(null, model.player.value.qualityOverride)
            account.value = null
            runCurrent()
            advanceTimeBy(15 * 60 * 1000L)
            runCurrent()
            assertEquals(3, checks)
            assertFalse(model.player.value.isLoggedIn)
            assertEquals(MusicMembership.Free, model.player.value.membership)
            assertEquals(listOf(AudioQuality.Exhigh, AudioQuality.Standard), model.settingsUi.value.wifiOrder)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun editingWifiQualityLeavesMobileAndThePlayingRenditionAlone() {
        val model = createViewModel(streamingRepository())
        val mobile = model.settingsUi.value.mobileOrder
        val playing = model.player.value.qualityLabel
        val wifi = listOf(AudioQuality.Hires, AudioQuality.Lossless, AudioQuality.Exhigh)
        model.setQualityOrder(StreamingNetwork.Wifi, wifi)
        assertEquals(wifi, model.settingsUi.value.wifiOrder)
        assertEquals(mobile, model.settingsUi.value.mobileOrder)
        assertEquals(playing, model.player.value.qualityLabel)
    }

    @Test
    fun settingImmerseTypeAndUnblockUpdatesSettingsState() {
        val model = createViewModel()

        model.setImmerseType(dev.nocturn.localapi.client.ImmerseType.Ste2)
        assertEquals(dev.nocturn.localapi.client.ImmerseType.Ste2, model.settingsUi.value.immerseType)

        model.setUnblockEnabled(true)
        assertTrue(model.settingsUi.value.unblockEnabled)
    }

    @Test
    fun settingThemeModeUpdatesSettingsStateAndLibraryState() {
        val model = createViewModel()

        model.setThemeMode(ThemeMode.Dark)
        assertEquals(ThemeMode.Dark, model.settingsUi.value.themeMode)
        assertEquals(ThemeMode.Dark, model.library.value.themeMode)

        model.setThemeMode(ThemeMode.Light)
        assertEquals(ThemeMode.Light, model.settingsUi.value.themeMode)
        assertEquals(ThemeMode.Light, model.library.value.themeMode)
    }

    @Test
    fun settingVolumeBalanceUpdatesSettingsStateAndPersists() {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val model = createViewModel()
        assertTrue(model.settingsUi.value.volumeBalanceEnabled)

        model.setVolumeBalanceEnabled(false)
        assertFalse(model.settingsUi.value.volumeBalanceEnabled)
        assertFalse(SettingsStore(app).volumeBalanceEnabled)

        model.setVolumeBalanceEnabled(true)
        assertTrue(model.settingsUi.value.volumeBalanceEnabled)
        assertTrue(SettingsStore(app).volumeBalanceEnabled)
    }

    @Test
    fun settingDynamicColorUpdatesSettingsStateAndLibraryState() {
        val model = createViewModel()

        model.setDynamicColor(false)
        assertFalse(model.settingsUi.value.dynamicColor)
        assertFalse(model.library.value.dynamicColor)

        model.setDynamicColor(true)
        assertTrue(model.settingsUi.value.dynamicColor)
        assertTrue(model.library.value.dynamicColor)
    }

    @Test
    fun settingHapticsUpdatesSettingsStateAndLibraryState() {
        val model = createViewModel()

        model.setHapticsEnabled(false)
        assertFalse(model.settingsUi.value.hapticsEnabled)
        assertFalse(model.library.value.hapticsEnabled)

        model.setHapticsEnabled(true)
        assertTrue(model.settingsUi.value.hapticsEnabled)
        assertTrue(model.library.value.hapticsEnabled)
    }

    @Test
    fun settingLyriconUpdatesSettingsStateAndLibraryState() {
        val model = createViewModel()

        // Verify initial default is true
        assertTrue(model.settingsUi.value.lyriconEnabled)
        assertTrue(model.library.value.lyriconEnabled)

        // Mutate to false
        model.setLyriconEnabled(false)
        assertFalse(model.settingsUi.value.lyriconEnabled)
        assertFalse(model.library.value.lyriconEnabled)

        // Mutate back to true
        model.setLyriconEnabled(true)
        assertTrue(model.settingsUi.value.lyriconEnabled)
        assertTrue(model.library.value.lyriconEnabled)
    }

    @Test
    fun initialLyriconEnabledReflectsSettingsStore() {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val store = SettingsStore(app)
        store.lyriconEnabled = false

        val model = createViewModel()
        assertFalse(model.settingsUi.value.lyriconEnabled)
        assertFalse(model.library.value.lyriconEnabled)

        // Clean up
        store.lyriconEnabled = true
    }

    @Test
    fun settingLyriconEnabledPersistsToUnderlyingSettingsStore() {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val model = createViewModel()

        model.setLyriconEnabled(false)
        val freshStore = SettingsStore(app)
        assertFalse(freshStore.lyriconEnabled)

        model.setLyriconEnabled(true)
        assertTrue(SettingsStore(app).lyriconEnabled)
    }

    @Test
    fun clearingSearchHistoryResetsHistoryCount() {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val settingsStore = SettingsStore(app)
        settingsStore.recordSearch("TestQuery1")
        settingsStore.recordSearch("TestQuery2")

        val model = createViewModel()
        assertTrue(settingsStore.searchHistory().isNotEmpty())

        model.clearSearchHistory()
        assertEquals(0, model.settingsUi.value.searchHistoryCount)
        assertTrue(settingsStore.searchHistory().isEmpty())
assertTrue(model.search.value.history.isEmpty())
    }

    @Test
    fun removingOneSearchHistoryEntryKeepsTheRest() {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val settingsStore = SettingsStore(app)
        settingsStore.clearSearchHistory()
        settingsStore.recordSearch("First")
        settingsStore.recordSearch("Second")

        val model = createViewModel()
        model.removeSearchHistory("first")

        assertEquals(listOf("Second"), settingsStore.searchHistory())
        assertEquals(listOf("Second"), model.search.value.history)
        assertEquals(1, model.settingsUi.value.searchHistoryCount)

        settingsStore.clearSearchHistory()
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun backFromSearchResultsReturnsToSuggestionsBeforeCollapsing() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val model = createViewModel()
            model.submitSearch("晴天")
            runCurrent()

            assertEquals("晴天", model.search.value.submittedKeyword)
            assertTrue(model.search.value.expanded)

            // First back press leaves the results but keeps the keyword ready to edit.
            assertTrue(model.onSearchBack())
            assertEquals(null, model.search.value.submittedKeyword)
            assertEquals("晴天", model.search.value.query)
            assertTrue(model.search.value.expanded)
            assertTrue(model.search.value.songs.isEmpty())

            // Second press collapses the window, and nothing is left to consume after that.
            assertTrue(model.onSearchBack())
            assertFalse(model.search.value.expanded)
            assertFalse(model.onSearchBack())

            advanceTimeBy(200)
            runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun clearingCacheDeletesTemporaryFiles() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val cacheDir = app.cacheDir
        val testFile = File(cacheDir, "sample-cache-file.tmp")
        testFile.writeText("sample cache content")
        assertTrue(testFile.exists())

        val externalCache = app.externalCacheDir
        val extTestFile = externalCache?.let {
            File(it, "sample-ext-cache.tmp").apply { writeText("external cache content") }
        }
        if (extTestFile != null) assertTrue(extTestFile.exists())

        val model = createViewModel()
        val job = model.clearCache()
        val duplicateJob = model.clearCache()
        // Concurrent invocation must return the exact same in-flight Job instance
        assertEquals(job, duplicateJob)
        job.join()

        assertFalse(testFile.exists())
        if (extTestFile != null) assertFalse(extTestFile.exists())
        assertFalse(model.settingsUi.value.isClearing)
        assertEquals(0L, model.settingsUi.value.cacheSizeBytes)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun playingSelectedPlaylistSongUsesServerOffsetsAndKeepsTheOrderedQueue() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val first = Song(31, "开场", emptyList(), null, 180_000)
            val selected = Song(12, "选中的歌曲", emptyList(), null, 180_000)
            val last = Song(23, "最后一首", emptyList(), null, 180_000)
            val playlistId = 217L
            val requestedOffsets = mutableListOf<Int>()
            val streamRequests = mutableListOf<List<Long>>()
            val lastPage = CompletableDeferred<Unit>()
            val repository = object : FakeMusicRepository() {
                override suspend fun playlistSongs(id: Long, offset: Int, limit: Int): PlaylistSongsPage {
                    assertEquals(playlistId, id)
                    requestedOffsets += offset
                    if (offset == 8) lastPage.await()
                    return when (offset) {
                        0 -> PlaylistSongsPage(listOf(first), total = 9, nextOffset = 4)
                        4 -> PlaylistSongsPage(listOf(selected), total = 9, nextOffset = 8)
                        8 -> PlaylistSongsPage(listOf(last), total = 9, nextOffset = null)
                        else -> error("Unexpected playlist offset: $offset")
                    }
                }

                override suspend fun streamUrls(
                    ids: List<Long>,
                    quality: AudioQuality,
                    immerseType: ImmerseType?,
                    unblock: Boolean,
                ): Map<Long, String?> {
                    streamRequests += ids
                    return ids.associateWith { "https://example.com/$it" }
                }
            }
            val engine = RecordingPlaybackEngine()
            val model = createViewModel(repository, engine)

            model.playPlaylist(playlistId, selected.id)
            runCurrent()

            assertEquals(listOf(selected.id), streamRequests.first())
            assertEquals(listOf(listOf(selected.id)), engine.installedQueues)
            assertEquals(1, engine.playCalls)
            assertEquals(selected.id, engine.snapshot.value.currentSongId)
            lastPage.complete(Unit)
            runCurrent()

            val orderedIds = listOf(first.id, selected.id, last.id)
            assertEquals(listOf(0, 4, 8), requestedOffsets)
            assertEquals(orderedIds, engine.snapshot.value.queueIds)
            assertEquals(selected.id, engine.snapshot.value.currentSongId)
            assertEquals(1, model.player.value.currentIndex)
            assertEquals(orderedIds, model.player.value.queue.map { it.id })

            val requestsBeforeJump = streamRequests.toList()
            model.playQueueIndex(2)
            runCurrent()
            assertEquals(last.id, engine.snapshot.value.currentSongId)
            assertEquals(requestsBeforeJump, streamRequests)
            assertEquals(1, engine.installedQueues.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun slowQueueFillCannotDelayPlaybackOrAppendToANewerQueue() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val slowBatch = CompletableDeferred<Unit>()
        try {
            val songs = (1L..3L).map { Song(it, "歌曲 $it", emptyList(), null, 180_000) }
            val repository = object : FakeMusicRepository() {
                override suspend fun streamUrls(
                    ids: List<Long>, quality: AudioQuality, immerseType: ImmerseType?, unblock: Boolean,
                ): Map<Long, String?> {
                    if (2L in ids) withContext(NonCancellable) { slowBatch.await() }
                    return ids.associateWith { "https://example.com/$it" }
                }
            }
            val engine = RecordingPlaybackEngine()
            val model = createViewModel(repository, engine)
            model.playSongs(songs.take(2), 0)
            runCurrent()
            assertEquals(1, engine.playCalls)
            assertEquals(listOf(1L), engine.snapshot.value.queueIds)
            model.playSongs(songs.takeLast(1), 0)
            runCurrent()
            slowBatch.complete(Unit)
            runCurrent()
            assertEquals(listOf(3L), engine.snapshot.value.queueIds)
            assertEquals(3L, engine.snapshot.value.currentSongId)
        } finally {
            slowBatch.complete(Unit)
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun cyclingModeWhilePlaylistHeartbeatResolvesStreamsKeepsThePreviousQueue() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val response = CompletableDeferred<Unit>()
        try {
            val current = Song(31, "正在播放", emptyList(), null, 180_000)
            val next = Song(12, "队列中的下一首", emptyList(), null, 180_000)
            val recommendation = Song(23, "心动推荐", emptyList(), null, 180_000)
            val playlist = PlaylistSummary(217, "歌单")
            var resolvingHeartbeat = false
            val repository = object : FakeMusicRepository() {
                override suspend fun playlistSongs(id: Long, offset: Int, limit: Int): PlaylistSongsPage =
                    PlaylistSongsPage(listOf(current, next), total = 2, nextOffset = null)

                override suspend fun intelligenceList(songId: Long, playlistId: Long, startSongId: Long?): List<Song> =
                    listOf(current, recommendation)

                override suspend fun streamUrls(
                    ids: List<Long>,
                    quality: AudioQuality,
                    immerseType: ImmerseType?,
                    unblock: Boolean,
                ): Map<Long, String?> {
                    if (recommendation.id in ids) {
                        resolvingHeartbeat = true
                        withContext(NonCancellable) { response.await() }
                    }
                    return ids.associateWith { "https://example.com/$it" }
                }
            }
            val engine = RecordingPlaybackEngine()
            val model = createViewModel(repository, engine)
            val originalIds = listOf(current.id, next.id)
            model.playSongs(listOf(current, next), 0)
            runCurrent()
            assertEquals(originalIds, engine.snapshot.value.queueIds)

            model.startHeartbeatMode(playlist)
            runCurrent()
            assertTrue("heartbeat is waiting for stream URLs", resolvingHeartbeat)
            assertEquals(PlaybackMode.Heartbeat, model.player.value.playbackMode)
            assertTrue(model.player.value.heartbeatLoading)

            model.cyclePlaybackMode()
            runCurrent()
            assertEquals(PlaybackMode.Shuffle, model.player.value.playbackMode)
            assertFalse(model.player.value.heartbeatLoading)
            response.complete(Unit)
            runCurrent()

            assertEquals(originalIds, engine.snapshot.value.queueIds)
            assertEquals(originalIds, model.player.value.queue.map { it.id })
            assertEquals(PlaybackMode.Shuffle, model.player.value.playbackMode)
        } finally {
            response.complete(Unit)
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun changingModeWhileHeartbeatLoadsIgnoresLateRecommendations() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val song = dev.nocturn.app.data.model.Song(1, "歌曲", emptyList(), null, 180_000)
            val recommendation = dev.nocturn.app.data.model.Song(2, "推荐", emptyList(), null, 180_000)
            val response = CompletableDeferred<List<dev.nocturn.app.data.model.Song>>()
            val fixtureRepository = object : FakeMusicRepository() {
                override suspend fun streamUrls(
                    ids: List<Long>,
                    quality: AudioQuality,
                    immerseType: dev.nocturn.localapi.client.ImmerseType?,
                    unblock: Boolean,
                ): Map<Long, String?> = ids.associateWith { "https://example.com/$it" }

                override suspend fun intelligenceList(
                    songId: Long,
                    playlistId: Long,
                    startSongId: Long?,
                ): List<dev.nocturn.app.data.model.Song> = withContext(NonCancellable) { response.await() }
            }
            val engine = object : FakePlaybackEngine() {
                val state = MutableStateFlow(PlaybackSnapshot())
                override val snapshot: StateFlow<PlaybackSnapshot> = state
                var queueUpdates = 0
                override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {
                    queueUpdates++
                    state.value = state.value.copy(currentSongId = songs[startIndex].id, currentIndex = startIndex)
                }
            }
            val app = RuntimeEnvironment.getApplication() as NocturnApplication
            app.container = object : AppContainer(app) {
                override val settings = SettingsStore(app)
                override val repository: MusicRepository = fixtureRepository
                override val playback: PlaybackEngine = engine
            }
            val model = NocturnViewModel(app)
            model.playSongs(listOf(song), 0)
            runCurrent()
            model.cyclePlaybackMode()
            assertEquals(PlaybackMode.Heartbeat, model.player.value.playbackMode)
            assertTrue(model.player.value.heartbeatLoading)
            runCurrent()
            model.cyclePlaybackMode()
            assertEquals(PlaybackMode.Shuffle, model.player.value.playbackMode)
            assertFalse(model.player.value.heartbeatLoading)
            response.complete(listOf(recommendation))
            runCurrent()
            assertEquals(PlaybackMode.Shuffle, model.player.value.playbackMode)
            assertEquals(1, engine.queueUpdates)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun enteringHeartbeatKeepsCurrentSongPositionAndFinishesBeforeRecommendationStreamsResolve() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val streamsGate = CompletableDeferred<Unit>()
        try {
            val current = Song(31, "正在播放", emptyList(), null, 180_000)
            val recommendation = Song(23, "心动推荐", emptyList(), null, 180_000)
            val repository = object : FakeMusicRepository() {
                override suspend fun intelligenceList(
                    songId: Long,
                    playlistId: Long,
                    startSongId: Long?,
                ): List<Song> = listOf(recommendation)

                override suspend fun streamUrls(
                    ids: List<Long>,
                    quality: AudioQuality,
                    immerseType: ImmerseType?,
                    unblock: Boolean,
                ): Map<Long, String?> {
                    if (recommendation.id in ids) withContext(NonCancellable) { streamsGate.await() }
                    return ids.associateWith { "https://example.com/$it" }
                }
            }
            val engine = LiveQueuePlaybackEngine()
            val model = createViewModel(repository, engine)
            model.playSongs(listOf(current), 0)
            runCurrent()
            engine.movePlaybackTo(42_000L)
            runCurrent()
            assertEquals(1, engine.setQueueCalls)

            model.cyclePlaybackMode()
            runCurrent()

            assertEquals(PlaybackMode.Heartbeat, model.player.value.playbackMode)
            assertFalse(
                "mode feedback must not wait for recommendation streams",
                model.player.value.heartbeatLoading,
            )
            assertEquals(listOf(current.id), engine.snapshot.value.queueIds)
            assertEquals(current.id, engine.snapshot.value.currentSongId)
            assertEquals(42_000L, engine.snapshot.value.positionMs)
            assertEquals(42_000L, model.player.value.positionMs)
            assertEquals("heartbeat must not rebuild the live queue", 1, engine.setQueueCalls)
            assertEquals("the current item must never be seeked to fake continuity", 0, engine.seekCalls)
            assertEquals(1, engine.keepOnlyCurrentCalls)

            streamsGate.complete(Unit)
            runCurrent()

            assertEquals(listOf(current.id, recommendation.id), engine.snapshot.value.queueIds)
            assertEquals(listOf(current.id, recommendation.id), model.player.value.queue.map { it.id })
            assertEquals(42_000L, engine.snapshot.value.positionMs)
            assertEquals(42_000L, model.player.value.positionMs)
            assertEquals(PlaybackMode.Heartbeat, model.player.value.playbackMode)
            assertEquals(1, engine.setQueueCalls)
            assertEquals(0, engine.seekCalls)
        } finally {
            streamsGate.complete(Unit)
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun startingHeartbeatFromPlaylistSeedsFromPlayingSongWithoutReloadingPlaylist() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val current = Song(31, "正在播放", emptyList(), null, 180_000)
            val playlistFirst = Song(99, "歌单第一首", emptyList(), null, 180_000)
            val recommendation = Song(23, "心动推荐", emptyList(), null, 180_000)
            var playlistLoads = 0
            var requestedSongId = 0L
            var requestedPlaylistId = 0L
            val repository = object : FakeMusicRepository() {
                override suspend fun playlistSongs(id: Long, offset: Int, limit: Int): PlaylistSongsPage {
                    playlistLoads++
                    return PlaylistSongsPage(listOf(playlistFirst), total = 1, nextOffset = null)
                }

                override suspend fun intelligenceList(
                    songId: Long,
                    playlistId: Long,
                    startSongId: Long?,
                ): List<Song> {
                    requestedSongId = songId
                    requestedPlaylistId = playlistId
                    return listOf(recommendation)
                }

                override suspend fun streamUrls(
                    ids: List<Long>,
                    quality: AudioQuality,
                    immerseType: ImmerseType?,
                    unblock: Boolean,
                ): Map<Long, String?> = ids.associateWith { "https://example.com/$it" }
            }
            val engine = LiveQueuePlaybackEngine()
            val model = createViewModel(repository, engine)
            model.playSongs(listOf(current), 0)
            runCurrent()
            engine.movePlaybackTo(73_500L)
            runCurrent()
            assertEquals(1, engine.setQueueCalls)

            model.startHeartbeatMode(PlaylistSummary(217, "我喜欢的音乐"))
            runCurrent()

            assertEquals("a playing song must seed heartbeat directly", 0, playlistLoads)
            assertEquals(current.id, requestedSongId)
            assertEquals(217L, requestedPlaylistId)
            assertEquals(listOf(current.id, recommendation.id), engine.snapshot.value.queueIds)
            assertEquals(current.id, engine.snapshot.value.currentSongId)
            assertEquals(73_500L, engine.snapshot.value.positionMs)
            assertEquals(73_500L, model.player.value.positionMs)
            assertEquals(1, engine.setQueueCalls)
            assertEquals(0, engine.seekCalls)
            assertTrue(engine.snapshot.value.playing)
            assertEquals(PlaybackMode.Heartbeat, model.player.value.playbackMode)
            assertFalse(model.player.value.heartbeatLoading)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun leavingHeartbeatRestoresOriginalQueueWithoutRestartingCurrentSong() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val current = Song(31, "正在播放", emptyList(), null, 180_000)
            val next = Song(12, "队列中的下一首", emptyList(), null, 180_000)
            val recommendation = Song(23, "心动推荐", emptyList(), null, 180_000)
            val repository = object : FakeMusicRepository() {
                override suspend fun intelligenceList(
                    songId: Long,
                    playlistId: Long,
                    startSongId: Long?,
                ): List<Song> = listOf(recommendation)

                override suspend fun streamUrls(
                    ids: List<Long>,
                    quality: AudioQuality,
                    immerseType: ImmerseType?,
                    unblock: Boolean,
                ): Map<Long, String?> = ids.associateWith { "https://example.com/$it" }
            }
            val engine = LiveQueuePlaybackEngine()
            val model = createViewModel(repository, engine)
            model.playSongs(listOf(current, next), 0)
            runCurrent()
            assertEquals(listOf(current.id, next.id), engine.snapshot.value.queueIds)
            engine.movePlaybackTo(50_000L)
            runCurrent()

            model.cyclePlaybackMode()
            runCurrent()
            assertEquals(listOf(current.id, recommendation.id), engine.snapshot.value.queueIds)
            assertEquals(50_000L, engine.snapshot.value.positionMs)
            val replacesBeforeExit = engine.replaceQueueKeepingCurrentCalls

            model.cyclePlaybackMode()
            runCurrent()

            assertEquals(PlaybackMode.Shuffle, model.player.value.playbackMode)
            assertEquals(listOf(current.id, next.id), engine.snapshot.value.queueIds)
            assertEquals(listOf(current.id, next.id), model.player.value.queue.map { it.id })
            assertEquals(current.id, engine.snapshot.value.currentSongId)
            assertEquals(50_000L, engine.snapshot.value.positionMs)
            assertEquals(50_000L, model.player.value.positionMs)
            assertEquals("leaving heartbeat must not rebuild the live queue", 1, engine.setQueueCalls)
            assertEquals(0, engine.seekCalls)
            assertTrue(engine.replaceQueueKeepingCurrentCalls > replacesBeforeExit)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun rankingRetainsDowngradesWhileCheckingPreferredAlternativesForOnlyUnresolvedSongs() = runTest {
        val requests = mutableListOf<Pair<AudioQuality, List<Long>>>()
        val order = listOf(AudioQuality.Jymaster, AudioQuality.Hires, AudioQuality.Lossless, AudioQuality.Standard)
        val repo = object : FakeMusicRepository() {
            override suspend fun streamCandidates(ids: List<Long>, quality: AudioQuality, immerseType: ImmerseType?, unblock: Boolean): Map<Long, AudioStream> {
                requests += quality to ids
                val levels = when (quality) {
                    AudioQuality.Jymaster -> mapOf(1L to quality, 2L to AudioQuality.Standard, 3L to AudioQuality.Dolby)
                    AudioQuality.Hires -> mapOf(2L to quality, 3L to AudioQuality.Standard)
                    else -> emptyMap()
                }
                return levels.mapValues { (id, level) -> AudioStream("https://example.com/" + id, level, quality) }
            }
        }
        val result = repo.rankedStreams(listOf(1, 2, 3), order, null, false)
        assertEquals(listOf(AudioQuality.Jymaster to listOf(1L, 2L, 3L), AudioQuality.Hires to listOf(2L, 3L),
            AudioQuality.Lossless to listOf(3L)), requests)
        assertEquals(listOf(AudioQuality.Jymaster, AudioQuality.Hires, AudioQuality.Standard), result.values.map { it.reportedQuality })
    }

    @Test
    fun externalFavoriteToggleUpdatesHomeAndLibraryUiState() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val profile = AccountProfile(id = 1L, nickname = "User", avatarUrl = null, vipLevel = 0)
        val storedLikedIds = linkedSetOf(42L)
        val repository = object : FakeMusicRepository() {
            override val session: StateFlow<AccountProfile?> = MutableStateFlow(profile)
            override suspend fun restoreSession(): AccountProfile = profile
            override suspend fun likedSongIds(): Set<Long> = storedLikedIds.toSet()
            override suspend fun setLiked(songId: Long, liked: Boolean, accountId: Long): Boolean {
                if (liked) storedLikedIds += songId else storedLikedIds -= songId
                return liked
            }
        }
        app.container = object : AppContainer(app) {
            override val settings = SettingsStore(app)
            override val repository: MusicRepository = repository
            override val playback: PlaybackEngine = FakePlaybackEngine()
        }

        val model = NocturnViewModel(app)
        model.refreshLibrary().join()
        assertTrue(42L in model.home.value.likedSongIds)
        assertTrue(42L in model.library.value.likedSongIds)

        assertFalse(app.container.favorites.toggle(42L) ?: true)
        kotlinx.coroutines.withTimeout(5_000) {
            model.home.first { 42L !in it.likedSongIds }
            model.library.first { 42L !in it.likedSongIds }
        }
        assertEquals(0, model.library.value.likedCount)
    }

    @Test
    fun staleLibraryFavoriteReadCannotOverwriteSystemToggle() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val profile = AccountProfile(id = 1L, nickname = "User", avatarUrl = null, vipLevel = 0)
        val storedLikedIds = linkedSetOf(42L)
        val firstReadStarted = CompletableDeferred<Unit>()
        val releaseStaleRead = CompletableDeferred<Set<Long>>()
        var favoriteReadCount = 0
        val repository = object : FakeMusicRepository() {
            override val session: StateFlow<AccountProfile?> = MutableStateFlow(profile)
            override suspend fun restoreSession(): AccountProfile = profile
            override suspend fun likedSongIds(): Set<Long> {
                favoriteReadCount++
                return if (favoriteReadCount == 1) {
                    firstReadStarted.complete(Unit)
                    releaseStaleRead.await()
                } else {
                    storedLikedIds.toSet()
                }
            }
            override suspend fun setLiked(songId: Long, liked: Boolean, accountId: Long): Boolean {
                if (liked) storedLikedIds += songId else storedLikedIds -= songId
                return liked
            }
        }
        app.container = object : AppContainer(app) {
            override val settings = SettingsStore(app)
            override val repository: MusicRepository = repository
            override val playback: PlaybackEngine = FakePlaybackEngine()
        }

        val model = NocturnViewModel(app)
        withTimeout(5_000) { firstReadStarted.await() }
        val externalToggle = async { app.container.favorites.toggle(42L) }
        yield()
        val toggleWaitedForRefresh = !externalToggle.isCompleted
        releaseStaleRead.complete(setOf(42L))
        withTimeout(5_000) { externalToggle.await() }
        withTimeout(5_000) {
            model.home.first { 42L !in it.likedSongIds }
            model.library.first { 42L !in it.likedSongIds && it.likedCount == 0 }
        }

        assertTrue("Favorite refresh must serialize with external mutation", toggleWaitedForRefresh)
        assertTrue(storedLikedIds.isEmpty())
        assertFalse(42L in app.container.favorites.snapshot.value.likedSongIds)
        assertFalse(42L in model.home.value.likedSongIds)
        assertEquals(0, model.library.value.likedCount)
    }

    @Test
    fun accountSwitchClearsOldFavoritesAndLoadsNewAccountFavorites() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        val firstProfile = AccountProfile(id = 1L, nickname = "First", avatarUrl = null, vipLevel = 0)
        val secondProfile = AccountProfile(id = 2L, nickname = "Second", avatarUrl = null, vipLevel = 0)
        val session = MutableStateFlow<AccountProfile?>(firstProfile)
        val secondReadStarted = CompletableDeferred<Unit>()
        val releaseSecondRead = CompletableDeferred<Set<Long>>()
        val repository = object : FakeMusicRepository() {
            override val session: StateFlow<AccountProfile?> = session
            override suspend fun restoreSession(): AccountProfile? = session.value
            override suspend fun likedSongIds(): Set<Long> = when (session.value?.id) {
                1L -> setOf(11L)
                2L -> {
                    secondReadStarted.complete(Unit)
                    releaseSecondRead.await()
                }
                else -> emptySet()
            }
        }
        app.container = object : AppContainer(app) {
            override val settings = SettingsStore(app)
            override val repository: MusicRepository = repository
            override val playback: PlaybackEngine = FakePlaybackEngine()
        }

        val model = NocturnViewModel(app)
        withTimeout(5_000) { model.home.first { 11L in it.likedSongIds } }
        session.value = secondProfile

        withTimeout(5_000) { model.home.first { it.likedSongIds.isEmpty() } }
        withTimeout(5_000) { secondReadStarted.await() }
        releaseSecondRead.complete(setOf(22L))
        withTimeout(5_000) { model.home.first { 22L in it.likedSongIds } }
        assertFalse(11L in model.library.value.likedSongIds)
        assertTrue(22L in model.library.value.likedSongIds)
    }

    // ---------------------------------------------------------------------------------------
    // Song "更多", downloads and the now-playing "更多" menu
    // ---------------------------------------------------------------------------------------

    @Test
    fun playbackSpeedIsClampedPersistedAndForwardedToTheEngine() {
        val engine = FeaturePlaybackEngine()
        val model = createViewModel(fixturePlayback = engine)

        model.setPlaybackSpeed(1.5f)
        assertEquals(1.5f, model.player.value.playbackSpeed)
        assertEquals(1.5f, engine.lastSpeed)
        assertEquals(1.5f, SettingsStore(RuntimeEnvironment.getApplication()).playbackSpeed)

        model.setPlaybackSpeed(9f)
        assertEquals(2f, model.player.value.playbackSpeed)
        assertEquals(2f, engine.lastSpeed)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun manualQualityPinsTheProfileAndRearmsTheQueue() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val engine = FeaturePlaybackEngine()
            val model = createViewModel(streamingRepository(), engine)
            val song = Song(1, "无损测试", emptyList(), null, 200_000)
            model.playSongs(listOf(song), 0)
            runCurrent()
            assertEquals(listOf(1L), engine.installedQueues.last())

            // Simulate a live position, then switch quality: the restart must resume there.
            engine.emit(
                PlaybackSnapshot(
                    currentSongId = song.id,
                    currentIndex = 0,
                    playing = true,
                    durationMs = 200_000,
                    positionMs = 42_000L,
                ),
            )
            runCurrent()
            model.setPlaybackQuality(AudioQuality.Lossless)
            runCurrent()

            assertEquals(AudioQuality.Lossless, model.player.value.qualityOverride)
            assertEquals(2, engine.installedQueues.size)
            assertEquals(42_000L, engine.seekPositions.last())
            val container = (RuntimeEnvironment.getApplication() as NocturnApplication).container
            assertEquals(AudioQuality.Lossless, container.qualityProfile.order().first())

            model.setPlaybackQuality(null)
            runCurrent()
            assertEquals(null, model.player.value.qualityOverride)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun sleepTimerCountdownPausesPlaybackWhenItElapses() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val engine = FeaturePlaybackEngine()
            val model = createViewModel(streamingRepository(), engine)
            model.playSongs(listOf(Song(5, "定时", emptyList(), null, 180_000)), 0)
            runCurrent()
            assertEquals(0, engine.pauses)

            model.startSleepTimer(1)
            runCurrent()
            assertTrue(model.player.value.sleepTimerRemainingMs > 0L)
            advanceTimeBy(61_000L)
            runCurrent()

            assertTrue("expected at least one pause", engine.pauses >= 1)
            assertEquals(0L, model.player.value.sleepTimerRemainingMs)
            assertFalse(model.player.value.sleepTimerActive)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun endOfTrackSleepTimerPausesWhenTheArmedTrackNaturallyEnds() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val engine = FeaturePlaybackEngine()
            val model = createViewModel(streamingRepository(), engine)
            val first = Song(11, "第一首", emptyList(), null, 200_000)
            val second = Song(12, "第二首", emptyList(), null, 200_000)
            model.playSongs(listOf(first, second), 0)
            runCurrent()

            model.startSleepTimerEndOfTrack()
            runCurrent()
            assertTrue(model.player.value.sleepTimerEndOfTrack)

            // The first track reaches its end, then the engine auto-advances to the next item.
            engine.emit(
                PlaybackSnapshot(
                    currentSongId = first.id,
                    currentIndex = 0,
                    playing = true,
                    durationMs = 200_000,
                    positionMs = 199_000,
                ),
            )
            runCurrent()
            engine.emit(
                PlaybackSnapshot(
                    currentSongId = second.id,
                    currentIndex = 1,
                    playing = true,
                    durationMs = 200_000,
                    positionMs = 0L,
                    positionDiscontinuity = 1L,
                ),
            )
            runCurrent()

            assertTrue("expected pause after the armed track", engine.pauses >= 1)
            assertFalse(model.player.value.sleepTimerEndOfTrack)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun manualTrackChangeCancelsTheEndOfTrackTimerWithoutPausing() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val engine = FeaturePlaybackEngine()
            val model = createViewModel(streamingRepository(), engine)
            val first = Song(21, "第一首", emptyList(), null, 200_000)
            val second = Song(22, "第二首", emptyList(), null, 200_000)
            model.playSongs(listOf(first, second), 0)
            runCurrent()

            model.startSleepTimerEndOfTrack()
            runCurrent()
            assertTrue(model.player.value.sleepTimerEndOfTrack)
            model.next()
            runCurrent()

            assertFalse(model.player.value.sleepTimerEndOfTrack)
            assertEquals(0, engine.pauses)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun songActionsSheetLoadsPlaylistsAndTogglesLike() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val addedTo = mutableListOf<Long>()
            val repository = object : FakeMusicRepository() {
                override val session: StateFlow<AccountProfile?> =
                    MutableStateFlow(AccountProfile(77, "测试用户", null))
                override suspend fun userPlaylists(): List<PlaylistSummary> =
                    listOf(PlaylistSummary(207, "我的歌单", trackCount = 3))
                override suspend fun setLiked(songId: Long, liked: Boolean, accountId: Long): Boolean = liked
                override suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>): PlaylistEditResult {
                    addedTo += playlistId
                    return PlaylistEditResult(success = true)
                }
            }
            val model = createViewModel(repository)
            val song = Song(31, "更多测试", emptyList(), null, 180_000)

            model.openSongActions(song)
            runCurrent()

            assertTrue(model.songActions.value.visible)
            assertEquals(song.id, model.songActions.value.song?.id)
            assertTrue(model.songActions.value.loggedIn)
            assertEquals(listOf(207L), model.songActions.value.playlists.map { it.id })

            model.toggleSongActionsLike()
            runCurrent()
            assertTrue(model.songActions.value.liked)

            model.addSongToPlaylist(song, 207L)
            runCurrent()
            assertEquals(listOf(207L), addedTo)

            model.closeSongActions()
            assertFalse(model.songActions.value.visible)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun downloadsRoutePushesAndDeduplicates() {
        val model = createViewModel()

        model.openDownloads()
        assertEquals(listOf(Screen.Downloads), model.navigation.value.stack)
        model.openDownloads()
        assertEquals(listOf(Screen.Downloads), model.navigation.value.stack)
        model.back()
        assertEquals(emptyList<Screen>(), model.navigation.value.stack)
    }

    private fun freshApp(): NocturnApplication {
        val app = RuntimeEnvironment.getApplication() as NocturnApplication
        app.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        return app
    }

    @Test
    fun fifthAboutLogoTapRevealsFreeListenEntryAndOpensDialogOnceThenPersists() {
        val app = freshApp()
        var rightsLookups = 0
        val repository = object : FakeMusicRepository() {
            override suspend fun getFreeListenRights(): FreeListenRights {
                rightsLookups += 1
                return FreeListenRights()
            }
        }
        val model = createViewModel(repository)
        val homeEntryHiddenByDefault = !model.home.value.showFreeListenButton

        model.openSettings()
        model.openSettingsAbout()
        assertEquals(listOf(Screen.Settings, Screen.SettingsAbout), model.navigation.value.stack)
        repeat(4) { model.onAboutLogoTap() }
        val stillHiddenAfterFourTaps = !model.home.value.showFreeListenButton
        val dialogStayedClosedBeforeUnlock = !model.showFreeListenDialog.value

        model.onAboutLogoTap()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("The free-listen entry must start hidden", homeEntryHiddenByDefault)
        assertTrue("Four taps must not reveal the entry", stillHiddenAfterFourTaps)
        assertTrue("Four taps must not open the dialog", dialogStayedClosedBeforeUnlock)
        assertTrue("The fifth tap must reveal the home entry", model.home.value.showFreeListenButton)
        assertTrue("The fifth tap must open the free-listen dialog immediately", model.showFreeListenDialog.value)
        assertTrue("The reveal must be persisted", SettingsStore(app).freeListenEntryUnlocked)
        assertEquals(1, rightsLookups)

        // Dismissing is final for this gesture: more taps neither reopen the dialog nor re-query.
        model.closeFreeListenDialog()
        repeat(6) { model.onAboutLogoTap() }
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(model.showFreeListenDialog.value)
        assertTrue(model.home.value.showFreeListenButton)
        assertEquals(1, rightsLookups)

        // A new process-wide ViewModel restores the revealed entry, without reopening the dialog.
        val relaunched = createViewModel(repository)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(relaunched.home.value.showFreeListenButton)
        assertFalse(relaunched.showFreeListenDialog.value)
        assertEquals(1, rightsLookups)
    }

    @Test
    fun aboutLogoTapStreakRestartsAtFiveAfterLeavingAbout() {
        freshApp()
        val model = createViewModel()

        model.openSettingsAbout()
        repeat(4) { model.onAboutLogoTap() }
        model.back()
        model.openSettingsAbout()
        model.onAboutLogoTap()
        assertFalse("A new visit to About must not inherit the previous tap count", model.home.value.showFreeListenButton)
        assertFalse(model.showFreeListenDialog.value)

        repeat(4) { model.onAboutLogoTap() }
        assertTrue("The fifth tap on the new visit completes the reveal", model.home.value.showFreeListenButton)
        assertTrue(model.showFreeListenDialog.value)
    }

    private fun streamingRepository(): MusicRepository = object : FakeMusicRepository() {
        override val session: StateFlow<AccountProfile?> =
            MutableStateFlow(AccountProfile(1, "VIP", null, vipLevel = 11))
        override suspend fun restoreSession() = session.value

        override suspend fun streamCandidates(
            ids: List<Long>,
            quality: AudioQuality,
            immerseType: ImmerseType?,
            unblock: Boolean,
        ): Map<Long, AudioStream> = ids.associateWith { id -> AudioStream("https://example.com/$id.mp3", quality, quality) }

        override suspend fun streamUrls(
            ids: List<Long>,
            quality: AudioQuality,
            immerseType: ImmerseType?,
            unblock: Boolean,
        ): Map<Long, String?> = ids.associateWith { id -> "https://example.com/$id.mp3" }
    }

    /** Records queue installs, speed changes and pauses for the player-menu tests. */
    private class FeaturePlaybackEngine : PlaybackEngine {
        private val state = MutableStateFlow(PlaybackSnapshot())
        override val snapshot: StateFlow<PlaybackSnapshot> = state
        val installedQueues = mutableListOf<List<Long>>()
        val seekPositions = mutableListOf<Long>()
        var lastSpeed = 1f
        var pauses = 0

        override suspend fun connect() {}

        override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {
            installedQueues += songs.map { it.id }
            state.value = state.value.copy(
                currentSongId = songs[startIndex].id,
                currentIndex = startIndex,
                durationMs = songs[startIndex].durationMs,
                positionMs = 0L,
                queueIds = songs.map { it.id },
            )
        }

        override fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean) {
            val previous = state.value
            val ids = songs.map { it.id }
            val updated = if (prepend) ids + previous.queueIds else previous.queueIds + ids
            state.value = previous.copy(queueIds = updated, currentIndex = updated.indexOf(previous.currentSongId))
        }

        override fun playQueueItem(songId: Long): Boolean {
            val index = state.value.queueIds.indexOf(songId)
            if (index < 0) return false
            state.value = state.value.copy(currentSongId = songId, currentIndex = index)
            play()
            return true
        }

        override fun play() {
            state.value = state.value.copy(playing = true)
        }

        override fun pause() {
            pauses += 1
            state.value = state.value.copy(playing = false)
        }

        override fun next() {}
        override fun previous() {}

        override fun seekTo(positionMs: Long) {
            seekPositions += positionMs
            state.value = state.value.copy(positionMs = positionMs)
        }

        override fun setRepeatMode(mode: RepeatMode) {}
        override fun setShuffle(enabled: Boolean) {}

        override fun setPlaybackSpeed(speed: Float) {
            lastSpeed = speed
        }

        override fun clearError() {}
        override fun release() {}

        fun emit(snapshot: PlaybackSnapshot) {
            state.value = snapshot
        }
    }

    private open class FakeMusicRepository : MusicRepository {
        override open val session: StateFlow<AccountProfile?> = MutableStateFlow(null)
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
        override suspend fun lyrics(songId: Long): Lyrics = error("Not needed")
        override open suspend fun streamUrls(
            ids: List<Long>,
            quality: AudioQuality,
            immerseType: dev.nocturn.localapi.client.ImmerseType?,
            unblock: Boolean,
        ): Map<Long, String?> = emptyMap()
        override suspend fun createQrChallenge(): QrChallenge = error("Not needed")
        override suspend fun pollQrLogin(key: String): QrPollResult = error("Not needed")
        override suspend fun sendLoginCode(phone: String, countryCode: String) {}
        override suspend fun loginWithCode(phone: String, captcha: String, countryCode: String): AccountProfile = error("Not needed")
        override suspend fun loginWithPassword(phone: String, password: String, countryCode: String): AccountProfile = error("Not needed")
        override suspend fun restoreSession(): AccountProfile? = null
        override suspend fun logout() {}
        override suspend fun accountStats(): AccountStats = error("Not needed")
        override open suspend fun userPlaylists(): List<PlaylistSummary> = emptyList()
        override open suspend fun likedSongIds(): Set<Long> = emptySet()
        override open suspend fun setLiked(songId: Long, liked: Boolean, accountId: Long): Boolean = false
        override suspend fun likedSongs(): List<dev.nocturn.app.data.model.Song> = emptyList()
        override suspend fun dailySongs(): List<dev.nocturn.app.data.model.Song> = emptyList()
        override suspend fun personalizedSongs(): List<dev.nocturn.app.data.model.Song> = emptyList()
        override suspend fun recentSongs(): List<dev.nocturn.app.data.model.Song> = emptyList()
        override suspend fun setPlaylistSubscribed(playlistId: Long, subscribed: Boolean): Boolean = false
        override suspend fun getFreeListenRights(): dev.nocturn.app.data.model.FreeListenRights = dev.nocturn.app.data.model.FreeListenRights()
        override suspend fun claimFreeListen(): dev.nocturn.app.data.model.FreeListenClaimResult = dev.nocturn.app.data.model.FreeListenClaimResult(true, "ok")
        override fun close() {}
    }

    private class RecordingPlaybackEngine : FakePlaybackEngine() {
        private val state = MutableStateFlow(PlaybackSnapshot())
        override val snapshot: StateFlow<PlaybackSnapshot> = state
        val installedQueues = mutableListOf<List<Long>>()
        var playCalls = 0

        override fun play() { playCalls++ }

        override fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean) {
            val previous = state.value
            val ids = songs.map { it.id }
            val updated = if (prepend) ids + previous.queueIds else previous.queueIds + ids
            state.value = previous.copy(queueIds = updated, currentIndex = updated.indexOf(previous.currentSongId))
        }

        override fun playQueueItem(songId: Long): Boolean {
            val index = state.value.queueIds.indexOf(songId)
            if (index < 0) return false
            state.value = state.value.copy(currentSongId = songId, currentIndex = index)
            play()
            return true
        }

        override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {
            installedQueues += songs.map { it.id }
            state.value = state.value.copy(currentSongId = songs[startIndex].id, currentIndex = startIndex, queueIds = songs.map { it.id })
        }

        override fun setShuffle(enabled: Boolean) {
            state.value = state.value.copy(shuffle = enabled)
        }
    }

    /** Models Media3's in-place queue edits so tests can assert the live item is never rebuilt. */
    private class LiveQueuePlaybackEngine : PlaybackEngine {
        private val state = MutableStateFlow(PlaybackSnapshot())
        override val snapshot: StateFlow<PlaybackSnapshot> = state
        var setQueueCalls = 0
        var seekCalls = 0
        var keepOnlyCurrentCalls = 0
        var replaceQueueKeepingCurrentCalls = 0
        var addQueueCalls = 0

        override suspend fun connect() {}

        override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {
            setQueueCalls++
            val song = songs[startIndex]
            state.value = state.value.copy(
                currentSongId = song.id,
                currentIndex = startIndex,
                queueIds = songs.map { it.id },
                durationMs = song.durationMs,
                positionMs = 0L,
            )
        }

        override fun keepOnlyCurrentItem(expectedSongId: Long): Boolean {
            val previous = state.value
            if (previous.currentSongId != expectedSongId) return false
            keepOnlyCurrentCalls++
            state.value = previous.copy(queueIds = listOf(expectedSongId), currentIndex = 0)
            return true
        }

        override fun replaceQueueKeepingCurrent(songs: List<PlayableSong>, startIndex: Int): Boolean {
            val previous = state.value
            if (songs.getOrNull(startIndex)?.id != previous.currentSongId) return false
            replaceQueueKeepingCurrentCalls++
            state.value = previous.copy(queueIds = songs.map { it.id }, currentIndex = startIndex)
            return true
        }

        override fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean) {
            addQueueCalls++
            val previous = state.value
            val ids = songs.map { it.id }
            val updated = if (prepend) ids + previous.queueIds else previous.queueIds + ids
            state.value = previous.copy(queueIds = updated, currentIndex = updated.indexOf(previous.currentSongId))
        }

        override fun playQueueItem(songId: Long): Boolean = false

        override fun play() {
            state.value = state.value.copy(playing = true)
        }

        override fun pause() {
            state.value = state.value.copy(playing = false)
        }

        override fun next() {}

        override fun previous() {}

        override fun seekTo(positionMs: Long) {
            seekCalls++
            state.value = state.value.copy(positionMs = positionMs)
        }

        override fun setRepeatMode(mode: RepeatMode) {
            state.value = state.value.copy(repeatMode = mode)
        }

        override fun setShuffle(enabled: Boolean) {
            state.value = state.value.copy(shuffle = enabled)
        }

        override fun clearError() {
            state.value = state.value.copy(error = null)
        }

        override fun release() {}

        fun movePlaybackTo(positionMs: Long) {
            state.value = state.value.copy(positionMs = positionMs)
        }
    }

    private open class FakePlaybackEngine : PlaybackEngine {
        override val snapshot: StateFlow<PlaybackSnapshot> = MutableStateFlow(PlaybackSnapshot())
        override suspend fun connect() {}
        override fun setQueue(songs: List<PlayableSong>, startIndex: Int) {}
        override fun addQueueItems(songs: List<PlayableSong>, prepend: Boolean) = Unit
        override fun playQueueItem(songId: Long) = false
        override fun play() {}
        override fun pause() {}
        override fun next() {}
        override fun previous() {}
        override fun seekTo(positionMs: Long) {}
        override fun setRepeatMode(mode: RepeatMode) {}
        override fun setShuffle(enabled: Boolean) {}
        override fun clearError() {}
        override fun release() {}
    }
}
