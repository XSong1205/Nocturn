@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.desktop

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.nocturn.app.ui.theme.*
import dev.nocturn.localapi.client.LocalApiException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.awt.GraphicsEnvironment

fun main() = application {
    val screen = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
    val state = rememberWindowState(width = minOf(screen.width - 32, 1240).dp, height = minOf(screen.height - 32, 816).dp)
    val shortcuts = remember { WindowShortcuts() }
    Window(
        onCloseRequest = ::exitApplication, title = "Nocturn", state = state,
        onPreviewKeyEvent = shortcuts::dispatch,
    ) {
        LaunchedEffect(window) { window.minimumSize = Dimension(500, 450) }
        NocturnDesktop(window, shortcuts)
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

internal class SongPage {
    var tracks by mutableStateOf(emptyList<Track>())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var request: Job? = null

    fun clear() {
        request?.cancel()
        tracks = emptyList()
        loading = false
        error = null
    }

    fun load(scope: CoroutineScope, fetch: suspend () -> List<Track>) {
        request?.cancel()
        loading = true
        error = null
        request = scope.launch {
            try {
                val items = fetch()
                ensureActive()
                tracks = items
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ensureActive()
                error = when {
                    failure is LocalApiException && failure.code.startsWith("UPSTREAM") -> "音乐服务暂时不可用，请检查网络后重试"
                    failure is ServiceStorageException -> "本地音乐服务无法写入数据，请将 Nocturn 解压到可写目录后重试"
                    failure is IllegalStateException -> "无法连接本地音乐服务，仍可打开本地文件"
                    else -> "歌曲加载失败，请稍后重试"
                }
            } finally {
                if (isActive) loading = false
            }
        }
    }
}


internal class DesktopState(
    val scope: CoroutineScope,
    val music: Music,
    val library: LibraryStore,
    val notify: (String) -> Unit,
) {
    val discovery = SongPage()
    val results = SongPage()
    val detail = SongPage()
    val lists = Destination.entries.associateWith { LazyListState() }
    val detailScroll = LazyListState()
    var selected by mutableStateOf(Destination.Home)
    var playlist by mutableStateOf<Playlist?>(null)
    var charts by mutableStateOf(emptyList<Playlist>())
    var recommended by mutableStateOf(emptyList<Playlist>())
    var mine by mutableStateOf(emptyList<Playlist>())
    var hot by mutableStateOf(emptyList<String>())
    var query by mutableStateOf("")
    var submitted by mutableStateOf("")
    var filter by mutableStateOf("")
    var searchOffset by mutableStateOf<Int?>(null)
    var playlistOffset by mutableStateOf<Int?>(null)
    var login by mutableStateOf(false)
    var lyrics by mutableStateOf(false)
    var fullPlayer by mutableStateOf(false)
    var queueOpen by mutableStateOf(false)
    var help by mutableStateOf(false)
    var openFiles: () -> Unit = {}
    var searchFocus by mutableIntStateOf(0)
    val focus = FocusRequester()
    var editing by mutableStateOf(false)
    private var shelves: Job? = null
    private var homeAccountId: Long? = null
    var loadingCard by mutableStateOf<Long?>(null)
    private var playListRequest: Job? = null
    val player = DesktopPlayer(scope, music, notify) { tracks }.apply {
        onPlayed = library::played
        onPlayRequest = { playListRequest?.cancel() }
    }

    val tracks: List<Track> get() = when {
        playlist != null -> detail.tracks
        selected == Destination.Home -> discovery.tracks
        selected == Destination.Search -> results.tracks
        selected == Destination.Liked -> library.data.liked
        selected == Destination.Local -> library.data.local
        selected == Destination.Queue -> player.queue
        else -> library.data.recent
    }

    fun like(track: Track) {
        library.toggle(track)
        notify(if (liked(track)) "已加入本机喜欢" else "已从本机喜欢移除")
    }

    fun liked(track: Track) = library.data.liked.any { it.key == track.key }

    fun navigate(target: Destination) {
        if (target == selected && playlist == null && !fullPlayer) scope.launch { lists.getValue(target).scrollToItem(0) }
        selected = target
        playlist = null
        detail.clear()
        filter = ""
        fullPlayer = false
        queueOpen = false
        if (target == Destination.Search) {
            if (submitted.isEmpty()) searchFocus++
            lyrics = false
            if (hot.isEmpty()) scope.launch { optional { hot = music.hot() } }
        }
    }

    fun search(keyword: String, offset: Int = 0) {
        val text = keyword.trim().take(200)
        if (text.isBlank()) return
        if (offset == 0) {
            navigate(Destination.Search)
            submitted = text
            query = text
            results.clear()
            searchOffset = null
            val history = (listOf(text) + library.data.searches).distinct().take(12)
            library.save(library.data.copy(searches = history))
            scope.launch { lists.getValue(Destination.Search).scrollToItem(0) }
        }
        results.load(scope) {
            val page = music.search(text, offset)
            currentCoroutineContext().ensureActive()
            searchOffset = (offset + 30).takeIf { page.hasMore == true && page.songs.isNotEmpty() && it <= 100_000 }
            (results.tracks + page.songs.map { Track.online(it) }).distinctBy { it.key }
        }
    }

    fun open(item: Playlist, offset: Int = 0) {
        if (item.id == DAILY && music.profile == null) {
            login = true
            return
        }
        if (offset == 0) {
            detail.clear()
            playlist = item
            playlistOffset = null
            filter = ""
            scope.launch { detailScroll.scrollToItem(0) }
        }
        detail.load(scope) {
            when (item.id) {
                DAILY -> music.daily()
                DISCOVERY -> discovery.tracks
                else -> {
                    val page = music.playlist(item.id, offset)
                    currentCoroutineContext().ensureActive()
                    playlistOffset = page.nextOffset
                    (detail.tracks + page.songs.map { Track.online(it) }).distinctBy { it.key }
                }
            }
        }
    }

    fun playCard(item: Playlist) {
        if (item.id == DAILY && music.profile == null) {
            login = true
            return
        }
        playListRequest?.cancel()
        playListRequest = scope.launch {
            loadingCard = item.id
            try {
                val tracks = when (item.id) {
                    DAILY -> music.daily()
                    DISCOVERY -> discovery.tracks
                    else -> music.playlist(item.id, 0).songs.map { Track.online(it) }
                }
                ensureActive()
                playListRequest = null
                if (tracks.isNotEmpty()) player.play(tracks.first(), tracks) else notify("歌单暂无歌曲")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notify("歌单加载失败，请重试")
            } finally {
                if (loadingCard == item.id) loadingCard = null
            }
        }
    }

    private suspend fun optional(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Other shelves and the local library remain available independently.
        }
    }

    fun reload() {
        val accountId = music.profile?.id
        if (homeAccountId != accountId) {
            homeAccountId = accountId
            discovery.clear()
            recommended = emptyList()
            if (playlist?.id == DISCOVERY) navigate(selected)
        }
        discovery.load(scope, music::discover)
        shelves?.cancel()
        shelves = scope.launch {
            launch { optional { charts = music.charts() } }
            launch { optional { recommended = music.recommendations() } }
            if (music.profile != null) launch { optional { mine = music.library() } }
        }
    }

    fun signOut() {
        playListRequest?.cancel()
        if (!music.logout()) notify("已退出，但无法清除本地登录记录，请检查目录权限")
        mine = emptyList()
        navigate(Destination.Mine)
        results.clear()
        submitted = ""
        reload()
    }

    fun refresh() {
        val item = playlist
        when {
            item != null -> open(item)
            selected == Destination.Search -> search(submitted)
            selected == Destination.Home || selected == Destination.Mine -> reload()
        }
    }

    fun back(): Boolean {
        when {
            queueOpen -> queueOpen = false
            fullPlayer -> fullPlayer = false
            playlist != null -> navigate(selected)
            lyrics -> lyrics = false
            else -> return false
        }
        return true
    }

    companion object {
        const val DAILY = -1L
        const val DISCOVERY = -2L
    }
}

@Composable
private fun NocturnDesktop(window: Frame, shortcuts: WindowShortcuts) {
    val scope = rememberCoroutineScope()
    val runtime = remember { DesktopRuntime() }
    val snackbar = remember { SnackbarHostState() }
    fun notify(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message, withDismissAction = true)
        }
    }
    val dataFolder = remember {
        System.getenv("NOCTURN_LIBRARY_DIR") ?: System.getProperty("nocturn.dataDir")
            ?: System.getenv("LOCALAPPDATA")?.let { "$it/Nocturn" }
            ?: (System.getProperty("user.home") + "/Nocturn")
    }
    val library = remember {
        LibraryStore(java.io.File(dataFolder, "library.json")) { notify("无法读写本地音乐库") }
    }
    val ui = remember {
        val sessions = WindowsSessionStore(java.nio.file.Path.of(dataFolder, "session.dpapi"))
        DesktopState(scope, Music(sessions, runtime::start), library, ::notify)
    }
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
        if (chosen.isEmpty()) return
        val imported = chosen.filter { it.extension.lowercase() in setOf("mp3", "wav", "m4a") }.map(Track::local)
        if (imported.size != chosen.size) ui.notify("可打开 MP3、WAV 和 M4A 文件")
        if (imported.isEmpty()) return
        val files = (imported + library.data.local).distinctBy { it.key }
        library.save(library.data.copy(local = files))
        ui.navigate(Destination.Local)
        scope.launch { ui.lists.getValue(Destination.Local).scrollToItem(0) }
        ui.player.play(files.first(), files)
    }


    DisposableEffect(Unit) {
        onDispose {
            ui.player.close()
            runtime.close()
            library.close()
        }
    }
    LaunchedEffect(Unit) {
        ui.reload()
        try {
            if (ui.music.restore()) {
                ui.login = false
                ui.reload()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            notify("暂时无法恢复登录，已保留登录记录")
        } catch (_: LinkageError) {
            notify("无法使用 Windows 登录存储，请重新扫码")
        }
    }
    fun shortcut(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || event.isAltPressed) return false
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
internal fun DesktopShell(ui: DesktopState, snackbar: SnackbarHostState) {
    var expanded by remember { mutableStateOf(true) }
    val player = ui.player
    val current = player.current
    val liked = current?.let(ui::liked) == true
    val like: () -> Unit = { if (current != null) ui.like(current) }
    val queue = { ui.queueOpen = !ui.queueOpen }
    MaterialExpressiveTheme(
        colorScheme = if (ui.library.data.dark) M3eDarkColors else M3eLightColors,
        typography = NocturnTypography, shapes = NocturnShapes, motionScheme = MotionScheme.expressive(),
    ) {
        Surface(Modifier.fillMaxSize()) {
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
                            val roomy = maxHeight >= 740.dp
                            val wide = maxWidth >= 840.dp
                            val lyrics = ui.lyrics && current != null
                            val expandable = wide && (!lyrics || maxWidth >= 1000.dp)
                            Row(Modifier.fillMaxSize()) {
                                DesktopSidebar(ui, expandable && expanded, expandable, roomy) { expanded = !expanded }
                                Column(Modifier.weight(1f)) {
                                    TopBar(ui)
                                    when {
                                        ui.playlist != null -> TrackList(ui)
                                        ui.selected == Destination.Home -> Home(ui)
                                        ui.selected == Destination.Mine -> MyLibrary(ui)
                                        ui.selected == Destination.Search && ui.submitted.isEmpty() -> SearchSuggestions(ui)
                                        else -> TrackList(ui)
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
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp))
            }
        }
        if (ui.help) ShortcutDialog { ui.help = false }
        if (ui.login) LoginDialog(ui)
    }
}

@Composable
private fun Lyrics(player: DesktopPlayer, modifier: Modifier, onClose: () -> Unit) {
    val track = player.current ?: return
    DesktopLyricsPanel(track, player, onClose, modifier.fillMaxHeight())
}
