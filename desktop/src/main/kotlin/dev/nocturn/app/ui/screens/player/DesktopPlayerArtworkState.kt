package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage

/**
 * JVM counterpart of the Android artwork hand-off used by the shared [NowPlayingLayout].
 *
 * The shared player composable keeps the previous cover on screen until the new bitmap is ready,
 * then fades and springs the two presentations. The Android implementation extracts a Material
 * You seed color from the bitmap with `android.graphics`; the desktop preview has its own blurred
 * backdrop and only needs the rendered bitmap, so it decodes the same resolved URL with Skia on an
 * IO dispatcher. Failed or missing covers fall back to the shared generated placeholder.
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
    var presentation by mutableStateOf<PlayerArtworkPresentation?>(null)
        internal set
    val scale = Animatable(1f)
    val alpha = Animatable(1f)
}

private const val DesktopArtworkExitScale = 0.88f
private const val DesktopArtworkEnterScale = 0.94f
private const val DesktopArtworkRevealMillis = 360

@Composable
internal fun rememberPlayerArtworkState(song: Song?): PlayerArtworkState {
    val fallbackSeed = MaterialTheme.colorScheme.primary
    val state = remember { PlayerArtworkState() }

    LaunchedEffect(song?.id, song?.cover) {
        val currentSong = song
        if (currentSong == null) {
            state.presentation = null
            state.scale.snapTo(1f)
            state.alpha.snapTo(1f)
            return@LaunchedEffect
        }
        val key = PlayerArtworkKey(currentSong.id, currentSong.cover)
        val current = state.presentation
        if (current != null && current.key == key) return@LaunchedEffect

        // Start fetching before the exit motion so cached or fast covers feel immediate.
        val loading = async { loadDesktopArtwork(currentSong.cover) }
        if (current != null) {
            coroutineScope {
                launch {
                    state.scale.animateTo(
                        targetValue = DesktopArtworkExitScale,
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                    )
                }
                launch {
                    state.alpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                    )
                }
            }
        }

        val image = loading.await()
        coroutineContext.ensureActive()
        state.presentation = PlayerArtworkPresentation(key, image, fallbackSeed)
        if (current != null) {
            state.scale.snapTo(DesktopArtworkEnterScale)
            state.alpha.snapTo(0f)
            coroutineScope {
                launch {
                    state.alpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(DesktopArtworkRevealMillis, easing = FastOutSlowInEasing),
                    )
                }
                launch {
                    state.scale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            }
        } else {
            state.scale.snapTo(1f)
            state.alpha.snapTo(1f)
        }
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
