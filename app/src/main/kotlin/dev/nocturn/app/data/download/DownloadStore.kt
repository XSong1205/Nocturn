package dev.nocturn.app.data.download

import android.content.Context
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.Song
import dev.nocturn.localapi.client.AudioQuality
import java.io.File
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON persistence for the offline download library.
 *
 * The index lives in the app's private files directory, so it is removed together with the app
 * data. Only [DownloadState.Completed] entries are written: queued/downloading/failed rows are
 * process state that has no meaning after a restart. Payload paths in the private directory are
 * stored as bare file names so the index keeps resolving even if the absolute files directory
 * moves (restore, secondary user, backup); payloads in a user-selected SAF folder are stored as
 * their `content://` document URI instead. Rows whose payload no longer exists are dropped on the
 * next [save]. Every write goes through a temporary file and a rename, and an unreadable index
 * degrades to an empty list instead of failing the caller — the downloads are then simply
 * re-requestable.
 */
internal class DownloadStore(context: Context) {
    private val appContext = context.applicationContext
    private val downloadsDir = File(appContext.filesDir, DOWNLOADS_DIR)
    private val indexFile = File(downloadsDir, INDEX_FILE)

    /** Loads the persisted completed downloads; a missing/corrupt index yields an empty list. */
    fun load(): List<DownloadEntry> {
        if (!indexFile.isFile) return emptyList()
        val root = try {
            JSONObject(indexFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            return emptyList()
        }
        val entries = root.optJSONArray(KEY_ENTRIES) ?: return emptyList()
        val result = ArrayList<DownloadEntry>(entries.length())
        for (index in 0 until entries.length()) {
            val json = entries.optJSONObject(index) ?: continue
            val entry = runCatching { parseEntry(json) }.getOrNull() ?: continue
            result += entry
        }
        return result
    }

    /** Persists the entries that still have a file on disk; failures leave the old index intact. */
    fun save(entries: List<DownloadEntry>) {
        val payload = JSONObject()
        payload.put(KEY_VERSION, VERSION)
        payload.put(
            KEY_ENTRIES,
            JSONArray().apply {
                for (entry in entries) {
                    if (entry.state != DownloadState.Completed) continue
                    val path = entry.filePath ?: continue
                    if (!DownloadPayloads.exists(appContext, path)) continue
                    runCatching { put(toJson(entry, path)) }
                }
            },
        )
        try {
            downloadsDir.mkdirs()
            writeAtomically(indexFile, payload.toString())
        } catch (_: Exception) {
            // Persistence is best-effort: the in-memory queue stays usable for this process.
        }
    }

    // ---------------------------------------------------------------------------------------
    // Serialisation
    // ---------------------------------------------------------------------------------------

    private fun toJson(entry: DownloadEntry, filePath: String): JSONObject = JSONObject().apply {
        put(KEY_SONG, toJson(entry.song))
        entry.quality?.let { put(KEY_QUALITY, it.name) }
        put(KEY_SIZE_BYTES, entry.sizeBytes)
        put(KEY_CREATED_AT, entry.createdAt)
        // Private files stay portable as bare names; SAF documents must keep their full URI.
        val storedPath = if (DownloadPayloads.isContentUri(filePath)) {
            filePath
        } else {
            File(filePath).name
        }
        put(KEY_FILE_PATH, storedPath)
    }

    private fun toJson(song: Song): JSONObject = JSONObject().apply {
        put(KEY_ID, song.id)
        put(KEY_NAME, song.name)
        put(
            KEY_ARTISTS,
            JSONArray().apply {
                for (artist in song.artists) {
                    put(JSONObject().put(KEY_ID, artist.id).put(KEY_NAME, artist.name))
                }
            },
        )
        song.album?.let { album ->
            put(
                KEY_ALBUM,
                JSONObject()
                    .put(KEY_ID, album.id)
                    .put(KEY_NAME, album.name)
                    .apply { album.coverUrl?.let { put(KEY_COVER_URL, it) } },
            )
        }
        put(KEY_DURATION_MS, song.durationMs)
        song.fee?.let { put(KEY_FEE, it) }
        song.coverUrl?.let { put(KEY_COVER_URL, it) }
        song.alias?.let { put(KEY_ALIAS, it) }
        song.loudnessGainDb?.takeIf { it.isFinite() }?.let { put(KEY_LOUDNESS_GAIN_DB, it) }
    }

    private fun parseEntry(json: JSONObject): DownloadEntry? {
        // Private files are stored relative to the downloads directory; SAF documents keep their URI.
        val storedPath = if (json.isNull(KEY_FILE_PATH)) "" else json.optString(KEY_FILE_PATH, "").trim()
        if (storedPath.isEmpty()) return null
        val songJson = json.optJSONObject(KEY_SONG) ?: return null
        val song = parseSong(songJson) ?: return null
        val resolvedPath = if (DownloadPayloads.isContentUri(storedPath)) {
            storedPath
        } else {
            File(downloadsDir, File(storedPath).name).absolutePath
        }
        return DownloadEntry(
            song = song,
            quality = parseQuality(json),
            filePath = resolvedPath,
            sizeBytes = json.optLong(KEY_SIZE_BYTES, 0L),
            totalBytes = json.optLong(KEY_SIZE_BYTES, 0L),
            createdAt = json.optLong(KEY_CREATED_AT, 0L),
            state = DownloadState.Completed,
            progress = 1f,
        )
    }

    private fun parseSong(json: JSONObject): Song? {
        val id = json.optLong(KEY_ID, 0L)
        if (id <= 0L) return null
        return Song(
            id = id,
            name = json.stringOrNull(KEY_NAME).orEmpty(),
            artists = json.optJSONArray(KEY_ARTISTS)?.let { array ->
                buildList {
                    for (index in 0 until array.length()) {
                        val artist = array.optJSONObject(index) ?: continue
                        add(
                            ArtistRef(
                                id = artist.optLong(KEY_ID, 0L),
                                name = artist.stringOrNull(KEY_NAME).orEmpty(),
                            ),
                        )
                    }
                }
            }.orEmpty(),
            album = json.optJSONObject(KEY_ALBUM)?.let { album ->
                AlbumRef(
                    id = album.optLong(KEY_ID, 0L),
                    name = album.stringOrNull(KEY_NAME).orEmpty(),
                    coverUrl = album.stringOrNull(KEY_COVER_URL),
                )
            },
            durationMs = json.optLong(KEY_DURATION_MS, 0L),
            fee = if (json.has(KEY_FEE) && !json.isNull(KEY_FEE)) json.optInt(KEY_FEE) else null,
            coverUrl = json.stringOrNull(KEY_COVER_URL),
            alias = json.stringOrNull(KEY_ALIAS),
            loudnessGainDb = if (json.has(KEY_LOUDNESS_GAIN_DB) && !json.isNull(KEY_LOUDNESS_GAIN_DB)) {
                json.optDouble(KEY_LOUDNESS_GAIN_DB).takeIf { it.isFinite() }
            } else {
                null
            },
        )
    }

    private fun parseQuality(json: JSONObject): AudioQuality? {
        val name = if (json.isNull(KEY_QUALITY)) "" else json.optString(KEY_QUALITY, "")
        return AudioQuality.entries.firstOrNull { it.name == name }
    }

    private fun JSONObject.stringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key, "").takeIf { it.isNotBlank() }

    // ---------------------------------------------------------------------------------------
    // Atomic file replacement
    // ---------------------------------------------------------------------------------------

    /** Writes [text] through a sibling temporary file so a crash never truncates the live index. */
    private fun writeAtomically(target: File, text: String) {
        val temp = File(target.parentFile, target.name + TEMP_SUFFIX)
        try {
            temp.writeText(text, Charsets.UTF_8)
            if (temp.renameTo(target)) return
            // Windows cannot replace an existing file through rename; delete then retry once.
            if (target.exists() && !target.delete()) {
                throw IOException("Unable to replace the download index.")
            }
            if (!temp.renameTo(target)) {
                throw IOException("Unable to publish the download index.")
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private companion object {
        const val DOWNLOADS_DIR = "downloads"
        const val INDEX_FILE = "index.json"
        const val TEMP_SUFFIX = ".tmp"
        const val VERSION = 1

        const val KEY_VERSION = "version"
        const val KEY_ENTRIES = "entries"
        const val KEY_SONG = "song"
        const val KEY_ID = "id"
        const val KEY_NAME = "name"
        const val KEY_ARTISTS = "artists"
        const val KEY_ALBUM = "album"
        const val KEY_DURATION_MS = "durationMs"
        const val KEY_FEE = "fee"
        const val KEY_COVER_URL = "coverUrl"
        const val KEY_ALIAS = "alias"
        const val KEY_LOUDNESS_GAIN_DB = "loudnessGainDb"
        const val KEY_QUALITY = "quality"
        const val KEY_SIZE_BYTES = "sizeBytes"
        const val KEY_CREATED_AT = "createdAt"
        const val KEY_FILE_PATH = "filePath"
    }
}
