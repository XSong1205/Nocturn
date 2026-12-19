package dev.nocturn.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
internal fun Home(ui: DesktopState) {
    val songs = ui.discovery.tracks
    val hero = listOf(
        Playlist(DesktopState.DAILY, "每日推荐", songs.getOrNull(1)?.cover,
            if (ui.music.profile == null) "登录后查看专属推荐" else "今天为你精选"),
        Playlist(DesktopState.NEW, "新歌速递", songs.firstOrNull()?.cover, "今日上新 · " + songs.size + " 首"),
    ) + ui.charts.take(4)
    val scroll = ui.lists.getValue(Destination.Home)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth >= dev.nocturn.app.ui.components.SongListDensity.pairThreshold * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)) 2 else 1
        val count = columns * 3
        var page by remember(songs, columns) { mutableIntStateOf(0) }
        val pages = (songs.size + count - 1) / count
        LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Shelf(1, hero, ui, featured = true)
                Row(Modifier.padding(start = 20.dp, top = 18.dp, end = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("新歌推荐", style = MaterialTheme.typography.titleLarge)
                        Text("为你精选的新歌", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (pages > 1) {
                        ActionIcon(Icons.Outlined.ChevronLeft, "上一组", page > 0) { page-- }
                        Text("${page + 1} / $pages", style = MaterialTheme.typography.labelMedium)
                        ActionIcon(Icons.Outlined.ChevronRight, "下一组", page < pages - 1) { page++ }
                    }
                }
            }
            if (songs.isEmpty()) item { PageStatus(ui.discovery, "暂无新歌", ui::reload) }
            else items(3) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(columns) { col ->
                        val track = songs.getOrNull(page * count + col * 3 + row)
                        if (track == null) Spacer(Modifier.weight(1f))
                        else SongRow(ui, track, songs, Modifier.weight(1f))
                    }
                }
            }
            if (ui.recommended.isNotEmpty()) item {
                Section("为你推荐")
                Shelf(2, ui.recommended, ui)
            }
            if (ui.charts.isNotEmpty()) item {
                Section("官方榜单")
                Shelf(3, ui.charts, ui)
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
internal fun Section(title: String) {
    Text(title, Modifier.padding(start = 20.dp, top = 20.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
}

@Composable
internal fun Shelf(section: Int, items: List<Playlist>, ui: DesktopState, featured: Boolean = false) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 12.dp
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.45f)
        val slots = ((maxWidth.value - 28) / (if (featured) 188 else 162) / scale).toInt()
            .coerceIn(2, items.size.coerceAtLeast(2))
        val width = with(androidx.compose.ui.platform.LocalDensity.current) {
            ((constraints.maxWidth - 20.dp.roundToPx() * 2 - gap.roundToPx() * (slots - 1)) / slots).toDp()
                .coerceIn(144.dp, 216.dp * scale)
        }
        val height = if (featured) width * 1.14f else width
        val colors = MaterialTheme.colorScheme
        LazyRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp), state = state,
            horizontalArrangement = Arrangement.spacedBy(gap)) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                val color = when ((index + section) % 3) {
                    0 -> colors.primaryContainer
                    1 -> colors.tertiaryContainer
                    else -> colors.secondaryContainer
                }
                Box(
                    Modifier.width(width).height(height).clip(MaterialTheme.shapes.medium)
                        .background(color).clickable(onClickLabel = "查看歌单") { ui.open(item) },
                ) {
                    Icon(Icons.Outlined.GraphicEq, null, Modifier.align(Alignment.Center).size(64.dp),
                        tint = colors.onSurface)
                    item.cover?.let { url ->
                        AsyncImage(url + if ('?' in url) "&param=480y480" else "?param=480y480",
                            null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                    }
                    val ink = dev.nocturn.app.ui.theme.NocturnLightColors.surfaceContainerLowest
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0.24f to Color.Transparent, 0.74f to colors.scrim.copy(0.64f), 1f to colors.scrim.copy(0.87f),
                    )))
                    Row(Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(start = 14.dp, end = 4.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = ink, maxLines = if (featured) 1 else 2,
                                style = if (featured) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                                overflow = TextOverflow.Ellipsis)
                            if (item.subtitle.isNotBlank()) Text(item.subtitle, color = ink.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        CompositionLocalProvider(LocalContentColor provides ink) {
                            if (ui.loadingCard == item.id) {
                                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(22.dp), color = ink, strokeWidth = 2.dp)
                                }
                            } else ActionIcon(Icons.Filled.PlayArrow, "播放 " + item.name) { ui.playCard(item) }
                        }
                    }
                }
            }
        }
        if (state.canScrollBackward) FilledTonalIconButton(
            { scope.launch { state.animateScrollToItem((state.firstVisibleItemIndex - slots).coerceAtLeast(0)) } },
            Modifier.align(Alignment.CenterStart).size(48.dp),
        ) { Icon(Icons.Outlined.ChevronLeft, "向左浏览") }
        if (state.canScrollForward) FilledTonalIconButton(
            { scope.launch { state.animateScrollToItem(minOf(state.firstVisibleItemIndex + slots, items.lastIndex)) } },
            Modifier.align(Alignment.CenterEnd).size(48.dp),
        ) { Icon(Icons.Outlined.ChevronRight, "向右浏览") }
    }
}

@Composable
internal fun MyLibrary(ui: DesktopState) {
    val data = ui.library.data
    val profile = ui.music.profile
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), state = ui.lists.getValue(Destination.Mine),
        contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(MaterialTheme.shapes.large)
                .background(colors.primaryContainer).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AccountCircle, null, Modifier.size(54.dp), tint = colors.onPrimaryContainer)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(profile?.nickname ?: "我的音乐", color = colors.onPrimaryContainer,
                            style = MaterialTheme.typography.headlineSmall)
                        Text(if (profile == null) "登录查看每日推荐和云端歌单" else if (ui.music.sessionSaved) "已登录网易云音乐" else "仅本次登录",
                            color = colors.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium)
                    }
                    FilledTonalButton({ if (profile == null) ui.login = true else ui.signOut() }) {
                        Text(if (profile == null) "扫码登录" else "退出登录")
                    }
                }
            }
        }
        items(listOf(Destination.Liked to data.liked, Destination.Recent to data.recent, Destination.Local to data.local)) {
            (destination, tracks) ->
            Surface(onClick = { ui.navigate(destination) },
                modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainerLow) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = MaterialTheme.shapes.small, color = colors.secondaryContainer) {
                        Icon(destination.icon, null, Modifier.padding(12.dp))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(destination.label, style = MaterialTheme.typography.titleMedium)
                        Text("本机 · " + tracks.size + " 首", style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.Outlined.ChevronRight, null)
                }
            }
        }
        if (profile != null) item {
            Section("我的歌单")
            if (ui.mine.isNotEmpty()) Shelf(4, ui.mine, ui)
            else TextButton(ui::reload, Modifier.padding(start = 12.dp)) { Text("刷新云端歌单") }
        }
        item {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("深色模式", Modifier.weight(1f))
                Switch(data.dark, { ui.library.save(data.copy(dark = it)) })
            }
        }
    }
}

@Composable
internal fun SearchSuggestions(ui: DesktopState) {
    val data = ui.library.data
    LazyColumn(Modifier.fillMaxSize()) {
        if (data.searches.isNotEmpty()) item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Section("搜索历史")
                TextButton({ ui.library.save(data.copy(searches = emptyList())) }) { Text("清空历史") }
            }
            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                data.searches.forEach { word -> SuggestionChip({ ui.search(word) }, { Text(word, maxLines = 1) }) }
            }
        }
        if (ui.hot.isNotEmpty()) {
            item { Section("热搜榜") }
            itemsIndexed(ui.hot) { i, word ->
                ListItem(
                    leadingContent = { Text((i + 1).toString(), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { ui.search(word) },
                ) { Text(word) }
            }
        } else if (data.searches.isEmpty()) item { Section("输入歌名或歌手，按回车搜索") }
    }
}
