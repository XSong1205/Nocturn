package dev.nocturn.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.HeroCard
import dev.nocturn.app.ui.components.SectionHeader
import dev.nocturn.app.ui.components.SongListDensity
import dev.nocturn.app.ui.screens.home.ChartsRow
import dev.nocturn.app.ui.screens.home.HomeHeroRow
import dev.nocturn.app.ui.screens.home.PlaylistCarouselCard
import kotlinx.coroutines.launch

@Composable
internal fun Home(ui: DesktopState) {
    val home = ui.home.value
    val state = home.state
    val songs = home.tracks
    val scroll = ui.lists.getValue(Destination.Home)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = if (maxWidth >= SongListDensity.pairThreshold * scale) 2 else 1
        val count = columns * 3
        var page by remember(songs, columns) { mutableIntStateOf(0) }
        val pages = (songs.size + count - 1) / count
        LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = 24.dp)) {
            if (ui.account.restoreError != null) item { RestoreNotice(ui.account) }
            if (ui.account.restoring || ui.home.loading || ui.loadingCard != null) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            if (ui.home.error != null) item { PageStatus(ui.home, "", ui::refresh) }
            item(key = "hero") {
                val daily = Playlist(DesktopState.DAILY, "每日推荐", home.daily.firstOrNull()?.cover, "每天更新")
                val radar = state.radarPlaylist?.target()
                val picks = Playlist(DesktopState.DISCOVERY, "私人漫游", songs.firstOrNull()?.cover, "歌曲推荐")
                Shelf(3, featured = true) { row, size ->
                    HomeHeroRow(
                        state = state, rowState = row, cardSize = size,
                        artwork = { FeatureArtwork(it) },
                        onOpenDaily = { ui.open(daily) }, onPlayAllDaily = { ui.playCard(daily) },
                        onPlaylistClick = { radar?.let(ui::open) }, onPlayPlaylist = { radar?.let(ui::playCard) },
                        onRadarUnavailable = { ui.notify("雷达歌单暂未更新，请稍后刷新") },
                        onRoamingClick = { ui.open(picks) }, onPlayRoaming = { ui.playCard(picks) },
                        roamingCover = picks.cover,
                        roamingSubtitle = if (state.isLoggedIn) "为你精选" else "探索推荐歌曲",
                        onAccountClick = ui.account::openLogin,
                    )
                }
            }
            if (songs.isNotEmpty()) {
                item(key = "grid-title") {
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp, end = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        SectionHeader(state.gridTitle, Modifier.weight(1f),
                            subtitle = if (state.personalizedSongs.isEmpty()) "近期热门" else null)
                        if (pages > 1) {
                            ActionIcon(Icons.Outlined.ChevronLeft, "上一组", page > 0) { page-- }
                            Text("${page + 1} / $pages", style = MaterialTheme.typography.labelMedium)
                            ActionIcon(Icons.Outlined.ChevronRight, "下一组", page < pages - 1) { page++ }
                        }
                    }
                }
                items(3) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        repeat(columns) { col ->
                            val track = songs.getOrNull(page * count + col * 3 + row)
                            if (track == null) Spacer(Modifier.weight(1f).height(64.dp))
                            else SongRow(ui, track, songs, Modifier.weight(1f))
                        }
                    }
                }
            } else if (ui.home.loaded && !state.hasContent && ui.home.error == null) {
                item { PageStatus(ui.home, "暂时没有内容", ui::refresh) }
            }
            val playlists = state.recommendedPlaylists
            if (playlists.isNotEmpty()) item(key = "playlists") {
                Section("歌单推荐")
                Shelf(playlists.size) { row, size ->
                    CardRow(row) {
                        items(playlists, key = { it.id }) { playlist ->
                            PlaylistCarouselCard(playlist, isFocal = true, onClick = { ui.open(playlist.target()) },
                                modifier = Modifier.size(size))
                        }
                    }
                }
            }
            if (state.charts.isNotEmpty()) item(key = "charts") {
                Section("官方榜单")
                Shelf(state.charts.size) { row, size ->
                    ChartsRow(state.charts, { ui.open(it.target()) }, row, size, onPlayChart = { ui.playCard(it.target()) })
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
internal fun Section(title: String) {
    SectionHeader(title, Modifier.padding(top = 20.dp, bottom = 12.dp))
}

@Composable
internal fun AlbumShelf(albums: List<Playlist>, ui: DesktopState) {
    Shelf(albums.size) { row, size ->
        CardRow(row) {
            items(albums, key = { it.id }) { album ->
                HeroCard(album.name, album.subtitle, album.cover, album.id.hashCode(), { ui.open(album) },
                    modifier = Modifier.size(size), onPlay = { ui.playCard(album) })
            }
        }
    }
}

@Composable
private fun CardRow(row: LazyListState, content: LazyListScope.() -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth(), state = row, contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

/** Reuse the mobile cards and fling behaviour, with keyboard-focusable mouse paging controls. */
@Composable
private fun Shelf(
    count: Int,
    featured: Boolean = false,
    content: @Composable (LazyListState, DpSize) -> Unit,
) {
    val row = rememberLazyListState()
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.65f)
        val slots = ((maxWidth.value - 20f) / (184f * scale)).toInt().coerceIn(1, count)
        val width = with(LocalDensity.current) {
            ((constraints.maxWidth - 16.dp.roundToPx() * 2 - 12.dp.roundToPx() * (slots - 1)) / slots)
                .toDp().coerceIn(172.dp * scale, if (featured) Dp.Infinity else 230.dp * scale)
        }
        val height = if (featured) (width * 1.22f).coerceAtMost(208.dp * scale) else width * 1.16f
        content(row, DpSize(width, height))
        if (row.canScrollBackward) FilledTonalIconButton(
            { scope.launch { row.animateScrollToItem((row.firstVisibleItemIndex - slots).coerceAtLeast(0)) } },
            Modifier.align(Alignment.CenterStart).size(48.dp),
        ) { Icon(Icons.Outlined.ChevronLeft, "向左浏览") }
        if (row.canScrollForward) FilledTonalIconButton(
            { scope.launch { row.animateScrollToItem(minOf(row.firstVisibleItemIndex + slots, count - 1)) } },
            Modifier.align(Alignment.CenterEnd).size(48.dp),
        ) { Icon(Icons.Outlined.ChevronRight, "向右浏览") }
    }
}
