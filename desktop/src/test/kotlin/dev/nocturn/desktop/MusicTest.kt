package dev.nocturn.desktop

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
        val tracks = homeTracks(listOf(first) + others)
        val track = tracks.first()
        assertEquals("夜曲", track.title)
        assertEquals(listOf(9_007_199_254_740_993L) + (1L..23L), tracks.map { it.id })
        assertEquals("钢琴", track.artist)
        assertEquals("3:17", formatDuration(track.durationMs))
        assertEquals("https://example.org/a.jpg", track.cover)
        assertEquals("https://example.org/1.jpg", tracks[1].cover)
    }

    @Test
    fun playbackUsesHttpsAndHonorsUnavailableOrTrialResponses() {
        fun source(url: String) = parseSource(Json.parseToJsonElement(
            """{"code":200,"data":[{"url":$url,"freeTrialInfo":{"end":30}}]}""",
        ).jsonObject)
        assertNull(source("null"))
        assertNull(source("\"file:///C:/track.mp3\""))
        val preview = requireNotNull(source("\"http://m.music.126.net/a.mp3?x=a%2Fb\""))
        assertTrue(preview.trial)
        assertEquals("https://m.music.126.net/a.mp3?x=a%2Fb", preview.uri.toASCIIString())
    }

    @Test
    fun localPlaybackAndSidecarLyricsNeverStartNode() = runBlocking {
        val music = Music { error("Unexpected network request") }
        val track = Track.local(files.newFile("音 乐 #1.wav"))
        assertEquals(track.file?.toURI(), music.source(track)?.uri)
        assertTrue(music.lyrics(track).isEmpty())
        files.newFile("音 乐 #1.lrc").writeText("[00:01.23]第一行\n[00:03.00]第二行")
        assertEquals(listOf(1230L, 3000L), music.lyrics(track).map { it.startTimeMs })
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
        val recent = Track("新歌", "新歌手", id = 7L)
        page.load(this) { listOf(recent) }
        pending.complete(emptyList())
        yield()
        assertFalse(page.loading)
        assertNull(page.error)
        assertEquals(recent, page.tracks.single())
    }
}
