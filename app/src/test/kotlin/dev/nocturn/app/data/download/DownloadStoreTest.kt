package dev.nocturn.app.data.download

import android.content.Context
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.Song
import dev.nocturn.localapi.client.AudioQuality
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Robolectric unit tests for [DownloadStore]'s JSON index: round-tripping the completed download
 * metadata, relative payload-path reconstruction, and graceful degradation for a missing, corrupt
 * or incomplete index. No network or real audio payload is involved; the "payload" files are
 * byte arrays written under Robolectric's temporary files directory.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadStoreTest {

    private lateinit var context: Context
    private lateinit var downloadsDir: File

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        downloadsDir = File(context.filesDir, "downloads")
        downloadsDir.deleteRecursively()
    }

    @Test
    fun saveAndLoadRoundTripsACompletedDownload() {
        downloadsDir.mkdirs()
        val payload = File(downloadsDir, "1001.flac").apply {
            writeBytes(ByteArray(2048) { (it % 127).toByte() })
        }
        val entry = DownloadEntry(
            song = Song(
                id = 1001L,
                name = "夜曲",
                artists = listOf(ArtistRef(11L, "周杰伦"), ArtistRef(12L, "方文山")),
                album = AlbumRef(13L, "十一月的萧邦", "https://example.invalid/album.jpg"),
                durationMs = 227_000L,
                fee = 1,
                coverUrl = "https://example.invalid/cover.jpg",
                alias = "Nocturne",
                loudnessGainDb = 3.25,
            ),
            quality = AudioQuality.Lossless,
            filePath = payload.absolutePath,
            sizeBytes = payload.length(),
            createdAt = 1_700_000_000_000L,
            state = DownloadState.Completed,
            progress = 1f,
        )

        DownloadStore(context).save(listOf(entry))

        // The persisted index must reference the payload by name, never by absolute path.
        val index = File(downloadsDir, "index.json")
        assertTrue(index.isFile)
        val persisted = JSONObject(index.readText())
            .getJSONArray("entries")
            .getJSONObject(0)
            .getString("filePath")
        assertEquals("1001.flac", persisted)

        val loaded = DownloadStore(context).load()
        assertEquals(1, loaded.size)
        val restored = loaded.single()
        assertEquals(entry.song, restored.song)
        assertEquals(AudioQuality.Lossless, restored.quality)
        assertEquals(entry.sizeBytes, restored.sizeBytes)
        assertEquals(entry.createdAt, restored.createdAt)
        assertEquals(DownloadState.Completed, restored.state)
        assertEquals(payload.absolutePath, restored.filePath)
        assertTrue(restored.isPlayable)
    }

    @Test
    fun missingIndexLoadsAsAnEmptyList() {
        assertFalse(File(downloadsDir, "index.json").exists())

        assertTrue(DownloadStore(context).load().isEmpty())
    }

    @Test
    fun corruptIndexLoadsAsAnEmptyListWithoutThrowing() {
        downloadsDir.mkdirs()
        File(downloadsDir, "index.json").writeText("{ this is not json", Charsets.UTF_8)

        assertTrue(DownloadStore(context).load().isEmpty())
    }

    @Test
    fun loadSkipsEntriesWithoutAFilePath() {
        downloadsDir.mkdirs()
        val entries = JSONArray()
            .put(JSONObject().put("song", songJson(1L)).put("quality", "Lossless"))
            .put(JSONObject().put("song", songJson(2L)).put("filePath", "   "))
            .put(
                JSONObject()
                    .put("song", songJson(3L))
                    .put("quality", "Hires")
                    .put("filePath", "3.mp3")
                    .put("sizeBytes", 4_096L)
                    .put("createdAt", 42L),
            )
        File(downloadsDir, "index.json").writeText(
            JSONObject().put("version", 1).put("entries", entries).toString(),
            Charsets.UTF_8,
        )

        val loaded = DownloadStore(context).load()

        assertEquals(listOf(3L), loaded.map { it.songId })
        assertEquals(AudioQuality.Hires, loaded.single().quality)
        assertEquals(File(downloadsDir, "3.mp3").absolutePath, loaded.single().filePath)
    }

    @Test
    fun saveDropsEntriesThatAreNotCompletedOrHaveNoPayload() {
        downloadsDir.mkdirs()
        val payload = File(downloadsDir, "7.mp3").apply { writeBytes(ByteArray(32)) }
        val completed = DownloadEntry(
            song = song(7L),
            filePath = payload.absolutePath,
            state = DownloadState.Completed,
        )
        val queued = DownloadEntry(song = song(8L), state = DownloadState.Queued)
        val missingPayload = DownloadEntry(
            song = song(9L),
            filePath = File(downloadsDir, "9.mp3").absolutePath,
            state = DownloadState.Completed,
        )

        DownloadStore(context).save(listOf(queued, missingPayload, completed))

        val loaded = DownloadStore(context).load()
        assertEquals(listOf(7L), loaded.map { it.songId })
    }

    @Test
    fun loadKeepsContentUriPayloadsInsideUserSelectedFolders() {
        downloadsDir.mkdirs()
        val document = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2F42.flac"
        val entries = JSONArray().put(
            JSONObject()
                .put("song", songJson(42L))
                .put("quality", "Lossless")
                .put("filePath", document)
                .put("sizeBytes", 12_345L)
                .put("createdAt", 99L),
        )
        File(downloadsDir, "index.json").writeText(
            JSONObject().put("version", 1).put("entries", entries).toString(),
            Charsets.UTF_8,
        )

        val restored = DownloadStore(context).load().single()

        assertEquals(42L, restored.songId)
        assertEquals(document, restored.filePath)
        assertEquals(12_345L, restored.sizeBytes)
        assertEquals(AudioQuality.Lossless, restored.quality)
    }

    private fun songJson(id: Long): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", "Song $id")
        put("artists", JSONArray().put(JSONObject().put("id", id * 10L).put("name", "Artist $id")))
        put("durationMs", 180_000L)
    }

    private fun song(id: Long): Song = Song(
        id = id,
        name = "Song $id",
        artists = listOf(ArtistRef(id * 10L, "Artist $id")),
        album = null,
        durationMs = 180_000L,
    )
}
