package dev.nocturn.app.ui.screens.player

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.components.fetchCoverSeedColor
import dev.nocturn.app.ui.components.playerArtworkFallback
import dev.nocturn.app.ui.util.resolvedImageUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive

/** Identity of the cover request. A new track may reuse the same cover URL. */
internal data class PlayerArtworkKey(
    val songId: Long,
    val cover: String?,
)

/** The cover bitmap and its extracted backdrop color, committed as one presentation. */
@Immutable
internal data class PlayerArtworkPresentation(
    val key: PlayerArtworkKey,
    val image: ImageBitmap?,
    val seed: Color,
)

/**
 * Cover hand-off for the now-playing track unit. The swap conveyor ([TrackSwapLayers]) owns
 * all track-change motion, so this state only loads and commits presentations. Bitmap and
 * backdrop color always commit in the same frame, and a failed cover keeps the semantic
 * fallback color rather than borrowing color from an error payload.
 */
@Stable
internal class PlayerArtworkState {
    /** The newest committed presentation: backdrop seed, lyrics share and swap fallback. */
    var presentation by mutableStateOf<PlayerArtworkPresentation?>(null)
        internal set

    private val recent = mutableStateListOf<PlayerArtworkPresentation>()

    /** The committed cover of [song]; null while its bitmap is still loading. */
    fun presentationFor(song: Song): PlayerArtworkPresentation? =
        recent.firstOrNull { it.key == PlayerArtworkKey(song.id, song.cover) }

    internal fun commit(presentation: PlayerArtworkPresentation) {
        recent.removeAll { it.key == presentation.key }
        recent.add(0, presentation)
        while (recent.size > PlayerArtworkHistory) recent.removeAt(recent.lastIndex)
        this.presentation = presentation
    }

    internal fun clear() {
        recent.clear()
        presentation = null
    }
}

/** Departing swap layers keep rendering their own bitmap from this history until they fade. */
private const val PlayerArtworkHistory = 3

@Composable
internal fun rememberPlayerArtworkState(
    song: Song?,
    imageLoader: ImageLoader = LocalContext.current.imageLoader,
): PlayerArtworkState {
    val context = LocalContext.current
    val fallback = playerArtworkFallback(song)
    val state = remember { PlayerArtworkState() }

    LaunchedEffect(context, imageLoader, song?.id, song?.cover) {
        val currentSong = song
        if (currentSong == null) {
            state.clear()
            return@LaunchedEffect
        }
        val key = PlayerArtworkKey(currentSong.id, currentSong.cover)
        val current = state.presentation
        if (current != null && current.key == key) return@LaunchedEffect

        // Loading runs beside the swap motion, so cached and fast covers land within the
        // first frames of the track unit gliding in.
        val loaded = loadPlayerArtwork(context, imageLoader, currentSong.cover)
        coroutineContext.ensureActive()
        // The backdrop seed commits in the same frame as the cover. A failed cover keeps the
        // semantic fallback color rather than borrowing color from an error payload.
        val seed = loaded.seed?.takeIf { loaded.image != null } ?: fallback
        state.commit(PlayerArtworkPresentation(key, loaded.image, seed))
    }

    // Missing/failed covers use a theme-derived fallback. Keep it current when the theme changes.
    LaunchedEffect(fallback, song?.id, song?.cover, state.presentation?.key, state.presentation?.image) {
        val current = state.presentation
        val key = song?.let { PlayerArtworkKey(it.id, it.cover) }
        if (current != null && current.key == key && current.image == null && current.seed != fallback) {
            state.commit(current.copy(seed = fallback))
        }
    }

    return state
}

private data class LoadedPlayerArtwork(
    val image: ImageBitmap?,
    val seed: Color?,
)

private suspend fun loadPlayerArtwork(
    context: Context,
    imageLoader: ImageLoader,
    imageUrl: String?,
): LoadedPlayerArtwork = coroutineScope {
    if (resolvedImageUrl(imageUrl, widthPx = 480) == null) {
        return@coroutineScope LoadedPlayerArtwork(image = null, seed = null)
    }
    val imageRequest = async { fetchPlayerArtworkImage(context, imageLoader, imageUrl) }
    val seedRequest = async { fetchCoverSeedColor(context, imageLoader, imageUrl) }
    val image = imageRequest.await()
    val seed = if (image != null) seedRequest.await() else {
        seedRequest.cancel()
        null
    }
    LoadedPlayerArtwork(image, seed)
}

/** Loads the software bitmap at the size drawn by the Now Playing cover. */
internal suspend fun fetchPlayerArtworkImage(
    context: Context,
    imageLoader: ImageLoader,
    imageUrl: String?,
    cacheOnly: Boolean = false,
): ImageBitmap? {
    val resolved = resolvedImageUrl(imageUrl, widthPx = 480) ?: return null
    return try {
        val request = ImageRequest.Builder(context)
            .data(resolved)
            .size(480, 480)
            .allowHardware(false)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .apply { if (cacheOnly) networkCachePolicy(CachePolicy.DISABLED) }
            .build()
        val result = imageLoader.execute(request) as? SuccessResult ?: return null
        (result.image as? BitmapImage)?.bitmap?.asImageBitmap()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
