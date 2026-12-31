package dev.nocturn.app.ui.screens.playlist

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.MetaChip
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.util.formatCount

/**
 * Playlist header shared by Android and the desktop preview.
 *
 * M3 Expressive hierarchy: a framed tonal cover with a soft primary shadow, an explicit "歌单"
 * eyebrow, an emphasized headline (never shrunk to body-like sizes), creator identity, tabular
 * stats, metadata chips and a calm `surfaceContainerLow` description card with a full-width 48 dp
 * expand/collapse target.
 */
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
    val haptics = rememberHaptics()
    val likedPlaylist = detail.isLikedPlaylist
    val displayName = detail.displayName
    val kindLabel = detail.displayKind
    val radarPlaylist = kindLabel == "私人雷达"
    val coverSize = if (wide) 168.dp else 132.dp
    val coverShape = MaterialTheme.shapes.large
    val headerIcon: ImageVector = when {
        likedPlaylist -> Icons.Rounded.Favorite
        radarPlaylist -> Icons.Rounded.Radar
        else -> Icons.AutoMirrored.Rounded.QueueMusic
    }
    val placeholderIcon: ImageVector = headerIcon
    val placeholderContainer =
        if (likedPlaylist) colors.primaryContainer else colors.secondaryContainer
    val placeholderContent =
        if (likedPlaylist) colors.onPrimaryContainer else colors.onSecondaryContainer

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("playlist-header")
            .padding(start = 20.dp, end = 20.dp, top = topInset + 12.dp, bottom = 4.dp),
    ) {
      Column(
          modifier = Modifier.then(if (wide) Modifier.widthIn(max = 800.dp) else Modifier.fillMaxWidth()),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverArt(
                imageUrl = detail.coverUrl,
                modifier = Modifier
                    .size(coverSize)
                    .shadow(
                        elevation = 14.dp,
                        shape = coverShape,
                        clip = false,
                        ambientColor = colors.primary.copy(alpha = 0.24f),
                        spotColor = colors.primary.copy(alpha = 0.32f),
                    ),
                shape = coverShape,
                seed = detail.id.hashCode(),
                contentDescription = displayName,
                placeholder = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(placeholderContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = placeholderIcon,
                            contentDescription = null,
                            tint = placeholderContent,
                            modifier = Modifier.size(coverSize * 0.34f),
                        )
                    }
                },
            )
            Spacer(Modifier.width(if (wide) 24.dp else 20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = headerIcon,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = kindLabel,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = colors.primary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = displayName,
                    style = if (wide) {
                        MaterialTheme.typography.headlineMediumEmphasized
                    } else {
                        MaterialTheme.typography.headlineSmallEmphasized
                    },
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("playlist-title"),
                )
                if (!detail.creatorName.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!detail.creatorAvatarUrl.isNullOrBlank()) {
                            CoverArt(
                                imageUrl = detail.creatorAvatarUrl,
                                modifier = Modifier.size(22.dp),
                                shape = CircleShape,
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = detail.creatorName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "${formatCount(detail.playCount)} 次播放",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = "${detail.trackCount.coerceAtLeast(0)} 首",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        val metaTags = buildList {
            detail.updateFrequency?.takeIf { it.isNotBlank() }?.let(::add)
            detail.tags.mapNotNull { it.takeIf(String::isNotBlank) }.distinct().take(6).let(::addAll)
        }
        if (metaTags.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth().testTag("playlist-tags"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                metaTags.forEach { label ->
                    val isUpdate = label == detail.updateFrequency
                    MetaChip(
                        text = label,
                        containerColor = if (isUpdate) {
                            colors.secondaryContainer
                        } else {
                            colors.surfaceContainerHigh
                        },
                        contentColor = if (isUpdate) {
                            colors.onSecondaryContainer
                        } else {
                            colors.onSurfaceVariant
                        },
                    )
                }
            }
        }

        val description = detail.description
        if (!description.isNullOrBlank()) {
            var textOverflows by remember(description) { mutableStateOf(false) }
            val showToggle = textOverflows || expanded
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (showToggle) 2.dp else 12.dp),
                ) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { layout ->
                            val overflow = !expanded && layout.hasVisualOverflow
                            if (overflow != textOverflows) textOverflows = overflow
                        },
                        modifier = Modifier.testTag("playlist-description"),
                    )
                    if (showToggle) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    haptics.tap()
                                    onToggleDescription()
                                }
                                .testTag("playlist-description-toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (expanded) "收起简介" else "展开简介",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = colors.primary,
                            )
                            Spacer(Modifier.weight(1f))
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
      }
    }
}
