package dev.nocturn.desktop

import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.SharedMusicRepository
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.AlbumSummary
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.ArtistSummary
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.Toplist
import dev.nocturn.app.data.toPlayerLyrics
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.LocalApiClient
import dev.nocturn.localapi.client.LyricParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI

/** Local files keep their path for playback. Remote tracks retain Android's full song metadata. */
internal data class Track(val song: Song, val file: File? = null) {
    val id = song.id.takeIf { file == null }
    val key = file?.absolutePath ?: song.id.toString()
    val title get() = song.name
    val artist get() = song.artistText
    val durationMs get() = song.durationMs
    val cover get() = song.cover
    val album get() = song.album?.name.orEmpty()
    val fee get() = song.fee

    companion object {
        fun local(file: File): Track {
            val artist = ArtistRef(0L, "本地音乐 · " + file.extension.uppercase())
            val id = -(file.absolutePath.hashCode().toLong() and 0xffffffffL) - 1L
            return Track(Song(id, file.nameWithoutExtension, listOf(artist), null, 0L), file)
        }

        fun online(song: Song): Track {
            require(song.id > 0)
            val cover = mediaUri(song.cover)?.toString()
            return Track(song.copy(coverUrl = cover, album = song.album?.copy(coverUrl = cover)))
        }

        /** Previous library.json files store a display string for the artists. */
        fun stored(
            id: Long, title: String, artist: String, durationMs: Long = 0, cover: String? = null,
            album: String = "", fee: Int? = null, artistId: Long = 0, albumId: Long = 0,
        ) = online(
            Song(id, title, listOf(ArtistRef(artistId, artist)),
                album.takeIf(String::isNotBlank)?.let { AlbumRef(albumId, it, cover) },
                durationMs, fee, cover),
        )
    }
}

// Only files explicitly chosen by the listener can enter the local playback path.
internal fun mediaUri(value: String?): URI? {
    val url = value?.trim()?.let { if (it.startsWith("http://")) "https://" + it.removePrefix("http://") else it }
    return url?.let { runCatching { URI(it) }.getOrNull() }
        ?.takeIf { it.scheme == "https" && it.host != null && it.userInfo == null }
}

internal class AudioSource(val uri: URI, val trial: Boolean = false)

internal enum class CollectionType { Playlist, Album, Artist }

/** A display target in a desktop shelf or search result. */
internal data class Playlist(
    val id: Long,
    val name: String,
    val cover: String?,
    val subtitle: String = "",
    val type: CollectionType = CollectionType.Playlist,
)

internal fun PlaylistSummary.target() = Playlist(
    id, name, mediaUri(coverUrl)?.toString(),
    updateFrequency ?: listOfNotNull(trackCount.takeIf { it > 0 }?.let { "$it 首" }, creatorName).joinToString(" · "),
)

internal fun Toplist.target() = Playlist(id, name, mediaUri(coverUrl)?.toString(), updateFrequency.orEmpty())
internal fun AlbumSummary.target() = Playlist(id, name, mediaUri(coverUrl)?.toString(), artistText, CollectionType.Album)
internal fun ArtistSummary.target() = Playlist(
    id, name, mediaUri(avatarUrl)?.toString(),
    if (songCount > 0) "$songCount 首歌曲" else "热门歌曲", CollectionType.Artist,
)

/** All network operations are shared. Only the file system and JavaFX need desktop adapters. */
internal class Music(
    private val sessions: WindowsSessionStore,
    qqLyricFallbackEnabled: () -> Boolean = { false },
    start: suspend () -> LocalApiClient,
) : MusicRepository by SharedMusicRepository(sessions, start, qqLyricFallbackEnabled, homeSongLimit = 24) {
    val sessionSaved get() = sessions.saved
    var rememberLogin: Boolean
        get() = sessions.rememberLogin
        set(value) { sessions.rememberLogin = value }

    /** Song detail responses can be unordered or skip unavailable tracks. */
    suspend fun tracksInOrder(ids: List<Long>): List<Track> {
        if (ids.isEmpty()) return emptyList()
        val byId = songDetails(ids).associateBy { it.id }
        return ids.mapNotNull { byId[it]?.let(Track::online) }
    }

    suspend fun source(track: Track, quality: AudioQuality = AudioQuality.Standard): AudioSource? {
        track.file?.let { return AudioSource(it.toURI()) }
        val id = requireNotNull(track.id)
        val stream = streamCandidates(listOf(id), quality, null, false)[id] ?: return null
        return mediaUri(stream.url)?.let { AudioSource(it, stream.trial) }
    }

    suspend fun lyrics(track: Track): Lyrics {
        val file = track.file ?: return lyrics(requireNotNull(track.id))
        return withContext(Dispatchers.IO) {
            val lrc = file.resolveSibling(file.nameWithoutExtension + ".lrc")
            if (lrc.isFile && lrc.length() <= 2_000_000) {
                LyricParser.parseLrc(lrc.readText()).toPlayerLyrics()
            } else Lyrics.EMPTY
        }
    }
}
