package dev.nocturn.app

import android.app.Application
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.material3.SnackbarDuration
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.nocturn.app.data.LoginDeviceBranding
import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.MusicRepositoryException
import dev.nocturn.app.data.ScrobbleDraft
import dev.nocturn.app.data.ScrobbleEnd
import dev.nocturn.app.data.SettingsStore
import dev.nocturn.app.data.download.DownloadEntry
import dev.nocturn.app.data.download.DownloadStorageLocation
import dev.nocturn.app.data.rankedStreams
import dev.nocturn.app.data.model.DecoderPreference
import dev.nocturn.app.data.model.StreamingNetwork
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.initialMembership
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.FreeListenClaimResult
import dev.nocturn.app.data.model.FreeListenRights
import dev.nocturn.app.data.model.HomeFeed
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.PlaylistEditResult
import dev.nocturn.app.data.model.PlaylistSongsPage
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.RoamingPreset
import dev.nocturn.app.data.model.label
import dev.nocturn.app.data.model.mergeRoamingSongs
import dev.nocturn.app.data.model.SearchAlbumsPage
import dev.nocturn.app.data.model.SearchArtistsPage
import dev.nocturn.app.data.model.SearchPlaylistsPage
import dev.nocturn.app.data.model.SearchSongsPage
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.data.model.Toplist
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.data.model.isDynamic
import dev.nocturn.app.playback.PlayableSong
import dev.nocturn.app.playback.PlaybackEngine
import dev.nocturn.app.playback.PlaybackQueueItem
import dev.nocturn.app.playback.PlaybackSnapshot
import dev.nocturn.app.playback.RepeatMode
import dev.nocturn.app.playback.StreamRequest
import dev.nocturn.app.ui.components.SnackbarMessage
import dev.nocturn.app.ui.state.AlbumUiState
import dev.nocturn.app.ui.state.AppTab
import dev.nocturn.app.ui.state.ArtistUiState
import dev.nocturn.app.ui.state.DetailStateStore
import dev.nocturn.app.ui.state.HomeUiState
import dev.nocturn.app.ui.state.LibraryUiState
import dev.nocturn.app.ui.state.LikedSongsUiState
import dev.nocturn.app.ui.state.LoginMode
import dev.nocturn.app.ui.state.LoginController
import dev.nocturn.app.ui.state.MiniPlayerUiState
import dev.nocturn.app.ui.state.NavState
import dev.nocturn.app.ui.state.PlaybackMode
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.state.PlaylistPickerUiState
import dev.nocturn.app.ui.state.PlaylistUiState
import dev.nocturn.app.ui.state.Screen
import dev.nocturn.app.ui.state.SearchTab
import dev.nocturn.app.ui.state.SearchUiState
import dev.nocturn.app.ui.state.RoamingUiState
import dev.nocturn.app.ui.state.SettingsUiState
import dev.nocturn.app.ui.state.SongActionsUiState
import java.io.File
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import dev.nocturn.app.ui.util.greetingForHour
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import dev.nocturn.localapi.client.RoamingMode
import dev.nocturn.localapi.client.RoamingScene
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One application-scoped view model drives the whole shell: navigation, screen states, account
 * sign-in and the playback session. Screens stay stateless and receive immutable state plus
 * callbacks from [dev.nocturn.app.ui.NocturnApp].
 */
class NocturnViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as NocturnApplication).container
    private val repository: MusicRepository = container.repository
    private val engine: PlaybackEngine = container.playback
    private val settings: SettingsStore = container.settings
    private val deviceModelLabel: String by lazy {
        LoginDeviceBranding.deviceModelLabel(Build.BRAND, Build.MANUFACTURER, Build.MODEL, Build.DEVICE)
    }

    private var freeListenEntryUnlocked = settings.freeListenEntryUnlocked
    private var aboutLogoTaps = 0

    private val mutableNavigation = MutableStateFlow(NavState())
    val navigation: StateFlow<NavState> = mutableNavigation.asStateFlow()

    private val mutableHome = MutableStateFlow(
        HomeUiState(
            greeting = greetingForHour(),
            freeListenEntryUnlocked = freeListenEntryUnlocked,
        ),
    )
    val home: StateFlow<HomeUiState> = mutableHome.asStateFlow()

    private val mutableSearch = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = mutableSearch.asStateFlow()

    private val mutableLibrary = MutableStateFlow(
        LibraryUiState(
            themeMode = settings.themeMode,
            colorSchemeKey = settings.colorSchemeKey,
            customSeedColor = settings.customSeedColor,
            colorEngine = settings.colorEngine,
            dynamicVariant = settings.dynamicVariant,
            dynamicColor = settings.dynamicColor,
            hapticsEnabled = settings.hapticsEnabled,
            lyriconEnabled = settings.lyriconEnabled,
        ),
    )
    val library: StateFlow<LibraryUiState> = mutableLibrary.asStateFlow()

    private val mutableSettings = MutableStateFlow(
        SettingsUiState(
            membership = container.qualityProfile.membership,
            wifiOrder = container.qualityProfile.networkOrder(StreamingNetwork.Wifi),
            mobileOrder = container.qualityProfile.networkOrder(StreamingNetwork.Mobile),
            decoderPreference = settings.decoderPreference,
            decoderFallback = settings.decoderFallback,
            volumeBalanceEnabled = settings.volumeBalanceEnabled,
            immerseType = settings.immerseType,
            unblockEnabled = settings.unblockEnabled,
            themeMode = settings.themeMode,
            colorSchemeKey = settings.colorSchemeKey,
            customSeedColor = settings.customSeedColor,
            colorEngine = settings.colorEngine,
            dynamicVariant = settings.dynamicVariant,
            dynamicColor = settings.dynamicColor,
            hapticsEnabled = settings.hapticsEnabled,
            lyriconEnabled = settings.lyriconEnabled,
            qqLyricFallbackEnabled = settings.qqLyricFallbackEnabled,
            scrobbleEnabled = settings.scrobbleEnabled,
            relayPlayStateEnabled = settings.relayPlayStateEnabled,
            searchHistoryCount = settings.searchHistory().size,
            version = appVersionName(),
        ),
    )
    val settingsUi: StateFlow<SettingsUiState> = mutableSettings.asStateFlow()

    // Detail routes keep one state per back-stack entry, keyed by id, so stacked pages of the same
    // kind (album -> artist -> album) never overwrite each other.
    private val playlistStates = DetailStateStore<PlaylistUiState>()
    val playlists: StateFlow<Map<Long, PlaylistUiState>> = playlistStates.states

    private val albumStates = DetailStateStore<AlbumUiState>()
    val albums: StateFlow<Map<Long, AlbumUiState>> = albumStates.states

    private val artistStates = DetailStateStore<ArtistUiState>()
    val artists: StateFlow<Map<Long, ArtistUiState>> = artistStates.states

    private val mutableLikedSongs = MutableStateFlow(LikedSongsUiState())
    val likedSongs: StateFlow<LikedSongsUiState> = mutableLikedSongs.asStateFlow()

    private var currentPlaybackMode: PlaybackMode = settings.playbackMode
    private var playbackModeSyncedToEngine: Boolean = false

    private val mutablePlayer = MutableStateFlow(
        PlayerUiState(
            shuffle = currentPlaybackMode.toEngineShuffle(),
            repeatMode = currentPlaybackMode.toEngineRepeatMode(),
            playbackMode = currentPlaybackMode,
            playbackSpeed = settings.playbackSpeed,
            isLoggedIn = repository.session.value != null,
            membership = container.qualityProfile.membership,
            qualityOverride = container.qualityProfile.override,
        ),
    )
    val player: StateFlow<PlayerUiState> = mutablePlayer.asStateFlow()

    private val mutableRoaming = MutableStateFlow(RoamingUiState(preset = settings.roamingPreset))
    val roaming: StateFlow<RoamingUiState> = mutableRoaming.asStateFlow()

    private val mutableMiniPlayer = MutableStateFlow(MiniPlayerUiState())
    val miniPlayer: StateFlow<MiniPlayerUiState> = mutableMiniPlayer.asStateFlow()

    /** Song "更多" sheet state shared by every track row and the now-playing menu. */
    private val mutableSongActions = MutableStateFlow(SongActionsUiState())
    val songActions: StateFlow<SongActionsUiState> = mutableSongActions.asStateFlow()

    /** Batch "添加到歌单" picker opened from playlist multi-select. */
    private val mutablePlaylistPicker = MutableStateFlow(PlaylistPickerUiState())
    val playlistPicker: StateFlow<PlaylistPickerUiState> = mutablePlaylistPicker.asStateFlow()

    /** Whether the now-playing "更多" sheet is presented by the shell. */
    private val mutableShowPlayerMore = MutableStateFlow(false)
    val showPlayerMore: StateFlow<Boolean> = mutableShowPlayerMore.asStateFlow()

    /** Inline feedback for the now-playing sheet (its dialog window covers the shell snackbar). */
    private val mutablePlayerMoreMessage = MutableStateFlow<String?>(null)
    val playerMoreMessage: StateFlow<String?> = mutablePlayerMoreMessage.asStateFlow()

    /** Offline download entries (in-flight first is computed by the downloads screen). */
    val downloads: StateFlow<List<DownloadEntry>> = container.downloads.entries

    /** Where new downloads are saved (private directory or user-selected folder). */
    val downloadStorage: StateFlow<DownloadStorageLocation> = container.downloads.storage

    private val mutableMessages = MutableSharedFlow<SnackbarMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<SnackbarMessage> = mutableMessages.asSharedFlow()

    private val mutableReselectEvents = MutableSharedFlow<AppTab>(extraBufferCapacity = 1)
    val tabReselectEvents: SharedFlow<AppTab> = mutableReselectEvents.asSharedFlow()

    private val mutableFreeListenRights = MutableStateFlow<FreeListenRights?>(null)
    val freeListenRights: StateFlow<FreeListenRights?> = mutableFreeListenRights.asStateFlow()

    private val mutableIsFreeListenLoading = MutableStateFlow(false)
    val isFreeListenLoading: StateFlow<Boolean> = mutableIsFreeListenLoading.asStateFlow()

    private val mutableAutoClaimFreeListen = MutableStateFlow(settings.autoClaimFreeListen)
    val autoClaimFreeListen: StateFlow<Boolean> = mutableAutoClaimFreeListen.asStateFlow()

    private val mutableShowFreeListenDialog = MutableStateFlow(false)
    val showFreeListenDialog: StateFlow<Boolean> = mutableShowFreeListenDialog.asStateFlow()

    private var freeListenMonitorJob: Job? = null

    /** Cached account playlists for the "添加到歌单" picker; invalidated on logout. */
    private var cachedPlaylists: List<PlaylistSummary>? = null

    /** Original order captured when a playlist enters manual reorder mode. */
    private val reorderOriginals = mutableMapOf<Long, List<Song>>()

    /** Selected songs waiting for a target playlist in the batch-add picker. */
    private data class PendingBatchAdd(val sourcePlaylistId: Long, val songIds: List<Long>)
    private var pendingBatchAdd: PendingBatchAdd? = null

    private var queue: List<Song> = emptyList()
    private val recoveredPlaceholderIds = mutableSetOf<Long>()
    private var playbackConnectJob: Job? = null
    private var queueEnrichJob: Job? = null
    private data class QueuePlaylist(val id: Long, val nextOffset: Int?)
    private data class SavedQueue(val songs: List<Song>, val playlist: QueuePlaylist?)

    private var savedQueueBeforeHeartbeat: SavedQueue? = null
    private var activePlaylistId: Long? = null
    private val likedSongIds = linkedSetOf<Long>()
    private val favorites = container.favorites
    private var searchRequest: Job? = null
    private var suggestionRequest: Job? = null
    private var playbackRequest: Job? = null
    private var installedQueueRequest: Job? = null
    private var queuePlaylist: QueuePlaylist? = null
    private var roamingToken: Long? = null
    private var roamingNextToken = 0L
    private var roamingLoadJob: Job? = null
    private var roamingMoreJob: Job? = null
    private var continueRoamingAfterLoad = false
    private val roamingRemoved = linkedSetOf<Long>()
    private var playbackModeBeforeRoaming: PlaybackMode? = null
    private var heartbeatRequest: Job? = null
    private var queueRestoreRequest: Job? = null
    private var playbackModeBeforeHeartbeat = PlaybackMode.Sequence
    private var heartbeatQueueApplied = false
    private var preparingPlaylistId: Long? = null
    private var lyricsRequest: Job? = null
    private var currentLyricsSongId: Long? = null
    private var libraryRequest: Job? = null
    private var homeRequest: Job? = null
    private var homeSessionReady = false
    private var homeLoaded = false
    private var homeAccountId: Long? = null
    private var libraryLoaded = false
    private var undoHomeFeedSnapshot: HomeFeedSnapshot? = null
    private var redoHomeFeedSnapshot: HomeFeedSnapshot? = null

    private data class HomeFeedSnapshot(
        val recommendedPlaylists: List<PlaylistSummary>,
        val charts: List<Toplist>,
        val dailySongs: List<Song>,
        val personalizedSongs: List<Song>,
        val songsFromAccount: Boolean,
        val radarPlaylist: PlaylistSummary?,
    ) {
        val hasContent: Boolean
            get() = recommendedPlaylists.isNotEmpty() ||
                charts.isNotEmpty() ||
                dailySongs.isNotEmpty() ||
                personalizedSongs.isNotEmpty() ||
                radarPlaylist != null

        fun contentDiffersFrom(other: HomeFeedSnapshot): Boolean =
            recommendedPlaylists.map { it.id } != other.recommendedPlaylists.map { it.id } ||
                dailySongs.map { it.id } != other.dailySongs.map { it.id } ||
                personalizedSongs.map { it.id } != other.personalizedSongs.map { it.id } ||
                songsFromAccount != other.songsFromAccount ||
                radarPlaylist?.id != other.radarPlaylist?.id ||
                charts.map { it.id } != other.charts.map { it.id }
    }

    // --- Playback reporting: 播放信息上传 / 听歌打卡 / 播放状态 ---------------------------------
    /** Session id for `relay/play/state/submit`, rotated whenever a new playback session starts. */
    private var playbackSessionId: String = generatePlaybackSessionId()
    private var trackedSong: Song? = null
    private var trackedSourceId: Long? = null
    private var trackedPlayedMs: Long = 0L
    /** Stable id for the current round's durable checkpoint/outbox entry. */
    private var activeScrobbleRoundId: String? = null
    /** Monotonic timestamp of the last disk checkpoint, not the last network attempt. */
    private var lastScrobbleCheckpointMs: Long = 0L
    private var lastSnapshotNanos: Long = 0L
    private var wasPlaying: Boolean = false
    /** A listen round starts on the first real playback and ends on switch/end/stop. */
    private var roundStarted: Boolean = false
    /** The NCBL _plv/_pld pair is settled exactly once per listen round. */
    private var roundSettled: Boolean = false
    private var trackedLastPositionMs: Long = 0L
    private var trackedLastDurationMs: Long = 0L
    private var trackedLastDiscontinuity: Long = 0L
    private var lastPlayStateSubmitMs: Long = 0L
    private var reportedDiscontinuity: Long = 0L

    init {
        observeFavoriteState()
        observePlayback()
        observeScrobbleOutbox()
        connectPlayback()
        observeDownloads()
        observeSleepTimer()
        refreshLibrary()
        loadSearchLanding()
        startFreeListenMonitor()
        observeMusicMembership()
        viewModelScope.launch {
            repository.session.collect { profile ->
                favorites.syncAccount()
                if (profile != null) {
                    val previousAccountId = mutableLibrary.value.profile?.id
                    val wasLoggedIn = mutableLibrary.value.loggedIn
                    mutableLibrary.update { it.copy(loggedIn = true, profile = profile) }
                    mutableHome.update { it.copy(isLoggedIn = true, isVip = profile.vipLevel > 0) }
                    if (previousAccountId != null && previousAccountId != profile.id) {
                        if (mutableRoaming.value.active || mutableRoaming.value.pendingPreset != null || roamingToken != null) {
                            clearRoamingSession()
                        }
                        viewModelScope.launch {
                            try {
                                favorites.ensureLoaded()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                // A library refresh can retry loading the favorites.
                            }
                        }
                    }
                    syncHomeAccount()
                    if (!wasLoggedIn) {
                        loadSearchLanding()
                    }
                } else if (mutableLibrary.value.loggedIn || mutableLibrary.value.profile != null) {
                    if (mutableRoaming.value.active || mutableRoaming.value.pendingPreset != null || roamingToken != null) {
                        clearRoamingSession()
                    }
                    likedSongIds.clear()
                    cachedPlaylists = null
                    pendingBatchAdd = null
                    mutablePlaylistPicker.value = PlaylistPickerUiState()
                    mutableLibrary.update {
                        it.copy(
                            loggedIn = false,
                            profile = null,
                            stats = null,
                            playlists = emptyList(),
                            recentSongs = emptyList(),
                            likedCount = null,
                            createPlaylistVisible = false,
                            creatingPlaylist = false,
                            createPlaylistError = null,
                        )
                    }
                    mutableHome.update { it.copy(isLoggedIn = false, isVip = false) }
                    applyLikedState()
                    clearHomeUndoSnapshots()
                    syncHomeAccount()
                    loadSearchLanding()
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Navigation
    // ---------------------------------------------------------------------------------------

    fun selectTab(tab: AppTab) {
        if (mutableNavigation.value.tab == tab) {
            // Reselecting current tab: pop to root if currently on a sub-screen
            if (mutableNavigation.value.stack.isNotEmpty()) {
                mutableNavigation.update { it.copy(stack = emptyList()) }
                pruneDetailStates()
            } else {
                // Already at root of active tab: notify reselect (e.g. scroll list to top)
                mutableReselectEvents.tryEmit(tab)
            }
            return
        }
        // Switching tabs preserves existing back stacks for all tabs
        mutableNavigation.update { it.copy(tab = tab) }
        pruneDetailStates()
        when (tab) {
            AppTab.Home -> Unit
            AppTab.Library -> if (!libraryLoaded) refreshLibrary()
            AppTab.Search -> Unit
        }
    }

    // Re-opening a page that is still on the stack reuses its loaded state; a failed or missing
    // entry is fetched again.
    fun openPlaylist(playlistId: Long) {
        activePlaylistId = playlistId
        val target = Screen.Playlist(playlistId)
        if (mutableNavigation.value.stack.lastOrNull() == target) return
        mutableNavigation.update { it.copy(stack = it.stack + target) }
        pruneDetailStates()
        if (playlistStates[playlistId]?.detail == null) loadPlaylist(playlistId)
    }

    fun openAlbum(albumId: Long) {
        val target = Screen.Album(albumId)
        if (mutableNavigation.value.stack.lastOrNull() == target) return
        mutableNavigation.update { it.copy(stack = it.stack + target) }
        pruneDetailStates()
        if (albumStates[albumId]?.detail == null) loadAlbum(albumId)
    }

    fun openArtist(artistId: Long) {
        val target = Screen.Artist(artistId)
        if (mutableNavigation.value.stack.lastOrNull() == target) return
        mutableNavigation.update { it.copy(stack = it.stack + target) }
        pruneDetailStates()
        if (artistStates[artistId]?.detail == null) loadArtist(artistId)
    }

    /**
     * Drops detail state for pages that are no longer on any tab stack. Called on pushes and tab
     * switches rather than on back, so a page that is animating out still has its content.
     */
    private fun pruneDetailStates() {
        val allScreens = mutableNavigation.value.allScreens
        playlistStates.retain(allScreens.filterIsInstance<Screen.Playlist>().map { it.id }.toSet())
        albumStates.retain(allScreens.filterIsInstance<Screen.Album>().map { it.id }.toSet())
        artistStates.retain(allScreens.filterIsInstance<Screen.Artist>().map { it.id }.toSet())
    }

    fun openRecentSongs() {
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.RecentSongs) it
            else it.copy(stack = it.stack + Screen.RecentSongs)
        }
    }

    fun openLikedSongs() {
        val favorite = mutableLibrary.value.playlists.firstOrNull {
            it.specialType == 5 || it.name == "我喜欢的音乐" || it.name.endsWith("喜欢的音乐") || it.name.contains("喜欢")
        }
        if (favorite != null) {
            openPlaylist(favorite.id)
            return
        }
        if (mutableNavigation.value.stack.lastOrNull() == Screen.LikedSongs) return
        mutableNavigation.update { it.copy(stack = it.stack + Screen.LikedSongs) }
        loadLikedSongs()
    }

    /** Daily recommendations are part of the home feed, so their page needs no extra request. */
    fun openDailySongs() {
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.DailySongs) it
            else it.copy(stack = it.stack + Screen.DailySongs)
        }
    }

    /** Opens the offline downloads page; entries are already live from [DownloadManager]. */
    fun openDownloads() {
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.Downloads) it
            else it.copy(stack = it.stack + Screen.Downloads)
        }
    }

    fun openSettings() {
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.Settings) it
            else it.copy(stack = it.stack + Screen.Settings)
        }
        refreshCacheSize()
    }

    fun openSettingsPlayback() {
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.SettingsPlayback) it
            else it.copy(stack = it.stack + Screen.SettingsPlayback)
        }
    }

    fun openSettingsAppearance() {
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.SettingsAppearance) it
            else it.copy(stack = it.stack + Screen.SettingsAppearance)
        }
    }

    fun openSettingsGeneral() {
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.SettingsGeneral) it
            else it.copy(stack = it.stack + Screen.SettingsGeneral)
        }
    }

    fun openSettingsStorage() {
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.SettingsStorage) it
            else it.copy(stack = it.stack + Screen.SettingsStorage)
        }
        refreshCacheSize()
    }

    fun openSettingsAbout() {
        // The reveal gesture is five consecutive taps on this visit to About, not an app-wide tally.
        aboutLogoTaps = 0
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.SettingsAbout) it
            else it.copy(stack = it.stack + Screen.SettingsAbout)
        }
    }

    fun openSettingsDebug() {
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.SettingsDebug) it
            else it.copy(stack = it.stack + Screen.SettingsDebug)
        }
    }

    fun openPlayer() {
        mutablePlayer.update { it.copy(visible = true) }
        mutablePlayer.value.song?.let { song ->
            if (currentLyricsSongId != song.id) {
                loadLyrics(song)
            }
        }
    }

    fun collapsePlayer() {
        mutablePlayer.update { it.copy(visible = false) }
    }

    /** Returns true when the event was consumed. */
    fun back(): Boolean {
        val nav = mutableNavigation.value
        if (mutablePlayer.value.visible) {
            collapsePlayer()
            return true
        }
        if (nav.stack.isNotEmpty()) {
            mutableNavigation.update { it.copy(stack = it.stack.dropLast(1)) }
            return true
        }
        if (nav.tab == AppTab.Search && onSearchBack()) {
            return true
        }
        return false
    }

    // ---------------------------------------------------------------------------------------
    // Home
    // ---------------------------------------------------------------------------------------

    private fun syncHomeAccount() {
        val accountId = repository.session.value?.id
        if (homeSessionReady && (!homeLoaded || homeAccountId != accountId)) {
            loadHome(refresh = homeLoaded, allowUndo = homeLoaded && accountId != null)
        }
    }

    fun loadHome(refresh: Boolean = false, allowUndo: Boolean = refresh) {
        if (!homeSessionReady) return
        val existing = homeRequest
        if (existing != null && existing.isActive) {
            if (!refresh && !mutableHome.value.hasContent) {
                return
            }
            if (refresh) {
                existing.cancel()
            }
        }
        val accountId = repository.session.value?.id
        val leavingAccount = homeAccountId != null && homeAccountId != accountId
        if (leavingAccount) {
            // A failed refresh must not leave the previous account's picks on screen or in Undo.
            clearHomeUndoSnapshots()
            mutableHome.update {
                it.copy(
                    recommendedPlaylists = emptyList(),
                    dailySongs = emptyList(),
                    personalizedSongs = emptyList(),
                    songsFromAccount = false,
                    radarPlaylist = null,
                )
            }
        }
        homeLoaded = true
        homeAccountId = accountId
        val job = viewModelScope.launch {
            mutableHome.update {
                it.copy(
                    loading = !it.hasContent,
                    refreshing = refresh && it.hasContent,
                    error = null,
                )
            }
            try {
                val feed = repository.homeFeed()
                val previousSnapshot = mutableHome.value.toFeedSnapshot()
                val nextSnapshot = feed.toSnapshot()
                applyHomeFeed(feed)
                if (allowUndo && !leavingAccount && previousSnapshot.hasContent && nextSnapshot.hasContent &&
                    previousSnapshot.contentDiffersFrom(nextSnapshot)
                ) {
                    undoHomeFeedSnapshot = previousSnapshot
                    redoHomeFeedSnapshot = nextSnapshot
                    if (mutableNavigation.value.tab == AppTab.Home && !mutablePlayer.value.visible) {
                        notify(
                            message = "主页推荐已更新",
                            actionLabel = "撤销",
                            duration = SnackbarDuration.Long,
                        ) {
                            undoHomeRefresh()
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableHome.update {
                    it.copy(loading = false, refreshing = false, error = error.userMessage())
                }
            }
        }
        homeRequest = job
    }

    fun refreshHome() = loadHome(refresh = true, allowUndo = true)

    /** Restores the previous home feed snapshot captured before the most recent refresh. */
    fun undoHomeRefresh() {
        val snapshot = undoHomeFeedSnapshot ?: return
        val current = mutableHome.value.toFeedSnapshot()
        if (current.hasContent) {
            redoHomeFeedSnapshot = current
        }
        undoHomeFeedSnapshot = null
        restoreHomeSnapshot(snapshot)
        if (redoHomeFeedSnapshot != null) {
            notify(
                message = "已恢复之前的推荐",
                actionLabel = "恢复新内容",
                duration = SnackbarDuration.Long,
            ) {
                redoHomeRefresh()
            }
        } else {
            notify("已恢复之前的推荐")
        }
    }

    /** Re-applies the refreshed home feed after an undo. */
    fun redoHomeRefresh() {
        val snapshot = redoHomeFeedSnapshot ?: return
        val current = mutableHome.value.toFeedSnapshot()
        if (current.hasContent) {
            undoHomeFeedSnapshot = current
        }
        redoHomeFeedSnapshot = null
        restoreHomeSnapshot(snapshot)
        notify(
            message = "主页推荐已更新",
            actionLabel = "撤销",
            duration = SnackbarDuration.Long,
        ) {
            undoHomeRefresh()
        }
    }

    private fun clearHomeUndoSnapshots() {
        undoHomeFeedSnapshot = null
        redoHomeFeedSnapshot = null
    }

    private fun HomeUiState.toFeedSnapshot() = HomeFeedSnapshot(
        recommendedPlaylists = recommendedPlaylists,
        charts = charts,
        dailySongs = dailySongs,
        personalizedSongs = personalizedSongs,
        songsFromAccount = songsFromAccount,
        radarPlaylist = radarPlaylist,
    )

    private fun HomeFeed.toSnapshot() = HomeFeedSnapshot(
        recommendedPlaylists = playlists,
        charts = charts,
        dailySongs = dailySongs,
        personalizedSongs = personalizedSongs,
        songsFromAccount = isLoggedIn && personalizedSongs.isNotEmpty(),
        radarPlaylist = radarPlaylist,
    )

    private fun restoreHomeSnapshot(snapshot: HomeFeedSnapshot) {
        val profile = repository.session.value
        mutableHome.update {
            it.copy(
                loading = false,
                refreshing = false,
                error = null,
                recommendedPlaylists = snapshot.recommendedPlaylists,
                charts = snapshot.charts,
                dailySongs = snapshot.dailySongs,
                personalizedSongs = snapshot.personalizedSongs,
                songsFromAccount = snapshot.songsFromAccount,
                radarPlaylist = snapshot.radarPlaylist,
                isLoggedIn = profile != null || it.isLoggedIn,
                isVip = (profile?.vipLevel ?: 0) > 0,
                likedSongIds = likedSongIds.toSet(),
            )
        }
    }

    private fun applyHomeFeed(feed: HomeFeed) {
        mutableHome.update {
            it.copy(
                loading = false,
                refreshing = false,
                error = null,
                greeting = greetingForHour(),
                recommendedPlaylists = feed.playlists,
                charts = feed.charts,
                dailySongs = feed.dailySongs,
                personalizedSongs = feed.personalizedSongs,
                songsFromAccount = feed.isLoggedIn && feed.personalizedSongs.isNotEmpty(),
                radarPlaylist = feed.radarPlaylist,
                isLoggedIn = feed.isLoggedIn,
                isVip = (repository.session.value?.vipLevel ?: 0) > 0,
                likedSongIds = likedSongIds.toSet(),
            )
        }
        // The search landing reuses the picks the home feed already loaded, so opening the search
        // tab never has to ask the service for a second recommendation shelf.
        mutableSearch.update {
            it.copy(
                recommendedSongs = feed.personalizedSongs
                    .ifEmpty { feed.charts.flatMap { chart -> chart.tracks } }
                    .distinctBy { song -> song.id }
                    .take(recommendedSongLimit),
            )
        }
    }

    // ---------------------------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------------------------

    /** How many picks the "猜你喜欢" shelf shows on the search landing page. */
    private val recommendedSongLimit = 12

    private fun loadSearchLanding() {
        viewModelScope.launch {
            val history = settings.searchHistory()
            mutableSearch.update { it.copy(history = history) }
            mutableSettings.update { it.copy(searchHistoryCount = history.size) }
            val hot = runCatching { repository.hotSearches() }.getOrDefault(emptyList())
            val default = runCatching { repository.defaultKeyword() }.getOrNull()
            mutableSearch.update {
                it.copy(
                    hotKeywords = hot,
                    defaultKeyword = default,
                    history = settings.searchHistory(),
                )
            }
        }
    }

    /**
     * Reloads the landing shelf: fresh hot keywords and another set of picks for "猜你喜欢".
     *
     * A failed request keeps the current shelf, so the landing never empties itself on a flaky
     * connection.
     */
    fun refreshSearchLanding() {
        viewModelScope.launch {
            val hot = runCatching { repository.hotSearches() }
                .getOrDefault(mutableSearch.value.hotKeywords)
            val picks = runCatching { repository.personalizedSongs() }
                .getOrDefault(mutableSearch.value.recommendedSongs)
            mutableSearch.update {
                it.copy(
                    hotKeywords = hot,
                    recommendedSongs = picks.distinctBy { song -> song.id }.take(recommendedSongLimit),
                )
            }
        }
    }

    fun updateSearchQuery(query: String) {
        mutableSearch.update { it.copy(query = query.take(80), submittedKeyword = null, loadingMore = false) }
        suggestionRequest?.cancel()
        if (query.isBlank()) {
            mutableSearch.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestionRequest = viewModelScope.launch {
            delay(150)
            runCatching { repository.searchSuggestions(query.trim()) }
                .onSuccess { suggestions ->
                    if (mutableSearch.value.query.trim() == query.trim()) {
                        mutableSearch.update { it.copy(suggestions = suggestions.take(10)) }
                    }
                }
        }
    }

    fun expandSearch() {
        mutableSearch.update { it.copy(expanded = true) }
        val current = mutableSearch.value.query.trim()
        if (current.isNotEmpty() && mutableSearch.value.suggestions.isEmpty()) {
            updateSearchQuery(current)
        }
    }

    fun collapseSearch() {
        mutableSearch.update { it.copy(expanded = false) }
    }

    fun submitSearch(keyword: String = mutableSearch.value.query) {
        val value = keyword.trim().ifEmpty { mutableSearch.value.defaultKeyword?.keyword?.trim().orEmpty() }
        if (value.isEmpty()) return
        settings.recordSearch(value)
        val history = settings.searchHistory()
        mutableSettings.update { it.copy(searchHistoryCount = history.size) }
        mutableSearch.update {
            it.copy(
                query = value,
                expanded = true,
                submittedKeyword = value,
                loading = true,
                loadingMore = false,
                error = null,
                suggestions = emptyList(),
                songs = emptyList(),
                playlists = emptyList(),
                albums = emptyList(),
                artists = emptyList(),
                hasMore = false,
                history = settings.searchHistory(),
                likedSongIds = likedSongIds.toSet(),
            )
        }
        loadSearchTab(mutableSearch.value.tab, reset = true)
    }

    fun selectSearchTab(tab: SearchTab) {
        if (tab == mutableSearch.value.tab) return
        // A page still in flight for the previous tab is dropped, so its spinner must not
        // keep the newly selected tab from paging.
        mutableSearch.update { it.copy(tab = tab, loadingMore = false) }
        if (mutableSearch.value.resultCount(tab) == 0 &&
            mutableSearch.value.submittedKeyword != null
        ) {
            loadSearchTab(tab, reset = true)
        }
    }

    fun retrySearch() {
        if (mutableSearch.value.submittedKeyword != null) {
            loadSearchTab(mutableSearch.value.tab, reset = true)
        } else {
            loadSearchLanding()
        }
    }

    fun clearSearchHistory() {
        settings.clearSearchHistory()
        mutableSearch.update { it.copy(history = emptyList()) }
        mutableSettings.update { it.copy(searchHistoryCount = 0) }
        notify("搜索历史已清除")
    }

    fun removeSearchHistory(keyword: String) {
        settings.removeSearchHistory(keyword)
        val history = settings.searchHistory()
        mutableSearch.update { it.copy(history = history) }
        mutableSettings.update { it.copy(searchHistoryCount = history.size) }
    }

    /**
     * Steps back one level at a time: results -> suggestions -> collapsed capsule.
     *
     * Results are cleared first so a single back press is always visible; the query stays in the
     * field so the next keyword can be edited instead of retyped.
     */
    fun onSearchBack(): Boolean {
        val state = mutableSearch.value
        if (state.submittedKeyword != null) {
            val query = state.query
            searchRequest?.cancel()
            mutableSearch.update {
                it.copy(
                    submittedKeyword = null,
                    loading = false,
                    loadingMore = false,
                    error = null,
                    suggestions = emptyList(),
                    songs = emptyList(),
                    playlists = emptyList(),
                    albums = emptyList(),
                    artists = emptyList(),
                    hasMore = false,
                )
            }
            if (query.isNotBlank()) updateSearchQuery(query)
            return true
        }
        if (state.expanded) {
            mutableSearch.update { it.copy(expanded = false) }
            return true
        }
        return false
    }

    private fun loadSearchTab(tab: SearchTab, reset: Boolean) {
        val keyword = mutableSearch.value.submittedKeyword ?: return
        searchRequest?.cancel()
        searchRequest = viewModelScope.launch {
            mutableSearch.update { it.copy(tab = tab, loading = true, loadingMore = false, error = null) }
            try {
                // A response that arrives after the user left these results (or searched again)
                // must not repopulate the surface they are no longer looking at.
                val current = { mutableSearch.value.submittedKeyword == keyword }
                when (tab) {
                    SearchTab.Songs -> {
                        val page: SearchSongsPage = repository.searchSongs(keyword, 0, 30)
                        if (current()) {
                            mutableSearch.update {
                                it.copy(songs = page.songs, hasMore = page.hasMore, loading = false)
                            }
                        }
                    }
                    SearchTab.Playlists -> {
                        val page: SearchPlaylistsPage = repository.searchPlaylists(keyword, 0, 30)
                        if (current()) {
                            mutableSearch.update {
                                it.copy(playlists = page.playlists, hasMore = page.hasMore, loading = false)
                            }
                        }
                    }
                    SearchTab.Albums -> {
                        val page: SearchAlbumsPage = repository.searchAlbums(keyword, 0, 30)
                        if (current()) {
                            mutableSearch.update {
                                it.copy(albums = page.albums, hasMore = page.hasMore, loading = false)
                            }
                        }
                    }
                    SearchTab.Artists -> {
                        val page: SearchArtistsPage = repository.searchArtists(keyword, 0, 30)
                        if (current()) {
                            mutableSearch.update {
                                it.copy(artists = page.artists, hasMore = page.hasMore, loading = false)
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (mutableSearch.value.submittedKeyword == keyword) {
                    mutableSearch.update { it.copy(loading = false, error = error.userMessage()) }
                }
            }
        }
    }

    fun loadMoreSearch() {
        val state = mutableSearch.value
        val keyword = state.submittedKeyword ?: return
        if (state.loading || state.loadingMore || !state.hasMore) return
        val offset = when (state.tab) {
            SearchTab.Songs -> state.songs.size
            SearchTab.Playlists -> state.playlists.size
            SearchTab.Albums -> state.albums.size
            SearchTab.Artists -> state.artists.size
        }
        viewModelScope.launch {
            mutableSearch.update { it.copy(loadingMore = true) }
            try {
                // Only append to the page the request was started for; a newer keyword or tab
                // owns the surface now.
                val current = {
                    val latest = mutableSearch.value
                    latest.submittedKeyword == keyword && latest.tab == state.tab
                }
                when (state.tab) {
                    SearchTab.Songs -> {
                        val page = repository.searchSongs(keyword, offset, 30)
                        if (current()) {
                            mutableSearch.update {
                                it.copy(songs = it.songs + page.songs, hasMore = page.hasMore, loadingMore = false)
                            }
                        }
                    }
                    SearchTab.Playlists -> {
                        val page = repository.searchPlaylists(keyword, offset, 30)
                        if (current()) {
                            mutableSearch.update {
                                it.copy(playlists = it.playlists + page.playlists, hasMore = page.hasMore, loadingMore = false)
                            }
                        }
                    }
                    SearchTab.Albums -> {
                        val page = repository.searchAlbums(keyword, offset, 30)
                        if (current()) {
                            mutableSearch.update {
                                it.copy(albums = it.albums + page.albums, hasMore = page.hasMore, loadingMore = false)
                            }
                        }
                    }
                    SearchTab.Artists -> {
                        val page = repository.searchArtists(keyword, offset, 30)
                        if (current()) {
                            mutableSearch.update {
                                it.copy(artists = it.artists + page.artists, hasMore = page.hasMore, loadingMore = false)
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val latest = mutableSearch.value
                if (latest.submittedKeyword == keyword && latest.tab == state.tab) {
                    mutableSearch.update {
                        it.copy(loadingMore = false, error = error.userMessage())
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Playlist / album / artist / liked songs
    // ---------------------------------------------------------------------------------------

    fun loadPlaylist(playlistId: Long) {
        playlistStates.put(playlistId, PlaylistUiState(playlistId = playlistId, loading = true))
        viewModelScope.launch {
            try {
                val page: PlaylistSongsPage = repository.playlistSongs(playlistId, 0, 50)
                val detail: PlaylistDetail = page.detail ?: repository.playlistDetail(playlistId)
                playlistStates.update(playlistId) {
                    it.copy(
                        loading = false,
                        detail = detail,
                        songs = page.songs,
                        hasMore = page.nextOffset != null,
                        nextOffset = page.nextOffset,
                        likedSongIds = likedSongIds.toSet(),
                        isLoggedIn = repository.isLoggedIn(),
                        nowPlayingSongId = mutablePlayer.value.song?.id,
                        canManage = detail.canEditAs(repository.session.value?.id),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                playlistStates.update(playlistId) { it.copy(loading = false, error = error.userMessage()) }
            }
        }
    }

    fun loadMorePlaylist(playlistId: Long) {
        val state = playlistStates[playlistId] ?: return
        val detail = state.detail ?: return
        val offset = state.nextOffset ?: return
        if (state.loading || state.loadingMore || !state.hasMore) return
        playlistStates.update(playlistId) { it.copy(loadingMore = true) }
        viewModelScope.launch {
            try {
                val page = repository.playlistSongs(detail.id, offset, 50)
                ensureActive()
                val nextOffset = page.nextOffset
                check(nextOffset == null || nextOffset > offset) { "Invalid playlist page offset" }
                playlistStates.update(playlistId) {
                    it.copy(
                        songs = it.songs + page.songs,
                        hasMore = nextOffset != null,
                        nextOffset = nextOffset,
                        loadingMore = false,
                        error = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                playlistStates.update(playlistId) { it.copy(loadingMore = false, error = error.userMessage()) }
            }
        }
    }

    /** Pull-to-refresh / manual refresh that keeps the current hero and rows on screen. */
    fun refreshPlaylist(playlistId: Long) {
        val current = playlistStates[playlistId] ?: return
        if (current.detail == null) {
            loadPlaylist(playlistId)
            return
        }
        if (current.refreshing || current.loading) return
        playlistStates.update(playlistId) { it.copy(refreshing = true, error = null) }
        viewModelScope.launch {
            try {
                val page = repository.playlistSongs(playlistId, 0, 50)
                val detail = page.detail ?: repository.playlistDetail(playlistId)
                playlistStates.update(playlistId) {
                    it.copy(
                        refreshing = false,
                        detail = detail,
                        songs = page.songs,
                        hasMore = page.nextOffset != null,
                        nextOffset = page.nextOffset,
                        likedSongIds = likedSongIds.toSet(),
                        error = null,
                        canManage = detail.canEditAs(repository.session.value?.id),
                    )
                }
            } catch (cancelled: CancellationException) {
                playlistStates.update(playlistId) { it.copy(refreshing = false) }
                throw cancelled
            } catch (error: Exception) {
                playlistStates.update(playlistId) { it.copy(refreshing = false) }
                notify("刷新失败：${error.userMessage()}")
            }
        }
    }

    /** Starts playback of a playlist with shuffle enabled and repeat-all selected. */
    fun playPlaylistShuffle(playlistId: Long) {
        cancelHeartbeatPreparation()
        engine.setShuffle(true)
        engine.setRepeatMode(RepeatMode.All)
        currentPlaybackMode = PlaybackMode.Shuffle
        persistPlaybackMode(currentPlaybackMode)
        mutablePlayer.update {
            it.copy(shuffle = true, repeatMode = RepeatMode.All, playbackMode = currentPlaybackMode)
        }
        playPlaylist(playlistId)
    }

    fun togglePlaylistSubscription(playlistId: Long) {
        val state = playlistStates[playlistId] ?: return
        val detail = state.detail ?: return
        if (state.subscribing) return
        if (!repository.isLoggedIn()) {
            notify("登录后可收藏歌单")
            return
        }
        viewModelScope.launch {
            playlistStates.update(playlistId) { it.copy(subscribing = true, subscribeError = null) }
            try {
                val subscribed = repository.setPlaylistSubscribed(detail.id, !detail.subscribed)
                val updatedDetail = detail.copy(subscribed = subscribed)
                playlistStates.update(playlistId) {
                    it.copy(
                        subscribing = false,
                        detail = it.detail?.copy(subscribed = subscribed),
                    )
                }
                applyPlaylistSubscriptionSnapshot(updatedDetail, subscribed)
                notify(if (subscribed) "已收藏歌单" else "已取消收藏")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                playlistStates.update(playlistId) {
                    it.copy(subscribing = false, subscribeError = error.userMessage())
                }
                notify("操作失败：${error.userMessage()}")
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Playlist management: create, edit, delete, selection, ordering
    // ---------------------------------------------------------------------------------------

    fun openCreatePlaylistDialog() {
        if (!repository.isLoggedIn()) {
            notify("登录后可创建歌单")
            return
        }
        mutableLibrary.update {
            it.copy(createPlaylistVisible = true, creatingPlaylist = false, createPlaylistError = null)
        }
    }

    fun dismissCreatePlaylistDialog() {
        if (mutableLibrary.value.creatingPlaylist) return
        mutableLibrary.update {
            it.copy(createPlaylistVisible = false, createPlaylistError = null)
        }
    }

    fun createPlaylist(name: String, privatePlaylist: Boolean) {
        if (mutableLibrary.value.creatingPlaylist) return
        if (!repository.isLoggedIn()) {
            mutableLibrary.update { it.copy(createPlaylistError = "登录状态已失效，请重新登录") }
            return
        }
        val cleaned = name.trim()
        if (cleaned.isEmpty() || cleaned.length > 40) {
            mutableLibrary.update { it.copy(createPlaylistError = "歌单名称需为 1–40 个字符") }
            return
        }
        mutableLibrary.update { it.copy(creatingPlaylist = true, createPlaylistError = null) }
        viewModelScope.launch {
            try {
                val created = repository.createPlaylist(cleaned, privatePlaylist)
                if (created == null) {
                    mutableLibrary.update {
                        it.copy(creatingPlaylist = false, createPlaylistError = "创建失败，请稍后再试")
                    }
                    return@launch
                }
                upsertPlaylistSummary(created)
                mutableLibrary.update {
                    it.copy(
                        createPlaylistVisible = false,
                        creatingPlaylist = false,
                        createPlaylistError = null,
                    )
                }
                notify("已创建歌单「${created.name}」")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableLibrary.update {
                    it.copy(creatingPlaylist = false, createPlaylistError = error.userMessage())
                }
            }
        }
    }

    fun openPlaylistEditor(playlistId: Long) {
        if (!canManagePlaylist(playlistId)) {
            notify("只能编辑自己创建的歌单")
            return
        }
        playlistStates.update(playlistId) {
            it.copy(editDialogVisible = true, editSaving = false, editError = null)
        }
    }

    fun closePlaylistEditor(playlistId: Long) {
        if (playlistStates[playlistId]?.editSaving == true) return
        playlistStates.update(playlistId) {
            it.copy(editDialogVisible = false, editError = null)
        }
    }

    fun savePlaylistEdit(playlistId: Long, name: String, description: String, tags: List<String>) {
        val state = playlistStates[playlistId] ?: return
        val current = state.detail ?: return
        if (state.editSaving) return
        if (!canManagePlaylist(playlistId)) {
            playlistStates.update(playlistId) { it.copy(editError = "只能编辑自己创建的歌单") }
            return
        }
        val cleanedName = name.trim()
        if (cleanedName.isEmpty() || cleanedName.length > 40) {
            playlistStates.update(playlistId) { it.copy(editError = "歌单名称需为 1–40 个字符") }
            return
        }
        val cleanedDescription = description.trim()
        if (cleanedDescription.length > 1000) {
            playlistStates.update(playlistId) { it.copy(editError = "歌单简介最多 1000 个字符") }
            return
        }
        val cleanedTags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanedTags.size > 3) {
            playlistStates.update(playlistId) { it.copy(editError = "最多添加 3 个标签") }
            return
        }
        if (cleanedTags.any { it.length > 40 || ';' in it }) {
            playlistStates.update(playlistId) { it.copy(editError = "每个标签需为 1–40 个字符且不能包含分号") }
            return
        }
        playlistStates.update(playlistId) { it.copy(editSaving = true, editError = null) }
        viewModelScope.launch {
            try {
                if (cleanedName != current.name) {
                    repository.updatePlaylistName(playlistId, cleanedName)
                }
                val newDescription = cleanedDescription.ifEmpty { null }
                if (cleanedDescription != (current.description ?: "")) {
                    repository.updatePlaylistDescription(playlistId, cleanedDescription)
                }
                if (cleanedTags != current.tags) {
                    repository.updatePlaylistTags(playlistId, cleanedTags)
                }
                playlistStates.update(playlistId) {
                    it.copy(
                        editSaving = false,
                        editDialogVisible = false,
                        editError = null,
                        detail = it.detail?.copy(
                            name = cleanedName,
                            description = newDescription,
                            tags = cleanedTags,
                        ),
                    )
                }
                updatePlaylistSummary(playlistId) {
                    it.copy(name = cleanedName, description = newDescription)
                }
                notify("已更新歌单信息")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                playlistStates.update(playlistId) {
                    it.copy(editSaving = false, editError = error.userMessage())
                }
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        val state = playlistStates[playlistId] ?: return
        val detail = state.detail ?: return
        if (state.deleting) return
        if (!canManagePlaylist(playlistId)) {
            notify("只能删除自己创建的歌单")
            return
        }
        playlistStates.update(playlistId) { it.copy(deleting = true) }
        viewModelScope.launch {
            try {
                repository.deletePlaylist(playlistId)
                updatePlaylistSummary(playlistId) { null }
                playlistStates.remove(playlistId)
                reorderOriginals.remove(playlistId)
                if (activePlaylistId == playlistId) activePlaylistId = null
                if (queuePlaylist?.id == playlistId) queuePlaylist = null
                mutableNavigation.update { nav ->
                    nav.copy(
                        stack = nav.stack.filterNot { screen ->
                            screen is Screen.Playlist && screen.id == playlistId
                        },
                    )
                }
                pruneDetailStates()
                notify("已删除歌单「${detail.displayName}」")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                playlistStates.update(playlistId) { it.copy(deleting = false) }
                notify("删除失败：${error.userMessage()}")
            }
        }
    }

    fun setPlaylistSelectionMode(playlistId: Long, enabled: Boolean) {
        playlistStates.update(playlistId) {
            if (enabled) {
                it.copy(selectionMode = true, selectedIds = emptySet(), reorderMode = false, tracksError = null)
            } else {
                it.copy(selectionMode = false, selectedIds = emptySet())
            }
        }
    }

    fun togglePlaylistSongSelection(playlistId: Long, songId: Long) {
        playlistStates.update(playlistId) { state ->
            if (!state.selectionMode) return@update state
            val selected = if (songId in state.selectedIds) {
                state.selectedIds - songId
            } else {
                state.selectedIds + songId
            }
            state.copy(selectedIds = selected)
        }
    }

    fun setAllPlaylistSongsSelected(playlistId: Long, selected: Boolean) {
        playlistStates.update(playlistId) { state ->
            if (!state.selectionMode) return@update state
            state.copy(selectedIds = if (selected) state.songs.mapTo(linkedSetOf()) { it.id } else emptySet())
        }
    }

    fun removeSongsFromPlaylist(
        playlistId: Long,
        songIds: List<Long>,
        fromSelection: Boolean = false,
    ) {
        val state = playlistStates[playlistId] ?: return
        if (state.tracksBusy || state.deleting) return
        if (!repository.isLoggedIn()) {
            notify("登录后可管理歌单")
            return
        }
        if (!canManagePlaylist(playlistId)) {
            notify("只能修改自己创建的歌单")
            return
        }
        val ids = songIds.filter { it > 0 }.distinct()
        if (ids.isEmpty()) return
        playlistStates.update(playlistId) { it.copy(tracksBusy = true, tracksError = null) }
        viewModelScope.launch {
            try {
                val result = repository.removeFromPlaylist(playlistId, ids)
                if (result.success) {
                    var removedCount = 0
                    val removedIds = ids.toSet()
                    playlistStates.update(playlistId) { current ->
                        val remaining = current.songs.filterNot { it.id in removedIds }
                        removedCount = current.songs.size - remaining.size
                        current.copy(
                            tracksBusy = false,
                            tracksError = null,
                            songs = remaining,
                            detail = current.detail?.let { detail ->
                                detail.copy(
                                    trackCount = (detail.trackCount - removedCount).coerceAtLeast(remaining.size),
                                )
                            },
                            selectionMode = if (fromSelection) false else current.selectionMode,
                            selectedIds = if (fromSelection) emptySet() else current.selectedIds - removedIds,
                        )
                    }
                    if (removedCount > 0) {
                        updatePlaylistSummary(playlistId) {
                            it.copy(trackCount = (it.trackCount - removedCount).coerceAtLeast(0))
                        }
                    }
                    notify(
                        when {
                            ids.size == 1 && removedCount == 1 -> "已从歌单移除"
                            removedCount == 0 -> "歌曲已不在歌单中"
                            else -> "已移除 $removedCount 首歌曲"
                        },
                    )
                } else {
                    val message = playlistMutationMessage(result, "移除")
                    playlistStates.update(playlistId) {
                        it.copy(tracksBusy = false, tracksError = message)
                    }
                    notify(message)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                playlistStates.update(playlistId) { it.copy(tracksBusy = false) }
                notify("移除失败：${error.userMessage()}")
            }
        }
    }

    fun enterPlaylistReorder(playlistId: Long) {
        val state = playlistStates[playlistId] ?: return
        if (!canManagePlaylist(playlistId)) {
            notify("只能调整自己创建的歌单")
            return
        }
        if (state.reorderMode || state.reorderPreparing || state.reorderSaving) return
        if (state.songs.isEmpty() && !state.hasMore) {
            notify("歌单里还没有歌曲")
            return
        }
        if (!state.hasMore) {
            reorderOriginals[playlistId] = state.songs
            playlistStates.update(playlistId) {
                it.copy(reorderMode = true, selectionMode = false, selectedIds = emptySet(), tracksError = null)
            }
            return
        }
        playlistStates.update(playlistId) {
            it.copy(reorderMode = true, reorderPreparing = true, tracksError = null)
        }
        viewModelScope.launch {
            try {
                var songs = state.songs
                var nextOffset = state.nextOffset
                while (nextOffset != null) {
                    val page = repository.playlistSongs(playlistId, nextOffset, 200)
                    val newOffset = page.nextOffset
                    check(newOffset == null || newOffset > nextOffset) { "Invalid playlist page offset" }
                    songs = songs + page.songs
                    nextOffset = newOffset
                }
                val ordered = songs.distinctBy { it.id }
                ensureActive()
                var applied = false
                reorderOriginals[playlistId] = ordered
                playlistStates.update(playlistId) { current ->
                    if (!current.reorderPreparing) return@update current
                    applied = true
                    current.copy(
                        songs = ordered,
                        hasMore = false,
                        nextOffset = null,
                        reorderPreparing = false,
                        reorderMode = true,
                        selectionMode = false,
                        selectedIds = emptySet(),
                        tracksError = null,
                    )
                }
                if (!applied) reorderOriginals.remove(playlistId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                playlistStates.update(playlistId) {
                    it.copy(reorderPreparing = false, reorderMode = false)
                }
                reorderOriginals.remove(playlistId)
                notify("加载歌单歌曲失败：${error.userMessage()}")
            }
        }
    }

    fun movePlaylistSong(playlistId: Long, songId: Long, delta: Int) {
        playlistStates.update(playlistId) { state ->
            if (!state.reorderMode || state.reorderSaving || state.reorderPreparing) return@update state
            val songs = state.songs.toMutableList()
            val from = songs.indexOfFirst { it.id == songId }
            if (from < 0) return@update state
            val to = from + delta
            if (to !in songs.indices) return@update state
            val moved = songs.removeAt(from)
            songs.add(to, moved)
            state.copy(songs = songs)
        }
    }

    fun cancelPlaylistReorder(playlistId: Long) {
        val state = playlistStates[playlistId] ?: return
        if (state.reorderSaving) return
        val original = reorderOriginals.remove(playlistId)
        playlistStates.update(playlistId) {
            it.copy(
                reorderMode = false,
                reorderPreparing = false,
                reorderSaving = false,
                songs = original ?: it.songs,
                tracksError = null,
            )
        }
    }

    fun savePlaylistOrder(playlistId: Long) {
        val state = playlistStates[playlistId] ?: return
        if (!state.reorderMode || state.reorderSaving || state.reorderPreparing) return
        if (!repository.isLoggedIn()) {
            notify("登录后可管理歌单")
            return
        }
        if (!canManagePlaylist(playlistId)) {
            notify("只能调整自己创建的歌单")
            return
        }
        val orderedVisible = state.songs.map { it.id }
        if (orderedVisible.isEmpty()) {
            notify("歌单里还没有歌曲")
            return
        }
        playlistStates.update(playlistId) { it.copy(reorderSaving = true, tracksError = null) }
        viewModelScope.launch {
            try {
                val completeIds = runCatching { repository.playlistTrackIds(playlistId) }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?: orderedVisible
                val visibleSet = orderedVisible.toSet()
                val finalOrder = if (completeIds.toSet() == visibleSet) {
                    orderedVisible
                } else {
                    val queue = ArrayDeque(orderedVisible)
                    buildList {
                        for (id in completeIds) {
                            if (id in visibleSet && queue.isNotEmpty()) add(queue.removeFirst()) else add(id)
                        }
                        // Defensive: if server trackIds lagged behind the loaded songs, keep them.
                        while (queue.isNotEmpty()) add(queue.removeFirst())
                    }
                }
                val result = repository.reorderPlaylistSongs(playlistId, finalOrder)
                if (result.success) {
                    reorderOriginals.remove(playlistId)
                    playlistStates.update(playlistId) {
                        it.copy(reorderSaving = false, reorderMode = false, tracksError = null)
                    }
                    notify("已保存歌曲顺序")
                } else {
                    val message = playlistMutationMessage(result, "保存顺序")
                    playlistStates.update(playlistId) {
                        it.copy(reorderSaving = false, tracksError = message)
                    }
                    notify(message)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                playlistStates.update(playlistId) { it.copy(reorderSaving = false) }
                notify("保存顺序失败：${error.userMessage()}")
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Batch add to playlist picker
    // ---------------------------------------------------------------------------------------

    fun openBatchAddToPlaylist(sourcePlaylistId: Long, songIds: List<Long>) {
        if (!repository.isLoggedIn()) {
            notify("登录后即可添加到歌单")
            return
        }
        val ids = songIds.filter { it > 0 }.distinct()
        if (ids.isEmpty()) return
        pendingBatchAdd = PendingBatchAdd(sourcePlaylistId, ids)
        mutablePlaylistPicker.value = PlaylistPickerUiState(
            visible = true,
            loading = true,
            excludedPlaylistId = sourcePlaylistId,
            title = if (ids.size == 1) "添加 1 首歌曲到歌单" else "添加 ${ids.size} 首歌曲到歌单",
        )
        loadPlaylistPickerPlaylists()
    }

    fun retryPlaylistPicker() {
        if (!mutablePlaylistPicker.value.visible || mutablePlaylistPicker.value.submitting) return
        mutablePlaylistPicker.update { it.copy(loading = true, error = null) }
        loadPlaylistPickerPlaylists()
    }

    private fun loadPlaylistPickerPlaylists() {
        viewModelScope.launch {
            try {
                val playlists = cachedPlaylists ?: repository.userPlaylists().also { cachedPlaylists = it }
                mutablePlaylistPicker.update { picker ->
                    if (!picker.visible) picker else picker.copy(loading = false, playlists = playlists, error = null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutablePlaylistPicker.update { picker ->
                    if (!picker.visible) picker else picker.copy(loading = false, error = error.userMessage())
                }
            }
        }
    }

    fun dismissPlaylistPicker() {
        if (mutablePlaylistPicker.value.submitting) return
        mutablePlaylistPicker.value = PlaylistPickerUiState()
        pendingBatchAdd = null
    }

    fun dismissPlaylistError(playlistId: Long) {
        playlistStates.update(playlistId) { it.copy(tracksError = null) }
    }

    fun selectPlaylistForBatchAdd(targetPlaylistId: Long) {
        val pending = pendingBatchAdd ?: return
        val picker = mutablePlaylistPicker.value
        if (picker.submitting || !picker.visible) return
        if (targetPlaylistId == pending.sourcePlaylistId) {
            mutablePlaylistPicker.update { it.copy(error = "不能添加到当前歌单") }
            return
        }
        mutablePlaylistPicker.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            try {
                val result = repository.addToPlaylist(targetPlaylistId, pending.songIds)
                if (result.success) {
                    recordPlaylistTrackAddition(targetPlaylistId, pending.songIds.size)
                    playlistStates.update(pending.sourcePlaylistId) {
                        it.copy(selectionMode = false, selectedIds = emptySet(), tracksError = null)
                    }
                    mutablePlaylistPicker.value = PlaylistPickerUiState()
                    pendingBatchAdd = null
                    notify(
                        if (pending.songIds.size == 1) "已添加到歌单"
                        else "已添加 ${pending.songIds.size} 首歌曲到歌单",
                    )
                } else {
                    val message = playlistMutationMessage(result, "添加")
                    mutablePlaylistPicker.update { it.copy(submitting = false, error = message) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutablePlaylistPicker.update { it.copy(submitting = false, error = error.userMessage()) }
            }
        }
    }

    private fun canManagePlaylist(playlistId: Long): Boolean {
        val detail = playlistStates[playlistId]?.detail ?: return false
        return repository.isLoggedIn() && detail.canEditAs(repository.session.value?.id)
    }

    private fun playlistMutationMessage(result: PlaylistEditResult, action: String): String = when (result.code) {
        512 -> if (action == "移除") "部分歌曲不在歌单中，或暂时无法移除" else "歌单中已存在这些歌曲，或暂时无法${action}"
        502 -> if (action == "添加") "歌单歌曲数量已达上限" else "${action}失败：歌单状态异常，请刷新后重试"
        301, 401 -> "登录状态已过期，请重新登录"
        else -> "${action}失败（${result.code}）"
    }

    private fun applyPlaylistSubscriptionSnapshot(detail: PlaylistDetail, subscribed: Boolean) {
        val summary = detail.summary().copy(subscribed = subscribed, specialType = detail.specialType)
        if (subscribed) {
            upsertPlaylistSummary(summary)
        } else {
            updatePlaylistSummary(detail.id) { null }
        }
    }

    private fun updatePlaylistSummary(
        playlistId: Long,
        transform: (PlaylistSummary) -> PlaylistSummary?,
    ) {
        fun apply(list: List<PlaylistSummary>): List<PlaylistSummary> =
            list.mapNotNull { if (it.id == playlistId) transform(it) else it }

        mutableLibrary.update { it.copy(playlists = apply(it.playlists)) }
        mutableSongActions.update { state ->
            if (state.playlists.isEmpty()) state else state.copy(playlists = apply(state.playlists))
        }
        mutablePlaylistPicker.update { picker ->
            if (picker.playlists.isEmpty()) picker else picker.copy(playlists = apply(picker.playlists))
        }
        cachedPlaylists = cachedPlaylists?.let(::apply)
    }

    private fun upsertPlaylistSummary(summary: PlaylistSummary) {
        fun apply(list: List<PlaylistSummary>): List<PlaylistSummary> {
            val index = list.indexOfFirst { it.id == summary.id }
            return if (index >= 0) {
                list.toMutableList().also { it[index] = summary }
            } else {
                listOf(summary) + list
            }
        }

        mutableLibrary.update { it.copy(playlists = apply(it.playlists)) }
        mutableSongActions.update { state -> state.copy(playlists = apply(state.playlists)) }
        mutablePlaylistPicker.update { picker ->
            if (picker.playlists.isEmpty()) picker else picker.copy(playlists = apply(picker.playlists))
        }
        cachedPlaylists = cachedPlaylists?.let(::apply)
    }

    private fun recordPlaylistTrackAddition(playlistId: Long, count: Int) {
        if (count <= 0) return
        updatePlaylistSummary(playlistId) { it.copy(trackCount = it.trackCount + count) }
        playlistStates.update(playlistId) { state ->
            state.copy(
                detail = state.detail?.let { detail ->
                    detail.copy(trackCount = detail.trackCount + count)
                },
            )
        }
    }

    fun loadAlbum(albumId: Long) {
        albumStates.put(albumId, AlbumUiState(albumId = albumId, loading = true))
        viewModelScope.launch {
            try {
                val detail: AlbumDetail = repository.albumDetail(albumId)
                albumStates.update(albumId) {
                    it.copy(
                        loading = false,
                        detail = detail,
                        likedSongIds = likedSongIds.toSet(),
                        nowPlayingSongId = mutablePlayer.value.song?.id,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                albumStates.update(albumId) { it.copy(loading = false, error = error.userMessage()) }
            }
        }
    }

    fun loadArtist(artistId: Long) {
        artistStates.put(artistId, ArtistUiState(artistId = artistId, loading = true))
        viewModelScope.launch {
            try {
                val detail: ArtistDetail = repository.artistDetail(artistId)
                artistStates.update(artistId) {
                    it.copy(
                        loading = false,
                        detail = detail,
                        likedSongIds = likedSongIds.toSet(),
                        nowPlayingSongId = mutablePlayer.value.song?.id,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                artistStates.update(artistId) { it.copy(loading = false, error = error.userMessage()) }
            }
        }
    }

    fun loadLikedSongs() {
        mutableLikedSongs.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val songs = repository.likedSongs()
                mutableLikedSongs.update {
                    it.copy(
                        loading = false,
                        songs = songs,
                        likedSongIds = likedSongIds.toSet(),
                        nowPlayingSongId = mutablePlayer.value.song?.id,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableLikedSongs.update { it.copy(loading = false, error = error.userMessage()) }
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Library and account
    // ---------------------------------------------------------------------------------------

    fun refreshLibrary(): Job {
        libraryRequest?.cancel()
        val job = viewModelScope.launch {
            libraryLoaded = true
            mutableLibrary.update { it.copy(loading = it.profile == null && !it.loggedIn, error = null) }
            try {
                // Resolve identity before requesting recommendations, without waiting for library data.
                val profile = try {
                    repository.restoreSession()
                } finally {
                    if (isActive) {
                        homeSessionReady = true
                        syncHomeAccount()
                    }
                }
                if (profile == null) {
                    mutableLibrary.update {
                        it.copy(
                            loading = false,
                            loggedIn = false,
                            profile = null,
                            stats = null,
                            playlists = emptyList(),
                            recentSongs = emptyList(),
                            likedCount = null,
                        )
                    }
                    mutableHome.update { it.copy(isLoggedIn = false) }
                    likedSongIds.clear()
                    applyLikedState()
                    return@launch
                }
                favorites.syncAccount()
                val stats = runCatching { repository.accountStats() }.getOrNull()
                val playlists = runCatching { repository.userPlaylists() }.getOrDefault(emptyList())
                val recent = runCatching { repository.recentSongs() }.getOrDefault(emptyList())
                try {
                    favorites.refresh()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the rest of the library available if favorites cannot be loaded.
                }
                if (repository.session.value?.id != profile.id) {
                    favorites.syncAccount()
                    mutableLibrary.update { it.copy(loading = false) }
                    return@launch
                }
                mutableLibrary.update {
                    it.copy(
                        loading = false,
                        loggedIn = true,
                        profile = profile,
                        stats = stats,
                        playlists = playlists,
                        recentSongs = recent,
                        error = null,
                    )
                }
                applyLikedState()
                loadSearchLanding()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableLibrary.update { it.copy(loading = false, error = error.userMessage()) }
            }
        }
        libraryRequest = job
        return job
    }

    private val login by lazy {
        LoginController(
            scope = viewModelScope,
            repository = repository,
            publish = { state -> mutableLibrary.update { it.copy(login = state) } },
            nowMillis = SystemClock::elapsedRealtime,
        ) { profile ->
            libraryRequest?.cancel()
            mutableLibrary.update { it.copy(loggedIn = true, profile = profile) }
            reportLoginDeviceNameOnLogin()
            refreshLibrary()
            syncHomeAccount()
            loadSearchLanding()
        }
    }

    fun startLogin() = login.open()
    fun selectLoginMode(mode: LoginMode) = login.select(mode)
    fun sendLoginCode(phone: String, countryCode: String) = login.sendCode(phone, countryCode)
    fun submitPhoneLogin(phone: String, countryCode: String, credential: String) =
        login.submit(phone, countryCode, credential)
    fun refreshLoginQr() = login.refreshQr()
    fun closeLogin() = login.close()

    fun logout() {
        viewModelScope.launch {
            try {
                repository.logout()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify(error.userMessage())
                return@launch
            }
            likedSongIds.clear()
            mutableLibrary.update {
                it.copy(
                    loggedIn = false,
                    profile = null,
                    stats = null,
                    playlists = emptyList(),
                    recentSongs = emptyList(),
                    likedCount = null,
                    createPlaylistVisible = false,
                    creatingPlaylist = false,
                    createPlaylistError = null,
                    error = null,
                )
            }
            mutableHome.update { it.copy(isLoggedIn = false, isVip = false) }
            applyLikedState()
            cachedPlaylists = null
            pendingBatchAdd = null
            mutablePlaylistPicker.value = PlaylistPickerUiState()
            reorderOriginals.clear()
            mutableSongActions.update {
                if (it.visible) it.copy(loggedIn = false, playlists = emptyList(), playlistsError = null) else it
            }
            clearHomeUndoSnapshots()
            syncHomeAccount()
            loadSearchLanding()
            notify("已退出登录")
        }
    }

    private fun observeMusicMembership() {
        viewModelScope.launch {
            var previousId = repository.session.value?.id
            repository.session.collectLatest { account ->
                val changed = previousId != account?.id
                previousId = account?.id
                if (changed || account == null) {
                    applyMembership(account.initialMembership(), accountChanged = true)
                }
                if (account == null) return@collectLatest
                while (isActive) {
                    try {
                        val membership = repository.musicMembership()
                        if (isActive && repository.session.value?.id == account.id) applyMembership(membership)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Keep the last result for this account while offline.
                    }
                    delay(15 * 60 * 1000L)
                }
            }
        }
    }

    private fun applyMembership(membership: MusicMembership, accountChanged: Boolean = false) {
        val quality = container.qualityProfile
        quality.updateMembership(membership, accountChanged)
        mutableLibrary.update { it.copy(membership = membership) }
        mutablePlayer.update {
            it.copy(
                isLoggedIn = repository.session.value != null,
                membership = membership,
                qualityOverride = quality.override,
            )
        }
        mutableSettings.update {
            it.copy(
                membership = membership,
                wifiOrder = quality.networkOrder(StreamingNetwork.Wifi),
                mobileOrder = quality.networkOrder(StreamingNetwork.Mobile),
            )
        }
    }

    fun setQualityOrder(network: StreamingNetwork, order: List<AudioQuality>) {
        if (order.any { it !in container.qualityProfile.membership.qualities }) return
        settings.setQualityOrder(network, order)
        mutableSettings.update {
            if (network == StreamingNetwork.Wifi) it.copy(wifiOrder = order) else it.copy(mobileOrder = order)
        }
    }

    fun setDecoderPreference(preference: DecoderPreference) {
        settings.decoderPreference = preference
        mutableSettings.update { it.copy(decoderPreference = preference) }
    }

    fun setDecoderFallback(enabled: Boolean) {
        settings.decoderFallback = enabled
        mutableSettings.update { it.copy(decoderFallback = enabled) }
    }

    fun setVolumeBalanceEnabled(enabled: Boolean) {
        settings.volumeBalanceEnabled = enabled
        mutableSettings.update { it.copy(volumeBalanceEnabled = enabled) }
    }

    fun setImmerseType(type: ImmerseType) {
        settings.immerseType = type
        mutableSettings.update { it.copy(immerseType = type) }
        notify("沉浸声类型已切换为${type.displayName()}")
    }

    fun setUnblockEnabled(enabled: Boolean) {
        settings.unblockEnabled = enabled
        mutableSettings.update { it.copy(unblockEnabled = enabled) }
        notify(if (enabled) "已开启第三方歌曲解锁" else "已关闭第三方歌曲解锁")
    }

    fun setThemeMode(mode: ThemeMode) {
        settings.themeMode = mode
        mutableLibrary.update { it.copy(themeMode = mode) }
        mutableSettings.update { it.copy(themeMode = mode) }
    }

    fun setColorScheme(scheme: ColorSchemeKey, seed: Long? = null) {
        settings.colorSchemeKey = scheme
        if (seed != null) settings.customSeedColor = seed
        refreshColorPreferences()
    }

    fun setColorEngine(engine: ColorEngine) {
        settings.colorEngine = engine
        refreshColorPreferences()
    }

    fun setDynamicVariant(variant: DynamicVariant) {
        settings.dynamicVariant = variant
        refreshColorPreferences()
    }

    fun resetColorScheme() {
        settings.resetColorScheme()
        refreshColorPreferences()
    }

    fun setDynamicColor(enabled: Boolean) {
        settings.dynamicColor = enabled
        refreshColorPreferences()
    }

    private fun refreshColorPreferences() {
        val scheme = settings.colorSchemeKey
        val engine = settings.colorEngine
        val variant = settings.dynamicVariant
        val seed = settings.customSeedColor
        val dynamic = scheme.isDynamic
        mutableLibrary.update {
            it.copy(colorSchemeKey = scheme, customSeedColor = seed, dynamicColor = dynamic,
                colorEngine = engine, dynamicVariant = variant)
        }
        mutableSettings.update {
            it.copy(colorSchemeKey = scheme, customSeedColor = seed, dynamicColor = dynamic,
                colorEngine = engine, dynamicVariant = variant)
        }
    }

    /** Turns the app-wide tactile layer on or off and persists the choice. */
    fun setHapticsEnabled(enabled: Boolean) {
        settings.hapticsEnabled = enabled
        mutableLibrary.update { it.copy(hapticsEnabled = enabled) }
        mutableSettings.update { it.copy(hapticsEnabled = enabled) }
    }

    fun setLyriconEnabled(enabled: Boolean) {
        settings.lyriconEnabled = enabled
        mutableLibrary.update { it.copy(lyriconEnabled = enabled) }
        mutableSettings.update { it.copy(lyriconEnabled = enabled) }
    }

    fun setQqLyricFallbackEnabled(enabled: Boolean) {
        settings.qqLyricFallbackEnabled = enabled
        mutableSettings.update { it.copy(qqLyricFallbackEnabled = enabled) }
    }

    fun setScrobbleEnabled(enabled: Boolean) {
        settings.scrobbleEnabled = enabled
        mutableSettings.update { it.copy(scrobbleEnabled = enabled) }
        if (enabled) {
            viewModelScope.launch { retryScrobbles(force = true) }
        } else {
            // Do not let a draft collected before the user opted out resurface after a crash.
            val roundId = activeScrobbleRoundId ?: return
            viewModelScope.launch { discardScrobbleSafely(roundId) }
        }
    }

    fun setRelayPlayStateEnabled(enabled: Boolean) {
        settings.relayPlayStateEnabled = enabled
        mutableSettings.update { it.copy(relayPlayStateEnabled = enabled) }
    }

    private var loginDeviceNameJob: Job? = null

    /**
     * 内置行为（无开关、不在设置页展示）：每次登录成功后异步上报 `机型 · Nocturn` 作为设备名。
     * 不阻塞登录，也不按账号跳过重复上报；成功时仅弹出指定文案提示，失败静默、不影响已登录会话。
     */
    private fun reportLoginDeviceNameOnLogin() {
        if (loginDeviceNameJob?.isActive == true) return
        val deviceName = LoginDeviceBranding.format(deviceModelLabel)
        loginDeviceNameJob = viewModelScope.launch {
            try {
                val applied = repository.uploadLoginDeviceName(deviceName)
                notify("已以 “$applied” 身份登录")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Upload failure never fails an already-succeeded login.
            }
        }
    }

    fun openRoaming() {
        if (!repository.isLoggedIn()) {
            notify("登录后即可开启私人漫游")
            selectTab(AppTab.Library)
            return
        }
        mutableNavigation.update {
            if (it.stack.lastOrNull() == Screen.Roaming) it else it.copy(stack = it.stack + Screen.Roaming)
        }
    }

    /** Home's independent play target resumes an existing radio or starts the saved choice. */
    fun playRoaming() {
        if (!repository.isLoggedIn()) {
            openRoaming()
            return
        }
        if (mutableRoaming.value.active) {
            openRoaming()
            if (!mutablePlayer.value.playing) togglePlayback()
        } else {
            startRoaming()
        }
    }

    fun startRoaming() {
        changeRoamingPreset(mutableRoaming.value.preset)
    }

    fun selectRoamingMode(mode: RoamingMode) {
        // Scene has no implicit choice; the page opens the documented scene picker first.
        if (mode == RoamingMode.Scene) return
        changeRoamingPreset(RoamingPreset(mode))
    }

    fun selectRoamingScene(scene: RoamingScene) {
        changeRoamingPreset(RoamingPreset(RoamingMode.Scene, scene))
    }

    private fun changeRoamingPreset(preset: RoamingPreset) {
        if (!repository.isLoggedIn()) {
            openRoaming()
            return
        }
        val state = mutableRoaming.value
        if (state.active && state.pendingPreset == null && state.preset == preset) return
        if (state.pendingPreset == preset) return
        val generation = ++roamingNextToken
        val wasActive = state.active
        val shouldPlay = if (wasActive) mutablePlayer.value.playing || mutablePlayer.value.buffering else true
        roamingLoadJob?.cancel()
        roamingMoreJob?.cancel()
        mutableRoaming.update { it.copy(pendingPreset = preset, error = null, loginRequired = false, nextError = null) }
        roamingLoadJob = viewModelScope.launch {
            try {
                if (!connectEngine()) {
                    mutableRoaming.update { it.copy(pendingPreset = null, error = "播放服务还没准备好，请稍后再试。") }
                    return@launch
                }
                val batch = repository.personalRoaming(preset.mode, preset.scene)
                val fresh = mergeRoamingSongs(emptyList(), batch, roamingRemoved)
                val playable = resolvePlayableSongs(fresh)
                val playableIds = playable.mapTo(hashSetOf()) { it.id }
                val songs = fresh.filter { it.id in playableIds }
                ensureActive()
                if (roamingNextToken != generation) return@launch
                if (songs.isEmpty()) {
                    val message = if (fresh.isEmpty()) "这个模式下暂时没有可播放的歌曲" else "这些歌曲暂时没有可用音源"
                    mutableRoaming.update { it.copy(pendingPreset = null, error = message) }
                    notify(message)
                    return@launch
                }
                if (!wasActive) {
                    if (playbackModeBeforeRoaming == null) playbackModeBeforeRoaming = currentPlaybackMode
                    currentPlaybackMode = PlaybackMode.Sequence
                    applyPlaybackModeToEngine(PlaybackMode.Sequence)
                }
                val installed = playResolvedSongs(
                    songs = songs,
                    startIndex = 0,
                    autoPlay = shouldPlay,
                    roamingGeneration = generation,
                )
                if (!installed) {
                    if (!wasActive) restorePlaybackModeAfterRoaming()
                    mutableRoaming.update { it.copy(pendingPreset = null, error = "当前歌曲没有可用音源") }
                    return@launch
                }
                roamingRemoved.removeAll(songs.map { it.id }.toSet())
                settings.roamingPreset = preset
                mutableRoaming.update {
                    it.copy(
                        active = true,
                        preset = preset,
                        pendingPreset = null,
                        songs = songs,
                        error = null,
                        nextError = null,
                        exhausted = false,
                        loadingMore = false,
                        loginRequired = false,
                        trashSongId = null,
                    )
                }
                maybeLoadRoamingMore()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (roamingNextToken == generation) {
                    if (!wasActive && roamingToken == null) restorePlaybackModeAfterRoaming()
                    val message = error.userMessage()
                    val expired = error is MusicRepositoryException && error.message?.contains("登录") == true
                    mutableRoaming.update {
                        it.copy(
                            pendingPreset = null,
                            error = message,
                            loginRequired = expired,
                        )
                    }
                    notify(message)
                }
            } finally {
                if (roamingNextToken == generation) {
                    mutableRoaming.update { it.copy(pendingPreset = null) }
                }
            }
        }
    }

    /** Retries the next batch after a failure or an exhausted batch. */
    fun continueRoaming() {
        if (roamingMoreJob?.isActive == true) return
        val state = mutableRoaming.value
        if (!state.active) {
            startRoaming()
            return
        }
        loadRoamingMore(playAfterAppend = true)
    }

    fun trashCurrentRoamingSong() {
        val state = mutableRoaming.value
        val song = mutablePlayer.value.song ?: return
        if (!state.active || state.songs.none { it.id == song.id } || state.trashSongId != null) return
        val generation = roamingToken ?: return
        val currentIndex = state.songs.indexOfFirst { it.id == song.id }
        val hadUpcoming = currentIndex >= 0 && currentIndex < state.songs.lastIndex
        val wasPlaying = mutablePlayer.value.playing
        mutableRoaming.update { it.copy(trashSongId = song.id) }
        viewModelScope.launch {
            try {
                if (!repository.trashPersonalRoamingSong(song.id)) {
                    notify("暂时无法移出这首歌，请稍后再试")
                    return@launch
                }
                if (roamingToken != generation || mutableRoaming.value.preset != state.preset) return@launch
                roamingRemoved += song.id
                engine.removeQueueItem(song.id)
                queue = queue.filterNot { it.id == song.id }
                mutablePlayer.update { it.copy(queue = queue) }
                mutableRoaming.update { it.copy(songs = it.songs.filterNot { item -> item.id == song.id }) }
                notify("已移出私人漫游推荐")
                if (!hadUpcoming) {
                    continueRoamingAfterLoad = wasPlaying
                    loadRoamingMore(playAfterAppend = false)
                } else {
                    maybeLoadRoamingMore()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("暂时无法移出这首歌，请稍后再试")
            } finally {
                if (mutableRoaming.value.trashSongId == song.id) {
                    mutableRoaming.update { it.copy(trashSongId = null) }
                }
            }
        }
    }

    private fun restorePlaybackModeAfterRoaming() {
        playbackModeBeforeRoaming?.let { mode ->
            currentPlaybackMode = mode
            applyPlaybackModeToEngine(mode)
        }
        playbackModeBeforeRoaming = null
    }

    private fun clearRoamingSession(restorePlaybackMode: Boolean = true) {
        roamingLoadJob?.cancel()
        roamingLoadJob = null
        roamingMoreJob?.cancel()
        roamingMoreJob = null
        roamingToken = null
        continueRoamingAfterLoad = false
        if (restorePlaybackMode) restorePlaybackModeAfterRoaming()
        mutingRoamingStateForLeave()
    }

    private fun mutingRoamingStateForLeave() {
        // Kept separate so account changes can clear the UI without touching a queue owned by another source.
        mutableRoaming.update {
            it.copy(
                active = false,
                songs = emptyList(),
                pendingPreset = null,
                loadingMore = false,
                exhausted = false,
                nextError = null,
                trashSongId = null,
            )
        }
    }

    private fun maybeLoadRoamingMore() {
        val state = mutableRoaming.value
        if (!state.active || state.loadingMore || state.nextError != null) return
        val currentId = mutablePlayer.value.song?.id ?: return
        val index = state.songs.indexOfFirst { it.id == currentId }
        if (index < 0) return
        if (state.songs.lastIndex - index <= 1) loadRoamingMore(playAfterAppend = false)
    }

    private fun loadRoamingMore(playAfterAppend: Boolean) {
        val state = mutableRoaming.value
        val generation = roamingToken ?: return
        if (!state.active || state.loadingMore) return
        mutableRoaming.update { it.copy(loadingMore = true, nextError = null, exhausted = false) }
        roamingMoreJob = viewModelScope.launch {
            try {
                val batch = repository.personalRoaming(state.preset.mode, state.preset.scene)
                ensureActive()
                if (roamingToken != generation) return@launch
                val current = mutableRoaming.value
                val fresh = mergeRoamingSongs(current.songs, batch, roamingRemoved)
                if (fresh.isEmpty()) {
                    mutableRoaming.update { it.copy(loadingMore = false, exhausted = true, nextError = "暂时没有更多新歌") }
                    return@launch
                }
                val playable = resolvePlayableSongs(fresh)
                val ids = playable.mapTo(hashSetOf()) { it.id }
                val songs = fresh.filter { it.id in ids }
                ensureActive()
                if (roamingToken != generation) return@launch
                if (songs.isEmpty()) {
                    mutableRoaming.update { it.copy(loadingMore = false, exhausted = true, nextError = "新歌曲暂时没有可用音源") }
                    return@launch
                }
                engine.addQueueItems(playable, prepend = false)
                queue = queue + songs
                mutablePlayer.update { it.copy(queue = queue) }
                mutableRoaming.update {
                    it.copy(
                        songs = it.songs + songs,
                        loadingMore = false,
                        nextError = null,
                        exhausted = false,
                    )
                }
                val advance = playAfterAppend || continueRoamingAfterLoad
                continueRoamingAfterLoad = false
                if (advance && !mutablePlayer.value.playing) {
                    engine.next()
                    engine.play()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (roamingToken == generation) {
                    mutableRoaming.update {
                        it.copy(loadingMore = false, nextError = "下一批加载失败，请重试")
                    }
                }
            } finally {
                if (roamingToken == generation) {
                    mutableRoaming.update { it.copy(loadingMore = false) }
                }
            }
        }
    }

    fun playPlaylist(playlistId: Long, startSongId: Long? = null) {
        cancelEndOfTrackSleepTimer()
        requestPlayback(playlistId) {
            val cached = playlistStates[playlistId]?.takeIf { it.detail != null }
            var songs = cached?.songs.orEmpty()
            var offset = if (cached == null) 0 else cached.nextOffset
            var started = false
            var checkedCount = 0
            while (true) {
                if (!started && checkedCount < songs.size) {
                    val index = if (startSongId == null) checkedCount else songs.indexOfFirst { it.id == startSongId }
                    if (index >= 0) {
                        started = playResolvedSongs(
                            songs, index, requireStartSong = startSongId != null,
                            playlist = QueuePlaylist(playlistId, offset), unavailablePrefix = if (startSongId == null) checkedCount else 0,
                        )
                        if (!started && startSongId != null) break
                    }
                    checkedCount = songs.size
                }
                val currentOffset = offset ?: break
                val page = repository.playlistSongs(playlistId, currentOffset, 200)
                coroutineContext.ensureActive()
                offset = page.nextOffset
                check(offset == null || offset > currentOffset) { "Invalid playlist page offset" }
                songs = songs + page.songs
                if (started) {
                    recoveredPlaceholderIds.clear()
                    queueEnrichJob?.cancel()
                    queue = songs
                    queuePlaylist = QueuePlaylist(playlistId, offset)
                    mutablePlayer.update { it.copy(queue = songs) }
                    extendQueue(page.songs)
                }
            }
            if (!started) {
                failPlayback(when {
                    songs.isEmpty() -> "歌单为空或暂无可用歌曲"
                    startSongId != null && songs.none { it.id == startSongId } -> "所选歌曲已不在歌单中。"
                    else -> "暂时没有可用音源，这首歌可能需要会员或登录。"
                })
            }
        }
    }

    private fun clearPreparingPlaylist() {
        preparingPlaylistId?.let { id ->
            playlistStates.update(id) { it.copy(preparingPlayback = false) }
        }
        preparingPlaylistId = null
    }

    private suspend fun loadPlaylistSongs(playlistId: Long, startOffset: Int = 0): List<Song> {
        val songs = mutableListOf<Song>()
        var offset: Int? = startOffset
        while (offset != null) {
            val currentOffset = offset
            val page = repository.playlistSongs(playlistId, currentOffset, 200)
            coroutineContext.ensureActive()
            songs.addAll(page.songs)
            offset = page.nextOffset
            check(offset == null || offset > currentOffset) { "Invalid playlist page offset" }
        }
        return songs
    }

    @Volatile
    private var clearCacheJob: Job? = null

    fun refreshCacheSize(): Job = viewModelScope.launch(Dispatchers.IO) {
        val context = getApplication<Application>()
        val size = computeCacheDirSize(context.cacheDir) + computeCacheDirSize(context.externalCacheDir)
        val historyCount = settings.searchHistory().size
        mutableSettings.update {
            it.copy(
                cacheSizeBytes = size,
                searchHistoryCount = historyCount,
            )
        }
    }

    fun clearCache(): Job {
        val existing = clearCacheJob
        if (existing != null && existing.isActive) return existing
        val job = viewModelScope.launch(Dispatchers.IO) {
            mutableSettings.update { it.copy(isClearing = true) }
            val context = getApplication<Application>()
            deleteDirectoryContents(context.cacheDir)
            deleteDirectoryContents(context.externalCacheDir)
            val size = computeCacheDirSize(context.cacheDir) + computeCacheDirSize(context.externalCacheDir)
            mutableSettings.update { it.copy(cacheSizeBytes = size, isClearing = false) }
            notify("缓存已清除")
        }
        clearCacheJob = job
        return job
    }

    private fun computeCacheDirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    private fun deleteDirectoryContents(dir: File?) {
        if (dir == null || !dir.exists()) return
        runCatching {
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    private fun appVersionName(): String = runCatching {
        val context = getApplication<Application>()
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.1.28"
    }.getOrDefault("0.1.28")

    // ---------------------------------------------------------------------------------------
    // Playback
    // ---------------------------------------------------------------------------------------

    fun playSongs(songs: List<Song>, startIndex: Int) {
        if (songs.isEmpty()) return
        cancelHeartbeatPreparation()
        queueRestoreRequest?.cancel()
        cancelEndOfTrackSleepTimer()
        startPlayback(songs, startIndex.coerceIn(0, songs.lastIndex))
    }

    fun playQueueIndex(index: Int) {
        if (queue.isEmpty()) return
        val target = index.coerceIn(0, queue.lastIndex)
        cancelHeartbeatPreparation()
        queueRestoreRequest?.cancel()
        cancelEndOfTrackSleepTimer()
        if (engine.playQueueItem(queue[target].id)) {
            if (playbackRequest !== installedQueueRequest) {
                playbackRequest?.cancel()
                clearPreparingPlaylist()
            }
        } else {
            val playlistId = queuePlaylist?.id
            if (playlistId != null) playPlaylist(playlistId, queue[target].id)
            else startPlayback(queue, target)
        }
    }

    fun playAll(songs: List<Song>) = playSongs(songs, 0)

    /**
     * Resolves every queue entry to a playable source. Offline downloads win over the network so
     * downloaded tracks keep playing without a connection; the remaining entries are ranked through
     * the session quality ladder. The resolved label is cached so the UI can show the quality before
     * the player opens the URL.
     */
    private suspend fun resolvePlayableSongs(songs: List<Song>): List<PlayableSong> {
        val localUris = songs.mapNotNull { song ->
            container.downloads.playbackUri(song.id)?.let { uri -> song.id to uri }
        }.toMap()
        val remoteSongs = songs.filter { it.id !in localUris }
        val order = container.qualityProfile.order()
        val immerseType = settings.immerseType
        val unblock = settings.unblockEnabled
        val requestedAtMs = SystemClock.elapsedRealtime()
        val streams = if (remoteSongs.isEmpty()) {
            emptyMap()
        } else {
            repository.rankedStreams(remoteSongs.map { it.id }, order, immerseType, unblock)
        }
        // A new resolution invalidates the previously opened rendition for the same song id.
        songs.forEach { song -> container.openedStreams.remove(song.id) }
        songs.forEach { song ->
            val local = localUris[song.id]
            val stream = streams[song.id]
            val label = when {
                local != null -> "已下载"
                stream != null -> (stream.reportedQuality ?: stream.requestedQuality).displayName()
                else -> "音质未知"
            }
            container.streamLabels.put(song.id, label)
        }
        return songs.mapNotNull { song ->
            val local = localUris[song.id]
            if (local != null) {
                PlayableSong.from(song, local.toString())
            } else {
                val stream = streams[song.id] ?: return@mapNotNull null
                PlayableSong.from(song, stream.url, stream.peakLinear).copy(
                    streamRequest = StreamRequest(
                        song.id,
                        stream.reportedQuality ?: stream.requestedQuality,
                        immerseType,
                        unblock,
                        requestedAtMs,
                        order,
                        stream.reportedQuality,
                    ),
                )
            }
        }
    }

    private fun startPlayback(songs: List<Song>, startIndex: Int) {
        requestPlayback(null) {
            if (!playResolvedSongs(songs, startIndex)) {
                failPlayback("当前歌曲没有可用音源")
            }
        }
    }

    private fun requestPlayback(playlistId: Long?, load: suspend () -> Unit) {
        cancelHeartbeatPreparation()
        queueRestoreRequest?.cancel()
        clearPreparingPlaylist()
        playbackRequest?.cancel()
        preparingPlaylistId = playlistId
        playlistId?.let { id -> playlistStates.update(id) { it.copy(preparingPlayback = true) } }
        playbackRequest = viewModelScope.launch {
            mutablePlayer.update { it.copy(buffering = true, error = null) }
            mutableMiniPlayer.update { it.copy(buffering = true) }
            try {
                val connected = connectEngine()
                ensureActive()
                if (connected) load() else failPlayback("播放服务还没准备好，请稍后再试。")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                if (installedQueueRequest === coroutineContext[Job]) {
                    notify("后续队列加载失败：${error.userMessage()}")
                } else failPlayback(error.userMessage())
            } finally {
                if (coroutineContext[Job]?.isActive == true) clearPreparingPlaylist()
            }
        }
    }

    private suspend fun playResolvedSongs(
        songs: List<Song>,
        startIndex: Int,
        requireStartSong: Boolean = false,
        playlist: QueuePlaylist? = null,
        unavailablePrefix: Int = 0,
        autoPlay: Boolean = true,
        roamingGeneration: Long? = null,
    ): Boolean {
        val selected = resolvePlayableSongs(listOf(songs[startIndex]))
        coroutineContext.ensureActive()
        val playable = when {
            selected.isNotEmpty() -> selected
            requireStartSong -> return false
            else -> resolvePlayableSongs(songs.drop(unavailablePrefix).filter { it.id != songs[startIndex].id })
        }
        coroutineContext.ensureActive()
        if (playable.isEmpty()) return false
        val queueIndex = if (selected.isNotEmpty()) startIndex else songs.indexOfFirst { it.id == playable.first().id }
        val song = songs[queueIndex]
        installedQueueRequest = coroutineContext[Job]
        queuePlaylist = playlist
        if (roamingGeneration != null) {
            // Radio owns its order and never lets list repeat hide a failed continuation.
            roamingToken = roamingGeneration
            currentPlaybackMode = PlaybackMode.Sequence
        } else if (roamingToken != null) {
            clearRoamingSession(restorePlaybackMode = true)
        }
        if (currentPlaybackMode != PlaybackMode.Heartbeat) {
            applyPlaybackModeToEngine(currentPlaybackMode)
            playbackModeSyncedToEngine = true
        }
        recoveredPlaceholderIds.clear()
        queueEnrichJob?.cancel()
        queue = songs
        engine.setQueue(playable, 0)
        if (autoPlay) engine.play()
        mutablePlayer.update {
            it.copy(
                song = song,
                buffering = true,
                error = null,
                queue = songs,
                currentIndex = queueIndex,
                liked = song.id in likedSongIds,
                qualityLabel = playable.first().streamRequest?.reportedQuality?.displayName()
                    ?: container.streamLabels.get(song.id) ?: "音质未知",
                shuffle = currentPlaybackMode.toEngineShuffle(),
                repeatMode = currentPlaybackMode.toEngineRepeatMode(),
                playbackMode = currentPlaybackMode,
            )
        }
        mutableMiniPlayer.update { it.copy(song = song, buffering = true, progress = 0f) }
        rememberPlayed(song)
        loadLyrics(song)
        clearPreparingPlaylist()
        if (selected.isNotEmpty()) {
            extendQueue(songs.subList(startIndex + 1, songs.size))
            extendQueue(songs.subList(unavailablePrefix, startIndex), prepend = true)
        }
        return true
    }

    private suspend fun extendQueue(songs: List<Song>, prepend: Boolean = false) {
        val batches = songs.chunked(50)
        for (batch in if (prepend) batches.asReversed() else batches) {
            val playable = resolvePlayableSongs(batch)
            coroutineContext.ensureActive()
            if (playable.isNotEmpty()) engine.addQueueItems(playable, prepend)
        }
    }

    private fun failPlayback(message: String) {
        mutablePlayer.update { it.copy(buffering = false, playing = false, error = message) }
        mutableMiniPlayer.update { it.copy(buffering = false) }
        notify(message)
    }

    fun togglePlayback() {
        viewModelScope.launch {
            if (!connectEngine()) {
                notify("播放服务还没准备好")
                return@launch
            }
            val snapshot = engine.snapshot.value
            if (snapshot.currentSongId == null) {
                if (queue.isNotEmpty()) startPlayback(queue, 0) else notify("先选一首歌吧")
                return@launch
            }
            if (snapshot.playing) engine.pause() else engine.play()
        }
    }

    fun next() {
        cancelEndOfTrackSleepTimer()
        if (mutableRoaming.value.active && mutablePlayer.value.currentIndex >= mutableRoaming.value.songs.lastIndex) {
            continueRoaming()
            return
        }
        engine.next()
    }

    fun previous() {
        cancelEndOfTrackSleepTimer()
        engine.previous()
    }

    fun seek(fraction: Float) {
        val duration = mutablePlayer.value.durationMs
        if (duration <= 0) return
        engine.seekTo((fraction.coerceIn(0f, 1f) * duration).toLong())
    }

    fun toggleShuffle() {
        if (mutableRoaming.value.active) {
            notify("私人漫游会按顺序自动续播")
            return
        }
        cancelHeartbeatPreparation()
        val enabled = !mutablePlayer.value.shuffle
        engine.setShuffle(enabled)
        currentPlaybackMode = when {
            enabled -> PlaybackMode.Shuffle
            mutablePlayer.value.repeatMode == RepeatMode.One -> PlaybackMode.SingleCycle
            else -> PlaybackMode.Sequence
        }
        persistPlaybackMode(currentPlaybackMode)
        mutablePlayer.update { it.copy(shuffle = enabled, playbackMode = currentPlaybackMode) }
        notify(if (enabled) "随机播放已开启" else "随机播放已关闭")
    }

    fun cycleRepeatMode() {
        if (mutableRoaming.value.active) {
            notify("私人漫游会自动准备下一批歌曲")
            return
        }
        cancelHeartbeatPreparation()
        val next = when (mutablePlayer.value.repeatMode) {
            RepeatMode.Off -> RepeatMode.All
            RepeatMode.All -> RepeatMode.One
            RepeatMode.One -> RepeatMode.Off
        }
        engine.setRepeatMode(next)
        currentPlaybackMode = when (next) {
            RepeatMode.One -> PlaybackMode.SingleCycle
            else -> if (mutablePlayer.value.shuffle) PlaybackMode.Shuffle else PlaybackMode.Sequence
        }
        persistPlaybackMode(currentPlaybackMode)
        mutablePlayer.update { it.copy(repeatMode = next, playbackMode = currentPlaybackMode) }
    }

    private fun beginHeartbeatPreparation() {
        if (roamingToken != null) clearRoamingSession()
        heartbeatRequest?.cancel()
        heartbeatRequest = null
        queueRestoreRequest?.cancel()
        // Re-entering heartbeat only replaces the live recommendation queue. Keep the original
        // pre-heartbeat mode and queue so leaving the mode can still restore them.
        if (currentPlaybackMode != PlaybackMode.Heartbeat) {
            playbackModeBeforeHeartbeat = currentPlaybackMode
            savedQueueBeforeHeartbeat = null
            heartbeatQueueApplied = false
        }
        currentPlaybackMode = PlaybackMode.Heartbeat
        mutablePlayer.update { it.copy(playbackMode = PlaybackMode.Heartbeat, heartbeatLoading = true) }
    }

    private fun cancelHeartbeatPreparation() {
        heartbeatRequest?.cancel()
        heartbeatRequest = null
        if (currentPlaybackMode == PlaybackMode.Heartbeat) {
            if (mutablePlayer.value.heartbeatLoading && heartbeatQueueApplied) {
                // A refresh of an already active heartbeat failed: keep that active mode and queue.
                mutablePlayer.update { it.copy(heartbeatLoading = false) }
                return
            }
            currentPlaybackMode = playbackModeBeforeHeartbeat
            mutablePlayer.update { it.copy(playbackMode = currentPlaybackMode, heartbeatLoading = false) }
        }
        savedQueueBeforeHeartbeat = null
        heartbeatQueueApplied = false
    }

    /**
     * Switches to heartbeat instantly while the current song keeps playing. Only the surrounding
     * queue items are detached; the live media item is never replaced or seeked.
     */
    private fun installHeartbeatAnchorKeepingCurrent(current: Song, autoPlay: Boolean): Boolean {
        val alreadyApplied = heartbeatQueueApplied
        val previousQueue = queue
        val previousPlaylist = queuePlaylist
        val previousSaved = savedQueueBeforeHeartbeat
        playbackRequest?.cancel()
        clearPreparingPlaylist()
        if (!alreadyApplied) savedQueueBeforeHeartbeat = SavedQueue(previousQueue, previousPlaylist)
        queue = listOf(current)
        if (!engine.keepOnlyCurrentItem(current.id)) {
            queue = previousQueue
            if (!alreadyApplied) savedQueueBeforeHeartbeat = previousSaved
            return false
        }
        queuePlaylist = null
        recoveredPlaceholderIds.clear()
        queueEnrichJob?.cancel()
        engine.setShuffle(false)
        engine.setRepeatMode(RepeatMode.All)
        heartbeatQueueApplied = true
        if (autoPlay) engine.play()
        mutablePlayer.update {
            it.copy(
                playbackMode = PlaybackMode.Heartbeat,
                heartbeatLoading = false,
                shuffle = false,
                repeatMode = RepeatMode.All,
                queue = listOf(current),
                song = current,
                currentIndex = 0,
            )
        }
        return true
    }

    /** Starts heartbeat from a song that is not playing yet; the caller appends recommendations later. */
    private fun installHeartbeatAnchorFromScratch(seed: Song, anchor: PlayableSong, autoPlay: Boolean) {
        val alreadyApplied = heartbeatQueueApplied
        playbackRequest?.cancel()
        clearPreparingPlaylist()
        if (!alreadyApplied) savedQueueBeforeHeartbeat = SavedQueue(queue, queuePlaylist)
        queuePlaylist = null
        recoveredPlaceholderIds.clear()
        queueEnrichJob?.cancel()
        queue = listOf(seed)
        engine.setQueue(listOf(anchor), 0)
        engine.setShuffle(false)
        engine.setRepeatMode(RepeatMode.All)
        heartbeatQueueApplied = true
        if (autoPlay) engine.play()
        mutablePlayer.update {
            it.copy(
                playbackMode = PlaybackMode.Heartbeat,
                heartbeatLoading = false,
                shuffle = false,
                repeatMode = RepeatMode.All,
                queue = listOf(seed),
                song = seed,
                currentIndex = 0,
                durationMs = seed.durationMs,
                positionMs = 0,
            )
        }
    }

    /**
     * Resolves and appends heartbeat recommendations without touching the song that is already
     * playing, so mode feedback never waits for their stream URLs.
     */
    private suspend fun appendHeartbeatSongs(upcoming: List<Song>) {
        if (upcoming.isEmpty()) return
        val playable = resolvePlayableSongs(upcoming)
        coroutineContext.ensureActive()
        if (currentPlaybackMode != PlaybackMode.Heartbeat || !heartbeatQueueApplied) return
        if (playable.isEmpty()) return
        val playableIds = playable.mapTo(HashSet()) { it.id }
        val accepted = upcoming.filter { it.id in playableIds }
        if (accepted.isEmpty()) return
        coroutineContext.ensureActive()
        queue = queue + accepted
        engine.addQueueItems(playable, prepend = false)
        mutablePlayer.update { it.copy(queue = queue, heartbeatLoading = false) }
    }

    private fun applyHeartbeatQueue(
        songs: List<Song>,
        playable: List<PlayableSong>,
        engineIndex: Int,
        snapshot: PlaybackSnapshot,
    ) {
        playbackRequest?.cancel()
        clearPreparingPlaylist()
        if (!heartbeatQueueApplied) savedQueueBeforeHeartbeat = SavedQueue(queue, queuePlaylist)
        queuePlaylist = null
        recoveredPlaceholderIds.clear()
        queueEnrichJob?.cancel()
        queue = songs
        engine.setQueue(playable, engineIndex)
        if (playable[engineIndex].id == snapshot.currentSongId) engine.seekTo(snapshot.positionMs)
        engine.setShuffle(false)
        engine.setRepeatMode(RepeatMode.All)
        heartbeatQueueApplied = true
        mutablePlayer.update {
            it.copy(
                playbackMode = PlaybackMode.Heartbeat,
                heartbeatLoading = false,
                shuffle = false,
                repeatMode = RepeatMode.All,
                queue = songs,
            )
        }
    }

    /** Cycles through sequence, heartbeat, shuffle, and single-track repeat. */
    fun cyclePlaybackMode() {
        if (mutableRoaming.value.active) {
            notify("私人漫游会自动准备下一批歌曲")
            return
        }
        when (currentPlaybackMode) {
            PlaybackMode.Sequence -> {
                val current = mutablePlayer.value.song
                if (current == null) {
                    currentPlaybackMode = PlaybackMode.Shuffle
                    persistPlaybackMode(currentPlaybackMode)
                    applyPlaybackModeToEngine(currentPlaybackMode)
                    mutablePlayer.update {
                        it.copy(playbackMode = PlaybackMode.Shuffle, shuffle = true, repeatMode = RepeatMode.All)
                    }
                    return
                }
                beginHeartbeatPreparation()
                heartbeatRequest = viewModelScope.launch {
                    try {
                        val favoritePid = mutableLibrary.value.playlists.firstOrNull {
                            it.specialType == 5 || it.name.contains("喜欢")
                        }?.id ?: 0L
                        val pid = activePlaylistId?.takeIf { it > 0 } ?: favoritePid
                        val recs = repository.intelligenceList(current.id, if (pid > 0) pid else current.id)
                        ensureActive()
                        if (recs.isEmpty()) {
                            cancelHeartbeatPreparation()
                            notify("心动模式推荐失败，请稍后再试")
                            return@launch
                        }
                        // Keep the current song as the heartbeat anchor, followed by fresh picks.
                        val newQueue = listOf(current) + recs.filter { it.id != current.id }
                        val snapshot = engine.snapshot.value
                        if (snapshot.currentSongId != current.id) {
                            cancelHeartbeatPreparation()
                            return@launch
                        }
                        if (installHeartbeatAnchorKeepingCurrent(current, autoPlay = false)) {
                            try {
                                appendHeartbeatSongs(newQueue.drop(1))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                ensureActive()
                                notify("心动模式后续推荐加载失败：${error.userMessage()}")
                            }
                        } else {
                            // Fallback for an engine that cannot retain the live media item.
                            val playable = resolvePlayableSongs(newQueue)
                            ensureActive()
                            val latest = engine.snapshot.value
                            if (latest.currentSongId != current.id) {
                                cancelHeartbeatPreparation()
                                return@launch
                            }
                            val engineIndex = playable.indexOfFirst { it.id == current.id }
                            if (engineIndex < 0) {
                                cancelHeartbeatPreparation()
                                notify("当前歌曲暂无可用音源")
                                return@launch
                            }
                            applyHeartbeatQueue(newQueue, playable, engineIndex, latest)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (coroutineContext[Job]?.isActive == true) {
                            if (mutablePlayer.value.heartbeatLoading) cancelHeartbeatPreparation()
                            notify("开启心动模式失败：${error.userMessage()}")
                        }
                    }
                }
            }
            PlaybackMode.Heartbeat -> {
                val wasApplied = heartbeatQueueApplied
                val saved = savedQueueBeforeHeartbeat
                heartbeatRequest?.cancel()
                heartbeatRequest = null
                savedQueueBeforeHeartbeat = null
                heartbeatQueueApplied = false
                currentPlaybackMode = PlaybackMode.Shuffle
                persistPlaybackMode(currentPlaybackMode)
                applyPlaybackModeToEngine(currentPlaybackMode)
                mutablePlayer.update {
                    it.copy(playbackMode = PlaybackMode.Shuffle, heartbeatLoading = false, shuffle = true, repeatMode = RepeatMode.All)
                }
                if (wasApplied && saved != null && saved.songs.isNotEmpty()) {
                    queueRestoreRequest?.cancel()
                    queueRestoreRequest = viewModelScope.launch {
                        try {
                            val current = mutablePlayer.value.song
                            // Heartbeat can interrupt the previous playlist before its last page arrives.
                            val playlist = saved.playlist
                            val original = if (playlist?.nextOffset != null) {
                                saved.songs + loadPlaylistSongs(playlist.id, playlist.nextOffset)
                            } else saved.songs
                            val restored = if (current != null && original.none { it.id == current.id }) listOf(current) + original else original
                            val playable = resolvePlayableSongs(restored)
                            ensureActive()
                            val snapshot = engine.snapshot.value
                            val index = playable.indexOfFirst { it.id == snapshot.currentSongId }
                            if (index >= 0) {
                                val playableIds = playable.mapTo(HashSet()) { it.id }
                                val restoredSongs = restored.filter { it.id in playableIds }
                                recoveredPlaceholderIds.clear()
                                queueEnrichJob?.cancel()
                                queuePlaylist = playlist?.copy(nextOffset = null)
                                queue = restoredSongs
                                if (!engine.replaceQueueKeepingCurrent(playable, index)) {
                                    engine.setQueue(playable, index)
                                    engine.seekTo(snapshot.positionMs)
                                }
                                mutablePlayer.update { it.copy(queue = restoredSongs) }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            ensureActive()
                            notify("恢复播放队列失败：${error.userMessage()}")
                        }
                    }
                }
            }
            PlaybackMode.Shuffle -> {
                currentPlaybackMode = PlaybackMode.SingleCycle
                persistPlaybackMode(currentPlaybackMode)
                applyPlaybackModeToEngine(currentPlaybackMode)
                mutablePlayer.update { it.copy(playbackMode = PlaybackMode.SingleCycle, shuffle = false, repeatMode = RepeatMode.One) }
            }
            PlaybackMode.SingleCycle -> {
                currentPlaybackMode = PlaybackMode.Sequence
                persistPlaybackMode(currentPlaybackMode)
                applyPlaybackModeToEngine(currentPlaybackMode)
                mutablePlayer.update { it.copy(playbackMode = PlaybackMode.Sequence, shuffle = false, repeatMode = RepeatMode.All) }
            }
        }
    }

    /**
     * Starts heartbeat mode seeded from a specific playlist (e.g. "我喜欢的音乐").
     */
    fun startHeartbeatMode(playlist: PlaylistSummary? = null) {
        cancelEndOfTrackSleepTimer()
        val targetPlaylist = playlist ?: mutableLibrary.value.playlists.firstOrNull {
            it.specialType == 5 || it.name.contains("喜欢")
        }
        if (targetPlaylist == null) {
            notify("未找到红心歌单，无法开启心动模式")
            return
        }
        if (playbackRequest !== installedQueueRequest) playbackRequest?.cancel()
        clearPreparingPlaylist()
        beginHeartbeatPreparation()
        val snapshotAtStart = engine.snapshot.value
        val initialSongId = snapshotAtStart.currentSongId
        val playingSong = mutablePlayer.value.song?.takeIf { it.id == initialSongId }
        heartbeatRequest = viewModelScope.launch {
            try {
                // Seed from whatever is already playing so switching modes never jumps to another
                // song or restarts the current one. Only an idle player needs a playlist seed.
                val seedSong = playingSong ?: run {
                    val page = repository.playlistSongs(targetPlaylist.id, 0, 1)
                    ensureActive()
                    page.songs.firstOrNull() ?: run {
                        cancelHeartbeatPreparation()
                        notify("歌单为空，无法开启心动模式")
                        return@launch
                    }
                }
                val anchorIsCurrent = playingSong != null && initialSongId == seedSong.id

                val recs = repository.intelligenceList(songId = seedSong.id, playlistId = targetPlaylist.id)
                ensureActive()
                val fullList = if (recs.isNotEmpty()) {
                    listOf(seedSong) + recs.filter { it.id != seedSong.id }
                } else {
                    val songs = loadPlaylistSongs(targetPlaylist.id)
                    ensureActive()
                    if (songs.isEmpty()) {
                        cancelHeartbeatPreparation()
                        notify("歌单为空，无法开启心动模式")
                        return@launch
                    }
                    listOf(seedSong) + songs.filter { it.id != seedSong.id }
                }
                if (anchorIsCurrent) {
                    val keptCurrent = installHeartbeatAnchorKeepingCurrent(seedSong, autoPlay = true)
                    if (!keptCurrent) {
                        // Fallback for an engine that cannot retain the live media item.
                        val connected = connectEngine()
                        ensureActive()
                        if (!connected) {
                            cancelHeartbeatPreparation()
                            notify("播放服务还没准备好，请稍后再试。")
                            return@launch
                        }
                        val playable = resolvePlayableSongs(fullList)
                        ensureActive()
                        val snapshot = engine.snapshot.value
                        if (snapshot.currentSongId != initialSongId) {
                            cancelHeartbeatPreparation()
                            return@launch
                        }
                        val seedIndex = playable.indexOfFirst { it.id == seedSong.id }
                        if (seedIndex < 0) {
                            cancelHeartbeatPreparation()
                            notify("当前歌曲暂无可用音源")
                            return@launch
                        }
                        activePlaylistId = targetPlaylist.id
                        applyHeartbeatQueue(fullList, playable, seedIndex, snapshot)
                        engine.play()
                    } else {
                        activePlaylistId = targetPlaylist.id
                        notify("已开启心动模式")
                        try {
                            appendHeartbeatSongs(fullList.drop(1))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            ensureActive()
                            notify("心动模式后续推荐加载失败：${error.userMessage()}")
                        }
                    }
                } else {
                    val connected = connectEngine()
                    ensureActive()
                    if (!connected) {
                        cancelHeartbeatPreparation()
                        notify("播放服务还没准备好，请稍后再试。")
                        return@launch
                    }
                    val playableSeed = resolvePlayableSongs(listOf(seedSong))
                    ensureActive()
                    val snapshot = engine.snapshot.value
                    if (snapshot.currentSongId != initialSongId) {
                        cancelHeartbeatPreparation()
                        return@launch
                    }
                    val anchor = playableSeed.firstOrNull()
                    if (anchor == null) {
                        cancelHeartbeatPreparation()
                        notify("当前歌曲暂无可用音源")
                        return@launch
                    }
                    activePlaylistId = targetPlaylist.id
                    installHeartbeatAnchorFromScratch(seedSong, anchor, autoPlay = true)
                    notify("已开启心动模式")
                    try {
                        appendHeartbeatSongs(fullList.drop(1))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        ensureActive()
                        notify("心动模式后续推荐加载失败：${error.userMessage()}")
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                ensureActive()
                if (mutablePlayer.value.heartbeatLoading) cancelHeartbeatPreparation()
                notify("开启心动模式失败：${e.userMessage()}")
            } finally {
                if (coroutineContext[Job]?.isActive == true && mutablePlayer.value.heartbeatLoading) {
                    cancelHeartbeatPreparation()
                }
            }
        }
    }

    fun toggleLike(song: Song) {
        if (!repository.isLoggedIn()) {
            notify("登录后即可收藏歌曲")
            return
        }
        viewModelScope.launch {
            try {
                // Route through the shared store so the system media-session heart stays in sync.
                val liked = favorites.toggle(song.id)
                if (liked == null) {
                    notify("登录后即可收藏歌曲")
                    return@launch
                }
                // The shared store snapshot is the single source of truth: observeFavoriteState()
                // republishes ids and counts. Only the liked-songs page needs the song detail.
                if (liked) {
                    mutableLikedSongs.update { current ->
                        if (current.songs.isNotEmpty() && current.songs.none { it.id == song.id }) {
                            current.copy(songs = listOf(song) + current.songs)
                        } else {
                            current
                        }
                    }
                }
                // Keep the "更多" sheet heart in sync; id/count bookkeeping flows from the store.
                mutableSongActions.update { state ->
                    if (state.song?.id == song.id) state.copy(liked = liked) else state
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("收藏失败：${error.userMessage()}")
            }
        }
    }

    fun toggleLikeCurrent() {
        mutablePlayer.value.song?.let { toggleLike(it) }
    }

    // ---------------------------------------------------------------------------------------
    // Song "更多" sheet
    // ---------------------------------------------------------------------------------------

    /** Opens the shared song actions sheet for [song] and lazily fills account playlists. */
    fun openSongActions(song: Song) {
        mutableSongActions.value = songActionsState(song, visible = true)
        loadSongActionPlaylists()
    }

    /** Opens the song actions sheet from a playlist page, enabling "从歌单移除" for own playlists. */
    fun openSongActionsFromPlaylist(song: Song, playlistId: Long) {
        mutableSongActions.value = songActionsState(song, visible = true, sourcePlaylistId = playlistId)
        loadSongActionPlaylists()
    }

    private fun songActionsState(
        song: Song,
        visible: Boolean,
        sourcePlaylistId: Long? = null,
    ): SongActionsUiState {
        val playlistState = sourcePlaylistId?.let { playlistStates[it] }
        val detail = playlistState?.detail
        val canRemove = detail != null && repository.isLoggedIn() &&
            detail.canEditAs(repository.session.value?.id)
        return SongActionsUiState(
            visible = visible,
            song = song,
            liked = song.id in likedSongIds,
            loggedIn = repository.isLoggedIn(),
            download = container.downloads.find(song.id),
            playlists = cachedPlaylists.orEmpty(),
            sourcePlaylistId = sourcePlaylistId?.takeIf { canRemove },
            sourcePlaylistName = detail?.displayName,
            canRemoveFromSource = canRemove,
        )
    }

    fun closeSongActions() {
        mutableSongActions.update { it.copy(visible = false, actionMessage = null) }
    }

    /** Reuses the sheet's song metadata for the now-playing menu without presenting the sheet. */
    private fun prepareSongActionsFor(song: Song) {
        mutableSongActions.value = songActionsState(song, visible = false)
        loadSongActionPlaylists()
    }

    fun retrySongActionPlaylists() {
        cachedPlaylists = null
        loadSongActionPlaylists()
    }

    private fun loadSongActionPlaylists() {
        val state = mutableSongActions.value
        if (!state.loggedIn) return
        cachedPlaylists?.let { playlists ->
            if (state.playlists != playlists) {
                mutableSongActions.update { it.copy(playlists = playlists, playlistsLoading = false) }
            }
            return
        }
        if (state.playlistsLoading) return
        mutableSongActions.update { it.copy(playlistsLoading = true, playlistsError = null) }
        viewModelScope.launch {
            try {
                val playlists = repository.userPlaylists()
                cachedPlaylists = playlists
                mutableSongActions.update {
                    it.copy(playlists = playlists, playlistsLoading = false, playlistsError = null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableSongActions.update {
                    it.copy(playlistsLoading = false, playlistsError = error.userMessage())
                }
            }
        }
    }

    fun toggleSongActionsLike() {
        mutableSongActions.value.song?.let { toggleLike(it) }
    }

    /** Adds the sheet's song to [playlistId] through the single-submission playlist adapter. */
    fun addSongToPlaylist(song: Song, playlistId: Long) {
        if (!repository.isLoggedIn()) {
            notify("登录后即可添加到歌单")
            return
        }
        viewModelScope.launch {
            try {
                val result = repository.addToPlaylist(playlistId, listOf(song.id))
                if (result.success) recordPlaylistTrackAddition(playlistId, 1)
                notify(result.userMessage())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("添加失败：${error.userMessage()}")
            }
        }
    }

    /** Removes the song currently shown in the "更多" sheet from its source playlist. */
    fun removeSongFromPlaylist(playlistId: Long, song: Song) {
        removeSongsFromPlaylist(playlistId, listOf(song.id), fromSelection = false)
    }

    // ---------------------------------------------------------------------------------------
    // Downloads
    // ---------------------------------------------------------------------------------------

    fun downloadSong(song: Song) {
        val existing = container.downloads.find(song.id)
        if (existing?.isActive == true || existing?.isPlayable == true) return
        container.downloads.enqueue(song)
        notify("已加入下载队列")
    }

    fun cancelDownload(songId: Long) {
        container.downloads.cancel(songId)
        notify("已取消下载")
    }

    fun removeDownload(songId: Long) {
        container.downloads.remove(songId)
        notify("已删除本地下载")
    }

    /** Persists a user-picked download folder for future transfers. */
    fun setDownloadLocation(treeUri: Uri) {
        container.downloads.setStorageLocation(treeUri)
        notify("保存位置已更新：${container.downloads.storage.value.name}")
    }

    /** Returns future downloads to the app-private directory. */
    fun resetDownloadLocation() {
        container.downloads.resetStorageLocation()
        notify("已恢复默认保存位置")
    }

    fun playDownloadedSongs(songs: List<Song>, startSongId: Long? = null) {
        if (songs.isEmpty()) {
            notify("还没有下载完成的歌曲")
            return
        }
        val index = songs.indexOfFirst { it.id == startSongId }.coerceAtLeast(0)
        playSongs(songs, index)
    }

    private fun observeDownloads() {
        viewModelScope.launch {
            container.downloads.entries.collect { entries ->
                mutableSongActions.update { state ->
                    val song = state.song ?: return@update state
                    state.copy(download = entries.firstOrNull { it.songId == song.id })
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Now Playing "更多": quality, speed and sleep timer
    // ---------------------------------------------------------------------------------------

    fun openPlayerMore() {
        mutablePlayerMoreMessage.value = null
        mutableShowPlayerMore.value = true
        mutablePlayer.value.song?.let { prepareSongActionsFor(it) }
    }

    fun closePlayerMore() {
        mutableShowPlayerMore.value = false
        mutablePlayerMoreMessage.value = null
    }

    /** Opens the login sheet from a "song 更多" surface that needs an account. */
    fun requestLoginFromSheet() {
        closeSongActions()
        closePlayerMore()
        startLogin()
    }

    /**
     * Switches the stream quality for this session. The current queue is re-resolved from scratch
     * and playback resumes at the live position, so the new rendition really starts playing instead
     * of only changing the label.
     */
    fun setPlaybackQuality(quality: AudioQuality?) {
        if (quality != null && quality !in container.qualityProfile.membership.qualities) return
        if (container.qualityProfile.override == quality) return
        container.qualityProfile.override = quality
        mutablePlayer.update { it.copy(qualityOverride = quality) }
        val snapshot = engine.snapshot.value
        val currentSongId = snapshot.currentSongId
        if (currentSongId == null || queue.isEmpty()) {
            notify(if (quality == null) "已改为跟随网络设置" else "音质已切换为${quality.displayName()}")
            return
        }
        notify(if (quality == null) "已改为跟随网络设置" else "已切换音质：${quality.displayName()}")
        restartQueueWithCurrentQuality(snapshot.currentSongId)
    }

    private fun restartQueueWithCurrentQuality(startSongId: Long?) {
        if (startSongId == null || queue.isEmpty()) return
        val fallbackIndex = queue.indexOfFirst { it.id == startSongId }.coerceAtLeast(0)
        playbackRequest?.cancel()
        playbackRequest = viewModelScope.launch {
            mutablePlayer.update { it.copy(buffering = true, error = null) }
            mutableMiniPlayer.update { it.copy(buffering = true) }
            try {
                if (!connectEngine()) {
                    notify("播放服务未就绪，稍后再切换音质")
                    mutablePlayer.update { it.copy(buffering = false) }
                    return@launch
                }
                val playable = resolvePlayableSongs(queue)
                if (playable.isEmpty()) {
                    // Keep the previous rendition audible instead of tearing playback down.
                    notify("暂时没有可用音源，已继续使用当前音质")
                    mutablePlayer.update { it.copy(buffering = false) }
                    return@launch
                }
                // The old rendition kept playing during resolution: restart from the live state.
                val live = engine.snapshot.value
                val liveSongId = live.currentSongId
                if (liveSongId != null && liveSongId != startSongId) {
                    // The listener moved on while resolving; the new track already resolves with the
                    // updated profile, so only refresh its label and leave playback alone.
                    mutablePlayer.update {
                        it.copy(
                            buffering = live.buffering,
                            qualityLabel = container.streamLabels.get(liveSongId) ?: it.qualityLabel,
                        )
                    }
                    return@launch
                }
                val engineIndex = playable.indexOfFirst { it.id == startSongId }
                    .takeIf { it >= 0 } ?: fallbackIndex
                engine.setQueue(playable, engineIndex.coerceIn(0, playable.lastIndex))
                engine.seekTo(live.positionMs)
                if (live.playing) engine.play() else engine.pause()
                mutablePlayer.update {
                    it.copy(
                        qualityLabel = container.streamLabels.get(startSongId) ?: it.qualityLabel,
                        buffering = true,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notify("切换音质失败：${error.userMessage()}")
                mutablePlayer.update { it.copy(buffering = false) }
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(SettingsStore.MIN_PLAYBACK_SPEED, SettingsStore.MAX_PLAYBACK_SPEED)
        settings.playbackSpeed = clamped
        engine.setPlaybackSpeed(clamped)
        mutablePlayer.update { it.copy(playbackSpeed = clamped) }
    }

    /** Arms a countdown sleep timer; playback pauses when it elapses. */
    fun startSleepTimer(minutes: Int) {
        val safeMinutes = minutes.coerceIn(1, 24 * 60)
        container.sleepTimer.start(safeMinutes)
        notify("${safeMinutes} 分钟后暂停播放")
    }

    /** Arms the sleep timer to pause after the current track finishes. */
    fun startSleepTimerEndOfTrack() {
        container.sleepTimer.startEndOfTrack()
        notify("将在当前歌曲播完后暂停")
    }

    fun cancelSleepTimer() {
        if (container.sleepTimer.cancel()) notify("已关闭定时播放")
    }

    /**
     * Proactively binds to the background [dev.nocturn.app.playback.PlaybackService] so externally
     * started or resumed playback immediately mirrors into the UI. Safe to call repeatedly.
     */
    fun connectPlayback() {
        if (playbackConnectJob?.isActive == true) return
        playbackConnectJob = viewModelScope.launch {
            try {
                engine.connect()
                syncPersistedPlaybackModeIfIdle()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Retry on the next foreground resume or user playback action.
            }
        }
    }

    private fun PlaybackMode.toEngineShuffle(): Boolean = this == PlaybackMode.Shuffle

    private fun PlaybackMode.toEngineRepeatMode(): RepeatMode = when (this) {
        PlaybackMode.SingleCycle -> RepeatMode.One
        PlaybackMode.Sequence, PlaybackMode.Shuffle, PlaybackMode.Heartbeat -> RepeatMode.All
    }

    private fun persistPlaybackMode(mode: PlaybackMode) {
        if (mode != PlaybackMode.Heartbeat) {
            settings.playbackMode = mode
        }
    }

    private fun applyPlaybackModeToEngine(mode: PlaybackMode) {
        engine.setShuffle(mode.toEngineShuffle())
        engine.setRepeatMode(mode.toEngineRepeatMode())
    }

    private fun syncPersistedPlaybackModeIfIdle() {
        val snapshot = engine.snapshot.value
        val hasActiveSession = snapshot.currentSongId != null || snapshot.queueIds.isNotEmpty()
        if (hasActiveSession) {
            playbackModeSyncedToEngine = true
            return
        }
        if (!playbackModeSyncedToEngine) {
            playbackModeSyncedToEngine = true
            applyPlaybackModeToEngine(currentPlaybackMode)
        }
    }

    private fun observePlayback() {
        viewModelScope.launch {
            engine.snapshot.collect { snapshot -> applyPlaybackSnapshot(snapshot) }
        }
    }

    private fun applyPlaybackSnapshot(snapshot: PlaybackSnapshot) {
        recoverQueueFromSnapshotIfNeeded(snapshot)
        val song = snapshot.currentSongId?.let { id -> queue.firstOrNull { it.id == id } }
            ?: queue.getOrNull(snapshot.currentIndex)
        val duration = snapshot.durationMs.takeIf { it > 0 } ?: song?.durationMs ?: 0
        val previousSong = mutablePlayer.value.song
        val previousPlaying = mutablePlayer.value.playing
        val songChanged = song != null && song.id != previousSong?.id
        val playingChanged = snapshot.playing != previousPlaying
        val hasActiveSession = snapshot.currentSongId != null || snapshot.queueIds.isNotEmpty()
        val resolvedMode = when {
            currentPlaybackMode == PlaybackMode.Heartbeat -> PlaybackMode.Heartbeat
            !hasActiveSession -> currentPlaybackMode
            snapshot.shuffle -> PlaybackMode.Shuffle
            snapshot.repeatMode == RepeatMode.One -> PlaybackMode.SingleCycle
            else -> PlaybackMode.Sequence
        }
        if (hasActiveSession && currentPlaybackMode != PlaybackMode.Heartbeat) {
            currentPlaybackMode = resolvedMode
        }
        mutablePlayer.update {
            it.copy(
                song = song ?: it.song,
                playing = snapshot.playing,
                buffering = snapshot.buffering,
                positionMs = snapshot.positionMs,
                positionSampledAtNanos = snapshot.positionSampledAtNanos,
                positionDiscontinuity = snapshot.positionDiscontinuity,
                playbackSpeed = snapshot.playbackSpeed,
                durationMs = duration,
                shuffle = if (hasActiveSession) snapshot.shuffle else currentPlaybackMode.toEngineShuffle(),
                repeatMode = if (hasActiveSession) snapshot.repeatMode else currentPlaybackMode.toEngineRepeatMode(),
                playbackMode = resolvedMode,
                queue = queue,
                currentIndex = queue.indexOfFirst { item -> item.id == song?.id }
                    .takeIf { index -> index >= 0 } ?: it.currentIndex,
                liked = song?.id?.let { id -> id in likedSongIds } ?: it.liked,
                qualityLabel = snapshot.currentSongId?.let { id ->
                    container.openedStreams.get(id)?.reportedQuality?.displayName()
                        ?: container.streamLabels.get(id)
                } ?: if (songChanged) "音质未知" else it.qualityLabel,
                error = snapshot.error,
            )
        }
        mutableMiniPlayer.update {
            it.copy(
                song = song ?: it.song,
                playing = snapshot.playing,
                buffering = snapshot.buffering,
                progress = if (duration > 0) {
                    (snapshot.positionMs.toFloat() / duration).coerceIn(0f, 1f)
                } else {
                    0f
                },
            )
        }
        applyNowPlaying(song?.id)
        updatePlaybackTracking(song, snapshot, playingChanged)
        if (songChanged) maybeLoadRoamingMore()
        if (song == null && mutableShowPlayerMore.value) {
            // The player-more sheet has nothing to act on once the queue is gone.
            mutableShowPlayerMore.value = false
        } else if (song != null && songChanged && mutableShowPlayerMore.value) {
            // Keep the sheet's song actions pinned to the track that is actually playing.
            prepareSongActionsFor(song)
        }
        if (song != null && (songChanged || currentLyricsSongId != song.id)) {
            // Recovered placeholders only carry whatever the MediaSession exposed; wait for
            // `songDetails` before recording the track as recently played.
            if (song.id !in recoveredPlaceholderIds) rememberPlayed(song)
            loadLyrics(song)
        } else if (song == null) {
            currentLyricsSongId = null
        }
    }

    /**
     * Rebuilds a usable in-memory queue when a live MediaSession snapshot arrives while the
     * ViewModel has no matching track (e.g. after process recreation or external media resume),
     * then asynchronously enriches placeholder entries via `song/detail`.
     */
    private fun recoverQueueFromSnapshotIfNeeded(snapshot: PlaybackSnapshot) {
        val currentId = snapshot.currentSongId
        val hasCurrentInQueue = currentId != null && queue.any { it.id == currentId }
        val snapshotQueueIds = snapshot.queueIds
        // The session queue can be reordered or swapped while it still contains the current track
        // (external controller, shuffle, parallel recovery), so compare identities, not just presence.
        val queueDiffers = snapshotQueueIds.isNotEmpty() && (
            snapshotQueueIds.size != queue.size ||
                snapshotQueueIds.indices.any { index -> queue[index].id != snapshotQueueIds[index] }
            )
        val needsRebuild = (currentId != null && !hasCurrentInQueue) ||
            (queue.isEmpty() && snapshotQueueIds.isNotEmpty()) ||
            queueDiffers

        if (!needsRebuild) {
            // Progress polls publish a snapshot twice a second; skip queue work once it is in sync.
            if (currentId == null || currentId !in recoveredPlaceholderIds) return
            // If the current track is still a placeholder, fold in any metadata that arrived later.
            val index = queue.indexOfFirst { it.id == currentId }
            if (index >= 0) {
                val updated = buildRecoveredSong(
                    songId = currentId,
                    snapshot = snapshot,
                    item = snapshot.queueItems.firstOrNull { it.id == currentId },
                    existing = queue[index],
                )
                if (updated != queue[index]) {
                    queue = queue.toMutableList().apply { set(index, updated) }
                }
            }
            return
        }

        val itemsById = snapshot.queueItems.associateBy { it.id }
        val existingById = buildMap<Long, Song> {
            queue.forEach { put(it.id, it) }
            mutablePlayer.value.song?.let { putIfAbsent(it.id, it) }
        }
        val orderedIds = buildList {
            if (snapshotQueueIds.isNotEmpty()) {
                addAll(snapshotQueueIds)
                if (currentId != null && currentId !in this) add(currentId)
            } else if (currentId != null) {
                add(currentId)
            }
        }
        if (orderedIds.isEmpty()) return
        // The rebuilt queue mirrors the live session, so stale playlist paging must not extend it.
        queuePlaylist = null
        recoveredPlaceholderIds.retainAll(orderedIds.toSet())

        val toEnrich = mutableListOf<Long>()
        queue = orderedIds.map { id ->
            val existing = existingById[id]
            val snapshotItem = itemsById[id]
            if (existing != null && id !in recoveredPlaceholderIds) {
                existing
            } else {
                recoveredPlaceholderIds += id
                toEnrich += id
                buildRecoveredSong(
                    songId = id,
                    snapshot = snapshot,
                    item = snapshotItem,
                    existing = existing,
                )
            }
        }
        if (toEnrich.isNotEmpty()) {
            enrichRecoveredSongs(toEnrich.distinct())
        }
    }

    private fun buildRecoveredSong(
        songId: Long,
        snapshot: PlaybackSnapshot,
        item: PlaybackQueueItem?,
        existing: Song?,
    ): Song {
        val isCurrent = songId == snapshot.currentSongId
        val title = item?.title?.takeIf { it.isNotBlank() }
            ?: (if (isCurrent) snapshot.title?.takeIf { it.isNotBlank() } else null)
            ?: existing?.name?.takeIf { it.isNotBlank() && it != UNKNOWN_RECOVERED_TITLE }
            ?: UNKNOWN_RECOVERED_TITLE
        val artistText = item?.artist?.takeIf { it.isNotBlank() }
            ?: (if (isCurrent) snapshot.artist?.takeIf { it.isNotBlank() } else null)
        val artists = when {
            artistText != null -> artistText.split(" / ")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { ArtistRef(id = 0L, name = it) }
            existing != null && existing.artists.isNotEmpty() -> existing.artists
            else -> emptyList()
        }
        val coverUrl = item?.coverUrl?.takeIf { it.isNotBlank() }
            ?: (if (isCurrent) snapshot.coverUrl?.takeIf { it.isNotBlank() } else null)
            ?: existing?.cover
        val albumName = item?.album?.takeIf { it.isNotBlank() }
            ?: (if (isCurrent) snapshot.album?.takeIf { it.isNotBlank() } else null)
            ?: existing?.album?.name
        val album = albumName?.let { AlbumRef(id = existing?.album?.id ?: 0L, name = it, coverUrl = coverUrl) }
        val durationMs = item?.durationMs?.takeIf { it > 0L }
            ?: (if (isCurrent) snapshot.durationMs.takeIf { it > 0L } else null)
            ?: existing?.durationMs
            ?: 0L
        return Song(
            id = songId,
            name = title,
            artists = artists,
            album = album,
            durationMs = durationMs,
            fee = existing?.fee,
            coverUrl = coverUrl,
            alias = existing?.alias,
        )
    }

    private fun enrichRecoveredSongs(ids: List<Long>) {
        if (ids.isEmpty()) return
        queueEnrichJob?.cancel()
        queueEnrichJob = viewModelScope.launch {
            try {
                val details = repository.songDetails(ids)
                ensureActive()
                if (details.isEmpty()) return@launch
                val byId = details.associateBy { it.id }
                var changed = false
                val enrichedIds = mutableSetOf<Long>()
                val enrichedQueue = queue.map { current ->
                    val rich = byId[current.id]
                    if (rich != null && current.id in recoveredPlaceholderIds) {
                        recoveredPlaceholderIds -= current.id
                        enrichedIds += current.id
                        changed = true
                        rich
                    } else {
                        current
                    }
                }
                if (!changed) return@launch
                queue = enrichedQueue
                val currentSongId = mutablePlayer.value.song?.id
                val enrichedCurrent = currentSongId?.let { id -> enrichedQueue.firstOrNull { it.id == id } }
                mutablePlayer.update { state ->
                    val updatedDuration = state.durationMs.takeIf { it > 0L }
                        ?: enrichedCurrent?.durationMs
                        ?: 0L
                    state.copy(
                        song = enrichedCurrent ?: state.song,
                        durationMs = updatedDuration,
                        queue = enrichedQueue,
                    )
                }
                if (enrichedCurrent != null) {
                    mutableMiniPlayer.update { state ->
                        if (state.song?.id == enrichedCurrent.id) state.copy(song = enrichedCurrent) else state
                    }
                    if (enrichedCurrent.id in enrichedIds) {
                        // Placeholders are never recorded as recently played; record the real track now.
                        rememberPlayed(enrichedCurrent)
                    }
                    if (mutableShowPlayerMore.value) {
                        prepareSongActionsFor(enrichedCurrent)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep placeholder metadata recovered from the MediaSession snapshot.
            }
        }
    }

    /** Mirrors the process-scoped sleep timer into the player state shown by the sheets. */
    private fun observeSleepTimer() {
        viewModelScope.launch {
            container.sleepTimer.state.collect { state ->
                mutablePlayer.update {
                    it.copy(
                        sleepTimerRemainingMs = state.remainingMs,
                        sleepTimerEndOfTrack = state.endOfTrack,
                    )
                }
            }
        }
    }

    /** A deliberate track change replaces the armed track, so the end-of-track timer is dropped. */
    private fun cancelEndOfTrackSleepTimer() {
        if (container.sleepTimer.onDeliberateTrackChange()) {
            notify("已关闭播完暂停")
        }
    }

    private fun applyNowPlaying(songId: Long?) {
        mutableHome.update { it.copy(nowPlayingSongId = songId) }
        mutableSearch.update { it.copy(nowPlayingSongId = songId) }
        playlistStates.updateAll { it.copy(nowPlayingSongId = songId) }
        albumStates.updateAll { it.copy(nowPlayingSongId = songId) }
        artistStates.updateAll { it.copy(nowPlayingSongId = songId) }
        mutableLikedSongs.update { it.copy(nowPlayingSongId = songId) }
        mutableLibrary.update { it.copy(nowPlayingSongId = songId) }
    }

    /**
     * Drives the server-side reporting features from the playback snapshot stream:
     * 听歌打卡 (NCBL `_plv` + `_pld`, queued per account) and 播放状态 (session + progress).
     * Legacy desktop `startplay` and web-player `startPlay/play` logs are no longer sent: the
     * encrypted NCBL pair now owns recent plays, play counts and listening duration together.
     *
     * The listen threshold is not applied locally: each round settles when it ends (track
     * switch, natural end, repeat-one restart or stop) with the actual listened seconds, so the
     * server decides whether the listen counts. Pausing mid-track keeps the round open, and a
     * repeat-one restart starts a fresh round so every loop can be reported.
     */
    private fun updatePlaybackTracking(
        currentSong: Song?,
        snapshot: PlaybackSnapshot,
        playingChanged: Boolean,
    ) {
        val nowNanos = System.nanoTime()
        val nowMs = System.currentTimeMillis()
        val previousSong = trackedSong
        // Compare against the reported track, never against the UI state: `playResolvedSongs`
        // optimistically writes the new song into `player.song` before the media session reports
        // it, so a UI-derived "song changed" flag stays false for the first track of every queue
        // and the whole reporting pipeline would never start.
        val trackChanged = if (currentSong == null) previousSong != null else currentSong.id != previousSong?.id
        // Media3 REPEAT_MODE_ONE jumps from the last frames back to zero without changing the
        // item. Treat that discontinuity exactly like a fresh load of the same song.
        val repeatRestarted = !trackChanged && currentSong != null && previousSong != null &&
            snapshot.positionDiscontinuity != trackedLastDiscontinuity &&
            snapshot.positionMs <= RESTART_TOLERANCE_MS &&
            trackedLastDurationMs > 0L &&
            trackedLastPositionMs >= trackedLastDurationMs - END_TOLERANCE_MS

        if (trackChanged) {
            // Settle the round before moving the per-track state.
            if (previousSong != null) settleListenRound(previousSong, ScrobbleEnd.Interrupted)
            trackedSong = currentSong
            resetListenRound()
            lastSnapshotNanos = nowNanos
            wasPlaying = snapshot.playing
            trackedLastPositionMs = snapshot.positionMs
            trackedLastDurationMs = snapshot.durationMs.takeIf { it > 0L } ?: currentSong?.durationMs ?: 0L
            trackedLastDiscontinuity = snapshot.positionDiscontinuity
            lastPlayStateSubmitMs = 0L
            reportedDiscontinuity = snapshot.positionDiscontinuity
            if (currentSong == null) {
                // Queue drained: the next playback starts a new relay session.
                playbackSessionId = generatePlaybackSessionId()
                return
            }
            if (previousSong == null) playbackSessionId = generatePlaybackSessionId()
            trackedSourceId = queuePlaylist?.id
            if (settings.relayPlayStateEnabled) submitPlayState(currentSong.id, 0)
            if (snapshot.playing) beginListenRound(currentSong)
            return
        }

        if (currentSong == null) {
            lastSnapshotNanos = nowNanos
            wasPlaying = snapshot.playing
            trackedLastPositionMs = snapshot.positionMs
            trackedLastDurationMs = snapshot.durationMs
            trackedLastDiscontinuity = snapshot.positionDiscontinuity
            return
        }

        val previousWasPlaying = wasPlaying
        if (!roundSettled && previousWasPlaying && !snapshot.buffering && lastSnapshotNanos > 0L) {
            val deltaMs = (nowNanos - lastSnapshotNanos) / 1_000_000L
            if (deltaMs in 1..MAX_PROGRESS_STEP_MS) {
                // Track content time, not wall-clock time: 2× playback listens twice as fast.
                val speed = snapshot.playbackSpeed.takeIf { it.isFinite() && it > 0f } ?: 1f
                trackedPlayedMs += (deltaMs * speed).toLong()
            }
        }
        lastSnapshotNanos = nowNanos
        wasPlaying = snapshot.playing

        when {
            repeatRestarted -> {
                // Reaching the end under single-loop is a completed listen, then a new round.
                settleListenRound(currentSong, ScrobbleEnd.Completed)
                resetListenRound()
                if (snapshot.playing) beginListenRound(currentSong)
            }
            // Reaching the end pauses playback without switching items when repeat is off.
            // Finish the round here so a completed listen is never left waiting for a switch.
            previousWasPlaying && !snapshot.playing && isNearTrackEnd(snapshot, currentSong) -> {
                settleListenRound(currentSong, ScrobbleEnd.Completed)
            }
            // A settled round followed by actual playback again (replay after the end) is new.
            roundSettled && snapshot.playing -> {
                resetListenRound()
                beginListenRound(currentSong)
            }
            !roundStarted && snapshot.playing -> beginListenRound(currentSong)
        }
        // While a round is open, journal the accumulated content time at a low frequency. A
        // direct process kill can then recover all but the last few seconds as an interrupt.
        if (roundStarted && !roundSettled) {
            val pausedMidTrack = previousWasPlaying && !snapshot.playing && !isNearTrackEnd(snapshot, currentSong)
            maybeCheckpointScrobble(currentSong, force = pausedMidTrack)
        }

        trackedLastPositionMs = snapshot.positionMs
        trackedLastDurationMs = snapshot.durationMs.takeIf { it > 0L } ?: currentSong.durationMs
        trackedLastDiscontinuity = snapshot.positionDiscontinuity

        if (!settings.relayPlayStateEnabled) return
        val seeked = snapshot.positionDiscontinuity != reportedDiscontinuity
        if (seeked) reportedDiscontinuity = snapshot.positionDiscontinuity
        val heartbeatDue = snapshot.playing && nowMs - lastPlayStateSubmitMs >= PLAY_STATE_HEARTBEAT_MS
        if (playingChanged || seeked || heartbeatDue) {
            lastPlayStateSubmitMs = nowMs
            submitPlayState(currentSong.id, (snapshot.positionMs / 1000).toInt())
        }
    }

    private fun resetListenRound() {
        trackedPlayedMs = 0L
        roundStarted = false
        activeScrobbleRoundId = null
        lastScrobbleCheckpointMs = 0L
        roundSettled = false
    }

    private fun isNearTrackEnd(snapshot: PlaybackSnapshot, song: Song): Boolean {
        val durationMs = snapshot.durationMs.takeIf { it > 0L } ?: song.durationMs
        return durationMs > 0L && snapshot.positionMs >= durationMs - NATURAL_END_TOLERANCE_MS
    }

    private fun beginListenRound(song: Song) {
        if (roundSettled) return
        roundStarted = true
        activeScrobbleRoundId = UUID.randomUUID().toString()
        lastScrobbleCheckpointMs = 0L
        maybeCheckpointScrobble(song, force = true)
    }

    private fun currentScrobbleDraft(song: Song): ScrobbleDraft {
        val sourceId = trackedSourceId ?: song.id
        return ScrobbleDraft(
            songId = song.id,
            totalSeconds = (song.durationMs / 1000L).toInt().takeIf { it > 0 },
            sourceId = sourceId,
            source = if (trackedSourceId != null) "list" else "song",
            songName = song.name,
            artistName = song.artists.joinToString(" / ") { it.name },
            fee = song.fee,
            level = container.openedStreams.get(song.id)?.reportedQuality,
            deviceName = LoginDeviceBranding.format(deviceModelLabel),
        )
    }

    /**
     * Journals the round's real accumulated playback time. Checkpoints are local-only; the
     * closed round is the only thing the repository submits to NCBL.
     */
    private fun maybeCheckpointScrobble(song: Song, force: Boolean) {
        if (!roundStarted || roundSettled || !settings.scrobbleEnabled) return
        if (repository.session.value == null) return
        val roundId = activeScrobbleRoundId ?: return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastScrobbleCheckpointMs < SCROBBLE_CHECKPOINT_INTERVAL_MS) return
        lastScrobbleCheckpointMs = now
        val playedMs = trackedPlayedMs
        val draft = currentScrobbleDraft(song)
        viewModelScope.launch {
            try {
                repository.checkpointScrobble(roundId, draft, playedMs)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The final settlement still persists the full round if a checkpoint fails.
            }
        }
    }

    /**
     * Closes one listen round with its actual played time and the player-side end reason.
     * The repository writes it to the account outbox before attempting NCBL `_plv` + `_pld`,
     * so a network/process failure never drops a settled round and a retry cannot double-count it.
     */
    private fun settleListenRound(song: Song, end: ScrobbleEnd) {
        if (roundSettled) return
        roundSettled = true
        if (!roundStarted) return
        val roundId = activeScrobbleRoundId ?: return
        val playedMs = trackedPlayedMs
        if (!settings.scrobbleEnabled) {
            viewModelScope.launch { discardScrobbleSafely(roundId) }
            return
        }
        // Capture all round-scoped metadata before launching: a rapid track change must not
        // overwrite the song/source/quality of the round that just settled.
        val draft = currentScrobbleDraft(song)
        viewModelScope.launch {
            try {
                repository.finishScrobble(roundId, draft, playedMs, end)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The closed entry remains in the account outbox and is retried automatically.
            }
        }
    }

    private suspend fun discardScrobbleSafely(roundId: String) {
        try {
            repository.discardScrobble(roundId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Best effort; an unreported draft is never uploaded after opting out.
        }
    }

    /** Recovers interrupted rounds on session restore/switch and periodically drains the outbox. */
    private fun observeScrobbleOutbox() {
        viewModelScope.launch {
            repository.session.collect { profile ->
                if (profile == null) return@collect
                try {
                    repository.recoverPendingScrobbles()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The periodic retry below will try again without disturbing playback.
                }
                if (settings.scrobbleEnabled) retryScrobbles(force = true)
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(SCROBBLE_RETRY_INTERVAL_MS)
                if (!settings.scrobbleEnabled || repository.session.value == null) continue
                retryScrobbles(force = false)
            }
        }
    }

    private suspend fun retryScrobbles(force: Boolean) {
        try {
            repository.retryPendingScrobbles(force = force)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Network/auth failures are backoff-driven inside the repository queue.
        }
    }

    private fun submitPlayState(songId: Long, progressSec: Int) {
        val mode = when {
            mutablePlayer.value.repeatMode == RepeatMode.One -> "single_cycle"
            mutablePlayer.value.shuffle -> "random"
            else -> "list_loop"
        }
        val sessionId = playbackSessionId
        viewModelScope.launch {
            try {
                repository.submitPlayState(
                    songId = songId,
                    sessionId = sessionId,
                    progressSeconds = progressSec.coerceAtLeast(0),
                    playMode = mode,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Background telemetry; best effort
            }
        }
    }

    private fun generatePlaybackSessionId(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return (1..12).map { chars.random() }.joinToString("")
    }

    private suspend fun connectEngine(): Boolean {
        val connected = try {
            engine.connect()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (connected) {
            engine.setPlaybackSpeed(settings.playbackSpeed)
            syncPersistedPlaybackModeIfIdle()
        }
        return connected
    }

    private fun loadLyrics(song: Song) {
        currentLyricsSongId = song.id
        lyricsRequest?.cancel()
        mutablePlayer.update { it.copy(lyrics = Lyrics.EMPTY, lyricsLoading = true) }
        lyricsRequest = viewModelScope.launch {
            try {
                var lyrics = repository.lyrics(song.id)
                // Wait for the optional QQ word-synced version before showing anything, so the lyrics never flash and change.
                if (lyrics.lines.none { it.words.isNotEmpty() }) {
                    repository.wordSyncedLyrics(song.id)?.let { lyrics = it }
                }
                if (mutablePlayer.value.song?.id == song.id) {
                    mutablePlayer.update { it.copy(lyrics = lyrics, lyricsLoading = false) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (mutablePlayer.value.song?.id == song.id) {
                    mutablePlayer.update { it.copy(lyrics = Lyrics.EMPTY, lyricsLoading = false) }
                }
            }
        }
    }

    private fun rememberPlayed(song: Song) {
        val recent = (listOf(song) + mutableLibrary.value.recentSongs.filterNot { it.id == song.id })
            .take(20)
        if (mutableLibrary.value.loggedIn) {
            mutableLibrary.update { it.copy(recentSongs = recent) }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Shared helpers
    // ---------------------------------------------------------------------------------------

    private fun observeFavoriteState() {
        viewModelScope.launch {
            favorites.snapshot.collect { favoriteState ->
                likedSongIds.clear()
                likedSongIds.addAll(favoriteState.likedSongIds)
                publishLikedState(favoriteState.likedSongIds, favoriteState.loggedIn)
                // Observing never fetches on its own; refreshLibrary() and the playback service
                // trigger the (idempotent) load.
            }
        }
    }

    private fun applyLikedState() {
        favorites.syncAccount()
        val favoriteState = favorites.snapshot.value
        likedSongIds.clear()
        likedSongIds.addAll(favoriteState.likedSongIds)
        publishLikedState(favoriteState.likedSongIds, favoriteState.loggedIn)
    }

    private fun publishLikedState(snapshot: Set<Long>, loggedIn: Boolean) {
        mutableHome.update { it.copy(likedSongIds = snapshot) }
        mutableSearch.update { it.copy(likedSongIds = snapshot) }
        playlistStates.updateAll { it.copy(likedSongIds = snapshot) }
        albumStates.updateAll { it.copy(likedSongIds = snapshot) }
        artistStates.updateAll { it.copy(likedSongIds = snapshot) }
        mutableLikedSongs.update { state ->
            val currentSong = mutablePlayer.value.song
            val updatedSongs = state.songs.filter { it.id in snapshot }.toMutableList()
            if (loggedIn && currentSong != null && currentSong.id in snapshot &&
                updatedSongs.none { it.id == currentSong.id }
            ) {
                updatedSongs.add(0, currentSong)
            }
            state.copy(songs = updatedSongs, likedSongIds = snapshot)
        }
        mutableLibrary.update {
            it.copy(likedSongIds = snapshot, likedCount = if (loggedIn) snapshot.size else null)
        }
        mutablePlayer.update {
            it.copy(liked = it.song?.id?.let { id -> id in snapshot } ?: it.liked)
        }
    }

    /** Surfaces a shell snackbar for one-off UI actions such as copying or sharing a playlist link. */
    fun notifyUser(message: String) = notify(message)

    private fun notify(
        message: String,
        actionLabel: String? = null,
        duration: SnackbarDuration = SnackbarDuration.Short,
        onAction: (() -> Unit)? = null,
    ) {
        mutableMessages.tryEmit(
            SnackbarMessage(
                message = message,
                actionLabel = actionLabel,
                onAction = onAction,
                duration = duration,
            ),
        )
        // ModalBottomSheet lives in its own dialog window above the shell snackbar host, so a sheet
        // that triggers a mutation must surface the result inside itself or the action looks silent.
        if (mutableSongActions.value.visible) {
            mutableSongActions.update { it.copy(actionMessage = message) }
        }
        if (mutableShowPlayerMore.value) {
            mutablePlayerMoreMessage.value = message
        }
    }

    // ---------------------------------------------------------------------------------------
    // Free Listen
    // ---------------------------------------------------------------------------------------

    fun openFreeListenDialog() {
        mutableShowFreeListenDialog.value = true
        refreshFreeListenRights()
    }

    /**
     * The Nocturn mark on the About page hides a one-time reveal for the Home free-listen entry.
     * Taps before the fifth are silent. On the fifth, the reveal is persisted, the home entry is
     * updated, and the free-listen dialog opens immediately. Once unlocked, further taps are inert
     * so the dialog is only opened automatically by that single gesture.
     */
    fun onAboutLogoTap() {
        if (freeListenEntryUnlocked) return
        aboutLogoTaps += 1
        if (aboutLogoTaps < ABOUT_LOGO_TAPS_TO_UNLOCK) return
        aboutLogoTaps = 0
        freeListenEntryUnlocked = true
        settings.freeListenEntryUnlocked = true
        mutableHome.update { it.copy(freeListenEntryUnlocked = true) }
        openFreeListenDialog()
    }

    fun closeFreeListenDialog() {
        mutableShowFreeListenDialog.value = false
    }

    fun setAutoClaimFreeListen(enabled: Boolean) {
        settings.autoClaimFreeListen = enabled
        mutableAutoClaimFreeListen.value = enabled
        if (enabled) {
            viewModelScope.launch {
                checkAndAutoClaimFreeListen(isStartup = true)
            }
        }
    }

    fun refreshFreeListenRights() {
        viewModelScope.launch {
            mutableIsFreeListenLoading.value = true
            try {
                val rights = repository.getFreeListenRights()
                mutableFreeListenRights.value = rights
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Ignore transient lookup failures
            } finally {
                mutableIsFreeListenLoading.value = false
            }
        }
    }

    fun claimFreeListen() {
        if (mutableIsFreeListenLoading.value) return
        viewModelScope.launch {
            mutableIsFreeListenLoading.value = true
            try {
                val result = repository.claimFreeListen()
                if (result.success) {
                    val updatedRights = runCatching { repository.getFreeListenRights() }.getOrNull()
                    if (updatedRights != null) {
                        mutableFreeListenRights.value = updatedRights
                    }
                    notify("已领取免费听时长")
                } else {
                    notify("领取失败，请稍后再试")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: MusicRepositoryException) {
                notify(error.message ?: "领取失败")
                if (!repository.isLoggedIn()) {
                    closeFreeListenDialog()
                    startLogin()
                }
            } catch (error: Exception) {
                notify("领取失败，请稍后再试")
            } finally {
                mutableIsFreeListenLoading.value = false
            }
        }
    }

    private fun startFreeListenMonitor() {
        freeListenMonitorJob?.cancel()
        freeListenMonitorJob = viewModelScope.launch {
            delay(2000)
            checkAndAutoClaimFreeListen(isStartup = true)
            while (true) {
                delay(5 * 60 * 1000L)
                checkAndAutoClaimFreeListen(isStartup = false)
            }
        }
    }

    private suspend fun checkAndAutoClaimFreeListen(isStartup: Boolean) {
        if (!settings.autoClaimFreeListen) return
        val isVip = (repository.session.value?.vipLevel ?: 0) > 0
        if (isVip) return

        try {
            val rights = repository.getFreeListenRights()
            mutableFreeListenRights.value = rights
            val remainingMs = rights.remainingMs
            val shouldClaim = isStartup || remainingMs <= 15 * 60 * 1000L
            if (shouldClaim && !rights.upperLimit) {
                val result = repository.claimFreeListen()
                if (result.success) {
                    val updated = repository.getFreeListenRights()
                    mutableFreeListenRights.value = updated
                    notify("已自动领取免费听时长")
                } else if (!isStartup) {
                    notify("未能自动领取免费听时长")
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (!isStartup && settings.autoClaimFreeListen) {
                notify("未能自动领取免费听时长")
            }
        }
    }

    private fun Throwable.userMessage(): String = when (this) {
        is MusicRepositoryException -> message ?: "音乐服务暂时不可用，请稍后再试。"
        else -> "网络连接失败，请检查后重试。"
    }
}

/** A snapshot that arrives later than this is treated as a stall, not as listened time. */
private const val MAX_PROGRESS_STEP_MS = 5000L

/** A repeat discontinuity this close to the previous track end starts a fresh listen round. */
private const val END_TOLERANCE_MS = 2_000L
private const val RESTART_TOLERANCE_MS = 1_500L
/** Paused playback only counts as a natural end when Media3 reached the item's last frames. */
private const val NATURAL_END_TOLERANCE_MS = 300L

/** How often an active listen round is journaled for process-death recovery. */
private const val SCROBBLE_CHECKPOINT_INTERVAL_MS = 5_000L

/** Background outbox drain cadence; entry-level exponential backoff still gates each retry. */
private const val SCROBBLE_RETRY_INTERVAL_MS = 30_000L

/** Keeps 正在播放 fresh while a track plays without flooding the relay endpoint. */
private const val PLAY_STATE_HEARTBEAT_MS = 30_000L

/** Fallback title used while recovering an active session track whose metadata is not yet loaded. */
private const val UNKNOWN_RECOVERED_TITLE = "未知歌曲"

/** Taps on the About page's Nocturn mark needed to reveal the hidden free-listen entry. */
private const val ABOUT_LOGO_TAPS_TO_UNLOCK = 5
