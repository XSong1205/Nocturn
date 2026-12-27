@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package dev.nocturn.desktop

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.nocturn.app.ui.components.WindowIcon
import dev.nocturn.app.ui.components.nocturnMarkPainter
import dev.nocturn.app.ui.theme.*
import dev.nocturn.app.ui.state.SearchTab
import kotlinx.coroutines.launch
import java.io.File
import java.net.URI
import java.nio.file.Path
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.awt.GraphicsEnvironment

fun main() = application {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    fun notify(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message, withDismissAction = true)
        }
    }
    val data = remember {
        Path.of(System.getenv("NOCTURN_LIBRARY_DIR") ?: System.getProperty("nocturn.dataDir")
            ?: Path.of(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "Nocturn").toString())
    }
    val library = remember { LibraryStore(data.resolve("library.json").toFile()) { notify("无法读写本地音乐库") } }
    val screen = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
    val initial = remember { library.data }
    val state = rememberWindowState(
        placement = if (initial.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
        width = minOf(screen.width - 32, initial.windowWidth).coerceAtLeast(500).dp,
        height = minOf(screen.height - 32, initial.windowHeight).coerceAtLeast(450).dp,
    )
    val shortcuts = remember { WindowShortcuts() }
    val runtime = remember { DesktopRuntime(dataDir = data.resolve("local-api")) }
    val ui = remember {
        val sessions = WindowsSessionStore(data.resolve("session.dpapi"))
        val music = Music(sessions, { library.data.qqLyrics }, runtime::start)
        DesktopState(scope, music, library, ::notify)
    }
    DisposableEffect(Unit) {
        onDispose {
            ui.player.close()
            runtime.close()
            library.close()
        }
    }
    LaunchedEffect(Unit) { ui.account.restore() }
    val mark = nocturnMarkPainter()
    Window(
        icon = remember(mark) { WindowIcon(mark) },
        onCloseRequest = {
            ui.saveQueue()
            val maximized = state.placement == WindowPlacement.Maximized
            val snapshot = library.data
            library.save(snapshot.copy(
                maximized = maximized,
                windowWidth = if (maximized) snapshot.windowWidth else state.size.width.value.toInt(),
                windowHeight = if (maximized) snapshot.windowHeight else state.size.height.value.toInt(),
            ))
            exitApplication()
        },
        title = ui.player.current?.let { "${it.title} · ${it.artist} — Nocturn" } ?: "Nocturn",
        state = state, onPreviewKeyEvent = shortcuts::dispatch,
    ) {
        LaunchedEffect(window) { window.minimumSize = Dimension(500, 450) }
        NocturnDesktop(window, shortcuts, ui, snackbar)
    }
}

// A window can receive shortcuts even after the search field has relinquished focus.
private class WindowShortcuts {
    var handler: (KeyEvent) -> Boolean = { false }

    fun dispatch(event: KeyEvent): Boolean = handler(event)
}


internal enum class Destination(val label: String, val icon: ImageVector) {
    Home("首页", Icons.Outlined.Home),
    Search("搜索", Icons.Outlined.Search),
    Mine("我的", Icons.Outlined.LibraryMusic),
    Liked("我喜欢的音乐", Icons.Outlined.FavoriteBorder),
    Recent("最近播放", Icons.Outlined.History),
    Local("本地音乐", Icons.Outlined.FolderOpen),
    Queue("播放队列", Icons.AutoMirrored.Outlined.QueueMusic),
}

@Composable
private fun NocturnDesktop(window: Frame, shortcuts: WindowShortcuts, ui: DesktopState, snackbar: SnackbarHostState) {
    val focusManager = LocalFocusManager.current
    fun openFiles() {
        val chooser = FileDialog(window, "打开本地音乐", FileDialog.LOAD).apply {
            isMultipleMode = true
            file = "*.mp3;*.wav;*.m4a"
        }
        val chosen = try {
            chooser.isVisible = true
            chooser.files.toList()
        } finally {
            chooser.dispose()
        }
        ui.importFiles(chosen)
    }

    fun shortcut(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || ui.hasModal) return false
        if (ui.volumeOpen) return event.key == Key.Escape && ui.back()
        if (event.isAltPressed) return event.key == Key.DirectionLeft && ui.back()
        val key = event.key
        val player = ui.player
        val step = if (event.isShiftPressed) 30_000L else 5_000L
        when {
            key == Key.Escape && ui.editing -> focusManager.clearFocus()
            key == Key.Escape -> return ui.back()
            event.isCtrlPressed && key == Key.F -> {
                ui.navigate(Destination.Search)
                ui.searchFocus++
            }
            event.isCtrlPressed && key == Key.O -> openFiles()
            event.isCtrlPressed && key == Key.Comma -> ui.settings = true
            event.isCtrlPressed && key == Key.L -> return ui.requestFilter()
            event.isCtrlPressed && key == Key.Tab && ui.selected == Destination.Search && ui.detail == null -> {
                val tabs = SearchTab.entries
                val step = if (event.isShiftPressed) -1 else 1
                ui.search.select(tabs[(ui.search.tab.ordinal + step).mod(tabs.size)])
            }
            event.isCtrlPressed && key == Key.One -> ui.navigate(Destination.Home)
            event.isCtrlPressed && key == Key.Two -> ui.navigate(Destination.Search)
            event.isCtrlPressed && key == Key.Three -> ui.navigate(Destination.Mine)
            event.isCtrlPressed && key == Key.Four -> ui.navigate(Destination.Queue)
            event.isCtrlPressed && key == Key.R || key == Key.F5 -> ui.refresh()
            ui.editing -> return false
            event.isCtrlPressed && key == Key.M -> player.toggleMute()
            event.isCtrlPressed && key == Key.DirectionLeft -> player.previous()
            event.isCtrlPressed && key == Key.DirectionRight -> player.next()
            event.isCtrlPressed -> return false
            key == Key.Spacebar -> player.toggle()
            key == Key.DirectionLeft -> player.seek(player.positionMs - step)
            key == Key.DirectionRight -> player.seek(player.positionMs + step)
            else -> return false
        }
        return true
    }
    SideEffect {
        ui.openFiles = ::openFiles
        shortcuts.handler = ::shortcut
    }
    DesktopShell(ui, snackbar)
}

@Composable
internal fun DesktopTheme(data: LibraryData, content: @Composable () -> Unit) {
    val scheme = remember(data.palette, data.dark, data.customSeed, data.variant) {
        resolveColorScheme(data.palette, data.dark, data.customSeed, dynamicVariant = data.variant)
    }
    CompositionLocalProvider(LocalIsDarkTheme provides data.dark) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            typography = NocturnTypography,
            shapes = NocturnShapes,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

@Composable
internal fun DesktopShell(ui: DesktopState, snackbar: SnackbarHostState) {
    val expanded = ui.library.data.sidebarExpanded
    val player = ui.player
    val current = player.current
    val liked = current?.let(ui::liked) == true
    val like: () -> Unit = { if (current != null) ui.like(current) }
    val queue = { ui.queueOpen = !ui.queueOpen }
    DesktopTheme(ui.library.data) {
        var dragging by remember { mutableStateOf(false) }
        val fileDrop = remember(ui) {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) { dragging = true }
                override fun onExited(event: DragAndDropEvent) { dragging = false }
                override fun onEnded(event: DragAndDropEvent) { dragging = false }
                override fun onDrop(event: DragAndDropEvent): Boolean {
                    dragging = false
                    if (ui.hasModal) return false
                    val files = (event.dragData() as? DragData.FilesList)?.readFiles() ?: return false
                    val chosen = droppedFiles(files)
                    ui.importFiles(chosen)
                    return chosen.isNotEmpty()
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxSize().dragAndDropTarget(
                shouldStartDragAndDrop = { !ui.hasModal && it.dragData() is DragData.FilesList },
                target = fileDrop,
            ),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box {
                val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
                val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                AnimatedContent(
                    targetState = ui.fullPlayer && current != null,
                    transitionSpec = {
                        if (targetState) {
                            (slideInVertically(spatial) { it } + fadeIn(effects)) togetherWith fadeOut(effects)
                        } else {
                            (fadeIn(effects) togetherWith slideOutVertically(spatial) { it }).apply {
                                targetContentZIndex = -1f
                            }
                        }
                    },
                    label = "desktop-player",
                ) { expandedPlayer ->
                    if (expandedPlayer) {
                        if (current != null) NowPlaying(ui, current)
                    } else Column {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val roomy = maxHeight >= 690.dp
                            val wide = maxWidth >= 840.dp
                            val lyrics = ui.lyrics && current != null
                            val expandable = wide && (!lyrics || maxWidth >= 1000.dp) &&
                                LocalDensity.current.fontScale <= 1.25f
                            Row(Modifier.fillMaxSize()) {
                                DesktopSidebar(ui, expandable && expanded, expandable, roomy) {
                                    ui.library.save(ui.library.data.copy(sidebarExpanded = !expanded))
                                }
                                Surface(
                                    Modifier.weight(1f).fillMaxHeight().padding(
                                        top = 12.dp, end = if (wide && lyrics) 0.dp else 12.dp,
                                    ),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surface,
                                ) {
                                    Column(Modifier.fillMaxSize()) {
                                        if (ui.detail?.info == null) TopBar(ui)
                                        when {
                                            ui.playlist != null -> TrackList(ui)
                                            ui.selected == Destination.Home -> Home(ui)
                                            ui.selected == Destination.Mine -> MyLibrary(ui)
                                            ui.selected == Destination.Search -> SearchContent(ui)
                                            else -> TrackList(ui)
                                        }
                                    }
                                }
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = wide && lyrics,
                                    enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                                    exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(),
                                ) {
                                    Lyrics(player, Modifier.width(320.dp)) { ui.lyrics = false }
                                }
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = !wide && lyrics,
                                enter = slideInHorizontally { it } + fadeIn(),
                                exit = slideOutHorizontally { it } + fadeOut(),
                            ) {
                                Lyrics(player, Modifier.fillMaxSize()) { ui.lyrics = false }
                            }
                        }
                        DesktopPlayerBar(player, ui.lyrics, { ui.lyrics = !ui.lyrics }, liked, like, queue) {
                            if (current != null) ui.fullPlayer = true
                        }
                    }
                }
                QueueOverlay(ui)
                if (dragging) Surface(
                    modifier = Modifier.matchParentSize(),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("松开鼠标，导入并播放本地音乐", style = MaterialTheme.typography.headlineSmall)
                    }
                }
                val messageInset = if (ui.fullPlayer) 112.dp else maxOf(84.dp, 28.dp + 44.dp * LocalDensity.current.fontScale)
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = messageInset))
            }
        }
        when {
            ui.account.loginState.visible -> LoginDialog(ui.account)
            ui.account.confirmLogout -> LogoutDialog(ui.account)
            ui.settings -> DesktopSettings(ui)
            ui.help -> ShortcutDialog { ui.help = false }
            ui.addTrack != null -> AddToPlaylistDialog(ui, requireNotNull(ui.addTrack))
            ui.roamingOpen -> RoamingDialog(ui)
        }
    }
}

@Composable
private fun Lyrics(player: DesktopPlayer, modifier: Modifier, onClose: () -> Unit) {
    val track = player.current ?: return
    DesktopLyricsPanel(track, player, onClose, modifier.fillMaxHeight())
}


/** Accept only native file drops, never text or web links. */
internal fun droppedFiles(uris: List<String>): List<File> = uris.mapNotNull {
    runCatching { File(URI(it)) }.getOrNull()
}
