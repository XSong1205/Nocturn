package dev.nocturn.app

import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.SettingsStore
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.DefaultSearchKeyword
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
import dev.nocturn.app.playback.PlayableSong
import dev.nocturn.app.playback.PlaybackEngine
import dev.nocturn.app.playback.PlaybackSnapshot
import dev.nocturn.app.playback.RepeatMode
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import kotlinx.coroutines.Dispatchers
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaylistManagementViewModelTest {
    private val account = AccountProfile(id = 7L, nickname = "Tester", avatarUrl = null)

    private fun song(id: Long, name: String = "Song $id") = Song(
        id = id,
        name = name,
        artists = emptyList(),
        album = null,
        durationMs = 180_000,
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
    fun createPlaylistAddsTheNewSummaryAndClosesTheDialog() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repo = PlaylistFakeRepository().apply {
                playlists += PlaylistSummary(10L, "已有歌单", trackCount = 2)
            }
            val model = createViewModel(repo)
            runCurrent()

            model.openCreatePlaylistDialog()
            assertTrue(model.library.value.createPlaylistVisible)
            model.createPlaylist("  新歌单  ", privatePlaylist = true)
            assertTrue(model.library.value.creatingPlaylist)
            runCurrent()

            assertEquals("新歌单", repo.createdName)
            assertTrue(repo.createdPrivate)
            assertFalse(model.library.value.createPlaylistVisible)
            assertEquals(listOf(10L, 20L), model.library.value.playlists.map { it.id }.sorted())
            assertEquals("新歌单", model.library.value.playlists.first().name)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun createPlaylistValidationKeepsTheDialogOpenWithAnError() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repo = PlaylistFakeRepository()
            val model = createViewModel(repo)
            runCurrent()
            model.openCreatePlaylistDialog()
            model.createPlaylist("   ", privatePlaylist = false)
            assertEquals("歌单名称需为 1–40 个字符", model.library.value.createPlaylistError)
            assertTrue(model.library.value.createPlaylistVisible)
            assertEquals(null, repo.createdName)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun editAndDeletePlaylistUpdateDetailLibraryAndNavigation() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val first = song(1L)
            val second = song(2L)
            val detail = PlaylistDetail(
                id = 42L,
                name = "旧名字",
                coverUrl = null,
                description = "旧简介",
                tags = listOf("旧标签"),
                creatorId = account.id,
                canSubscribe = false,
                trackCount = 2,
            )
            val repo = PlaylistFakeRepository().apply {
                playlists += PlaylistSummary(42L, "旧名字", trackCount = 2)
                details[42L] = detail
                pages[42L] = PlaylistSongsPage(listOf(first, second), 2, null)
            }
            val model = createViewModel(repo)
            runCurrent()
            model.openPlaylist(42L)
            runCurrent()
            assertTrue(model.playlists.value.getValue(42L).canManage)

            model.openPlaylistEditor(42L)
            assertTrue(model.playlists.value.getValue(42L).editDialogVisible)
            model.savePlaylistEdit(42L, "  新名字 ", "新简介", listOf("华语", "夜晚"))
            runCurrent()

            assertEquals("新名字", repo.renamed[42L])
            assertEquals("新简介", repo.described[42L])
            assertEquals(listOf("华语", "夜晚"), repo.tagged[42L])
            val edited = model.playlists.value.getValue(42L)
            assertFalse(edited.editDialogVisible)
            assertEquals("新名字", edited.detail?.name)
            assertEquals("新简介", edited.detail?.description)
            assertEquals(listOf("华语", "夜晚"), edited.detail?.tags)
            assertEquals("新名字", model.library.value.playlists.first { it.id == 42L }.name)

            model.deletePlaylist(42L)
            runCurrent()
            assertEquals(listOf(42L), repo.deleted)
            assertTrue(model.navigation.value.stack.isEmpty())
            assertTrue(model.library.value.playlists.none { it.id == 42L })
            assertEquals(null, model.playlists.value[42L])
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun batchRemoveUpdatesSongsTrackCountAndSelection() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val songs = listOf(song(1L), song(2L), song(3L))
            val repo = PlaylistFakeRepository().apply {
                playlists += PlaylistSummary(42L, "我的歌单", trackCount = 3)
                details[42L] = managedDetail(42L, songs.size)
                pages[42L] = PlaylistSongsPage(songs, 3, null)
            }
            val model = createViewModel(repo)
            runCurrent()
            model.openPlaylist(42L)
            runCurrent()

            model.setPlaylistSelectionMode(42L, true)
            model.togglePlaylistSongSelection(42L, 1L)
            model.togglePlaylistSongSelection(42L, 3L)
            assertEquals(setOf(1L, 3L), model.playlists.value.getValue(42L).selectedIds)
            model.removeSongsFromPlaylist(42L, listOf(1L, 3L), fromSelection = true)
            runCurrent()

            assertEquals(mapOf(42L to listOf(1L, 3L)), repo.removed)
            val state = model.playlists.value.getValue(42L)
            assertEquals(listOf(2L), state.songs.map { it.id })
            assertEquals(1, state.detail?.trackCount)
            assertFalse(state.selectionMode)
            assertTrue(state.selectedIds.isEmpty())
            assertEquals(1, model.library.value.playlists.first { it.id == 42L }.trackCount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun reorderSavesTheCompleteOrderAndPreservesTracksWithoutDetails() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val songs = listOf(song(1L), song(2L), song(3L))
            val repo = PlaylistFakeRepository().apply {
                playlists += PlaylistSummary(42L, "我的歌单", trackCount = 4)
                details[42L] = managedDetail(42L, 4)
                pages[42L] = PlaylistSongsPage(songs, 4, null)
                trackIds[42L] = listOf(1L, 2L, 99L, 3L)
            }
            val model = createViewModel(repo)
            runCurrent()
            model.openPlaylist(42L)
            runCurrent()

            model.enterPlaylistReorder(42L)
            assertTrue(model.playlists.value.getValue(42L).reorderMode)
            model.movePlaylistSong(42L, 1L, 1)
            assertEquals(listOf(2L, 1L, 3L), model.playlists.value.getValue(42L).songs.map { it.id })
            model.savePlaylistOrder(42L)
            runCurrent()

            assertEquals(listOf(2L, 1L, 99L, 3L), repo.reordered[42L])
            val state = model.playlists.value.getValue(42L)
            assertFalse(state.reorderMode)
            assertEquals(listOf(2L, 1L, 3L), state.songs.map { it.id })
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun reorderCancelRestoresTheOriginalOrder() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val songs = listOf(song(1L), song(2L), song(3L))
            val repo = PlaylistFakeRepository().apply {
                details[42L] = managedDetail(42L, 3)
                pages[42L] = PlaylistSongsPage(songs, 3, null)
            }
            val model = createViewModel(repo)
            runCurrent()
            model.openPlaylist(42L)
            runCurrent()
            model.enterPlaylistReorder(42L)
            model.movePlaylistSong(42L, 3L, -1)
            assertEquals(listOf(1L, 3L, 2L), model.playlists.value.getValue(42L).songs.map { it.id })
            model.cancelPlaylistReorder(42L)
            val state = model.playlists.value.getValue(42L)
            assertFalse(state.reorderMode)
            assertEquals(listOf(1L, 2L, 3L), state.songs.map { it.id })
            assertTrue(repo.reordered.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun batchAddPickerLoadsPlaylistsAndExitsSelectionAfterSuccess() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val songs = listOf(song(1L), song(2L))
            val repo = PlaylistFakeRepository().apply {
                playlists += PlaylistSummary(42L, "来源歌单", trackCount = 2)
                playlists += PlaylistSummary(43L, "目标歌单", trackCount = 5)
                details[42L] = managedDetail(42L, 2)
                pages[42L] = PlaylistSongsPage(songs, 2, null)
            }
            val model = createViewModel(repo)
            runCurrent()
            model.openPlaylist(42L)
            runCurrent()
            model.setPlaylistSelectionMode(42L, true)
            model.togglePlaylistSongSelection(42L, 1L)
            model.togglePlaylistSongSelection(42L, 2L)
            model.openBatchAddToPlaylist(42L, listOf(1L, 2L))
            runCurrent()

            val picker = model.playlistPicker.value
            assertTrue(picker.visible)
            assertEquals(42L, picker.excludedPlaylistId)
            assertEquals(listOf(42L, 43L), picker.playlists.map { it.id }.sorted())

            model.selectPlaylistForBatchAdd(43L)
            runCurrent()

            assertEquals(43L to listOf(1L, 2L), repo.added.first())
            assertFalse(model.playlistPicker.value.visible)
            assertFalse(model.playlists.value.getValue(42L).selectionMode)
            assertEquals(7, model.library.value.playlists.first { it.id == 43L }.trackCount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun songActionsExposeRemoveOnlyForManagedSourcePlaylists() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val songs = listOf(song(1L), song(2L))
            val repo = PlaylistFakeRepository().apply {
                playlists += PlaylistSummary(42L, "我的歌单", trackCount = 2)
                details[42L] = managedDetail(42L, 2)
                pages[42L] = PlaylistSongsPage(songs, 2, null)
            }
            val model = createViewModel(repo)
            runCurrent()
            model.openPlaylist(42L)
            runCurrent()

            model.openSongActionsFromPlaylist(songs.first(), 42L)
            runCurrent()
            assertTrue(model.songActions.value.canRemoveFromSource)
            assertEquals(42L, model.songActions.value.sourcePlaylistId)
            assertEquals("我的歌单", model.songActions.value.sourcePlaylistName)

            model.removeSongFromPlaylist(42L, songs.first())
            runCurrent()
            assertEquals(mapOf(42L to listOf(1L)), repo.removed)
            assertEquals(listOf(2L), model.playlists.value.getValue(42L).songs.map { it.id })

            val other = managedDetail(43L, 1).copy(id = 43L, creatorId = 999L)
            repo.details[43L] = other
            repo.pages[43L] = PlaylistSongsPage(listOf(song(9L)), 1, null)
            model.openPlaylist(43L)
            runCurrent()
            model.openSongActionsFromPlaylist(song(9L), 43L)
            runCurrent()
            assertFalse(model.songActions.value.canRemoveFromSource)
            assertEquals(null, model.songActions.value.sourcePlaylistId)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun managedDetail(id: Long, trackCount: Int) = PlaylistDetail(
        id = id,
        name = "我的歌单",
        coverUrl = null,
        creatorId = account.id,
        canSubscribe = false,
        trackCount = trackCount,
    )

    private class PlaylistFakeRepository : MusicRepository {
        private val sessionFlow = MutableStateFlow<AccountProfile?>(AccountProfile(7L, "Tester", null))
        override val session: StateFlow<AccountProfile?> = sessionFlow

        val playlists = mutableListOf<PlaylistSummary>()
        val details = mutableMapOf<Long, PlaylistDetail>()
        val pages = mutableMapOf<Long, PlaylistSongsPage>()
        val trackIds = mutableMapOf<Long, List<Long>>()
        var createdName: String? = null
        var createdPrivate = false
        val renamed = mutableMapOf<Long, String>()
        val described = mutableMapOf<Long, String>()
        val tagged = mutableMapOf<Long, List<String>>()
        val deleted = mutableListOf<Long>()
        val removed = mutableMapOf<Long, List<Long>>()
        val added = mutableListOf<Pair<Long, List<Long>>>()
        val reordered = mutableMapOf<Long, List<Long>>()

        override suspend fun homeFeed(): HomeFeed = HomeFeed()
        override suspend fun playlistDetail(id: Long): PlaylistDetail = details[id] ?: error("missing detail")
        override suspend fun playlistSongs(id: Long, offset: Int, limit: Int): PlaylistSongsPage =
            pages[id] ?: error("missing page")

        override suspend fun searchSongs(keyword: String, offset: Int, limit: Int): SearchSongsPage = error("unused")
        override suspend fun searchPlaylists(keyword: String, offset: Int, limit: Int): SearchPlaylistsPage = error("unused")
        override suspend fun searchAlbums(keyword: String, offset: Int, limit: Int): SearchAlbumsPage = error("unused")
        override suspend fun searchArtists(keyword: String, offset: Int, limit: Int): SearchArtistsPage = error("unused")
        override suspend fun searchSuggestions(keyword: String): List<String> = emptyList()
        override suspend fun hotSearches(): List<String> = emptyList()
        override suspend fun defaultKeyword(): DefaultSearchKeyword? = null
        override suspend fun albumDetail(id: Long): AlbumDetail = error("unused")
        override suspend fun artistDetail(id: Long): ArtistDetail = error("unused")
        override suspend fun lyrics(songId: Long): Lyrics = Lyrics.EMPTY
        override suspend fun streamUrls(
            ids: List<Long>,
            quality: AudioQuality,
            immerseType: ImmerseType?,
            unblock: Boolean,
        ): Map<Long, String?> = emptyMap()
        override suspend fun createQrChallenge(): QrChallenge = error("unused")
        override suspend fun pollQrLogin(key: String): QrPollResult = error("unused")
        override suspend fun sendLoginCode(phone: String, countryCode: String) {}
        override suspend fun loginWithCode(phone: String, captcha: String, countryCode: String): AccountProfile = error("unused")
        override suspend fun loginWithPassword(phone: String, password: String, countryCode: String): AccountProfile = error("unused")
        override suspend fun restoreSession(): AccountProfile? = sessionFlow.value
        override suspend fun logout() {}
        override suspend fun accountStats(): AccountStats = AccountStats()
        override suspend fun userPlaylists(): List<PlaylistSummary> = playlists.toList()
        override suspend fun likedSongIds(): Set<Long> = emptySet()
        override suspend fun setLiked(songId: Long, liked: Boolean, accountId: Long): Boolean = liked
        override suspend fun likedSongs(): List<Song> = emptyList()
        override suspend fun dailySongs(): List<Song> = emptyList()
        override suspend fun personalizedSongs(): List<Song> = emptyList()
        override suspend fun recentSongs(): List<Song> = emptyList()
        override suspend fun setPlaylistSubscribed(playlistId: Long, subscribed: Boolean): Boolean = subscribed

        override suspend fun createPlaylist(name: String, privatePlaylist: Boolean): PlaylistSummary {
            createdName = name
            createdPrivate = privatePlaylist
            return PlaylistSummary(20L, name, trackCount = 0, creatorId = 7L)
        }

        override suspend fun updatePlaylistName(playlistId: Long, name: String): Boolean {
            renamed[playlistId] = name
            return true
        }

        override suspend fun updatePlaylistDescription(playlistId: Long, description: String): Boolean {
            described[playlistId] = description
            return true
        }

        override suspend fun updatePlaylistTags(playlistId: Long, tags: List<String>): Boolean {
            tagged[playlistId] = tags
            return true
        }

        override suspend fun deletePlaylist(playlistId: Long): Boolean {
            deleted += playlistId
            return true
        }

        override suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>): PlaylistEditResult {
            added += playlistId to songIds
            return PlaylistEditResult(true)
        }

        override suspend fun removeFromPlaylist(playlistId: Long, songIds: List<Long>): PlaylistEditResult {
            removed[playlistId] = (removed[playlistId].orEmpty() + songIds).distinct()
            return PlaylistEditResult(true)
        }

        override suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<Long>): PlaylistEditResult {
            reordered[playlistId] = orderedSongIds
            return PlaylistEditResult(true)
        }

        override suspend fun playlistTrackIds(playlistId: Long): List<Long> = trackIds[playlistId].orEmpty()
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
        override fun next() {}
        override fun previous() {}
        override fun seekTo(positionMs: Long) {}
        override fun setRepeatMode(mode: RepeatMode) {}
        override fun setShuffle(enabled: Boolean) {}
        override fun clearError() {}
        override fun release() {}
    }
}
