package dev.nocturn.desktop

import dev.nocturn.app.data.NeteaseJson
import dev.nocturn.app.ui.util.formatDuration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicTest {
    @get:Rule val files = TemporaryFolder()

    @Test
    fun homeTracksKeepRecommendationOrderArtworkAndStringIdsUpTo24Songs() {
        val first = Json.parseToJsonElement("""{"picUrl":"http://example.org/a.jpg",
            "id":"9007199254740993","name":"夜曲","duration":197000,"artists":[{"name":"钢琴"}]
        }""").jsonObject
        val others = (1..30).map {
            Json.parseToJsonElement("""{"id":$it,"name":"歌曲$it","al":{"picUrl":"https://example.org/$it.jpg"}}""").jsonObject
        }
        val tracks = NeteaseJson.parseHomeSongs(listOf(first) + others, 24).map(Track::online)
        val track = tracks.first()
        assertEquals("夜曲", track.title)
        assertEquals(listOf(9_007_199_254_740_993L) + (1L..23L), tracks.map { it.id })
        assertEquals("钢琴", track.artist)
        assertEquals("3:17", formatDuration(track.durationMs))
        assertEquals("https://example.org/a.jpg", track.cover)
        assertEquals("https://example.org/1.jpg", tracks[1].cover)
    }

    @Test
    fun playbackUsesHttpsAndHonorsUnavailableOrTrialResponses() = runBlocking {
        var url = "null"
        val client = mockClient { route, _ ->
            assertEquals("song/url/v1", route)
            """{"code":200,"data":[{"id":42,"url":$url,"freeTrialInfo":{"end":30}}]}"""
        }
        try {
            val music = files.music { client }
            val song = Track.stored(42, "测试", "歌手")
            assertNull(music.source(song))
            url = "\"file:///C:/track.mp3\""
            assertNull(music.source(song))
            url = "\"http://m.music.126.net/a.mp3?x=a%2Fb\""
            val preview = requireNotNull(music.source(song))
            assertTrue(preview.trial)
            assertEquals("https://m.music.126.net/a.mp3?x=a%2Fb", preview.uri.toASCIIString())
        } finally {
            client.close()
        }
    }

    @Test
    fun localPlaybackAndSidecarLyricsNeverStartNode() = runBlocking {
        val music = files.music { error("Unexpected network request") }
        val track = Track.local(files.newFile("音 乐 #1.wav"))
        assertEquals(track.file?.toURI(), music.source(track)?.uri)
        assertTrue(music.lyrics(track).isEmpty)
        files.newFile("音 乐 #1.lrc").writeText("[00:01.23]第一行\n[00:03.00]第二行")
        assertEquals(listOf(1230L, 3000L), music.lyrics(track).lines.map { it.startMs })
    }

    @Test
    fun openingRestoredLyricsAndRetryingDoesNotResolveOrPlayAudio() = runBlocking {
        val routes = java.util.concurrent.CopyOnWriteArrayList<String>()
        var offline = true
        val client = mockClient { route, _ ->
            routes += route
            if (offline) """{"code":500}"""
            else """{"code":200,"lrc":{"lyric":"[00:01.00]测试行"}}"""
        }
        val player = DesktopPlayer(this, files.music { client }, {}) { emptyList() }
        try {
            val track = Track.stored(42, "曲目", "测试", 120000)
            player.restore(QueueSnapshot(listOf(track), track.key, 40000L, 120000L))
            assertTrue(routes.isEmpty())
            player.loadLyrics()
            player.loadLyrics()
            waitUntilReady { player.lyricsFailed }
            assertEquals(listOf("lyric/new", "lyric"), routes)
            offline = false
            player.loadLyrics()
            waitUntilReady { player.lyrics?.isEmpty == false }
            assertFalse(player.lyricsFailed)
            assertEquals(3, routes.size)
            assertEquals("lyric/new", routes.last())
            assertFalse(player.playing || player.active || player.loading)
            assertEquals(40000L, player.positionMs)
        } finally {
            player.close()
            client.close()
        }
    }

    @Test
    fun newerRequestsReplaceOlderResultsAndRecoverAfterFailure() = runBlocking {
        val page = SongPage()
        page.load(this) { error("internal details") }
        yield()
        assertTrue(!page.error.isNullOrEmpty())
        val pending = CompletableDeferred<List<Track>>()
        page.load(this) { pending.await() }
        yield()
        assertTrue(page.loading)
        val recent = Track.stored(7, "新歌", "新歌手")
        page.load(this) { listOf(recent) }
        pending.complete(emptyList())
        yield()
        assertFalse(page.loading)
        assertNull(page.error)
        assertEquals(recent, page.tracks.single())
    }
}
