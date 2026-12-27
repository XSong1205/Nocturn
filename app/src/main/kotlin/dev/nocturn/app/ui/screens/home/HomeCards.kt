package dev.nocturn.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.HomeUiState

/** Fit the shortcuts to the space left by navigation, player panels and scaled text. */
@Composable
internal fun HomeHeroRow(
    state: HomeUiState,
    onOpenDaily: () -> Unit,
    onPlayAllDaily: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onPlayPlaylist: (Long) -> Unit,
    onRoamingClick: () -> Unit,
    onAccountClick: () -> Unit,
    onRadarUnavailable: () -> Unit,
    roamingSubtitle: String = "暂未开放",
    roamingCover: String? = null,
    onPlayRoaming: (() -> Unit)? = null,
) {
    val songs = state.dailySongs
    val signedOut = !state.isLoggedIn && songs.isEmpty()
    val radar = state.radarPlaylist.takeIf { state.isLoggedIn }
    val daily: @Composable (Modifier) -> Unit = { modifier ->
        HomeShortcut(
            title = "每日推荐",
            subtitle = when {
                songs.isNotEmpty() -> "每天更新 · ${songs.size} 首"
                signedOut -> "登录后查看每日推荐"
                else -> "今日推荐准备中"
            },
            imageUrl = songs.firstOrNull()?.cover,
            icon = Icons.Rounded.CalendarMonth,
            onOpen = if (signedOut) onAccountClick else onOpenDaily,
            onPlay = onPlayAllDaily.takeIf { songs.isNotEmpty() },
            modifier = modifier.testTag(if (signedOut) "home-login-prompt" else "home-hero-daily"),
            featured = true,
        )
    }
    val radarCard: @Composable (Modifier) -> Unit = { modifier ->
        HomeShortcut(
            title = radar?.name ?: "时光雷达",
            subtitle = when {
                !state.isLoggedIn -> "登录后开启"
                radar == null -> if (state.refreshing) "刷新中" else "点击刷新"
                radar.trackCount > 0 -> "${radar.trackCount} 首歌曲"
                else -> "为你精选"
            },
            imageUrl = radar?.coverUrl,
            icon = Icons.Rounded.Radar,
            onOpen = {
                when {
                    !state.isLoggedIn -> onAccountClick()
                    radar == null -> onRadarUnavailable()
                    else -> onPlaylistClick(radar.id)
                }
            },
            onPlay = radar?.let { { onPlayPlaylist(it.id) } },
            modifier = modifier.testTag("home-hero-radar"),
            enabled = !state.isLoggedIn || radar != null || !state.refreshing,
        )
    }
    val roaming: @Composable (Modifier) -> Unit = { modifier ->
        HomeShortcut(
            title = "私人漫游",
            subtitle = roamingSubtitle,
            imageUrl = roamingCover,
            icon = Icons.Rounded.Explore,
            onOpen = onRoamingClick,
            onPlay = onPlayRoaming,
            modifier = modifier.testTag("home-hero-roaming"),
        )
    }

    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("home-hero")) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val gap = Arrangement.spacedBy(8.dp)
        val pairShortcuts = maxWidth >= (if (onPlayRoaming == null) 320.dp else 352.dp) * scale
        val radarWeight = if (onPlayRoaming == null && radar != null) 1.3f else 1f
        if (maxWidth >= 640.dp * scale) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = gap) {
                daily(Modifier.weight(1.4f).fillMaxHeight())
                radarCard(Modifier.weight(1f).fillMaxHeight())
                roaming(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(verticalArrangement = gap) {
                daily(Modifier.fillMaxWidth())
                if (pairShortcuts) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = gap) {
                        radarCard(Modifier.weight(radarWeight).fillMaxHeight())
                        roaming(Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    radarCard(Modifier.fillMaxWidth())
                    roaming(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun HomeShortcut(
    title: String,
    subtitle: String,
    imageUrl: String?,
    icon: ImageVector,
    onOpen: () -> Unit,
    onPlay: (() -> Unit)?,
    modifier: Modifier,
    featured: Boolean = false,
    enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    val colors = MaterialTheme.colorScheme
    val largeCover = featured && LocalDensity.current.fontScale <= 1.5f
    Surface(
        onClick = {
            haptics.tap()
            onOpen()
        },
        enabled = enabled,
        modifier = modifier,
        shape = if (featured) MaterialTheme.shapes.large else MaterialTheme.shapes.medium,
        color = if (featured) colors.surfaceContainerHigh else colors.surfaceContainer,
        contentColor = colors.onSurface,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = if (featured) 88.dp else 68.dp)
                .padding(
                    start = if (largeCover) 16.dp else 12.dp,
                    end = if (!featured && onPlay != null) 4.dp else 12.dp,
                    top = 8.dp,
                    bottom = 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                imageUrl = imageUrl,
                shape = if (featured) MaterialTheme.shapes.small else CircleShape,
                modifier = Modifier.size(if (largeCover) 56.dp else 32.dp),
                placeholder = {
                    Box(
                        Modifier.fillMaxSize().background(if (featured) colors.primaryContainer else colors.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (featured) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            modifier = Modifier.size(if (largeCover) 28.dp else 20.dp),
                        )
                    }
                },
            )
            Spacer(Modifier.width(if (largeCover) 14.dp else 8.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = if (featured) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                )
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (onPlay != null) {
                IconButton(
                    onClick = {
                        haptics.confirm()
                        onPlay()
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "播放$title",
                        tint = if (featured) colors.onPrimary else colors.onSurfaceVariant,
                        modifier = if (featured) {
                            Modifier.size(36.dp).background(colors.primary, CircleShape).padding(6.dp)
                        } else {
                            Modifier.size(24.dp)
                        },
                    )
                }
            } else if (featured) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
            }
        }
    }
}
