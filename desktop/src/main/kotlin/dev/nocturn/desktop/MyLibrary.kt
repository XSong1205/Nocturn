package dev.nocturn.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import dev.nocturn.app.ui.screens.library.SignedInHero
import dev.nocturn.app.ui.screens.library.SignedOutHero
import dev.nocturn.app.ui.components.PlaylistCard
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.initialMembership
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.LikedCollectionCover
import dev.nocturn.app.ui.components.RecentCollectionCover
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@Composable
internal fun MyLibrary(ui: DesktopState) {
    val account = ui.account
    val data = ui.library.data
    val scroll = ui.lists.getValue(Destination.Mine)
    val signedIn = account.profile != null
    val playlists = account.playlists
    var filter by remember(account.profile?.id) { mutableStateOf("") }
    val visible = remember(playlists.value, filter) {
        playlists.value.filter { it.name.contains(filter.trim(), ignoreCase = true) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val wide = maxWidth >= 730.dp * fontScale
        LazyColumn(
            Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { AccountHeader(account) }
            if (account.restoreError != null) item { RestoreNotice(account) }
            item {
                val liked = account.favorites.value.takeIf { it.loaded }?.likedSongIds?.size
                val recent = account.recent.takeIf { it.loaded }?.tracks?.size
                @Composable
                fun shortcuts(modifier: Modifier) {
                    CollectionShortcut(ui, Destination.Liked, data.liked.size, liked, modifier)
                    CollectionShortcut(ui, Destination.Recent, data.recent.size, recent, modifier)
                    CollectionShortcut(ui, Destination.Local, data.local.size, null, modifier)
                }
                if (wide) {
                    Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        shortcuts(Modifier.weight(1f))
                    }
                } else {
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        shortcuts(Modifier.fillMaxWidth())
                    }
                }
            }
            if (signedIn) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("我的歌单", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        if (playlists.value.isNotEmpty()) {
                            OutlinedTextField(
                                filter, { filter = it }, singleLine = true,
                                label = { Text("筛选歌单") },
                                modifier = Modifier.weight(if (wide) 0.52f else 1.5f).editing(ui),
                                shape = MaterialTheme.shapes.medium,
                                trailingIcon = {
                                    if (filter.isNotEmpty()) ActionIcon(Icons.Outlined.Close, "清除筛选") { filter = "" }
                                },
                            )
                        }
                        ActionIcon(Icons.Outlined.Refresh, "刷新歌单", !playlists.loading) {
                            playlists.load(ui.scope, ui.music::userPlaylists)
                        }
                    }
                }
                if (playlists.loading || playlists.error != null || visible.isEmpty()) item {
                    PageStatus(playlists, if (filter.isBlank()) "暂无云端歌单" else "没有匹配的歌单") {
                        playlists.load(ui.scope, ui.music::userPlaylists)
                    }
                }
                val columns = ((maxWidth.value - 28f) / (172f * fontScale)).toInt().coerceIn(1, 7)
                items(visible.chunked(columns), key = { "playlists-${it.first().id}" }) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (playlist in row) {
                            val target = playlist.target()
                            PlaylistCard(
                                playlist = playlist.copy(coverUrl = target.cover), onClick = { ui.open(target) },
                                modifier = Modifier.weight(1f), showCreator = true,
                            )
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            item {
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
                FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton({ ui.settings = true }) {
                        Icon(Icons.Outlined.Settings, null)
                        Spacer(Modifier.width(8.dp))
                        Text("播放与外观设置")
                    }
                    TextButton({ ui.openFiles() }) {
                        Icon(Icons.Outlined.FolderOpen, null)
                        Spacer(Modifier.width(8.dp))
                        Text("打开本地音乐")
                    }
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun AccountHeader(account: DesktopAccount) {
    val profile = account.profile
    if (account.restoring || account.signingOut) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (profile == null) {
        if (!account.restoring && !account.signingOut) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                SignedOutHero(account::openLogin, Modifier.widthIn(max = 520.dp))
            }
        }
        return
    }
    SignedInHero(profile.copy(avatarUrl = mediaUri(profile.avatarUrl)?.toString()), account.stats.value)
    if (account.stats.loading && account.stats.value == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (account.stats.error != null) {
        TextButton(account.stats::retry, Modifier.padding(horizontal = 16.dp)) { Text("重新加载账号统计") }
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val membership = account.membership.value ?: profile.initialMembership()
        Text(when (membership) {
            MusicMembership.Svip -> "黑胶 SVIP"
            MusicMembership.Vip -> "黑胶 VIP"
            MusicMembership.Free -> "网易云音乐"
        }, style = MaterialTheme.typography.titleSmall)
        Text(if (account.saved) "已记住登录 · 当前 Windows 账户" else "仅本次登录",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton({ account.confirmLogout = true }, enabled = !account.signingOut) { Text("退出登录") }
    }
}

@Composable
internal fun RestoreNotice(account: DesktopAccount) {
    Surface(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)) {
            Text(account.restoreError.orEmpty(), style = MaterialTheme.typography.titleSmall)
            if (account.saved) Text("登录记录已保留，可继续播放本地音乐。", style = MaterialTheme.typography.bodyMedium)
            FlowRow {
                TextButton(account::restore, enabled = !account.restoring) {
                    Text("重试登录", color = MaterialTheme.colorScheme.onErrorContainer)
                }
                if (account.profile == null && account.saved) TextButton({ account.confirmLogout = true }) {
                    Text("清除记录", color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    }
}

@Composable
private fun CollectionShortcut(
    ui: DesktopState, destination: Destination, count: Int, cloudCount: Int?, modifier: Modifier,
) {
    val hasCloud = destination != Destination.Local && ui.account.profile != null
    Surface(
        onClick = { ui.navigate(destination) },
        modifier = modifier, shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            when (destination) {
                Destination.Liked -> LikedCollectionCover(size = 48.dp)
                Destination.Recent -> RecentCollectionCover(size = 48.dp)
                else -> Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Icon(destination.icon, null, Modifier.padding(12.dp))
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(destination.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (hasCloud) "云端 ${cloudCount ?: "…"} · 本机 $count" else "本机 $count 首",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.Outlined.ChevronRight, null)
        }
    }
}

internal fun PlaylistSummary.editableBy(id: Long): Boolean =
    !subscribed && specialType != 5 && (creatorId == null || creatorId == id)

@Composable
internal fun AddToPlaylistDialog(ui: DesktopState, track: Track) {
    val owner = ui.account.profile?.id ?: return
    val page = ui.account.playlists
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf<Long?>(null) }
    var filter by remember { mutableStateOf("") }
    val items = page.value.filter { it.editableBy(owner) && it.name.contains(filter.trim(), true) }
    val close = { if (sending == null) ui.addTrack = null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("添加到歌单") },
        text = {
            Column {
                Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                OutlinedTextField(
                    filter, { filter = it }, label = { Text("筛选我的歌单") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), enabled = sending == null,
                )
                if (items.isEmpty()) PageStatus(page, "没有匹配的可编辑歌单") {
                    page.load(ui.scope, ui.music::userPlaylists)
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(items, key = { it.id }) { playlist ->
                        ListItem(
                            modifier = Modifier.clickable(enabled = sending == null) {
                                sending = playlist.id
                                scope.launch {
                                    try {
                                        if (owner != ui.music.session.value?.id) return@launch
                                        val result = ui.music.addToPlaylist(playlist.id, listOf(requireNotNull(track.id)))
                                        ensureActive()
                                        if (owner != ui.music.session.value?.id) return@launch
                                        ui.notify(result.userMessage())
                                        if (result.success) {
                                            page.load(ui.scope, ui.music::userPlaylists)
                                            if (ui.playlist?.id == playlist.id) ui.loadDetail()
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        ensureActive()
                                        if (owner == ui.music.session.value?.id) ui.notify(error.displayMessage())
                                    } finally {
                                        sending = null
                                        if (ui.addTrack === track) ui.addTrack = null
                                    }
                                }
                            },
                            leadingContent = { CoverArt(playlist.target().cover, Modifier.size(44.dp)) },
                            trailingContent = { if (sending == playlist.id) CircularProgressIndicator(Modifier.size(20.dp)) },
                        ) { Text(playlist.name) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close, enabled = sending == null) { Text("取消") } },
    )
}
