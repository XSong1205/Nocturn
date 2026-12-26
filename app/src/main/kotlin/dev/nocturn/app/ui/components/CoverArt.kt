package dev.nocturn.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import coil3.compose.LocalPlatformContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.nocturn.app.ui.util.artworkSeed
import dev.nocturn.app.ui.util.resolvedImageUrl

/**
 * Cover artwork that always renders something calm: the unified placeholder from [GeneratedCover]
 * sits on the page background first, then the remote image fades in above it once loaded. Missing
 * or slow artwork therefore reads as part of the surrounding surface instead of a coloured tile.
 */
@Composable
fun CoverArt(
    imageUrl: String?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    // Kept so existing call sites can keep pinning identity; the unified placeholder is neutral
    // and intentionally no longer varies with the seed.
    @Suppress("UNUSED_PARAMETER")
    seed: Int = artworkSeed(imageUrl),
    contentDescription: String? = null,
    placeholderIcon: ImageVector? = null,
    placeholder: (@Composable () -> Unit)? = null,
) {
    val context = LocalPlatformContext.current
    val resolved = remember(imageUrl) { resolvedImageUrl(imageUrl, widthPx = 480) }
    val request = remember(resolved, context) {
        resolved?.let {
            ImageRequest.Builder(context).data(it).crossfade(220).build()
        }
    }
    val fallbackIcon = placeholderIcon ?: when (shape) {
        CircleShape -> Icons.Rounded.Person
        else -> Icons.Rounded.MusicNote
    }
    Box(
        modifier = modifier
            .clip(shape)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            },
    ) {
        if (placeholder != null) placeholder()
        else GeneratedCover(seed = seed, modifier = Modifier.fillMaxSize(), icon = fallbackIcon)
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * The one placeholder cover used wherever artwork is missing, loading or failed to load.
 *
 * It stays on the page background ([MaterialTheme.colorScheme.surface], the colour painted by
 * [NocturnBackdrop]) with a single muted icon, so an empty cover blends into its list or hero
 * instead of adding a stray tonal block. [icon] only carries the semantic glyph for contexts that
 * pass one (heart, person, album); everything else falls back to the same music note. The [seed]
 * parameter is kept for source compatibility and deliberately has no effect on the artwork.
 */
@Composable
fun GeneratedCover(
    @Suppress("UNUSED_PARAMETER")
    seed: Int,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = MaterialTheme.colorScheme
    val displayIcon = icon ?: Icons.Rounded.MusicNote

    Box(
        modifier = modifier
            .background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = displayIcon,
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.38f),
            modifier = Modifier
                .fillMaxSize(0.48f)
                .aspectRatio(1f),
        )
    }
}
