package dev.nocturn.desktop

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.SongListDensity as Density
import dev.nocturn.app.ui.theme.NocturnText
import kotlinx.coroutines.launch

@Composable
internal fun PageStatus(page: SongPage?, empty: String, retry: () -> Unit) {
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
internal fun TrackList(ui: DesktopState) {
    val detail = ui.playlist
    val section = ui.selected
    val page = when {
        detail != null -> ui.detail
        section == Destination.Search -> ui.results
        else -> null
    }
    val list = ui.tracks
    val scroll = if (detail != null) ui.detailScroll else ui.lists.getValue(section)
    val query = ui.filter.trim()
    val tracks = remember(list, query) {
        if (query.isBlank()) list else list.filter {
            it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)
        }
    }
    val more = if (detail != null) ui.playlistOffset else if (section == Destination.Search) ui.searchOffset else null
    fun loadMore() {
        if (more == null) ui.refresh() else if (detail != null) ui.open(detail, more) else ui.search(ui.submitted, more)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth >= Density.pairThreshold * LocalDensity.current.fontScale.coerceAtLeast(1f)) 2 else 1
        val showDuration = maxWidth >= 400.dp && (columns == 1 || maxWidth >= 850.dp)
        LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (section == Destination.Local) Button({ ui.openFiles() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("打开音乐") }
                    if (tracks.isNotEmpty()) FilledTonalButton(
                        { ui.player.play(tracks.first(), tracks) }, modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null)
                        Text("播放全部")
                    }
                    if (section == Destination.Search && detail == null) {
                        Text("“" + ui.submitted + "” · " + tracks.size + " 首", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else if (list.isNotEmpty() && section != Destination.Local) {
                        OutlinedTextField(ui.filter, { ui.filter = it }, singleLine = true,
                            modifier = Modifier.weight(1f).widthIn(max = 320.dp).onFocusChanged { ui.editing = it.isFocused },
                            placeholder = { Text("列表内搜索") }, shape = MaterialTheme.shapes.medium,
                            trailingIcon = {
                                if (ui.filter.isNotEmpty()) ActionIcon(Icons.Outlined.Close, "清除筛选") { ui.filter = "" }
                            })
                        DisposableEffect(Unit) { onDispose { ui.editing = false } }
                    }
                }
            }
            if (tracks.isEmpty()) item {
                val empty = when {
                    query.isNotEmpty() -> "没有匹配的歌曲"
                    section == Destination.Liked -> "点击歌曲旁的爱心，将它收藏到这里"
                    section == Destination.Recent -> "播放过的歌曲会显示在这里"
                    section == Destination.Local -> "可多选 MP3、WAV、M4A，同名 LRC 歌词会自动载入"
                    section == Destination.Queue -> "播放队列为空"
                    else -> "没有找到歌曲"
                }
                PageStatus(page, empty, ::loadMore)
            }
            items((tracks.size + columns - 1) / columns, key = { tracks[it * columns].key }) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = Density.listHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(Density.pairGutter)) {
                    repeat(columns) { col ->
                        val index = row * columns + col
                        val track = tracks.getOrNull(index)
                        if (track == null) Spacer(Modifier.weight(1f))
                        else SongRow(ui, track, tracks, Modifier.weight(1f), index + 1, showDuration, section == Destination.Queue)
                    }
                }
            }
            if (more != null && list.isNotEmpty()) item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (page?.loading == true) CircularProgressIndicator()
                    else TextButton(::loadMore) { Text(if (page?.error != null) "加载失败，点击重试" else "加载更多") }
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun SongRow(
    ui: DesktopState, track: Track, tracks: List<Track>, modifier: Modifier,
    index: Int? = null, duration: Boolean = false, queue: Boolean = false,
) {
    val player = ui.player
    val colors = MaterialTheme.colorScheme
    val current = player.current?.key == track.key
    val playing = current && player.playing
    var menuOpen by remember(track.key) { mutableStateOf(false) }
    val liked = ui.liked(track)
    val compact = LocalDensity.current.fontScale > 1.4f
    fun play() {
        if (current) player.toggle() else player.play(track, if (queue) player.queue else tracks)
    }
    Surface(onClick = ::play, modifier = modifier.semantics { selected = current }
        .onPointerEvent(PointerEventType.Press) { event ->
            if (event.buttons.isSecondaryPressed) menuOpen = true
        },
        shape = MaterialTheme.shapes.small,
        color = if (current) colors.surfaceContainerHigh else Color.Transparent, contentColor = colors.onSurface) {
        Row(Modifier.padding(Density.itemHorizontalPadding, Density.itemVerticalPadding),
            verticalAlignment = Alignment.CenterVertically) {
            if (index != null && !compact) {
                Box(Modifier.width(Density.indexWidth)) {
                    if (playing) Icon(Icons.Outlined.Equalizer, "正在播放", tint = colors.primary)
                    else Text(index.toString(), style = NocturnText.numeric, color = colors.onSurfaceVariant)
                }
                Spacer(Modifier.width(Density.indexGap))
            }
            Cover(track, Modifier.size(Density.coverSize))
            Spacer(Modifier.width(Density.coverGap))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Density.textGap)) {
                Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (current) colors.primary else colors.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (track.fee == 1) Text("VIP  ", color = colors.tertiary, style = NocturnText.eyebrow)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (duration && track.durationMs > 0 && !compact) Text(formatDuration(track.durationMs),
                Modifier.padding(horizontal = Density.durationGap), style = NocturnText.numeric, color = colors.onSurfaceVariant)
            if (queue) ActionIcon(Icons.Outlined.Close, "从队列移除") { player.remove(track) }
            else if (index == null) ActionIcon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                (if (playing) "暂停 " else "播放 ") + track.title, onClick = ::play)
            else ActionIcon(if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                if (liked) "取消喜欢" else "喜欢") { ui.like(track) }
            SongMenu(ui, track, menuOpen, { menuOpen = it }) {
                ActionIcon(Icons.Outlined.MoreHoriz, "更多操作") { menuOpen = true }
            }
        }
    }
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
            DropdownMenuItem({ Text(if (ui.liked(track)) "取消喜欢" else "加入我喜欢的音乐") }, {
                onOpenChange(false)
                ui.like(track)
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
            if (track.id != null) DropdownMenuItem({ Text("搜索歌手") }, {
                onOpenChange(false)
                ui.search(track.artist.substringBefore(" / "))
            })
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
