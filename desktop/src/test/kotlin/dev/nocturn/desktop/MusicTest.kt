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
    fun newSongsUseWrapperArtworkLegacyMetadataAndStringIds() {
        val item = """{"picUrl":"http://p3.music.126.net/a.jpg","song":{
            "id":"9007199254740993","name":"夜曲","duration":197000,"artists":[{"name":"钢琴"}]
        }}"""
        val body = Json.parseToJsonElement("""{"code":200,"result":[null,$item,$item]}""").jsonObject
        val track = parseNewSongs(body).single()
        assertEquals("夜曲", track.title)
        assertEquals(9_007_199_254_740_993L, track.id)
        assertEquals("钢琴", track.artist)
        assertEquals("3:17", formatDuration(track.durationMs))
        assertEquals("https://p3.music.126.net/a.jpg", track.cover)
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
