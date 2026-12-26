@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.desktop

import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.text.style.TextOverflow
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.NocturnBrandIcon
import dev.nocturn.app.ui.util.greetingForHour
import dev.nocturn.app.ui.util.todayLabel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@Composable
internal fun ActionIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    TooltipIconButton(label, enabled, onClick) { Icon(icon, label) }
}

@Composable
private fun TooltipIconButton(label: String, enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp), content = content)
    }
}

@Composable
internal fun Cover(track: Track?, modifier: Modifier) {
    CoverArt(track?.cover, modifier, MaterialTheme.shapes.small)
}

/** Keep transport shortcuts out of text fields, including filters that leave composition on scroll. */
@Composable
internal fun Modifier.editing(ui: DesktopState): Modifier {
    val token = remember { Any() }
    DisposableEffect(ui) {
        onDispose { if (ui.editor === token) ui.editor = null }
    }
    return onFocusChanged {
        if (it.isFocused) ui.editor = token
        else if (ui.editor === token) ui.editor = null
    }
}

private val Destination.selectedIcon: ImageVector get() = when (this) {
    Destination.Home -> Icons.Rounded.Home
    Destination.Search -> Icons.Rounded.Search
    Destination.Mine -> Icons.Rounded.LibraryMusic
    Destination.Liked -> Icons.Rounded.Favorite
    Destination.Recent -> Icons.Rounded.History
    Destination.Local -> Icons.Rounded.Folder
    Destination.Queue -> Icons.AutoMirrored.Rounded.QueueMusic
}

@Composable
internal fun DesktopSidebar(ui: DesktopState, expanded: Boolean, expandable: Boolean, roomy: Boolean, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val account = ui.account
    val name = account.profile?.nickname
    Column(
        Modifier.width(if (expanded) 224.dp else 80.dp).fillMaxHeight()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
            if (expandable && !expanded) {
                TooltipIconButton("展开侧栏", true, toggle) {
                    NocturnBrandIcon(contentDescription = "Nocturn，展开侧栏")
                }
            } else {
                NocturnBrandIcon(Modifier.padding(start = if (expanded) 8.dp else 0.dp),
                    contentDescription = if (expanded) null else "Nocturn 标志")
            }
            if (expanded) {
                Text("Nocturn", Modifier.weight(1f).padding(start = 12.dp),
                    style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1)
                ActionIcon(Icons.AutoMirrored.Outlined.MenuOpen, "收起侧栏", onClick = toggle)
            }
        }
        val navScroll = rememberScrollState()
        Column(
            Modifier.weight(1f).verticalScroll(navScroll),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (roomy) 4.dp else 0.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Destination.entries.forEach { item ->
                if (item == Destination.Liked) {
                    if (expanded && roomy) Text(
                        "我的音乐", Modifier.fillMaxWidth().padding(start = 16.dp, top = 18.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
                    ) else HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
                val active = item == ui.selected
                val icon = if (active) item.selectedIcon else item.icon
                if (expanded) {
                    NavigationDrawerItem(
                        label = {
                            Text(item.label, style = if (active) MaterialTheme.typography.titleSmallEmphasized
                                else MaterialTheme.typography.bodyMedium)
                        },
                        selected = active, onClick = { ui.navigate(item) }, icon = { Icon(icon, null) },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
                    )
                } else {
                    NavigationRailItem(
                        selected = active, onClick = { ui.navigate(item) },
                        icon = { Icon(icon, item.label) },
                        label = {
                            Text(when (item) {
                                Destination.Queue -> "队列"
                                Destination.Liked -> "喜欢"
                                else -> item.label.take(2)
                            }, style = if (active) MaterialTheme.typography.labelMediumEmphasized
                                else MaterialTheme.typography.labelMedium)
                        },
                    )
                }
            }
        }
        if (expanded) {
            Row(Modifier.fillMaxWidth().padding(vertical = if (roomy) 12.dp else 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                ActionIcon(Icons.Outlined.FolderOpen, "打开音乐  Ctrl+O", onClick = { ui.openFiles() })
                ThemeAction(ui)
                ActionIcon(Icons.Outlined.Settings, "设置  Ctrl+,") { ui.settings = true }
            }
            Surface(
                onClick = {
                    if (name == null && account.restoreError == null) account.openLogin() else ui.navigate(Destination.Mine)
                },
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainerHigh,
            ) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverArt(mediaUri(account.profile?.avatarUrl)?.toString(), Modifier.size(40.dp), CircleShape)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(name ?: when {
                            account.restoring -> "正在验证…"
                            account.restoreError != null -> "待恢复登录"
                            else -> "未登录"
                        }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            account.restoreError != null -> "查看登录记录"
                            name == null -> "登录网易云音乐"
                            else -> "查看我的音乐"
                        }, color = colors.primary, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                }
            }
        } else {
            HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            ActionIcon(Icons.Outlined.Settings, "设置  Ctrl+,") { ui.settings = true }
        }
    }
}

@Composable
private fun ThemeAction(ui: DesktopState) {
    val data = ui.library.data
    ActionIcon(if (data.dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, "切换深浅主题") {
        ui.library.save(data.copy(dark = !data.dark))
    }
}

@Composable
internal fun TopBar(ui: DesktopState) {
    val item = ui.playlist
    val searching = ui.selected == Destination.Search && item == null
    val home = ui.selected == Destination.Home && item == null
    val manager = androidx.compose.ui.platform.LocalFocusManager.current
    val search = ui.search
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val roomy = maxWidth >= 680.dp * LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (roomy) 14.dp else 8.dp)
            .heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (item != null) ActionIcon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") { ui.back() }
            if (searching) {
                fun submit() {
                    manager.clearFocus()
                    ui.search(search.query)
                }
                TextField(
                    value = search.query, onValueChange = search::edit,
                    modifier = Modifier.weight(1f).focusRequester(ui.focus).editing(ui)
                        .onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                                submit()
                                true
                            } else false
                        }
                        .semantics { contentDescription = "搜索歌曲、歌单、专辑或歌手" },
                    singleLine = true, shape = CircleShape,
                    placeholder = { Text("搜索歌曲、歌单、专辑或歌手") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = {
                        if (search.query.isNotEmpty()) ActionIcon(Icons.Outlined.Close, "清空搜索") {
                            search.clear()
                            ui.focus.requestFocus()
                        }
                    },
                    colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                )
                Spacer(Modifier.width(8.dp))
                Button(::submit, enabled = search.query.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) { Text("搜索") }
                LaunchedEffect(ui.searchFocus) {
                    if (ui.searchFocus > 0) {
                        ui.focus.requestFocus()
                        ui.searchFocus = 0
                    }
                }
            } else {
                Column(Modifier.weight(1f)) {
                    Text(item?.name ?: if (home) greetingForHour() else ui.selected.label,
                        style = if (roomy) MaterialTheme.typography.headlineMediumEmphasized else MaterialTheme.typography.headlineSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val subtitle = when {
                        home -> todayLabel()
                        item != null -> item.subtitle
                        ui.selected == Destination.Mine -> "账号、收藏与播放记录"
                        else -> ui.tracks.size.toString() + " 首"
                    }
                    if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (roomy) {
                    Surface(
                        onClick = { ui.navigate(Destination.Search); ui.searchFocus++ },
                        modifier = Modifier.width(330.dp).heightIn(min = 50.dp),
                        shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Search, null)
                            Text("搜索歌曲、歌单、专辑或歌手", Modifier.weight(1f).padding(horizontal = 10.dp),
                                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Ctrl F", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                } else ActionIcon(Icons.Outlined.Search, "搜索音乐  Ctrl+F") { ui.navigate(Destination.Search) }
                if (home || item != null || ui.selected == Destination.Mine || ui.cloud) {
                    ActionIcon(Icons.Outlined.Refresh, "刷新  F5", !ui.account.restoring, ui::refresh)
                }
                if (home && !roomy) ActionIcon(Icons.Outlined.Person, "我的音乐") { ui.navigate(Destination.Mine) }
                if (ui.selected == Destination.Mine && item == null) {
                    ActionIcon(Icons.Outlined.Settings, "设置  Ctrl+,") { ui.settings = true }
                }
            }
        }
    }
}

@Composable
internal fun ShortcutDialog(dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("键盘快捷键") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((label, shortcut) in listOf(
                    "切换侧栏页面" to "Ctrl + 1 – 4", "搜索" to "Ctrl + F", "打开音乐" to "Ctrl + O",
                    "刷新" to "F5 / Ctrl + R", "播放或暂停" to "空格", "上一首或下一首" to "Ctrl + ← / →",
                    "快退或快进 5 秒" to "← / →", "快退或快进 30 秒" to "Shift + ← / →",
                    "静音或恢复" to "Ctrl + M", "返回或退出输入" to "Esc",
                    "列表内搜索" to "Ctrl + L", "切换搜索分类" to "Ctrl + Tab",
                    "返回上一页" to "Alt + ←", "打开设置" to "Ctrl + ,",
                )) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(label, Modifier.weight(1f))
                        Text(shortcut, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text("关闭") } },
    )
}
