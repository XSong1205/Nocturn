package dev.nocturn.app.ui.screens.player

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import dev.nocturn.app.ui.components.PlayerArtworkRevealDurationMillis
import dev.nocturn.app.ui.components.PlayerArtworkRevealEasing
import dev.nocturn.app.ui.components.fetchCoverSeedColor
import dev.nocturn.app.ui.components.playerArtworkFallback
import dev.nocturn.app.ui.util.resolvedImageUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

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
 * Drives the Now Playing artwork hand-off. The old presentation stays in composition until its
 * exit motion has finished and the next image and color are both ready, so no generated
 * placeholder can flash between tracks.
 */
@Stable
internal class PlayerArtworkState {
    var presentation by mutableStateOf<PlayerArtworkPresentation?>(null)
        internal set
    val scale = Animatable(1f)
    val alpha = Animatable(1f)
}

private const val PlayerArtworkExitScale = 0.88f
private const val PlayerArtworkEnterScale = 0.94f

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
            state.presentation = null
            state.scale.snapTo(1f)
            state.alpha.snapTo(1f)
            return@LaunchedEffect
        }
        val key = PlayerArtworkKey(currentSong.id, currentSong.cover)
        val current = state.presentation
        if (current != null && current.key == key) return@LaunchedEffect

        // Loading starts beside the exit motion so cached and fast covers feel immediate.
        val loading = async { loadPlayerArtwork(context, imageLoader, currentSong.cover) }
        if (current != null) {
            coroutineScope {
                launch {
                    state.scale.animateTo(
                        targetValue = PlayerArtworkExitScale,
                        animationSpec = tween(260, easing = PlayerArtworkRevealEasing),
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

        val loaded = loading.await()
        coroutineContext.ensureActive()
        // The backdrop seed commits in the same frame as the cover. A failed cover keeps the
        // semantic fallback color rather than borrowing color from an error payload.
        val seed = loaded.seed?.takeIf { loaded.image != null } ?: fallback
        state.presentation = PlayerArtworkPresentation(key, loaded.image, seed)

        if (current != null) {
            // Exit has already brought alpha to zero; fade the next artwork in from there.
            state.scale.snapTo(PlayerArtworkEnterScale)
            state.alpha.snapTo(0f)
            coroutineScope {
                launch {
                    state.alpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(PlayerArtworkRevealDurationMillis, easing = PlayerArtworkRevealEasing),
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
            // First presentation is already cached or has no remote image; show it directly.
            state.scale.snapTo(1f)
            state.alpha.snapTo(1f)
        }
    }

    // Missing/failed covers use a theme-derived fallback. Keep it current when the theme changes.
    LaunchedEffect(fallback, song?.id, song?.cover, state.presentation?.key, state.presentation?.image) {
        val current = state.presentation
        val key = song?.let { PlayerArtworkKey(it.id, it.cover) }
        if (current != null && current.key == key && current.image == null && current.seed != fallback) {
            state.presentation = current.copy(seed = fallback)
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
