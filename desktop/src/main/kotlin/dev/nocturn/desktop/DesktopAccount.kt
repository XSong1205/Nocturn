package dev.nocturn.desktop

import androidx.compose.runtime.*
import dev.nocturn.app.data.FavoriteStateSnapshot
import dev.nocturn.app.data.FavoriteStateStore
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.ui.state.LoginController
import dev.nocturn.app.ui.state.LoginUiState
import kotlinx.coroutines.*

/** Session transitions and in-memory, account-scoped shelves. Never merge these with library.json. */
internal class DesktopAccount(
    private val scope: CoroutineScope,
    private val music: Music,
    private val notify: (String) -> Unit,
    private val identityChanged: (clearOnline: Boolean) -> Unit,
) {
    var profile by mutableStateOf(music.session.value)
        private set
    var loginState by mutableStateOf(LoginUiState())
        private set
    var restoring by mutableStateOf(false)
        private set
    var signingOut by mutableStateOf(false)
        private set
    var restoreError by mutableStateOf<String?>(null)
        private set
    var confirmLogout by mutableStateOf(false)
    var rememberLogin by mutableStateOf(music.rememberLogin)
        private set
    val saved get() = music.sessionSaved
    val playlists = ContentPage<List<PlaylistSummary>>(emptyList())
    val stats = ContentPage<AccountStats?>(null)
    val membership = ContentPage<MusicMembership?>(null)
    val recent = SongPage()
    val favorites = ContentPage(FavoriteStateSnapshot())
    val liked = SongPage()
    var likedOffset by mutableIntStateOf(0)
        private set
    val hasMoreLiked get() = likedOffset < favorites.value.likedSongIds.size
    private var sessionRequest: Job? = null
    private var likedRequested = false
    private val mutations = mutableStateMapOf<Long, Job>()
    private val subscriptions = mutableStateMapOf<Long, Job>()
    private val favoriteStore = FavoriteStateStore(
        isLoggedIn = music::isLoggedIn,
        currentAccountId = { music.session.value?.id },
        loadLikedSongIds = music::likedSongIds,
        persistLiked = { accountId, songId, liked -> music.setLiked(songId, liked, accountId) },
    )

    val login = LoginController(scope, music, { loginState = it }) { account ->
        accept(account)
        notify(if (saved) "已登录，已在这台电脑上记住登录" else "已登录，仅本次有效")
    }

    fun openLogin() {
        if (signingOut || profile != null) return
        if (restoring) {
            notify("正在恢复登录，请稍候")
            return
        }
        login.open()
    }

    fun remember(value: Boolean) {
        if (!loginState.canDismiss || loginState.authorizedProfile != null) return
        rememberLogin = value
        music.rememberLogin = value
    }

    fun restore() {
        if (restoring || signingOut || loginState.visible) return
        sessionRequest?.cancel()
        restoring = true
        restoreError = null
        sessionRequest = scope.launch {
            try {
                val previous = profile != null || saved
                val account = music.restoreSession()
                ensureActive()
                val expired = previous && account == null
                accept(account, clearOnline = expired)
                if (expired) notify("登录已过期，请重新登录")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                restoreError = error.displayMessage()
                // Public browsing and playback of local files still work when verification fails.
                identityChanged(false)
            } finally {
                if (isActive) restoring = false
            }
        }
    }

    fun signOut() {
        if (signingOut) return
        sessionRequest?.cancel()
        restoring = false
        signingOut = true
        confirmLogout = false
        sessionRequest = scope.launch {
            try {
                music.logout()
                ensureActive()
                accept(null, clearOnline = true)
                notify("已清除这台电脑上的登录记录")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                notify(error.displayMessage())
            } finally {
                if (isActive) signingOut = false
            }
        }
    }

    private fun accept(account: AccountProfile?, clearOnline: Boolean = false) {
        val switched = profile != null && profile?.id != account?.id
        restoreError = null
        if (profile?.id != account?.id || account == null) {
            mutations.values.toList().forEach { it.cancel() }
            mutations.clear()
            subscriptions.values.toList().forEach { it.cancel() }
            subscriptions.clear()
            playlists.clear()
            stats.clear()
            membership.clear()
            recent.clear()
            favorites.clear()
            liked.clear()
            likedOffset = 0
            likedRequested = false
        }
        profile = account
        favoriteStore.syncAccount()
        if (account != null) refresh()
        identityChanged(clearOnline || switched)
    }

    fun refresh() {
        if (profile == null) return
        playlists.load(scope, music::userPlaylists)
        stats.load(scope, music::accountStats)
        membership.load(scope, music::musicMembership)
        recent.load(scope) { music.recentSongs().map(Track::online) }
        refreshLikes()
    }

    fun refreshLikes() {
        if (profile == null) return
        favorites.load(scope) {
            val snapshot = favoriteStore.refresh()
            currentCoroutineContext().ensureActive()
            if (likedRequested) loadLiked(ids = snapshot.likedSongIds)
            snapshot
        }
    }

    fun loadLiked(more: Boolean = false, ids: Set<Long>? = null) {
        if (profile == null) return
        likedRequested = true
        if (ids == null && favorites.loading) return
        val offset = if (more) likedOffset else 0
        liked.load(scope) {
            val songIds = ids ?: run {
                favoriteStore.ensureLoaded()
                currentCoroutineContext().ensureActive()
                val snapshot = favoriteStore.snapshot.value
                if (snapshot.accountId != profile?.id) throw CancellationException()
                if (!favorites.loading) favorites.replace(snapshot)
                snapshot.likedSongIds
            }
            val window = songIds.drop(offset).take(100)
            val songs = music.tracksInOrder(window)
            currentCoroutineContext().ensureActive()
            likedOffset = offset + window.size
            val previous = if (more) liked.tracks else emptyList()
            (previous + songs).distinctBy { it.key }
        }
    }

    fun isSubscribing(id: Long) = subscriptions.containsKey(id)

    fun toggleSubscription(playlist: PlaylistDetail, onChanged: (Boolean) -> Unit) {
        val accountId = profile?.id ?: return openLogin()
        if (!playlist.canSubscribe || signingOut || isSubscribing(playlist.id)) return
        val request = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val saved = music.setPlaylistSubscribed(playlist.id, !playlist.subscribed)
                ensureActive()
                if (profile?.id != accountId) return@launch
                onChanged(saved)
                playlists.load(scope, music::userPlaylists)
                notify(if (saved) "已收藏歌单" else "已取消收藏")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                notify(error.displayMessage())
            } finally {
                if (subscriptions[playlist.id] == coroutineContext.job) subscriptions.remove(playlist.id)
            }
        }
        subscriptions[playlist.id] = request
        request.start()
    }

    fun toggleFavorite(track: Track) {
        val songId = track.id ?: return
        val accountId = profile?.id ?: return
        if (signingOut || mutations.containsKey(songId)) return
        if (!favorites.value.loaded) {
            if (!favorites.loading) refreshLikes()
            notify("正在同步喜欢列表，请稍后再试")
            return
        }
        val request = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = favoriteStore.toggle(songId, accountId, requireLoaded = true) ?: return@launch
                ensureActive()
                val snapshot = favoriteStore.snapshot.value
                if (profile?.id != accountId || snapshot.accountId != accountId) return@launch
                favorites.replace(snapshot)
                if (liked.loading) loadLiked(ids = snapshot.likedSongIds)
                else if (liked.loaded) {
                    val remaining = liked.tracks.filterNot { it.id == songId }
                    val change = if (result) 1 else if (remaining.size != liked.tracks.size) -1 else 0
                    likedOffset = (likedOffset + change).coerceIn(0, snapshot.likedSongIds.size)
                    liked.replace(if (result) listOf(track) + remaining else remaining)
                }
                notify(if (result) "已加入云端喜欢" else "已从云端喜欢移除")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                notify(error.displayMessage())
            } finally {
                if (mutations[songId] == coroutineContext.job) mutations.remove(songId)
            }
        }
        mutations[songId] = request
        request.start()
    }
}
