package dev.nocturn.desktop

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import dev.nocturn.app.data.model.HomeFeed
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.RoamingPreset
import dev.nocturn.app.data.model.label
import dev.nocturn.app.data.model.mergeRoamingSongs
import dev.nocturn.app.ui.state.HomeUiState
import dev.nocturn.app.ui.state.RoamingUiState
import dev.nocturn.app.ui.state.SearchTab
import dev.nocturn.localapi.client.RoamingMode
import dev.nocturn.localapi.client.RoamingScene
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File

internal class HomeContent(feed: HomeFeed = HomeFeed()) {
    val state = HomeUiState(
        loading = false,
        isLoggedIn = feed.isLoggedIn,
        recommendedPlaylists = feed.playlists.map { it.copy(coverUrl = mediaUri(it.coverUrl)?.toString()) },
        charts = feed.charts.map { it.copy(coverUrl = mediaUri(it.coverUrl)?.toString()) },
        personalizedSongs = feed.personalizedSongs.map { Track.online(it).song },
        dailySongs = feed.dailySongs.map { Track.online(it).song },
        radarPlaylist = feed.radarPlaylist?.let { it.copy(coverUrl = mediaUri(it.coverUrl)?.toString()) },
    )
    val tracks = state.gridSongs(limit = 24).map(Track::online)
    val daily = state.dailySongs.map(::Track)
}

internal data class CollectionContent(
    val tracks: List<Track> = emptyList(),
    val remainingIds: List<Long> = emptyList(),
    val playlist: PlaylistDetail? = null,
    val albums: List<Playlist> = emptyList(),
)

internal class DetailPage(val target: Playlist) : ContentPage<CollectionContent>(CollectionContent()) {
    val scroll = LazyListState()
    var filter by mutableStateOf("")
    var descriptionExpanded by mutableStateOf(false)
    var subscribed by mutableStateOf<Boolean?>(null)
    val info: PlaylistDetail? get() = value.playlist?.let { info ->
        subscribed?.let { info.copy(subscribed = it) } ?: info
    }
}

internal class DesktopState(
    val scope: CoroutineScope,
    val music: Music,
    val library: LibraryStore,
    val notify: (String) -> Unit,
) {
    val home = ContentPage(HomeContent())
    val search = DesktopSearch(scope, music, library)
    val account = DesktopAccount(scope, music, notify, ::identityChanged)
    val lists = Destination.entries.associateWith { LazyListState() }
    private val cloudLists = listOf(Destination.Liked, Destination.Recent).associateWith { LazyListState() }
    private val stack = mutableStateListOf<DetailPage>()
    val detail get() = stack.lastOrNull()
    val playlist get() = detail?.target
    var selected by mutableStateOf(Destination.Home)
        private set
    private var localView by mutableStateOf(false)
    val cloud get() = account.profile != null && !localView && detail == null &&
        (selected == Destination.Liked || selected == Destination.Recent)
    val scroll get() = detail?.scroll ?: when {
        cloud -> cloudLists.getValue(selected)
        selected == Destination.Search -> search.scroll
        else -> lists.getValue(selected)
    }
    private var listFilter by mutableStateOf("")
    var filter: String
        get() = detail?.filter ?: listFilter
        set(value) {
            val page = detail
            if (page != null) page.filter = value else listFilter = value
            scroll.requestScrollToItem(0)
        }
    var lyrics by mutableStateOf(false)
    var volumeOpen by mutableStateOf(false)
    var fullPlayer by mutableStateOf(false)
    var roamingOpen by mutableStateOf(false)
    var roaming by mutableStateOf(RoamingUiState())
        private set
    private var roamingToken = 0L
    private var roamingJob: Job? = null
    private var roamingMoreJob: Job? = null
    private var playModeBeforeRoaming: PlayMode? = null
    private val roamingRemoved = linkedSetOf<Long>()
    var queueOpen by mutableStateOf(false)
    var help by mutableStateOf(false)
    var settings by mutableStateOf(false)
    var addTrack by mutableStateOf<Track?>(null)
    val hasModal get() = settings || help || addTrack != null || account.loginState.visible || account.confirmLogout || roamingOpen
    var openFiles: () -> Unit = {}
    var filterFocus by mutableIntStateOf(0)
        private set
    fun consumeFilterFocus() { filterFocus = 0 }

    fun requestFilter(): Boolean {
        if (tracks.isEmpty() || (detail == null && selected in listOf(Destination.Home, Destination.Search))) return false
        queueOpen = false
        fullPlayer = false
        lyrics = false
        filterFocus++
        return true
    }
    var searchFocus by mutableIntStateOf(0)
    val focus = FocusRequester()
    var editor by mutableStateOf<Any?>(null)
    val editing get() = editor != null
    private var homeAccountId: Long? = null
    var loadingCard by mutableStateOf<Long?>(null)
    private var playListRequest: Job? = null

    val player = DesktopPlayer(scope, music, notify, library.data.player) { tracks }.apply {
        library.data.queue?.let(::restore)
        onPlayed = library::played
        onPlayRequest = {
            playListRequest?.cancel()
            loadingCard = null
        }
        onPreferencesChanged = { library.save(library.data.copy(player = it)) }
    }

    fun saveQueue(enabled: Boolean = library.data.rememberQueue) {
        val keepOnline = account.profile == null || account.saved
        library.save(library.data.copy(
            rememberQueue = enabled,
            queue = if (enabled) player.snapshot(keepOnline) else null,
        ))
    }

    val tracks: List<Track> get() = detail?.value?.tracks ?: when (selected) {
        Destination.Home -> home.value.tracks
        Destination.Search -> search.page.value.tracks
        Destination.Liked -> if (cloud) account.liked.tracks else library.data.liked
        Destination.Local -> library.data.local
        Destination.Queue -> player.queue
        Destination.Recent -> if (cloud) account.recent.tracks else library.data.recent
        Destination.Mine -> emptyList()
    }

    fun like(track: Track) {
        when {
            track.id == null -> toggleLocal(track)
            account.restoring || account.signingOut -> notify("正在更新登录状态，请稍候")
            account.profile != null -> account.toggleFavorite(track)
            else -> toggleLocal(track)
        }
    }

    init {
        player.onNextGuard = {
            val state = roaming
            val index = state.songs.indexOfFirst { it.id == player.current?.id }
            if (state.active && index == state.songs.lastIndex) {
                continueRoaming()
                true
            } else false
        }
        scope.launch {
            snapshotFlow { player.current?.id to roaming.active }.distinctUntilChanged().collect { (id, active) ->
                if (!active) return@collect
                if (id == null || roaming.songs.none { it.id == id }) {
                    leaveRoaming()
                } else {
                    maybeLoadRoamingMore()
                }
            }
        }
    }

    fun openRoaming() {
        if (account.profile == null) {
            notify("登录后即可开启私人漫游")
            account.openLogin()
        } else roamingOpen = true
    }

    fun playRoaming() {
        if (account.profile == null) openRoaming()
        else if (roaming.active) {
            roamingOpen = true
            if (!player.playing) player.toggle()
        } else startRoaming()
    }

    fun startRoaming() = changeRoamingPreset(roaming.preset)

    fun selectRoamingMode(mode: RoamingMode) {
        if (mode != RoamingMode.Scene) changeRoamingPreset(RoamingPreset(mode))
    }

    fun selectRoamingScene(scene: RoamingScene) {
        changeRoamingPreset(RoamingPreset(RoamingMode.Scene, scene))
    }

    private fun changeRoamingPreset(preset: RoamingPreset) {
        if (account.profile == null) {
            openRoaming()
            return
        }
        val state = roaming
        if (state.active && state.pendingPreset == null && state.preset == preset) return
        if (state.pendingPreset == preset) return
        val generation = ++roamingToken
        roamingJob?.cancel()
        roamingMoreJob?.cancel()
        roaming = state.copy(pendingPreset = preset, error = null, nextError = null)
        roamingJob = scope.launch {
            try {
                val batch = music.personalRoaming(preset.mode, preset.scene)
                val fresh = mergeRoamingSongs(emptyList(), batch, roamingRemoved)
                val tracks = fresh.map(Track::online)
                ensureActive()
                if (roamingToken != generation) return@launch
                if (tracks.isEmpty()) {
                    roaming = roaming.copy(pendingPreset = null, error = "这个模式下暂时没有可播放的歌曲")
                    return@launch
                }
                if (!state.active) {
                    playModeBeforeRoaming = player.mode
                    player.mode = PlayMode.Order
                }
                roaming = roaming.copy(
                    active = true, preset = preset, pendingPreset = null,
                    songs = fresh, error = null, nextError = null, exhausted = false, loadingMore = false,
                )
                player.play(tracks.first(), tracks)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (roamingToken == generation) {
                    roaming = roaming.copy(pendingPreset = null, error = "暂时无法开始私人漫游，请稍后再试")
                    notify("暂时无法开始私人漫游，请稍后再试")
                }
            } finally {
                if (roamingToken == generation) roaming = roaming.copy(pendingPreset = null)
            }
        }
    }

    fun continueRoaming() {
        if (roamingMoreJob?.isActive == true) return
        if (!roaming.active) startRoaming() else loadRoamingMore(playAfterAppend = true)
    }

    private fun maybeLoadRoamingMore() {
        val state = roaming
        if (!state.active || state.loadingMore || state.nextError != null) return
        val index = state.songs.indexOfFirst { it.id == player.current?.id }
        if (index >= 0 && state.songs.lastIndex - index <= 1) loadRoamingMore(playAfterAppend = false)
    }

    private fun loadRoamingMore(playAfterAppend: Boolean) {
        val state = roaming
        if (!state.active || state.loadingMore) return
        val generation = roamingToken
        roaming = state.copy(loadingMore = true, nextError = null, exhausted = false)
        roamingMoreJob = scope.launch {
            try {
                val batch = music.personalRoaming(state.preset.mode, state.preset.scene)
                val fresh = mergeRoamingSongs(roaming.songs, batch, roamingRemoved)
                ensureActive()
                if (roamingToken != generation) return@launch
                if (fresh.isEmpty()) {
                    roaming = roaming.copy(loadingMore = false, exhausted = true, nextError = "暂时没有更多新歌")
                    return@launch
                }
                player.appendToQueue(fresh.map(Track::online))
                roaming = roaming.copy(
                    songs = roaming.songs + fresh, loadingMore = false, nextError = null, exhausted = false,
                )
                if (playAfterAppend) {
                    if (player.current == null) player.play(fresh.first().let(Track::online), player.queue)
                    else player.nextInQueue()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (roamingToken == generation) roaming = roaming.copy(loadingMore = false, nextError = "下一批加载失败，请重试")
            } finally {
                if (roamingToken == generation) roaming = roaming.copy(loadingMore = false)
            }
        }
    }

    fun trashCurrentRoamingSong() {
        val state = roaming
        val current = player.current ?: return
        val id = current.id ?: return
        if (!state.active || state.songs.none { it.id == id } || state.trashSongId != null) return
        val generation = roamingToken
        roaming = state.copy(trashSongId = id)
        scope.launch {
            try {
                if (!music.trashPersonalRoamingSong(id)) {
                    notify("暂时无法移出这首歌，请稍后再试")
                    return@launch
                }
                if (roamingToken != generation) return@launch
                roamingRemoved += id
                player.remove(current)
                roaming = roaming.copy(songs = roaming.songs.filterNot { it.id == id })
                notify("已移出私人漫游推荐")
                if (roaming.songs.none { it.id == player.current?.id } && roaming.songs.isNotEmpty()) {
                    loadRoamingMore(playAfterAppend = true)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notify("暂时无法移出这首歌，请稍后再试")
            } finally {
                if (roaming.trashSongId == id) roaming = roaming.copy(trashSongId = null)
            }
        }
    }

    private fun leaveRoaming() {
        roamingJob?.cancel()
        roamingMoreJob?.cancel()
        roamingJob = null
        roamingMoreJob = null
        playModeBeforeRoaming?.let { if (player.mode == PlayMode.Order) player.mode = it }
        playModeBeforeRoaming = null
        roaming = roaming.copy(
            active = false, songs = emptyList(), pendingPreset = null, loadingMore = false,
            nextError = null, error = null, exhausted = false, trashSongId = null,
        )
    }

    fun toggleLocal(track: Track) {
        library.toggle(track)
        notify(if (likedLocally(track)) "已加入本机喜欢" else "已从本机喜欢移除")
    }

    fun likedLocally(track: Track) = library.data.liked.any { it.key == track.key }

    fun liked(track: Track): Boolean {
        val id = track.id
        return if (id != null && account.profile != null) id in account.favorites.value.likedSongIds
        else likedLocally(track)
    }

    fun showLocal(value: Boolean) {
        localView = value
        listFilter = ""
        if (cloud && selected == Destination.Liked && !account.liked.loaded && !account.liked.loading) {
            account.loadLiked()
        }
    }

    private fun clearStack() {
        stack.forEach { it.clear() }
        stack.clear()
    }

    fun navigate(target: Destination) {
        if (target == selected && detail == null && !fullPlayer) scroll.requestScrollToItem(0)
        if (target != selected) localView = false
        selected = target
        searchFocus = 0
        consumeFilterFocus()
        clearStack()
        showLocal(localView)
        fullPlayer = false
        volumeOpen = false
        queueOpen = false
        if (target == Destination.Search) {
            if (search.submitted.isEmpty()) searchFocus++
            lyrics = false
            if (!search.hot.loaded && !search.hot.loading) search.hot.load(scope, music::hotSearches)
        }
    }

    fun search(keyword: String, tab: SearchTab = search.tab) {
        if (keyword.isBlank()) return
        navigate(Destination.Search)
        if (tab != search.tab) {
            search.clear()
            search.select(tab)
        }
        searchFocus = 0
        search.submit(keyword)
    }

    fun open(item: Playlist) {
        if (item.id == DAILY && account.profile == null) {
            account.openLogin()
            return
        }
        queueOpen = false
        fullPlayer = false
        if (playlist != item) {
            if (stack.size == 20) stack.removeAt(0).clear()
            stack.add(DetailPage(item))
        }
        loadDetail()
    }

    fun loadDetail(more: Boolean = false) {
        val page = detail ?: return
        if (more && (page.loading || page.value.remainingIds.isEmpty())) return
        page.load(scope) {
            if (more) page.value.nextPage() else {
                val result = collection(page.target, refresh = page.loaded)
                currentCoroutineContext().ensureActive()
                page.subscribed = null
                result
            }
        }
    }

    fun toggleSubscription() {
        val item = detail?.info ?: return
        account.toggleSubscription(item) { subscribed ->
            stack.filter { it.info?.id == item.id }.forEach { it.subscribed = subscribed }
        }
    }

    private suspend fun CollectionContent.nextPage(): CollectionContent {
        val batch = remainingIds.take(100)
        val added = music.tracksInOrder(batch)
        return copy(
            tracks = (tracks + added).distinctBy { it.key },
            remainingIds = remainingIds.subList(batch.size, remainingIds.size),
        )
    }

    fun playSelection(track: Track, selection: List<Track>) {
        val pending = when {
            filter.isNotBlank() -> emptyList()
            detail != null -> detail?.value?.remainingIds.orEmpty()
            cloud && selected == Destination.Liked -> account.favorites.value.likedSongIds.drop(account.likedOffset)
            else -> emptyList()
        }
        player.play(track, selection, remainingIds = pending)
    }

    private suspend fun collection(item: Playlist, refresh: Boolean = false): CollectionContent {
        return when {
            item.id == DAILY -> {
                val cached = home.value.daily
                if (refresh || cached.isEmpty()) CollectionContent(music.dailySongs().map(Track::online))
                else CollectionContent(cached)
            }
            item.id == DISCOVERY -> {
                val picks = home.value.state.personalizedSongs
                if (refresh || picks.isEmpty()) CollectionContent(music.personalizedSongs().map(Track::online))
                else CollectionContent(picks.map(::Track))
            }
            item.type == CollectionType.Artist -> {
                val artist = music.artistDetail(item.id)
                CollectionContent(artist.hotSongs.map(Track::online), albums = artist.albums.map { it.target() })
            }
            item.type == CollectionType.Album -> CollectionContent(music.albumDetail(item.id).songs.map(Track::online))
            else -> {
                val page = music.playlistSongs(item.id, 0, 100)
                val info = page.detail?.let { it.copy(coverUrl = mediaUri(it.coverUrl)?.toString()) }
                var result = CollectionContent(page.songs.distinctBy { it.id }.map(Track::online), page.remainingIds, info)
                while (result.tracks.isEmpty() && result.remainingIds.isNotEmpty()) {
                    result = result.nextPage()
                }
                result
            }
        }
    }

    fun playCard(item: Playlist) {
        if (item.id == DAILY && account.profile == null) {
            account.openLogin()
            return
        }
        playListRequest?.cancel()
        playListRequest = scope.launch {
            loadingCard = item.id
            try {
                val content = collection(item)
                ensureActive()
                playListRequest = null
                val tracks = content.tracks
                if (tracks.isNotEmpty()) player.play(tracks.first(), tracks, remainingIds = content.remainingIds)
                else notify("暂无歌曲")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                notify(error.displayMessage())
            } finally {
                if (isActive || playListRequest == coroutineContext.job) loadingCard = null
            }
        }
    }

    private fun identityChanged(clearOnline: Boolean) {
        if (roaming.active || roaming.pendingPreset != null || roamingJob?.isActive == true) {
            leaveRoaming()
            roamingOpen = false
        }
        if (clearOnline) {
            player.clearOnlineQueue()
            if (player.current == null) {
                fullPlayer = false
                lyrics = false
                queueOpen = false
            }
            saveQueue()
        }
        val id = account.profile?.id
        if (homeAccountId != id) {
            val wasSignedIn = homeAccountId != null
            homeAccountId = id
            home.clear()
            playListRequest?.cancel()
            loadingCard = null
            addTrack = null
            if (wasSignedIn) {
                search.clear()
                search.hot.clear()
                navigate(Destination.Mine)
            } else if (playlist?.id == DISCOVERY) {
                navigate(selected)
            } else if (detail != null && id != null) {
                loadDetail()
            } else if (cloud && selected == Destination.Liked) {
                account.loadLiked()
            }
        }
        reload()
    }

    fun reload() {
        home.load(scope) { HomeContent(music.homeFeed()) }
    }

    fun refresh() {
        when {
            detail != null -> loadDetail()
            selected == Destination.Search -> search.load()
            account.restoreError != null -> account.restore()
            selected == Destination.Home -> reload()
            selected == Destination.Mine -> account.restore()
            cloud && selected == Destination.Liked -> account.refreshLikes()
            cloud && selected == Destination.Recent -> account.recent.load(scope) { music.recentSongs().map(Track::online) }
        }
    }

    fun importFiles(chosen: List<File>) {
        if (chosen.isEmpty()) return
        val imported = chosen.filter { it.isFile && it.extension.lowercase() in setOf("mp3", "wav", "m4a") }
            .map(Track::local)
        if (imported.size != chosen.size) notify("可打开 MP3、WAV 和 M4A 文件")
        if (imported.isEmpty()) return
        val files = (imported + library.data.local).distinctBy { it.key }
        library.save(library.data.copy(local = files))
        navigate(Destination.Local)
        scroll.requestScrollToItem(0)
        player.play(files.first(), files)
    }

    fun back(): Boolean {
        when {
            volumeOpen -> volumeOpen = false
            queueOpen -> queueOpen = false
            fullPlayer -> fullPlayer = false
            detail != null -> stack.removeAt(stack.lastIndex).clear()
            lyrics -> lyrics = false
            selected == Destination.Search && search.submitted.isNotEmpty() -> search.clear()
            else -> return false
        }
        return true
    }

    companion object {
        const val DAILY = -1L
        const val DISCOVERY = -2L
    }
}
