package dev.nocturn.desktop

import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.*

class LibraryTest {
    @get:Rule val temporary = TemporaryFolder()
    private val song = Track("听海", "歌手", 123400, id = Long.MAX_VALUE, album = "专辑", fee = 1)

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
        assertEquals(listOf(Playlist(42, "榜单", "https://example.org/art", "每天更新")), response.playlists("list"))
        assertEquals(listOf(Playlist(12, "钢琴", null, "18 首")), response.playlists("result"))
    }

    @Test
    fun sleepOptionsReplaceEachOtherAndSpeedSurvivesSongChanges() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val player = DesktopPlayer(scope, Music { awaitCancellation() }, {}) { emptyList() }
        try {
            player.play(song, listOf(song, song.copy(id = 2)))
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
        val player = DesktopPlayer(scope, Music { awaitCancellation() }, {}) { emptyList() }
        val second = song.copy(id = 2)
        val third = song.copy(id = 3)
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
