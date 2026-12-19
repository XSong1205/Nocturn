package dev.nocturn.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.theme.LocalIsDarkTheme
import dev.nocturn.app.ui.theme.derivePlayerBackgroundColor
import dev.nocturn.app.ui.theme.extractDominantSeedColor
import dev.nocturn.app.ui.util.artworkSeed
import dev.nocturn.app.ui.util.resolvedImageUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal val PlayerArtworkRevealEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
internal const val PlayerArtworkRevealDurationMillis = 360

/** Reads a small software bitmap; Coil's hardware bitmaps do not support getPixels. */
internal suspend fun fetchCoverSeedColor(
    context: Context,
    imageLoader: ImageLoader,
    imageUrl: String?,
): Color? {
    val resolved = resolvedImageUrl(imageUrl, widthPx = 128) ?: return null
    return try {
        val request = ImageRequest.Builder(context)
            .data(resolved)
            .size(128, 128)
            .allowHardware(false)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .build()
        val result = imageLoader.execute(request) as? SuccessResult ?: return null
        val bitmap = (result.image as? BitmapImage)?.bitmap ?: return null
        withContext(Dispatchers.Default) { extractDominantSeedColor(bitmap) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

/**
 * Keeps the previous artwork color while loading, then commits this song's color or fallback.
 * Identity is part of the key so missing/shared artwork cannot pin a previous song's background.
 */
@Composable
internal fun rememberPlayerArtworkSeed(
    song: Song?,
    fallback: Color = playerArtworkFallback(song),
    imageLoader: ImageLoader = LocalContext.current.imageLoader,
): State<Color> {
    val context = LocalContext.current
    val seed = remember(song == null) { mutableStateOf(Color.Unspecified) }
    LaunchedEffect(context, imageLoader, song?.id, song?.cover, fallback) {
        val extracted = fetchCoverSeedColor(context, imageLoader, song?.cover)
        // A cancelled/late request must never repaint the currently playing song.
        coroutineContext.ensureActive()
        seed.value = extracted ?: fallback
    }
    return seed
}

@Composable
internal fun playerArtworkFallback(song: Song?): Color {
    val colors = MaterialTheme.colorScheme
    return remember(song?.id, song?.name, song?.cover, colors) {
        val accents = listOf(colors.primary, colors.secondary, colors.tertiary)
        accents[Math.floorMod(artworkSeed(song?.id, song?.name, song?.cover), accents.size)]
    }
}

/** Start animating only after the first artwork or fallback color is available. */
@Composable
fun PlayerMonetBackdrop(
    seed: Color,
    modifier: Modifier = Modifier,
    dark: Boolean = LocalIsDarkTheme.current,
    engine: ColorEngine = ColorEngine.Default,
    variant: DynamicVariant = engine.defaultVariant,
) {
    if (seed == Color.Unspecified) {
        Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        return
    }
    PlayerArtworkBackground(
        seedColor = seed,
        modifier = modifier,
        dark = dark,
        engine = engine,
        variant = variant,
    )
}

@Composable
internal fun PlayerArtworkBackground(
    seedColor: Color,
    modifier: Modifier = Modifier,
    dark: Boolean = LocalIsDarkTheme.current,
    engine: ColorEngine,
    variant: DynamicVariant,
) {
    val target = remember(seedColor, dark, engine, variant) {
        derivePlayerBackgroundColor(seedColor, dark, engine, variant)
    }
    // Compose honors the system MotionDurationScale, including instant reduced-motion updates.
    // Shares the entering cover's fade timing so the new artwork and backdrop arrive together.
    val spec = tween<Color>(durationMillis = PlayerArtworkRevealDurationMillis, easing = PlayerArtworkRevealEasing)
    val background by animateColorAsState(target, spec, label = "player-monet-surface")
    Box(modifier = modifier.fillMaxSize().background(background))
}
