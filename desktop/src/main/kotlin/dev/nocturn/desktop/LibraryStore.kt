package dev.nocturn.desktop

import androidx.compose.runtime.*
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.ui.state.LibraryUiState
import dev.nocturn.app.data.model.isDynamic
import dev.nocturn.localapi.client.AudioQuality
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
private fun JsonObject.objects(key: String) = (get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

internal data class PlayerPreferences(
    val volume: Float = 0.65f,
    val muted: Boolean = false,
    val speed: Float = 1f,
    val mode: PlayMode = PlayMode.Order,
    val translation: Boolean = true,
    val romanization: Boolean = false,
    val quality: AudioQuality = AudioQuality.Standard,
) {
    fun encode() = buildJsonObject {
        put("volume", volume)
        put("muted", muted)
        put("speed", speed)
        put("mode", mode.name)
        put("translation", translation)
        put("romanization", romanization)
        put("quality", quality.value)
    }

    companion object {
        fun decode(data: JsonObject) = PlayerPreferences(
            volume = data.string("volume")?.toFloatOrNull()?.takeIf { it in 0f..1f } ?: 0.65f,
            muted = data.string("muted") == "true",
            speed = data.string("speed")?.toFloatOrNull()?.takeIf { it in 0.5f..2f } ?: 1f,
            mode = PlayMode.entries.firstOrNull { it.name == data.string("mode") } ?: PlayMode.Order,
            translation = data.string("translation") != "false",
            romanization = data.string("romanization") == "true",
            quality = if (data.string("quality") == AudioQuality.Exhigh.value) AudioQuality.Exhigh else AudioQuality.Standard,
        )
    }
}

internal val desktopPalettes = ColorSchemeKey.entries.filterNot { it.isDynamic }

/** Only display metadata and local paths survive a restart. Sources are resolved on demand. */
internal data class QueueSnapshot(
    val tracks: List<Track>,
    val currentKey: String,
    val positionMs: Long,
    val durationMs: Long,
)

internal data class LibraryData(
    val liked: List<Track> = emptyList(),
    val recent: List<Track> = emptyList(),
    val local: List<Track> = emptyList(),
    val searches: List<String> = emptyList(),
    val dark: Boolean = true,
    val palette: ColorSchemeKey = ColorSchemeKey.M3eOfficial,
    val customSeed: Long = LibraryUiState().customSeedColor,
    val variant: DynamicVariant = ColorEngine.Default.defaultVariant,
    val player: PlayerPreferences = PlayerPreferences(),
    val sidebarExpanded: Boolean = true,
    val windowWidth: Int = 1240,
    val windowHeight: Int = 816,
    val maximized: Boolean = false,
    val qqLyrics: Boolean = false,
    val rememberQueue: Boolean = true,
    val queue: QueueSnapshot? = null,
) {
    fun encode() = buildJsonObject {
        put("dark", dark)
        put("palette", palette.name)
        put("customSeed", customSeed)
        put("variant", variant.name)
        put("player", player.encode())
        put("sidebarExpanded", sidebarExpanded)
        put("windowWidth", windowWidth)
        put("windowHeight", windowHeight)
        put("maximized", maximized)
        put("qqLyrics", qqLyrics)
        put("rememberQueue", rememberQueue)
        put("searches", JsonArray(searches.map(::JsonPrimitive)))
        fun encodeTracks(items: List<Track>) = JsonArray(items.map { track ->
            buildJsonObject {
                track.file?.let { put("file", it.absolutePath) }
                track.id?.let { put("id", it.toString()) }
                put("title", track.title)
                put("artist", track.artist)
                put("album", track.album)
                track.song.album?.id?.takeIf { it > 0 }?.let { put("albumId", it.toString()) }
                track.song.artists.firstOrNull()?.id?.takeIf { it > 0 }?.let { put("artistId", it.toString()) }
                put("duration", track.durationMs)
                track.cover?.let { put("cover", it) }
                track.fee?.let { put("fee", it) }
            }
        })
        put("liked", encodeTracks(liked))
        put("recent", encodeTracks(recent))
        put("local", encodeTracks(local))
        if (rememberQueue && queue != null) {
            put("queue", encodeTracks(queue.tracks))
            put("current", queue.currentKey)
            put("positionMs", queue.positionMs)
            put("durationMs", queue.durationMs)
        }
    }.toString()

    companion object {
        fun decode(text: String): LibraryData {
            val data = Json.parseToJsonElement(text).jsonObject
            fun tracks(key: String) = data.objects(key).mapNotNull { value ->
                value.string("file")?.let { return@mapNotNull Track.local(File(it)) }
                val id = value.string("id")?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                Track.stored(
                    id, value.string("title").orEmpty(), value.string("artist").orEmpty(),
                    value.string("duration")?.toLongOrNull() ?: 0L, value.string("cover"),
                    album = value.string("album").orEmpty(), fee = value.string("fee")?.toIntOrNull(),
                    artistId = value.string("artistId")?.toLongOrNull() ?: 0,
                    albumId = value.string("albumId")?.toLongOrNull() ?: 0,
                )
            }.distinctBy { it.key }
            val rememberQueue = data.string("rememberQueue") != "false"
            val queue = if (rememberQueue) tracks("queue") else emptyList()
            val current = queue.firstOrNull { it.key == data.string("current") }
            return LibraryData(
                rememberQueue = rememberQueue,
                queue = current?.let {
                    val duration = data.string("durationMs")?.toLongOrNull()?.takeIf { it > 0 } ?: it.durationMs
                    val position = data.string("positionMs")?.toLongOrNull()?.takeIf { it in 0 until duration } ?: 0L
                    QueueSnapshot(queue, it.key, position, duration)
                },
                liked = tracks("liked"), recent = tracks("recent"), local = tracks("local"),
                searches = (data["searches"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
                dark = data.string("dark") != "false",
                palette = desktopPalettes.firstOrNull { it.name == data.string("palette") } ?: ColorSchemeKey.M3eOfficial,
                customSeed = data.string("customSeed")?.toLongOrNull()?.takeIf { it in 0xFF000000L..0xFFFFFFFFL }
                    ?: LibraryUiState().customSeedColor,
                variant = ColorEngine.Default.variants.firstOrNull { it.name == data.string("variant") }
                    ?: ColorEngine.Default.defaultVariant,
                player = (data["player"] as? JsonObject)?.let(PlayerPreferences::decode) ?: PlayerPreferences(),
                sidebarExpanded = data.string("sidebarExpanded") != "false",
                windowWidth = data.string("windowWidth")?.toIntOrNull()?.coerceAtLeast(500) ?: 1240,
                windowHeight = data.string("windowHeight")?.toIntOrNull()?.coerceAtLeast(450) ?: 816,
                maximized = data.string("maximized") == "true",
                qqLyrics = data.string("qqLyrics") == "true",
            )
        }
    }
}

// Serialize snapshots on one writer. No authentication state or stream addresses enter this file.
internal class LibraryStore(
    private val file: File,
    onFailure: () -> Unit,
) : AutoCloseable {
    var data by mutableStateOf(runCatching {
        if (file.exists()) LibraryData.decode(file.readText()) else LibraryData()
    }.getOrElse {
        onFailure()
        LibraryData()
    })
        private set
    private val writes = Channel<LibraryData>(Channel.CONFLATED)
    private val writer = CoroutineScope(Dispatchers.IO).launch {
        for (snapshot in writes) {
            try {
                file.parentFile.mkdirs()
                val temp = Files.createTempFile(file.parentFile.toPath(), "library-", ".tmp")
                try {
                    Files.writeString(temp, snapshot.encode())
                    Files.move(temp, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                } finally {
                    Files.deleteIfExists(temp)
                }
            } catch (_: Exception) {
                javax.swing.SwingUtilities.invokeLater(onFailure)
            }
        }
    }

    fun save(value: LibraryData) {
        data = value
        writes.trySend(value)
    }

    fun toggle(track: Track) {
        val remaining = data.liked.filterNot { it.key == track.key }
        save(data.copy(liked = if (remaining.size == data.liked.size) listOf(track) + remaining else remaining))
    }

    fun played(track: Track) {
        save(data.copy(recent = (listOf(track) + data.recent).distinctBy { it.key }.take(200)))
    }

    override fun close() {
        writes.close()
        runBlocking { writer.join() }
    }
}
