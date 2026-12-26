package dev.nocturn.desktop

import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.localapi.client.AudioQuality

import dev.nocturn.app.data.NeteaseJson
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.*

class LibraryTest {
    @get:Rule val temporary = TemporaryFolder()
    private val song = Track.stored(Long.MAX_VALUE, "听海", "歌手", 123400, album = "专辑", fee = 1)

    @Test
    fun restoresPlaybackPausedWithoutResolvingAudioAndOptOutRemovesTheQueue() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val file = temporary.root.resolve("resume.json")
        val local = Track.local(temporary.root.resolve("本地.wav"))
        val preferences = PlayerPreferences(0.34f, true, 1.5f, PlayMode.Shuffle, false, true, AudioQuality.Exhigh)
        val initial = LibraryData(
            palette = ColorSchemeKey.Custom, variant = DynamicVariant.Expressive, dark = false,
            player = preferences, sidebarExpanded = false, windowWidth = 1024, windowHeight = 648,
            maximized = true, qqLyrics = true, queue = QueueSnapshot(listOf(local, song), song.key, 23_456L, song.durationMs),
        )
        val music = temporary.music { error("Restoring the queue must not open a connection") }
        LibraryStore(file) { error("library failure") }.use { it.save(initial) }
        LibraryStore(file) { error("library failure") }.use { library ->
            assertEquals(initial, library.data)
            val state = DesktopState(scope, music, library) {}
            val player = state.player
            try {
                assertEquals(song, player.current)
                assertEquals(initial.queue, player.snapshot())
                assertFalse(player.playing || player.active || player.loading)
                assertTrue(player.muted)
                assertEquals(0.34f, player.volume)
                assertEquals(PlayMode.Shuffle, player.mode)
                assertTrue(player.showRomanization)
                assertEquals(listOf(local), player.snapshot(includeOnline = false)?.tracks)
                player.seek(55_000)
                assertEquals(55_000, player.positionMs)
                state.saveQueue()
                assertEquals(55_000, library.data.queue?.positionMs)
                state.saveQueue(false)
            } finally {
                player.close()
                scope.cancel()
            }
        }
        val saved = file.readText()
        assertFalse("queue" in saved || song.title in saved || "session" in saved)
        assertEquals(initial.copy(rememberQueue = false, queue = null), LibraryData.decode(saved))
    }

    @Test
    fun previewLibrariesAndInvalidSettingsHaveSafeDefaults() {
        val old = LibraryData.decode("""{"dark":false,"liked":[{"id":"42","title":"保留","artist":"测试"}]}""")
        assertEquals(42L, old.liked.single().id)
        assertFalse(old.dark)
        assertEquals(PlayerPreferences(), old.player)
        val invalid = LibraryData.decode("""
            {"palette":"unknown","player":{"volume":4.3,"speed":0,"quality":"invalid"},
            "current":"invalid","queue":[{"id":"1","title":"一"}],"positionMs":-4}
        """)
        assertEquals(LibraryData(), invalid)
    }

    @Test
    fun fileDropsOnlyAcceptLocalFilesAndRetainUnicodePaths() {
        val file = temporary.newFile("演奏 01.wav")
        assertEquals(listOf(file), droppedFiles(listOf("https://example.org/1.wav", "text", file.toURI().toString())))
    }

    @Test
    fun portableLibraryWorksWhenPrimaryDirectoryCannotBeCreated() {
        val unavailable = temporary.newFile("unavailable").toPath()
        val backup = temporary.root.toPath().resolve("备用目录")
        val data = writableDataDir(unavailable, backup)
        assertEquals(backup, data)
        val file = data.resolve("library.json").toFile()
        LibraryStore(file) { error("write failed") }.use { it.played(song) }
        LibraryStore(file) { error("read failed") }.use { assertEquals(song, it.data.recent.single()) }
        assertEquals(backup, writableDataDir(backup, unavailable))
    }

    @Test
    fun latestSnapshotPersistsWithoutLosingSongIds() {
        val file = File(temporary.root, "library.json")
        val local = Track.local(File(temporary.root, "曲目.wav"))
        LibraryStore(file) { error("write failed") }.use {
            it.toggle(song)
            it.toggle(local)
            it.toggle(local)
            it.played(song)
            it.played(local)
            it.played(song)
            it.save(it.data.copy(local = listOf(local), dark = false, searches = listOf("听海")))
        }
        LibraryStore(file) { error("read failed") }.use {
            assertEquals(LibraryData(listOf(song), listOf(song, local), listOf(local), listOf("听海"), false), it.data)
        }
    }

    @Test
    fun chartAndRecommendationResponsesSharePlaylistParsing() {
        val response = Json.parseToJsonElement("""
            {"code":200,"list":[{"id":"42","name":"榜单","updateFrequency":"每天更新","coverImgUrl":"http://example.org/art"},
            {"id":42,"name":"重复"},{"id":"invalid","name":"无效"}],
            "result":[{"id":12,"name":"钢琴","trackCount":18}]}
        """).jsonObject
        assertEquals(listOf(Playlist(42, "榜单", "https://example.org/art", "每天更新")), NeteaseJson.parseToplists(response).map { it.target() })
        assertEquals(listOf(Playlist(12, "钢琴", null, "18 首")), NeteaseJson.parsePersonalizedPlaylists(response).map { it.target() })
    }

    @Test
    fun sleepOptionsReplaceEachOtherAndSpeedSurvivesSongChanges() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val player = DesktopPlayer(scope, temporary.music { awaitCancellation() }, {}) { emptyList() }
        try {
            player.play(song, listOf(song, Track.online(song.song.copy(id = 2))))
            player.setPlaybackSpeed(1.25f)
            player.next()
            assertEquals(1.25f, player.speed)
            player.sleepIn(15)
            assertEquals(900, player.sleepSeconds)
            player.sleepAfterSong()
            assertTrue(player.stopAtEnd)
            assertEquals(0, player.sleepSeconds)
            player.cancelSleep()
            assertFalse(player.stopAtEnd)
        } finally {
            player.close()
            scope.cancel()
        }
    }

    @Test
    fun queueSupportsMovingToNextRemovingAndClearing() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val player = DesktopPlayer(scope, temporary.music { awaitCancellation() }, {}) { emptyList() }
        val second = Track.online(song.song.copy(id = 2))
        val third = Track.online(song.song.copy(id = 3))
        try {
            player.play(song, listOf(song, second, third))
            player.enqueue(third, next = true)
            assertEquals(listOf(song, third, second), player.queue)
            player.mode = PlayMode.Shuffle
            player.next()
            assertEquals(third, player.current)
            player.remove(third)
            assertEquals(second, player.current)
            player.remove(song)
            player.remove(second)
            assertNull(player.current)
            assertTrue(player.queue.isEmpty())
            assertFalse(player.loading)
        } finally {
            player.close()
            scope.cancel()
        }
    }

    @Test
    fun obsoleteLoadsCannotReplaceNewerResults() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val page = SongPage()
        val pending = CompletableDeferred<List<Track>>()
        page.load(scope) { pending.await() }
        page.load(scope) { listOf(song) }
        pending.complete(emptyList())
        assertEquals(listOf(song), page.tracks)
        assertFalse(page.loading)
        assertNull(page.error)
        scope.cancel()
    }
}
