package dev.nocturn.desktop

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.util.formatDuration
import dev.nocturn.app.ui.components.SongListDensity as Density
import dev.nocturn.app.ui.components.SongRow as SharedSongRow
import dev.nocturn.app.ui.components.songListItems
import dev.nocturn.app.ui.screens.playlist.PlaylistHero
import dev.nocturn.app.ui.state.SearchTab
import dev.nocturn.app.ui.theme.NocturnText
import kotlinx.coroutines.launch

@Composable
internal fun PageStatus(page: ContentPage<*>?, empty: String, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            page?.loading == true -> CircularProgressIndicator()
            page?.error != null -> {
                Text(page.error.orEmpty())
                TextButton(retry) { Text("重试") }
            }
            else -> Text(empty, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun PageFooter(page: ContentPage<*>?, more: Boolean, loadMore: () -> Unit) {
    if (!more && page?.loading != true && page?.error == null) return
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        when {
            page?.loading == true -> CircularProgressIndicator(Modifier.size(32.dp))
            page?.error != null -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(page.error.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(page::retry) { Text("重试") }
                }
            }
            more -> TextButton(loadMore) { Text("加载更多") }
        }
    }
}

@Composable
internal fun TrackList(ui: DesktopState) {
    val detail = ui.detail
    val section = ui.selected
    val searching = section == Destination.Search && detail == null
    val page = when {
        detail != null -> detail
        searching -> ui.search.page
        ui.cloud && section == Destination.Liked -> if (ui.account.favorites.loading ||
            ui.account.favorites.error != null) ui.account.favorites else ui.account.liked
        ui.cloud -> ui.account.recent
        else -> null
    }
    val list = ui.tracks
    val scroll = ui.scroll
    val query = ui.filter.trim()
    val tracks = remember(list, query) {
        if (query.isBlank()) list else list.filter {
            it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)
        }
    }
    val more = when {
        detail != null -> detail.value.remainingIds.isNotEmpty()
        searching -> ui.search.page.value.nextOffset != null
        ui.cloud && section == Destination.Liked -> ui.account.hasMoreLiked
        else -> false
    }
    fun loadMore() {
        when {
            detail != null -> ui.loadDetail(more)
            searching -> ui.search.load(more)
            ui.cloud && section == Destination.Liked -> ui.account.loadLiked(more)
            else -> ui.refresh()
        }
    }
    if (detail == null && ui.account.profile != null && (section == Destination.Liked || section == Destination.Recent)) {
        PrimaryTabRow(selectedTabIndex = if (ui.cloud) 0 else 1) {
            Tab(selected = ui.cloud, onClick = { ui.showLocal(false) }, text = { Text("云端") })
            Tab(selected = !ui.cloud, onClick = { ui.showLocal(true) }, text = { Text("本机") })
        }
    }
    val info = detail?.info
    if (section == Destination.Local || list.isNotEmpty() || searching || info != null) {
        ListActions(ui, tracks, list.isNotEmpty(), searching)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth >= Density.pairThreshold * LocalDensity.current.fontScale.coerceAtLeast(1f)) 2 else 1
        val wide = maxWidth >= 600.dp
        val queue = section == Destination.Queue && detail == null
        val duration = queue && maxWidth >= 440.dp && (columns == 1 || maxWidth >= 930.dp)
        LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = 16.dp)) {
            if (detail != null && info != null && query.isBlank()) item(key = "playlist-header") {
                PlaylistHero(
                    topInset = 0.dp, detail = info, wide = wide,
                    expanded = detail.descriptionExpanded,
                    onToggleDescription = { detail.descriptionExpanded = !detail.descriptionExpanded },
                )
            }
            val albums = detail?.value?.albums.orEmpty()
            if (albums.isNotEmpty()) item {
                Section("专辑")
                AlbumShelf(albums, ui)
                Section("热门歌曲")
            }
            if (tracks.isEmpty()) item {
                val empty = when {
                    query.isNotEmpty() -> "没有匹配的歌曲"
                    detail != null -> "暂无歌曲"
                    section == Destination.Liked -> "在歌曲的更多菜单中选择喜欢，即可收藏到这里"
                    section == Destination.Recent -> "播放过的歌曲会显示在这里"
                    section == Destination.Local -> "拖入或打开 MP3、WAV、M4A 文件，同名 LRC 歌词会自动载入"
                    section == Destination.Queue -> "播放队列为空"
                    else -> "没有找到歌曲"
                }
                PageStatus(page, empty) { if (page?.error != null) page.retry() else loadMore() }
            }
            songListItems(tracks, columns, Track::key) { track, index, modifier ->
                SongRow(ui, track, tracks, modifier, index + 1, duration, queue)
            }
            if (tracks.isNotEmpty() || (more && page?.loading != true && page?.error == null)) {
                item { PageFooter(page, more, ::loadMore) }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun ListActions(ui: DesktopState, tracks: List<Track>, hasItems: Boolean, searching: Boolean) {
    val local = ui.selected == Destination.Local && ui.detail == null
    val playlist = ui.detail?.info
    val focus = remember { FocusRequester() }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (playlist != null) 12.dp else 6.dp)) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxWidth < (if (playlist != null) 640.dp else 520.dp) * scale
        val narrowSearch = hasItems && !searching && maxWidth < (if (playlist != null) 440.dp else 280.dp) * scale
        val showSearch = narrowSearch && (ui.filterFocus > 0 || ui.editing || ui.filter.isNotEmpty())
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!showSearch) {
                if (playlist != null) ActionIcon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") { ui.back() }
                if (local && compact && hasItems) {
                    ActionIcon(Icons.Outlined.FolderOpen, "打开音乐  Ctrl+O") { ui.openFiles() }
                } else if (local) Button({ ui.openFiles() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("打开音乐") }
                if (hasItems) {
                    val play = { if (tracks.isNotEmpty()) ui.playSelection(tracks.first(), tracks) }
                    val label = when {
                        searching && ui.search.page.value.nextOffset != null -> "播放已加载"
                        ui.filter.isNotBlank() -> "播放筛选结果"
                        else -> "播放全部"
                    }
                    if (compact) ActionIcon(Icons.Outlined.PlayArrow, label, tracks.isNotEmpty(), play)
                    else FilledTonalButton(play, enabled = tracks.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(label)
                    }
                }
                if (playlist != null && playlist.canSubscribe) {
                    val label = if (playlist.subscribed) "取消收藏歌单" else "收藏歌单"
                    val icon = if (playlist.subscribed) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder
                    val enabled = !ui.account.isSubscribing(playlist.id) && ui.detail?.loading == false
                    if (compact) ActionIcon(icon, label, enabled, ui::toggleSubscription)
                    else OutlinedButton(ui::toggleSubscription, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(icon, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (playlist.subscribed) "已收藏" else "收藏")
                    }
                }
                if (playlist != null && !compact) Spacer(Modifier.weight(0.4f))
            }
            if (searching) {
                Text("“${ui.search.submitted}” · ${tracks.size} 首", maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (narrowSearch && !showSearch) {
                Spacer(Modifier.weight(1f))
                ActionIcon(Icons.Outlined.Search, "列表内搜索  Ctrl+L") { ui.requestFilter() }
            } else if (hasItems) {
                val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
                if (showSearch) ActionIcon(Icons.AutoMirrored.Outlined.ArrowBack, "退出列表内搜索") {
                    ui.filter = ""
                    focusManager.clearFocus()
                }
                OutlinedTextField(
                    ui.filter, { ui.filter = it }, singleLine = true,
                    modifier = Modifier.weight(1f).widthIn(max = 360.dp).focusRequester(focus).editing(ui),
                    label = { Text("列表内搜索", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    shape = MaterialTheme.shapes.medium,
                    trailingIcon = {
                        if (ui.filter.isNotEmpty()) ActionIcon(Icons.Outlined.Close, "清除筛选") { ui.filter = "" }
                    },
                )
                LaunchedEffect(ui.filterFocus) {
                    if (ui.filterFocus > 0) {
                        focus.requestFocus()
                        ui.consumeFilterFocus()
                    }
                }
            } else Spacer(Modifier.weight(1f))
            if (playlist != null && !showSearch) {
                ActionIcon(Icons.Outlined.Refresh, "刷新歌单  F5",
                    ui.detail?.loading == false && !ui.account.isSubscribing(playlist.id), ui::refresh)
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun SongRow(
    ui: DesktopState, track: Track, tracks: List<Track>, modifier: Modifier,
    index: Int? = null, duration: Boolean = false, queue: Boolean = false,
) {
    val player = ui.player
    val current = player.current?.key == track.key
    val playing = current && player.playing
    var menuOpen by remember(track.key) { mutableStateOf(false) }
    val compact = LocalDensity.current.fontScale > 1.4f
    fun play() {
        when {
            current -> player.toggle()
            queue -> player.play(track, player.queue)
            else -> ui.playSelection(track, tracks)
        }
    }
    val target = modifier.semantics { selected = current }
            .onPointerEvent(PointerEventType.Press) { event ->
                if (event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    menuOpen = true
                }
            }
    if (index == null) {
        Box(target) {
            dev.nocturn.app.ui.components.SongTile(
                song = track.song, playing = playing, onClick = ::play, onMoreClick = { menuOpen = true },
            )
            Box(Modifier.align(Alignment.CenterEnd)) {
                SongMenu(ui, track, menuOpen, { menuOpen = it }) {}
            }
        }
        return
    }
    SharedSongRow(
        song = track.song, index = index.takeUnless { compact }, isPlaying = current, onClick = ::play,
        modifier = target,
        trailing = {
            if (duration && track.durationMs > 0 && !compact) {
                Text(formatDuration(track.durationMs), Modifier.padding(horizontal = Density.durationGap),
                    style = NocturnText.numeric, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (queue) ActionIcon(Icons.Outlined.Close, "从队列移除") { player.remove(track) }
            SongMenu(ui, track, menuOpen, { menuOpen = it }) {
                ActionIcon(Icons.Outlined.MoreHoriz, "更多 · " + track.title) { menuOpen = true }
            }
        },
    )
}

@Composable
internal fun SongMenu(
    ui: DesktopState, track: Track, open: Boolean, onOpenChange: (Boolean) -> Unit, anchor: @Composable () -> Unit,
) {
    var info by remember(track.key) { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    Box {
        anchor()
        DropdownMenu(open, { onOpenChange(false) }) {
            val cloud = ui.account.profile != null && track.id != null
            if (cloud) {
                DropdownMenuItem(
                    text = { Text(if (ui.liked(track)) "取消云端喜欢" else "加入云端喜欢") },
                    leadingIcon = { Icon(if (ui.liked(track)) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, null) },
                    onClick = { onOpenChange(false); ui.like(track) },
                )
                DropdownMenuItem({ Text("添加到歌单") }, { onOpenChange(false); ui.addTrack = track })
            }
            DropdownMenuItem({ Text(if (ui.likedLocally(track)) "从本机喜欢移除" else "加入本机喜欢") }, {
                onOpenChange(false)
                ui.toggleLocal(track)
            })
            if (ui.player.current?.key == track.key) {
                DropdownMenuItem(
                    text = { Text("倍速与定时停止") },
                    leadingIcon = { Icon(Icons.Outlined.Speed, null) },
                    onClick = { onOpenChange(false); settings = true },
                )
            } else {
                DropdownMenuItem({ Text("下一首播放") }, { onOpenChange(false); ui.player.enqueue(track, true) })
                DropdownMenuItem({ Text("加入播放队列") }, { onOpenChange(false); ui.player.enqueue(track) })
            }
            if (track.id != null) {
                val artist = track.song.artists.firstOrNull()
                if (artist != null) DropdownMenuItem({ Text("查看歌手 · " + artist.name.substringBefore(" / ")) }, {
                    onOpenChange(false)
                    val name = artist.name.substringBefore(" / ")
                    if (artist.id > 0) ui.open(Playlist(artist.id, name, null, "热门歌曲", CollectionType.Artist))
                    else ui.search(name, SearchTab.Artists)
                })
                track.song.album?.let { album ->
                    DropdownMenuItem({ Text("查看专辑") }, {
                        onOpenChange(false)
                        if (album.id > 0) ui.open(Playlist(album.id, album.name, track.cover, track.artist, CollectionType.Album))
                        else ui.search(album.name, SearchTab.Albums)
                    })
                }
            }
            if (ui.selected == Destination.Local && !ui.queueOpen && !ui.fullPlayer && track.file != null) {
                DropdownMenuItem({ Text("从本机列表移除") }, {
                    onOpenChange(false)
                    val data = ui.library.data
                    ui.library.save(data.copy(local = data.local.filterNot { it.key == track.key }))
                    ui.notify("已从列表移除，原文件已保留")
                })
            }
            DropdownMenuItem({ Text("歌曲信息") }, { onOpenChange(false); info = true })
        }
    }
    if (settings) PlaybackOptions(ui.player) { settings = false }
    if (info) AlertDialog(
        onDismissRequest = { info = false }, title = { Text(track.title) },
        text = { Text(listOfNotNull(track.artist, track.album.takeIf(String::isNotBlank),
            track.durationMs.takeIf { it > 0 }?.let(::formatDuration), track.file?.absolutePath,
            track.id?.let { "网易云音乐 · $it" }).joinToString("\n")) },
        confirmButton = { TextButton({ info = false }) { Text("关闭") } },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun QueueOverlay(ui: DesktopState) {
    val queue = ui.player.queue
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    AnimatedVisibility(ui.queueOpen, enter = fadeIn(effects), exit = fadeOut(effects)) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                .clickable(onClickLabel = "关闭队列") { ui.queueOpen = false })
            Surface(
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(412.dp)
                    .animateEnterExit(
                        enter = slideInHorizontally(spatial) { it },
                        exit = slideOutHorizontally(spatial) { it },
                    ),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                val current = queue.indexOfFirst { it.key == ui.player.current?.key }
                val scroll = rememberLazyListState((current - 1).coerceAtLeast(0))
                val scope = rememberCoroutineScope()
                Column {
                    Row(Modifier.padding(start = 20.dp, top = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("播放队列", Modifier.weight(1f), style = MaterialTheme.typography.titleLargeEmphasized)
                        ActionIcon(Icons.Outlined.Close, "关闭队列") { ui.queueOpen = false }
                    }
                    if (ui.player.loadingQueue) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (current >= 0) {
                        TextButton(
                            onClick = { scope.launch { scroll.animateScrollToItem(current) } },
                            modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.MyLocation, null)
                            Spacer(Modifier.width(8.dp))
                            Text("定位当前 ${current + 1} / ${queue.size}")
                        }
                    }
                    if (queue.isEmpty()) Text("从歌单或搜索结果播放歌曲后，队列会显示在这里。", Modifier.padding(20.dp))
                    LazyColumn(Modifier.fillMaxSize(), state = scroll) {
                        itemsIndexed(queue, key = { _, track -> track.key }) { index, track ->
                            SongRow(ui, track, queue, Modifier.fillMaxWidth().animateItem(), index + 1, queue = true)
                        }
                    }
                }
            }
        }
    }
}
