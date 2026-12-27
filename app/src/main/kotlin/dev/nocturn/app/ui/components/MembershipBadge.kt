package dev.nocturn.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nocturn.app.R
import dev.nocturn.app.data.model.MusicMembership

/**
 * NetEase Cloud Music membership badge (黑胶 VIP / 黑胶 SVIP) with Monet-aware tinting.
 *
 * The base vector drawables are tinted per layer with semantic `colorScheme` roles so dynamic
 * colours and light/dark schemes recolour the badge with guaranteed contrast. Both tiers share
 * the same height, corner family and tonal weight; pass the same [height] wherever they appear
 * together so sizing and visual weight stay identical.
 */
@Composable
fun NeteaseMembershipBadge(
    membership: MusicMembership,
    modifier: Modifier = Modifier,
    height: Dp = 20.dp,
    contentDescription: String? = null,
) {
    when (membership) {
        MusicMembership.Vip -> LayeredNeteaseBadge(
            containerRes = R.drawable.netease_vip,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            layers = listOf(
                R.drawable.netease_vip_glyph to MaterialTheme.colorScheme.onPrimaryContainer,
                R.drawable.netease_vip_dot to MaterialTheme.colorScheme.primary,
            ),
            contentDescription = contentDescription ?: "当前身份：黑胶 VIP",
            modifier = modifier.size(width = height * 1.8f, height = height),
        )
        MusicMembership.Svip -> LayeredNeteaseBadge(
            containerRes = R.drawable.netease_svip,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            layers = listOf(
                R.drawable.netease_svip_glyph to MaterialTheme.colorScheme.onTertiaryContainer,
            ),
            contentDescription = contentDescription ?: "当前身份：黑胶 SVIP",
            modifier = modifier.size(width = height * 2.25f, height = height),
        )
        MusicMembership.Free -> Unit
    }
}

@Composable
private fun LayeredNeteaseBadge(
    containerRes: Int,
    containerColor: Color,
    layers: List<Pair<Int, Color>>,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.semantics { this.contentDescription = contentDescription },
    ) {
        Icon(
            painter = painterResource(containerRes),
            contentDescription = null,
            tint = containerColor,
            modifier = Modifier.matchParentSize(),
        )
        layers.forEach { (res, color) ->
            Icon(
                painter = painterResource(res),
                contentDescription = null,
                tint = color,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}
