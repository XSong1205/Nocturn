package dev.nocturn.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.hapticfeedback.HapticFeedback
import coil3.compose.AsyncImage

internal class DesktopHaptics(private val feedback: HapticFeedback) {
    fun tap() = feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
    fun step() = feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
    fun confirm() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)
    fun toggle(enabled: Boolean) = feedback.performHapticFeedback(
        if (enabled) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
    )
}

@Composable
internal fun rememberHaptics(): DesktopHaptics {
    val feedback = LocalHapticFeedback.current
    return androidx.compose.runtime.remember(feedback) { DesktopHaptics(feedback) }
}

@Composable
internal fun CoverArt(imageUrl: String?, modifier: Modifier, shape: Shape, seed: Int, contentDescription: String?) {
    Box(modifier.clip(shape)) {
        GeneratedCover(seed = seed, modifier = Modifier.matchParentSize())
        if (imageUrl != null) AsyncImage(
            imageUrl + (if ('?' in imageUrl) "&" else "?") + "param=960y960",
            contentDescription, Modifier.matchParentSize(), contentScale = ContentScale.Crop,
        )
    }
}

/**
 * Same neutral placeholder as the Android app: page surface with one muted music note, so missing
 * artwork blends into the desktop list or hero instead of introducing a seeded tonal tile.
 */
@Composable
internal fun GeneratedCover(
    @Suppress("UNUSED_PARAMETER") seed: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier.background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.38f),
            modifier = Modifier.fillMaxSize(0.48f),
        )
    }
}

@Composable
internal fun LikeButton(liked: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    IconToggleButton(liked, { onToggle() }, modifier) {
        Icon(if (liked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
            if (liked) "取消喜欢" else "喜欢")
    }
}
