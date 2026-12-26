package dev.nocturn.app.ui.screens.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.util.formatCount

@Composable
internal fun PlaylistHero(
    topInset: Dp,
    detail: PlaylistDetail,
    wide: Boolean,
    expanded: Boolean,
    onToggleDescription: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val titleStyle = MaterialTheme.typography.titleLarge.copy(
        fontSize = if (wide) 20.sp else 18.sp,
        lineHeight = if (wide) 27.sp else 24.sp,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("playlist-header")
            .padding(start = 20.dp, end = 20.dp, top = topInset + 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val playlistIcon = if (detail.name.contains("喜欢") || detail.name.contains("Favorite", ignoreCase = true)) {
                Icons.Rounded.Favorite
            } else {
                Icons.AutoMirrored.Rounded.QueueMusic
            }
            CoverArt(
                imageUrl = detail.coverUrl,
                modifier = Modifier.size(if (wide) 104.dp else 88.dp),
                shape = MaterialTheme.shapes.large,
                seed = detail.id.hashCode(),
                contentDescription = null,
                placeholderIcon = playlistIcon,
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail.name,
                    style = titleStyle,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!detail.creatorName.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = detail.creatorName,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${detail.trackCount} 首歌曲，${formatCount(detail.playCount)} 次播放",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                if (!detail.updateFrequency.isNullOrBlank()) {
                    Text(detail.updateFrequency, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
        val description = detail.description
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (description.length > 60) {
                TextButton(
                    onClick = onToggleDescription,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.testTag("playlist-description-toggle"),
                ) {
                    Text(
                        text = if (expanded) "收起" else "展开简介",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}
