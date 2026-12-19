package dev.nocturn.desktop

import dev.nocturn.localapi.client.*
import kotlinx.serialization.json.*
import androidx.compose.runtime.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.util.Locale

internal data class Track(
    val title: String,
    val artist: String,
    val durationMs: Long = 0,
    val cover: String? = null,
    val id: Long? = null,
    val file: File? = null,
    val album: String = "",
    val fee: Int? = null,
) {
    val key = id?.toString() ?: requireNotNull(file).absolutePath

    companion object {
        fun local(file: File) = Track(file.nameWithoutExtension, "本地音乐 · " + file.extension.uppercase(), file = file)

        fun online(song: Song, artwork: String? = null) = Track(
            song.name, song.artists.joinToString(" / ") { it.name }.ifBlank { "未知歌手" },
            song.durationMs, mediaUri(artwork ?: song.album?.coverUrl)?.toString(), id = song.id,
            album = song.album?.name.orEmpty(), fee = song.fee,
        )
    }
}

internal fun formatDuration(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1_000
    return "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
}

// Only a file explicitly chosen by the listener can reach the local-file playback path.
internal fun mediaUri(value: String?): URI? {
    val url = value?.trim()?.let { if (it.startsWith("http://")) "https://" + it.removePrefix("http://") else it }
    return url?.let { runCatching { URI(it) }.getOrNull() }
        ?.takeIf { it.scheme == "https" && it.host != null && it.userInfo == null }
}

internal fun parseNewSongs(response: JsonObject): List<Track> {
    check((response["code"] as? JsonPrimitive)?.intOrNull == 200)
    val results = (response["result"] ?: response["data"]) as JsonArray
    return results.mapNotNull { entry ->
        val item = entry as? JsonObject ?: return@mapNotNull null
        val song = Song.fromJson(item["song"] as? JsonObject ?: item) ?: return@mapNotNull null
        Track.online(song, (item["picUrl"] as? JsonPrimitive)?.contentOrNull)
    }.distinctBy { it.key }
}

internal class AudioSource(val uri: URI, val trial: Boolean = false)

internal fun parseSource(response: JsonObject): AudioSource? {
    if ((response["code"] as? JsonPrimitive)?.intOrNull != 200) return null
    val data = (response["data"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
    val uri = mediaUri((data["url"] as? JsonPrimitive)?.contentOrNull) ?: return null
    return AudioSource(uri, data["freeTrialInfo"] is JsonObject)
}

internal data class Playlist(val id: Long, val name: String, val cover: String?, val subtitle: String = "")

internal fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.objects(key: String) = (get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
internal fun JsonObject.payload() = get("data") as? JsonObject ?: this
internal fun JsonObject.success(): JsonObject {
    val code = string("code")?.toIntOrNull()
    if (code != 200) throw MusicServiceException(code ?: -1)
    return this
}

internal fun JsonObject.playlists(key: String) = success().objects(key).mapNotNull { item ->
    val id = item.string("id")?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
    val cover = mediaUri(item.string("picUrl") ?: item.string("coverImgUrl"))?.toString()
    val count = item.string("trackCount")?.toIntOrNull()
    Playlist(id, item.string("name") ?: return@mapNotNull null, cover,
        item.string("updateFrequency") ?: count?.let { "$it 首" }.orEmpty())
}.distinctBy { it.id }

internal class Music(
    private val sessions: WindowsSessionStore? = null,
    private val start: suspend () -> LocalApiClient,
) {
    constructor(start: suspend () -> LocalApiClient) : this(null, start)

    private var cookie: String? = null
    var profile by mutableStateOf<AccountProfile?>(null)
        private set

    var sessionSaved by mutableStateOf(false)
        private set
    private var accountRevision = 0

    fun logout(): Boolean {
        accountRevision++
        cookie = null
        profile = null
        sessionSaved = false
        return runCatching { sessions?.clear() }.isSuccess
    }

    suspend fun restore(validate: suspend (String) -> AccountProfile? = { start().restoreSession(it).profile }): Boolean {
        val revision = accountRevision
        val saved = withContext(Dispatchers.IO) { sessions?.read() } ?: return false
        val account = validate(saved)
        currentCoroutineContext().ensureActive()
        if (revision != accountRevision) return false
        if (account == null) {
            sessions?.clear()
            return false
        }
        cookie = saved
        profile = account
        sessionSaved = true
        return true
    }

    suspend fun qr(): Pair<String, ByteArray> {
        val api = start()
        val key = requireNotNull(api.loginQrKey().payload().string("unikey"))
        val image = requireNotNull(api.loginQrCreate(key).payload().string("qrimg"))
        return key to java.util.Base64.getDecoder().decode(image.substringAfter(','))
    }

    suspend fun poll(key: String): QrLoginState {
        val api = start()
        val result = api.pollQrLogin(key)
        if (result.state == QrLoginState.Authorized) {
            val session = requireNotNull(result.cookie)
            val account = requireNotNull(api.restoreSession(session).profile)
            currentCoroutineContext().ensureActive()
            accountRevision++
            sessionSaved = sessions != null && try {
                sessions.save(session)
                true
            } catch (_: Exception) {
                runCatching { sessions?.clear() }
                false
            } catch (_: LinkageError) {
                false
            }
            cookie = session
            profile = account
        }
        return result.state
    }

    suspend fun discover() = parseNewSongs(start().personalizedNewSongs(24, cookie))

    suspend fun daily(): List<Track> = start().dailySongs(requireNotNull(cookie)).success()
        .payload().objects("dailySongs").mapNotNull(Song::fromJson).map { Track.online(it) }

    suspend fun charts() = start().request(LocalApiEndpoint.Toplist).playlists("list").take(10)

    suspend fun recommendations(): List<Playlist> {
        val session = cookie
        if (session != null) return start().recommendPlaylists(session).playlists("recommend")
        return start().request(LocalApiEndpoint.Personalized, buildJsonObject { put("limit", 12) }).playlists("result")
    }

    suspend fun library() = start().userPlaylists(requireNotNull(profile).id, cookie = cookie).playlists("playlist")

    suspend fun playlist(id: Long, offset: Int) = start().playlistSongPage(id, ApiPage(100, offset), cookie)

    suspend fun hot() = start().searchHotDetail().objects("data").mapNotNull { it.string("searchWord") }.take(12)

    suspend fun search(query: String, offset: Int = 0) = start().searchSongPage(query, ApiPage(30, offset), cookie)

    suspend fun source(track: Track): AudioSource? {
        track.file?.let { return AudioSource(it.toURI()) }
        return parseSource(start().songUrl(requireNotNull(track.id), cookie = cookie))
    }

    suspend fun lyrics(track: Track): List<LyricLine> {
        val lines = if (track.file != null) {
            withContext(Dispatchers.IO) {
                val lrc = track.file.resolveSibling(track.file.nameWithoutExtension + ".lrc")
                if (lrc.isFile && lrc.length() <= 2_000_000) LyricParser.parseLrc(lrc.readText()) else emptyList()
            }
        } else {
            start().songLyrics(requireNotNull(track.id), cookie).lines
        }
        return lines.filter { it.text.isNotBlank() }
    }
}
