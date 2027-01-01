package dev.nocturn.app.ui.screens.player

import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.toComposeImageBitmap
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.util.resolvedImageUrl
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage

/**
 * JVM counterpart of the Android artwork hand-off used by the shared [NowPlayingLayout].
 *
 * The swap conveyor ([TrackSwapLayers]) owns all track-change motion, so this state only loads
 * and commits presentations. The Android implementation extracts a Material You seed color
 * from the bitmap with `android.graphics`; the desktop preview has its own blurred backdrop and
 * only needs the rendered bitmap, so it decodes the same resolved URL with Skia on an IO
 * dispatcher. Failed or missing covers fall back to the shared generated placeholder.
 */
internal data class PlayerArtworkKey(
    val songId: Long,
    val cover: String?,
)

@Immutable
internal data class PlayerArtworkPresentation(
    val key: PlayerArtworkKey,
    val image: ImageBitmap?,
    val seed: Color,
)

@Stable
internal class PlayerArtworkState {
    /** The newest committed presentation: lyrics share and swap fallback. */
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
internal fun rememberPlayerArtworkState(song: Song?): PlayerArtworkState {
    val fallbackSeed = MaterialTheme.colorScheme.primary
    val state = remember { PlayerArtworkState() }

    LaunchedEffect(song?.id, song?.cover) {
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
        val image = loadDesktopArtwork(currentSong.cover)
        coroutineContext.ensureActive()
        state.commit(PlayerArtworkPresentation(key, image, fallbackSeed))
    }

    return state
}

private suspend fun loadDesktopArtwork(imageUrl: String?): ImageBitmap? {
    val resolved = resolvedImageUrl(imageUrl, widthPx = 480) ?: return null
    return withContext(Dispatchers.IO) {
        try {
            val bytes = URI(resolved).toURL().openStream().use { it.readBytes() }
            SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
