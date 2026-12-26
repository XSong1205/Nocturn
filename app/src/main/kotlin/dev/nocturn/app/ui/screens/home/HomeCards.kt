@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Toplist
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.HeroCard
import dev.nocturn.app.ui.components.MetaChip
import dev.nocturn.app.ui.components.centreOffsetOf
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.HomeUiState
import dev.nocturn.app.ui.util.formatCount

internal enum class HomeFeature { Daily, Radar, Roaming }

@Composable
internal fun HomeHeroRow(
    state: HomeUiState,
    onOpenDaily: () -> Unit,
    onPlayAllDaily: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onPlayPlaylist: (Long) -> Unit,
    onRoamingClick: () -> Unit,
    onAccountClick: () -> Unit,
    rowState: LazyListState = rememberLazyListState(),
    cardSize: DpSize = DpSize(172.dp, 232.dp),
    roamingSubtitle: String = "开发中",
    roamingCover: String? = null,
    onPlayRoaming: () -> Unit = onRoamingClick,
    onRadarUnavailable: () -> Unit = {},
    artwork: (@Composable (HomeFeature) -> Unit)? = null,
) {
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home-hero"),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberSnapFlingBehavior(rowState, SnapPosition.Start),
    ) {
        val daily = state.dailySongs
        when {
            daily.isNotEmpty() -> item(key = "daily") {
                HeroCard(
                    title = "每日推荐",
                    subtitle = "每天更新，共 ${daily.size} 首",
                    imageUrl = daily.first().cover,
                    seed = daily.first().id.hashCode(),
                    onClick = onOpenDaily,
                    onPlay = onPlayAllDaily,
                    placeholder = artwork?.let { draw -> { draw(HomeFeature.Daily) } },
                    placeholderTint = MaterialTheme.colorScheme.onPrimaryContainer,
                    parallax = { rowState.layoutInfo.centreOffsetOf("daily") },
                    modifier = Modifier.size(cardSize).testTag("home-hero-daily"),
                )
            }

            !state.isLoggedIn -> item(key = "login") {
                HeroCard(
                    title = "每日推荐",
                    subtitle = "登录后查看每日推荐",
                    imageUrl = null,
                    seed = 20_241,
                    onClick = onAccountClick,
                    placeholder = artwork?.let { draw -> { draw(HomeFeature.Daily) } },
                    placeholderTint = MaterialTheme.colorScheme.onPrimaryContainer,
                    parallax = { rowState.layoutInfo.centreOffsetOf("login") },
                    modifier = Modifier.size(cardSize).testTag("home-login-prompt"),
                )
            }

            else -> item(key = "daily-empty") {
                HeroCard(
                    title = "每日推荐",
                    subtitle = "今日推荐准备中",
                    imageUrl = null,
                    seed = 20_241,
                    onClick = onOpenDaily,
                    placeholder = artwork?.let { draw -> { draw(HomeFeature.Daily) } },
                    placeholderTint = MaterialTheme.colorScheme.onPrimaryContainer,
                    parallax = { rowState.layoutInfo.centreOffsetOf("daily-empty") },
                    modifier = Modifier.size(cardSize).testTag("home-hero-daily"),
                )
            }
        }

        val radar = state.radarPlaylist
        item(key = "radar") {
            HeroCard(
                title = radar?.name ?: "时光雷达",
                subtitle = radar?.description?.takeIf { it.isNotBlank() }
                    ?: if (state.isLoggedIn) "根据你的喜好推荐" else "登录后开启",
                imageUrl = if (state.isLoggedIn) radar?.coverUrl else null,
                seed = (radar?.id ?: 20_242L).hashCode(),
                onClick = {
                    if (state.isLoggedIn) {
                        if (radar != null) onPlaylistClick(radar.id) else onRadarUnavailable()
                    } else {
                        onAccountClick()
                    }
                },
                onPlay = if (state.isLoggedIn && radar != null) {
                    { onPlayPlaylist(radar.id) }
                } else null,
                placeholder = artwork?.let { draw -> { draw(HomeFeature.Radar) } },
                placeholderTint = MaterialTheme.colorScheme.onTertiaryContainer,
                parallax = { rowState.layoutInfo.centreOffsetOf("radar") },
                modifier = Modifier.size(cardSize).testTag("home-hero-radar"),
            )
        }

        item(key = "roaming") {
            HeroCard(
                title = "私人漫游",
                subtitle = roamingSubtitle,
                imageUrl = roamingCover,
                seed = 20_243,
                onClick = onRoamingClick,
                onPlay = onPlayRoaming,
                placeholder = artwork?.let { draw -> { draw(HomeFeature.Roaming) } },
                placeholderTint = MaterialTheme.colorScheme.onSecondaryContainer,
                parallax = { rowState.layoutInfo.centreOffsetOf("roaming") },
                modifier = Modifier.size(cardSize).testTag("home-hero-roaming"),
            )
        }
    }
}

/**
 * 官方榜单横向紧凑滑块行。
 */
@Composable
internal fun ChartsRow(
    charts: List<Toplist>,
    onChartClick: (Toplist) -> Unit,
    rowState: LazyListState = rememberLazyListState(),
    cardSize: DpSize = DpSize(172.dp, 232.dp),
    onPlayChart: ((Toplist) -> Unit)? = null,
) {
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home-charts-row"),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberSnapFlingBehavior(rowState, SnapPosition.Start),
    ) {
        items(items = charts, key = { "chart-${it.id}" }) { chart ->
            HeroCard(
                title = chart.name,
                subtitle = chart.updateFrequency?.takeIf { it.isNotBlank() }
                    ?: chart.description?.takeIf { it.isNotBlank() }
                    ?: "${chart.trackCount} 首歌曲",
                imageUrl = chart.coverUrl,
                seed = chart.id.hashCode(),
                onClick = { onChartClick(chart) },
                onPlay = onPlayChart?.let { play -> { play(chart) } },
                parallax = { rowState.layoutInfo.centreOffsetOf("chart-${chart.id}") },
                modifier = Modifier.size(cardSize).testTag("home-hero-chart-${chart.id}"),
            )
        }
    }
}

@Composable
internal fun PlaylistCarouselCard(
    playlist: PlaylistSummary,
    isFocal: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clip(MaterialTheme.shapes.large)
            .clickable {
                haptics.tap()
                onClick()
            },
    ) {
        val placeholderIcon = if (playlist.name.contains("喜欢") || playlist.name.contains("Favorite", ignoreCase = true)) {
            Icons.Rounded.Favorite
        } else {
            Icons.AutoMirrored.Rounded.QueueMusic
        }
        CoverArt(
            imageUrl = playlist.coverUrl,
            modifier = Modifier.fillMaxSize(),
            shape = MaterialTheme.shapes.large,
            seed = playlist.id.hashCode(),
            contentDescription = playlist.name,
            placeholderIcon = placeholderIcon,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.72f),
                    ),
                ),
        )
        if (isFocal && maxWidth > 132.dp) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp),
            ) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                MetaChip(
                    text = "${formatCount(playlist.playCount)} 次播放",
                    containerColor = Color.White.copy(alpha = 0.2f),
                    contentColor = Color.White,
                )
            }
        }
    }
}
