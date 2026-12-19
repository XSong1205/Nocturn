package dev.nocturn.app.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import dev.nocturn.app.R

/**
 * The 心动模式 glyph: an open heart with one inner and one outer four-point sparkle.
 *
 * Both extracted assets are lossless white-with-alpha bitmaps, so [Icon]'s Material tint recolors
 * the whole glyph in one pass. [compact] selects the native 48 px / 16 dp artwork for small inline
 * buttons; the regular 78 px / 26 dp artwork stays crisp at 18–28 dp.
 */
@Composable
fun HeartbeatModeIcon(
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    compact: Boolean = false,
) {
    Icon(
        painter = painterResource(
            id = if (compact) R.drawable.ic_heartbeat_mode_small else R.drawable.ic_heartbeat_mode,
        ),
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}
