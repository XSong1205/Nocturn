package dev.nocturn.app.playback

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi

/**
 * Pure translation between the playback domain model and Media3 media items.
 *
 * Nothing in this file touches a player or a controller, so URL sanitising, media id parsing and
 * queue index bookkeeping can be unit tested without starting [PlaybackService].
 */
internal object MediaItemMapping {
    /** MediaItem metadata key carrying the static per-song volume-balance gain in dB. */
    const val EXTRA_PLAYBACK_GAIN_DB = "dev.nocturn.app.playback.PLAYBACK_GAIN_DB"

    /** The playable subset of a requested queue plus the index playback should start at. */
    data class ResolvedQueue(
        val items: List<MediaItem>,
        val startIndex: Int,
        val skipped: Int,
    )

    /** Media3 media id for a domain song; [songIdOf] reverses it. */
    fun mediaIdFor(songId: Long): String = songId.toString()

    fun songIdOf(mediaId: String?): Long? =
        mediaId?.trim()?.toLongOrNull()?.takeIf { it > 0L }

    /** Reads the static balance gain carried by a queue item, or null when it has no metadata. */
    fun playbackGainDbOf(item: MediaItem?): Double? {
        val extras = item?.mediaMetadata?.extras ?: return null
        if (!extras.containsKey(EXTRA_PLAYBACK_GAIN_DB)) return null
        return extras.getDouble(EXTRA_PLAYBACK_GAIN_DB).takeIf { it.isFinite() }
    }

    /**
     * Sanitises a stream or artwork URL. Only HTTP(S) is usable; cleartext URLs are upgraded to
     * HTTPS so the app never relaxes its cleartext policy for media. Anything else is rejected.
     */
    fun normalizeUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank()) return null
        return when (uri.scheme?.lowercase()) {
            "https" -> uri.toString()
            "http" -> uri.buildUpon().scheme("https").build().toString()
            else -> null
        }
    }

    /**
     * Resolves the media source URI. Remote streams must be HTTP(S) and are upgraded to HTTPS;
     * an offline download may instead be referenced with a `file:` URI (private storage) or a
     * `content:` URI (document in the user-selected download folder).
     */
    fun normalizePlayableUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("file:", ignoreCase = true)) return trimmed
        if (trimmed.startsWith("content:", ignoreCase = true)) return trimmed
        return normalizeUrl(trimmed)
    }

    /** Builds a playable item, or returns null when the entry has no usable stream URL. */
    @OptIn(UnstableApi::class)
    fun buildMediaItem(song: PlayableSong): MediaItem? {
        val sourceUrl = normalizePlayableUrl(song.url) ?: return null
        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .apply {
                song.album?.takeIf { it.isNotBlank() }?.let { album -> setAlbumTitle(album) }
                normalizeUrl(song.coverUrl)?.let { cover -> setArtworkUri(Uri.parse(cover)) }
                if (song.durationMs > 0L) setDurationMs(song.durationMs)
                song.playbackGainDb?.takeIf { it.isFinite() }?.let { gain ->
                    setExtras(Bundle().apply { putDouble(EXTRA_PLAYBACK_GAIN_DB, gain) })
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(mediaIdFor(song.id))
            .setUri(sourceUrl)
            .apply {
                // Only remote streams get the renewal cache key; a local download must play as-is.
                song.streamRequest?.let { setCustomCacheKey(it.toDataSourceKey()) }
            }
            .setMediaMetadata(metadata)
            .build()
    }

    /**
     * Builds the playable subset of [songs] and remaps [startIndex] onto it.
     *
     * Entries without a usable stream URL are dropped. If the requested start entry is dropped,
     * the nearest playable entry after it is used, falling back to the first playable entry.
     */
    fun resolveQueue(songs: List<PlayableSong>, startIndex: Int): ResolvedQueue {
        if (songs.isEmpty()) return ResolvedQueue(emptyList(), -1, 0)
        val requested = startIndex.coerceIn(0, songs.lastIndex)
        val kept = ArrayList<Pair<Int, MediaItem>>(songs.size)
        songs.forEachIndexed { index, song ->
            buildMediaItem(song)?.let { item -> kept += index to item }
        }
        if (kept.isEmpty()) return ResolvedQueue(emptyList(), -1, songs.size)
        val exact = kept.indexOfFirst { it.first == requested }.takeIf { it >= 0 }
        val after = kept.indexOfFirst { it.first > requested }.takeIf { it >= 0 }
        return ResolvedQueue(
            items = kept.map { it.second },
            startIndex = exact ?: after ?: 0,
            skipped = songs.size - kept.size,
        )
    }
}
