@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import dev.nocturn.app.ui.components.GlassSheetHost
import dev.nocturn.app.ui.components.glassHairlineColor
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import dev.nocturn.app.NocturnViewModel
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.adaptive.LocalAppPlatform
import dev.nocturn.app.ui.adaptive.LocalDesktopUiEnabled
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.adaptive.WindowWidthClass
import dev.nocturn.app.ui.adaptive.shouldUseDesktopUi
import dev.nocturn.app.ui.adaptive.windowWidthClassOf
import dev.nocturn.app.ui.desktop.DesktopPlayerBarHeight
import dev.nocturn.app.ui.desktop.DesktopScaffold
import dev.nocturn.app.ui.components.FreeListenDialog
import dev.nocturn.app.ui.components.GlassMaterials
import dev.nocturn.app.ui.components.LocalBottomChromePadding
import dev.nocturn.app.ui.components.LocalHapticsEnabled
import dev.nocturn.app.ui.components.LocalShellBackdrop
import dev.nocturn.app.ui.components.NocturnBrandIcon
import dev.nocturn.app.ui.components.NocturnSnackbarHost
import dev.nocturn.app.ui.components.PlaylistBatchPickerSheet
import dev.nocturn.app.ui.components.SongActionsSheet
import dev.nocturn.app.ui.components.blurAvailable
import dev.nocturn.app.ui.components.glass
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.screens.home.DailySongsScreen
import dev.nocturn.app.ui.screens.home.HomeScreen
import dev.nocturn.app.ui.screens.home.RoamingScreen
import dev.nocturn.app.ui.screens.library.LibraryScreen
import dev.nocturn.app.ui.screens.library.DownloadsScreen
import dev.nocturn.app.ui.screens.library.RecentSongsScreen
import dev.nocturn.app.ui.screens.library.LikedSongsScreen
import dev.nocturn.app.ui.screens.library.LoginSheet
import dev.nocturn.app.ui.screens.player.MiniPlayer
import dev.nocturn.app.ui.screens.player.PlayerMoreSheet
import dev.nocturn.app.ui.screens.player.PlayerScreen
import dev.nocturn.app.ui.screens.player.PlayerQueueSheet
import dev.nocturn.app.ui.screens.playlist.AlbumScreen
import dev.nocturn.app.ui.screens.playlist.ArtistScreen
import dev.nocturn.app.ui.screens.playlist.PlaylistScreen
import dev.nocturn.app.ui.screens.search.SearchScreen
import dev.nocturn.app.ui.screens.settings.SettingsAboutScreen
import dev.nocturn.app.ui.screens.settings.SettingsAppearanceScreen
import dev.nocturn.app.ui.screens.settings.SettingsDebugScreen
import dev.nocturn.app.ui.screens.settings.SettingsGeneralScreen
import dev.nocturn.app.ui.screens.settings.SettingsPlaybackScreen
import dev.nocturn.app.ui.screens.settings.SettingsScreen
import dev.nocturn.app.ui.screens.settings.SettingsStorageScreen
import dev.nocturn.app.ui.state.AlbumUiState
import dev.nocturn.app.ui.state.AppTab
import dev.nocturn.app.ui.state.ArtistUiState
import dev.nocturn.app.ui.state.MiniPlayerUiState
import dev.nocturn.app.ui.state.PlaylistUiState
import dev.nocturn.app.ui.state.Screen
import dev.nocturn.app.ui.theme.NocturnTheme
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/**
 * Root of the Material 3 Expressive client. The shell owns navigation chrome (bottom navigation,
 * mini player, now-playing overlay, login sheet, snackbars); each screen owns its scroll surface
 * and top app bar.
 */
@Composable
fun NocturnApp(model: NocturnViewModel) {
    // The shell reads only what it lays out. Playback ticks (player, mini player) and per-screen
    // state are collected inside the surfaces that draw them, so a position update or a loaded
    // page never recomposes the navigation hosts or the other routed pages.
    val navigation by model.navigation.collectAsStateWithLifecycle()
    val library by model.library.collectAsStateWithLifecycle()
    // Derived reads: the shell recomposes only when the derived value flips, not on every emission.
    val playerState = model.player.collectAsStateWithLifecycle()
    val playerVisible by remember { derivedStateOf { playerState.value.visible } }
    val searchState = model.search.collectAsStateWithLifecycle()
    val searchBackActive by remember {
        derivedStateOf { searchState.value.let { it.expanded || it.submittedKeyword != null } }
    }
    var compactChromeHeight by remember { mutableStateOf(0.dp) }
    var wideChromeHeight by remember { mutableStateOf(0.dp) }
    val playerSheet = rememberPlayerSheetState()
    val routedContent: @Composable (Screen) -> Unit = remember(model) {
        { screen -> ScreenContent(screen = screen, model = model) }
    }

    // Search keeps its own two-level back (clear the results, then close the expanded surface) so
    // a back gesture on the results page returns to the suggestions instead of leaving the app.
    // Inside the expanded search surface the dialog's own handler takes over; this one covers the
    // collapsed shell. Higher-priority handlers (navigation stack, player) are composed after it.
    BackHandler(
        enabled = navigation.isTabRoot && navigation.tab == AppTab.Search && !playerVisible &&
            searchBackActive,
    ) {
        model.onSearchBack()
    }

    NocturnTheme(
        themeMode = library.themeMode,
        colorSchemeKey = library.colorSchemeKey,
        customSeedColor = library.customSeedColor,
        colorEngine = library.colorEngine,
        dynamicVariant = library.dynamicVariant,
    ) {
        // Routed pages are recorded once into a layer; the floating chrome blurs that capture.
        val pageBackdrop = if (blurAvailable) rememberLayerBackdrop() else null
        // The global tactile switch: every `rememberHaptics()` below this point reads it, so the
        // preference silences the whole app's haptics without each surface checking it.
        CompositionLocalProvider(
            LocalHapticsEnabled provides library.hapticsEnabled,
            LocalShellBackdrop provides pageBackdrop,
        ) {
            // The window surface is visible underneath the library's predictive back transition.
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
            ) {
                val widthClass = windowWidthClassOf(maxWidth)
                val isWide = widthClass.isAtLeastMedium
                val platform = LocalAppPlatform.current
                val desktopUi = LocalDesktopUiEnabled.current ?: shouldUseDesktopUi(platform, widthClass)
                val density = LocalDensity.current
                CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                    PlayerNavigationHost(
                        visible = playerVisible,
                        onCollapse = model::collapsePlayer,
                        onExpand = model::openPlayer,
                        state = playerSheet,
                        shell = {
                            if (desktopUi) {
                                var desktopLyricsOpen by rememberSaveable { mutableStateOf(false) }
                                var desktopQueueOpen by rememberSaveable { mutableStateOf(false) }
                                var desktopVolume by rememberSaveable { mutableFloatStateOf(1f) }

                                DesktopScaffold(
                                    selectedTab = navigation.tab,
                                    onSelectTab = model::selectTab,
                                    onOpenLikedSongs = { model.openLikedSongs() },
                                    onOpenRecentSongs = { model.openRecentSongs() },
                                    onOpenSettings = { model.openSettings() },
                                    onOpenLogin = { model.startLogin() },
                                    userProfile = library.profile,
                                    playerState = playerState.value,
                                    onTogglePlay = model::togglePlayback,
                                    onPrevious = model::previous,
                                    onNext = model::next,
                                    onSeek = model::seek,
                                    onToggleLike = model::toggleLikeCurrent,
                                    onToggleShuffle = model::toggleShuffle,
                                    onCycleRepeat = model::cycleRepeatMode,
                                    onOpenPlayer = model::openPlayer,
                                    lyricsPanelOpen = desktopLyricsOpen,
                                    onToggleLyricsPanel = { desktopLyricsOpen = !desktopLyricsOpen },
                                    queuePanelOpen = desktopQueueOpen,
                                    onToggleQueuePanel = { desktopQueueOpen = !desktopQueueOpen },
                                    volume = desktopVolume,
                                    onVolumeChange = { desktopVolume = it },
                                    isCurrentScreenSettings = navigation.current is Screen.Settings ||
                                        navigation.current is Screen.SettingsPlayback ||
                                        navigation.current is Screen.SettingsAppearance ||
                                        navigation.current is Screen.SettingsGeneral ||
                                        navigation.current is Screen.SettingsStorage ||
                                        navigation.current is Screen.SettingsAbout ||
                                        navigation.current is Screen.SettingsDebug,
                                ) {
                                    CompositionLocalProvider(
                                        LocalBottomChromePadding provides 0.dp,
                                    ) {
                                        ScreenNavigationHost(
                                            navigation = navigation,
                                            backEnabled = !playerVisible,
                                            onBack = { model.back() },
                                            modifier = if (pageBackdrop != null) Modifier.layerBackdrop(pageBackdrop) else Modifier,
                                            content = routedContent,
                                        )
                                    }
                                    GlassSheetHost(if (desktopQueueOpen) playerState.value else null) { queueState ->
                                        PlayerQueueSheet(
                                            state = queueState,
                                            onDismiss = { desktopQueueOpen = false },
                                            onSongClick = model::playQueueIndex,
                                            onSongMore = model::openSongActions,
                                        )
                                    }
                                }
                            } else if (isWide) {
                                Row(Modifier.fillMaxSize()) {
                                    ClientNavigationRail(
                                        selectedTab = navigation.tab,
                                        onSelect = model::selectTab,
                                    )
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                    ) {
                                        val miniPlayer by model.miniPlayer.collectAsStateWithLifecycle()
                                        val hasSong = miniPlayer.song != null
                                        val bottomPadding = if (hasSong) 92.dp else (WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp)

                                        CompositionLocalProvider(
                                            LocalBottomChromePadding provides bottomPadding,
                                        ) {
                                            ScreenNavigationHost(
                                                navigation = navigation,
                                                backEnabled = !playerVisible,
                                                onBack = { model.back() },
                                                modifier = if (pageBackdrop != null) Modifier.layerBackdrop(pageBackdrop) else Modifier,
                                                content = routedContent,
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .align(Alignment.BottomCenter)
                                                .onSizeChanged { wideChromeHeight = with(density) { it.height.toDp() } }
                                                .windowInsetsPadding(WindowInsets.navigationBars)
                                                .then(if (hasSong) Modifier.padding(horizontal = 24.dp, vertical = 12.dp) else Modifier),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (hasSong) {
                                                MiniPlayer(
                                                    state = miniPlayer,
                                                    modifier = Modifier
                                                        .widthIn(max = 760.dp)
                                                        .fillMaxWidth()
                                                        .then(
                                                            Modifier.onGloballyPositioned {
                                                                playerSheet.miniBounds = it.boundsInRoot()
                                                            },
                                                        ),
                                                    onExpand = model::openPlayer,
                                                    onTogglePlay = model::togglePlayback,
                                                    onNext = model::next,
                                                    onPrevious = model::previous,
                                                    sheetDrag = playerSheet,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Scaffold(
                                    containerColor = Color.Transparent,
                                    contentWindowInsets = WindowInsets(0, 0, 0, 0),

                                    bottomBar = {
                                        val miniPlayer by model.miniPlayer.collectAsStateWithLifecycle()
                                        BottomChrome(
                                            miniPlayer = miniPlayer,
                                            showNavigationBar = navigation.isTabRoot,
                                            selectedTab = navigation.tab,
                                            onSelectTab = model::selectTab,
                                            onExpandPlayer = model::openPlayer,
                                            onTogglePlay = model::togglePlayback,
                                            onNext = model::next,
                                            onPrevious = model::previous,
                                            sheetDrag = playerSheet,
                                        )
                                    },
                                ) { innerPadding ->
                                    // Screens draw edge-to-edge behind the floating chrome; scroll containers read
                                    // the chrome height from LocalBottomChromePadding for their content padding.
                                    compactChromeHeight = innerPadding.calculateBottomPadding()
                                    CompositionLocalProvider(
                                        LocalBottomChromePadding provides innerPadding.calculateBottomPadding(),
                                    ) {
                                        ScreenNavigationHost(
                                            navigation = navigation,
                                            backEnabled = !playerVisible,
                                            onBack = { model.back() },
                                            modifier = if (pageBackdrop != null) Modifier.layerBackdrop(pageBackdrop) else Modifier,
                                            content = routedContent,
                                        )
                                    }
                                }
                            }
                        },
                    player = {
                        val player by model.player.collectAsStateWithLifecycle()
                        PlayerScreen(
                            state = player,
                            isActive = player.visible,
                            onCollapse = model::collapsePlayer,
                            onTogglePlay = model::togglePlayback,
                            onNext = model::next,
                            onPrevious = model::previous,
                            onSeek = model::seek,
                            onToggleLike = model::toggleLikeCurrent,
                            onToggleShuffle = model::toggleShuffle,
                            onCycleRepeat = model::cycleRepeatMode,
                            onCyclePlaybackMode = model::cyclePlaybackMode,
                            onQueueSongClick = model::playQueueIndex,
                            onOpenMore = model::openPlayerMore,
                            onSongMore = model::openSongActions,
                            sheetDrag = playerSheet,
                            artworkColorEngine = library.colorEngine,
                            artworkDynamicVariant = library.dynamicVariant,
                        )
                    },
                )
                LoginSheet(
                    state = library.login,
                    onClose = model::closeLogin,
                    onRefresh = model::refreshLoginQr,
                    onModeChange = model::selectLoginMode,
                    onSendCode = model::sendLoginCode,
                    onSubmitPhone = model::submitPhoneLogin,
                )
                val safeBottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
                val snackbarBottom = when {
                    desktopUi -> maxOf(safeBottom, DesktopPlayerBarHeight)
                    isWide -> maxOf(safeBottom, wideChromeHeight)
                    else -> maxOf(safeBottom, compactChromeHeight)
                }
                NocturnSnackbarHost(
                    messages = model.messages,
                    modifier = Modifier
                        .align(if (playerVisible) Alignment.TopCenter else Alignment.BottomCenter)
                        .then(
                            if (playerVisible) {
                                // Leave the player header and the bottom playback controls reachable.
                                Modifier
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                                    .padding(top = 64.dp)
                            } else {
                                Modifier.padding(bottom = snackbarBottom)
                            },
                        )
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                )
                val showFreeListenDialog by model.showFreeListenDialog.collectAsStateWithLifecycle()
                val freeListenRights by model.freeListenRights.collectAsStateWithLifecycle()
                val isFreeListenLoading by model.isFreeListenLoading.collectAsStateWithLifecycle()
                val autoClaimFreeListen by model.autoClaimFreeListen.collectAsStateWithLifecycle()
                FreeListenDialog(
                    visible = showFreeListenDialog,
                    rights = freeListenRights,
                    isLoading = isFreeListenLoading,
                    autoClaim = autoClaimFreeListen,
                    onAutoClaimChange = model::setAutoClaimFreeListen,
                    onClaim = model::claimFreeListen,
                    onDismiss = model::closeFreeListenDialog,
                )

                // Sheets are hosted once by the shell: any track row and the now-playing menu share
                // the same song action surface, so they can never stack or drift apart.
                val songActionsState by model.songActions.collectAsStateWithLifecycle()
                val playlistPickerState by model.playlistPicker.collectAsStateWithLifecycle()
                val showPlayerMore by model.showPlayerMore.collectAsStateWithLifecycle()
                val playerMoreMessage by model.playerMoreMessage.collectAsStateWithLifecycle()
                val roamingNow by model.roaming.collectAsStateWithLifecycle()
                val openArtistFromSheet: (Long) -> Unit = { artistId ->
                    model.closeSongActions()
                    model.closePlayerMore()
                    model.collapsePlayer()
                    model.openArtist(artistId)
                }
                val openAlbumFromSheet: (Long) -> Unit = { albumId ->
                    model.closeSongActions()
                    model.closePlayerMore()
                    model.collapsePlayer()
                    model.openAlbum(albumId)
                }
                GlassSheetHost(songActionsState.takeIf { it.visible }) { actions ->
                    SongActionsSheet(
                        state = actions,
                        onDismiss = model::closeSongActions,
                        onToggleLike = model::toggleLike,
                        onRetryPlaylists = model::retrySongActionPlaylists,
                        onAddToPlaylist = model::addSongToPlaylist,
                        onDownload = model::downloadSong,
                        onCancelDownload = { song -> model.cancelDownload(song.id) },
                        onRemoveDownload = { song -> model.removeDownload(song.id) },
                        onOpenArtist = openArtistFromSheet,
                        onOpenAlbum = openAlbumFromSheet,
                        onLoginRequested = model::requestLoginFromSheet,
                        onRemoveFromPlaylist = { song, playlistId ->
                            model.removeSongFromPlaylist(playlistId, song)
                        },
                    )
                }
                GlassSheetHost(playlistPickerState.takeIf { it.visible }) { picker ->
                    PlaylistBatchPickerSheet(
                        state = picker,
                        onDismiss = model::dismissPlaylistPicker,
                        onRetry = model::retryPlaylistPicker,
                        onPick = model::selectPlaylistForBatchAdd,
                    )
                }
                GlassSheetHost(if (showPlayerMore) playerState.value.takeIf { it.song != null } else null) { player ->
                    PlayerMoreSheet(
                        state = player,
                        songActions = songActionsState,
                        message = playerMoreMessage,
                        onDismiss = model::closePlayerMore,
                        onSetQuality = model::setPlaybackQuality,
                        onSetSpeed = model::setPlaybackSpeed,
                        onStartSleepTimer = model::startSleepTimer,
                        onStartSleepTimerEndOfTrack = model::startSleepTimerEndOfTrack,
                        onCancelSleepTimer = model::cancelSleepTimer,
                        onToggleLike = model::toggleLike,
                        onRetryPlaylists = model::retrySongActionPlaylists,
                        onAddToPlaylist = model::addSongToPlaylist,
                        onDownload = model::downloadSong,
                        onCancelDownload = { song -> model.cancelDownload(song.id) },
                        onRemoveDownload = { song -> model.removeDownload(song.id) },
                        onOpenArtist = openArtistFromSheet,
                        onOpenAlbum = openAlbumFromSheet,
                        onLoginRequested = model::requestLoginFromSheet,
                        roamingActive = roamingNow.active && player.song?.id in roamingNow.songs.map { it.id },
                        roamingBusy = roamingNow.trashSongId == player.song?.id,
                        onRemoveFromRoaming = {
                            model.trashCurrentRoamingSong()
                            model.closePlayerMore()
                        },
                    )
                }
            }
        }
    }
}
}

// ---------------------------------------------------------------------------------------------
// Bottom chrome
// ---------------------------------------------------------------------------------------------

/**
 * Floating mini player capsule above the navigation bar. The mini player uses its own miuix
 * glass capsule to float over the underlying page content without any backing blur strip.
 * The navigation bar below retains its frosted glass chrome. When the navigation bar hides
 * (detail routes) a spacer of the system navigation inset grows in its place so the mini player
 * stays clear of the gesture handle.
 */
@Composable
internal fun BottomChrome(
    miniPlayer: MiniPlayerUiState,
    showNavigationBar: Boolean,
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onExpandPlayer: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    sheetDrag: PlayerSheetState? = null,
) {
    val sizeSpec = spring<androidx.compose.ui.unit.IntSize>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
    val hasSong = miniPlayer.song != null
    Column(
        Modifier.fillMaxWidth(),
    ) {
        AnimatedVisibility(
            visible = hasSong,
            enter = expandVertically(sizeSpec, expandFrom = Alignment.Top) +
                slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 2 } +
                fadeIn(),
            exit = shrinkVertically(sizeSpec, shrinkTowards = Alignment.Top) + fadeOut(),
        ) {
            MiniPlayer(
                state = miniPlayer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .onGloballyPositioned { sheetDrag?.miniBounds = it.boundsInRoot() },
                onExpand = onExpandPlayer,
                onTogglePlay = onTogglePlay,
                onNext = onNext,
                onPrevious = onPrevious,
                sheetDrag = sheetDrag,
            )
        }
        AnimatedVisibility(
            visible = showNavigationBar,
            enter = expandVertically(sizeSpec, expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(sizeSpec, shrinkTowards = Alignment.Top) + fadeOut(),
        ) {
            ClientNavigationBar(selectedTab = selectedTab, onSelect = onSelectTab)
        }
        // Mirrors the navigation bar with the same spring so the mini player glides down to the
        // gesture area instead of jumping when the bar collapses.
        AnimatedVisibility(
            visible = !showNavigationBar,
            enter = expandVertically(sizeSpec, expandFrom = Alignment.Top),
            exit = shrinkVertically(sizeSpec, shrinkTowards = Alignment.Top),
        ) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsBottomHeight(WindowInsets.navigationBars),
            )
        }
    }
}

@Composable
private fun ScreenContent(
    screen: Screen,
    model: NocturnViewModel,
) {
    when (screen) {
        Screen.Home -> HomeRoute(model)
        Screen.Search -> SearchRoute(model)
        Screen.Library -> LibraryRoute(model)
        is Screen.Playlist -> PlaylistRoute(screen.id, model)
        is Screen.Album -> AlbumRoute(screen.id, model)
        is Screen.Artist -> ArtistRoute(screen.id, model)
        Screen.RecentSongs -> RecentSongsRoute(model)
        Screen.LikedSongs -> LikedSongsRoute(model)
        Screen.DailySongs -> DailySongsRoute(model)
        Screen.Roaming -> RoamingRoute(model)
        Screen.Downloads -> DownloadsRoute(model)
        Screen.Settings -> SettingsRoute(model)
        Screen.SettingsPlayback -> SettingsPlaybackRoute(model)
        Screen.SettingsAppearance -> SettingsAppearanceRoute(model)
        Screen.SettingsGeneral -> SettingsGeneralRoute(model)
        Screen.SettingsStorage -> SettingsStorageRoute(model)
        Screen.SettingsAbout -> SettingsAboutRoute(model)
        Screen.SettingsDebug -> SettingsDebugRoute(model)
    }
}

@Composable
private fun HomeRoute(model: NocturnViewModel) {
    val home by model.home.collectAsStateWithLifecycle()
    val reselectFlow = remember(model) {
        model.tabReselectEvents.filter { it == AppTab.Home }.map { }
    }
    HomeScreen(
        state = home,
        onRefresh = model::refreshHome,
        onPlaylistClick = rememberResumedNavigation(model::openPlaylist),
        onChartClick = rememberResumedNavigation { toplist -> model.openPlaylist(toplist.id) },
        onSongClick = { song, songs ->
            model.playSongs(songs, songs.indexOf(song).coerceAtLeast(0))
        },
        onSongMore = model::openSongActions,
        onOpenDaily = dropUnlessResumed { model.openDailySongs() },
        onPlayAllDaily = { model.playAll(home.dailySongs) },
        onPlayPlaylist = { model.playPlaylist(it) },
        onRoamingClick = model::openRoaming,
        onPlayRoaming = model::playRoaming,
        onSearchClick = dropUnlessResumed {
            model.selectTab(AppTab.Search)
            model.expandSearch()
        },
        onAccountClick = dropUnlessResumed { model.selectTab(AppTab.Library) },
        onFreeListenClick = model::openFreeListenDialog,
        reselectFlow = reselectFlow,
    )
}

@Composable
private fun RoamingRoute(model: NocturnViewModel) {
    val roaming by model.roaming.collectAsStateWithLifecycle()
    val player by model.player.collectAsStateWithLifecycle()
    RoamingScreen(
        state = roaming,
        player = player,
        onBack = { model.back() },
        onStart = model::startRoaming,
        onMode = model::selectRoamingMode,
        onScene = model::selectRoamingScene,
        onTogglePlayback = model::togglePlayback,
        onPrevious = model::previous,
        onNext = model::next,
        onContinue = model::continueRoaming,
        onTrashCurrent = model::trashCurrentRoamingSong,
        onQueueClick = model::playQueueIndex,
    )
}

@Composable
private fun SearchRoute(model: NocturnViewModel) {
    val search by model.search.collectAsStateWithLifecycle()
    SearchScreen(
        state = search,
        onQueryChange = model::updateSearchQuery,
        onSearch = { keyword -> model.submitSearch(keyword) },
        onSuggestionClick = { keyword -> model.submitSearch(keyword) },
        onHotClick = { keyword -> model.submitSearch(keyword) },
        onClearHistory = model::clearSearchHistory,
        onRemoveHistory = model::removeSearchHistory,
        onRefresh = model::refreshSearchLanding,
        onTabChange = model::selectSearchTab,
        onLoadMore = model::loadMoreSearch,
        onSongClick = { song, songs ->
            model.playSongs(songs, songs.indexOf(song).coerceAtLeast(0))
        },
        onSongMore = model::openSongActions,
        onPlaylistClick = rememberResumedNavigation(model::openPlaylist),
        onAlbumClick = rememberResumedNavigation(model::openAlbum),
        onArtistClick = rememberResumedNavigation(model::openArtist),
        onOpenDailySongs = dropUnlessResumed { model.openDailySongs() },
        onOpenLikedSongs = dropUnlessResumed { model.openLikedSongs() },
        onOpenRecentSongs = dropUnlessResumed { model.openRecentSongs() },
        onOpenRoaming = dropUnlessResumed { model.openRoaming() },
        onBack = { model.onSearchBack() },
        onRetry = model::retrySearch,
        onExpand = model::expandSearch,
        onCollapse = model::collapseSearch,
    )
}

@Composable
private fun LibraryRoute(model: NocturnViewModel) {
    val library by model.library.collectAsStateWithLifecycle()
    val downloads by model.downloads.collectAsStateWithLifecycle()
    val reselectFlow = remember(model) {
        model.tabReselectEvents.filter { it == AppTab.Library }.map { }
    }
    LibraryScreen(
        state = library,
        onLoginClick = model::startLogin,
        onLogout = model::logout,
        onLikedSongsClick = dropUnlessResumed {
            val favorite = library.playlists.firstOrNull {
                it.specialType == 5 || it.name == "我喜欢的音乐" || it.name.endsWith("喜欢的音乐") || it.name.contains("喜欢")
            }
            if (favorite != null) {
                model.openPlaylist(favorite.id)
            } else {
                model.openLikedSongs()
            }
        },
        onPlaylistClick = rememberResumedNavigation(model::openPlaylist),
        onHeartbeatClick = model::startHeartbeatMode,
        onRecentSongsClick = dropUnlessResumed { model.openRecentSongs() },
        onDownloadsClick = dropUnlessResumed { model.openDownloads() },
        downloadCount = downloads.count { it.isPlayable },
        onSettingsClick = dropUnlessResumed { model.openSettings() },
        onRetry = model::refreshLibrary,
        onCreatePlaylistClick = model::openCreatePlaylistDialog,
        onDismissCreatePlaylist = model::dismissCreatePlaylistDialog,
        onCreatePlaylist = model::createPlaylist,
        reselectFlow = reselectFlow,
    )
}

@Composable
private fun SettingsRoute(model: NocturnViewModel) {
    val settingsState by model.settingsUi.collectAsStateWithLifecycle()
    SettingsScreen(
        state = settingsState,
        onBack = { model.back() },
        onNavigatePlayback = dropUnlessResumed { model.openSettingsPlayback() },
        onNavigateAppearance = dropUnlessResumed { model.openSettingsAppearance() },
        onNavigateGeneral = dropUnlessResumed { model.openSettingsGeneral() },
        onNavigateStorage = dropUnlessResumed { model.openSettingsStorage() },
        onNavigateAbout = dropUnlessResumed { model.openSettingsAbout() },
        onNavigateDebug = dropUnlessResumed { model.openSettingsDebug() },
    )
}

@Composable
private fun SettingsPlaybackRoute(model: NocturnViewModel) {
    val settingsState by model.settingsUi.collectAsStateWithLifecycle()
    SettingsPlaybackScreen(
        state = settingsState,
        onBack = { model.back() },
        onQualityOrderChange = model::setQualityOrder,
        onDecoderPreferenceChange = model::setDecoderPreference,
        onDecoderFallbackChange = model::setDecoderFallback,
        onVolumeBalanceChange = model::setVolumeBalanceEnabled,
        onImmerseTypeChange = model::setImmerseType,
        onUnblockEnabledChange = model::setUnblockEnabled,
        onScrobbleEnabledChange = model::setScrobbleEnabled,
        onRelayPlayStateEnabledChange = model::setRelayPlayStateEnabled,
    )
}

@Composable
private fun SettingsAppearanceRoute(model: NocturnViewModel) {
    val settingsState by model.settingsUi.collectAsStateWithLifecycle()
    SettingsAppearanceScreen(
        state = settingsState,
        onBack = { model.back() },
        onThemeModeChange = model::setThemeMode,
        onColorSchemeChange = model::setColorScheme,
        onColorEngineChange = model::setColorEngine,
        onDynamicVariantChange = model::setDynamicVariant,
        onResetColorScheme = model::resetColorScheme,
        onDynamicColorChange = model::setDynamicColor,
    )
}

@Composable
private fun SettingsGeneralRoute(model: NocturnViewModel) {
    val settingsState by model.settingsUi.collectAsStateWithLifecycle()
    SettingsGeneralScreen(
        state = settingsState,
        onBack = { model.back() },
        onHapticsChange = model::setHapticsEnabled,
        onLyriconChange = model::setLyriconEnabled,
        onQqLyricFallbackChange = model::setQqLyricFallbackEnabled,
    )
}

@Composable
private fun SettingsStorageRoute(model: NocturnViewModel) {
    val settingsState by model.settingsUi.collectAsStateWithLifecycle()
    SettingsStorageScreen(
        state = settingsState,
        onBack = { model.back() },
        onClearSearchHistory = model::clearSearchHistory,
        onClearCache = model::clearCache,
    )
}

@Composable
private fun SettingsDebugRoute(model: NocturnViewModel) {
    SettingsDebugScreen(
        onBack = { model.back() },
    )
}

@Composable
private fun SettingsAboutRoute(model: NocturnViewModel) {
    val settingsState by model.settingsUi.collectAsStateWithLifecycle()
    SettingsAboutScreen(
        state = settingsState,
        onBack = { model.back() },
        onLogoTap = model::onAboutLogoTap,
    )
}

// Each stack entry renders the state stored under its own id, so a page revealed by back (or
// previewed under a predictive back gesture) shows itself, not the last page loaded. Each route
// observes only its own entry of the map, so loading another page does not recompose it.

@Composable
private fun PlaylistRoute(id: Long, model: NocturnViewModel) {
    val all = model.playlists.collectAsStateWithLifecycle()
    val entry by remember(id) { derivedStateOf { all.value[id] } }
    // The expanded player owns back; the page must not swallow that gesture to close its search.
    val playerState = model.player.collectAsStateWithLifecycle()
    val playerVisible by remember { derivedStateOf { playerState.value.visible } }
    val playlistState = rememberLastNonNull(entry) ?: PlaylistUiState(playlistId = id, loading = true)
    // Full-playlist playback pages through the API in default order; client-side sorted or
    // filtered lists play the exact order on screen.
    val isDefaultOrder: (List<Song>) -> Boolean = { list ->
        val base = playlistState.songs
        base.isNotEmpty() && list.size >= base.size &&
            list.take(base.size).map { it.id } == base.map { it.id }
    }
    PlaylistScreen(
        state = playlistState,
        onBack = { model.back() },
        onPlayAll = { songs ->
            if (isDefaultOrder(songs)) model.playPlaylist(id) else model.playAll(songs)
        },
        onSongClick = { song, list ->
            if (isDefaultOrder(list)) {
                model.playPlaylist(id, song.id)
            } else {
                model.playSongs(list, list.indexOfFirst { it.id == song.id }.coerceAtLeast(0))
            }
        },
        onSongMore = { song -> model.openSongActionsFromPlaylist(song, id) },
        onLoadMore = { model.loadMorePlaylist(id) },
        onRetry = { model.loadPlaylist(id) },
        onRefresh = { model.refreshPlaylist(id) },
        onShufflePlay = { model.playPlaylistShuffle(id) },
        onNotify = model::notifyUser,
        onSubscribeToggle = { model.togglePlaylistSubscription(id) },
        onOpenPlaylistEditor = { model.openPlaylistEditor(id) },
        onDeletePlaylist = { model.deletePlaylist(id) },
        onClosePlaylistEditor = { model.closePlaylistEditor(id) },
        onSavePlaylistEdit = { name, description, tags ->
            model.savePlaylistEdit(id, name, description, tags)
        },
        onSelectionModeChange = { enabled -> model.setPlaylistSelectionMode(id, enabled) },
        onToggleSongSelection = { songId -> model.togglePlaylistSongSelection(id, songId) },
        onSelectAllSongs = { selected -> model.setAllPlaylistSongsSelected(id, selected) },
        onRemoveSelectedSongs = { songIds ->
            model.removeSongsFromPlaylist(id, songIds, fromSelection = true)
        },
        onBatchAddToPlaylist = { songIds -> model.openBatchAddToPlaylist(id, songIds) },
        onEnterReorder = { model.enterPlaylistReorder(id) },
        onMoveSong = { songId, delta -> model.movePlaylistSong(id, songId, delta) },
        onSavePlaylistOrder = { model.savePlaylistOrder(id) },
        onCancelPlaylistReorder = { model.cancelPlaylistReorder(id) },
        onDismissPlaylistError = { model.dismissPlaylistError(id) },
        searchBackEnabled = !playerVisible,
        onHeartbeatMode = {
            val detail = entry?.detail
            if (detail != null) {
                val summary = dev.nocturn.app.data.model.PlaylistSummary(
                    id = detail.id,
                    name = detail.name,
                    coverUrl = detail.coverUrl,
                    trackCount = detail.trackCount,
                    playCount = detail.playCount,
                    specialType = if (detail.name.contains("喜欢")) 5 else 0,
                )
                model.startHeartbeatMode(summary)
            }
        },
    )
}

@Composable
private fun AlbumRoute(id: Long, model: NocturnViewModel) {
    val all = model.albums.collectAsStateWithLifecycle()
    val entry by remember(id) { derivedStateOf { all.value[id] } }
    AlbumScreen(
        state = rememberLastNonNull(entry) ?: AlbumUiState(albumId = id, loading = true),
        onBack = { model.back() },
        onPlayAll = model::playAll,
        onSongClick = { song, songs ->
            model.playSongs(songs, songs.indexOf(song).coerceAtLeast(0))
        },
        onSongMore = model::openSongActions,
        onArtistClick = rememberResumedNavigation(model::openArtist),
    )
}

@Composable
private fun ArtistRoute(id: Long, model: NocturnViewModel) {
    val all = model.artists.collectAsStateWithLifecycle()
    val entry by remember(id) { derivedStateOf { all.value[id] } }
    ArtistScreen(
        state = rememberLastNonNull(entry) ?: ArtistUiState(artistId = id, loading = true),
        onBack = { model.back() },
        onSongClick = { song, songs ->
            model.playSongs(songs, songs.indexOf(song).coerceAtLeast(0))
        },
        onSongMore = model::openSongActions,
        onAlbumClick = rememberResumedNavigation(model::openAlbum),
        onPlayAll = model::playAll,
    )
}

@Composable
private fun RecentSongsRoute(model: NocturnViewModel) {
    val library by model.library.collectAsStateWithLifecycle()
    RecentSongsScreen(
        state = library,
        onBack = { model.back() },
        onPlayAll = { model.playAll(library.recentSongs) },
        onSongClick = { song, songs ->
            model.playSongs(songs, songs.indexOf(song).coerceAtLeast(0))
        },
        onSongMore = model::openSongActions,
    )
}

@Composable
private fun LikedSongsRoute(model: NocturnViewModel) {
    val likedSongs by model.likedSongs.collectAsStateWithLifecycle()
    LikedSongsScreen(
        state = likedSongs,
        onBack = { model.back() },
        onPlayAll = { model.playAll(likedSongs.songs) },
        onSongClick = { song, songs ->
            model.playSongs(songs, songs.indexOf(song).coerceAtLeast(0))
        },
        onSongMore = model::openSongActions,
    )
}

@Composable
private fun DailySongsRoute(model: NocturnViewModel) {
    val home by model.home.collectAsStateWithLifecycle()
    DailySongsScreen(
        state = home,
        onBack = { model.back() },
        onPlayAll = { model.playAll(home.dailySongs) },
        onSongClick = { song, songs ->
            model.playSongs(songs, songs.indexOf(song).coerceAtLeast(0))
        },
        onSongMore = model::openSongActions,
    )
}

/** Offline downloads: completed tracks play from disk, active rows can be cancelled. */
@Composable
private fun DownloadsRoute(model: NocturnViewModel) {
    val entries by model.downloads.collectAsStateWithLifecycle()
    val storage by model.downloadStorage.collectAsStateWithLifecycle()
    val player by model.player.collectAsStateWithLifecycle()
    val completedSongs = remember(entries) { entries.filter { it.isPlayable }.map { entry -> entry.song } }
    val locationPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) model.setDownloadLocation(treeUri)
    }
    DownloadsScreen(
        entries = entries,
        storage = storage,
        nowPlayingSongId = player.song?.id,
        onBack = { model.back() },
        onPlayAll = { model.playDownloadedSongs(completedSongs) },
        onSongClick = { song -> model.playDownloadedSongs(completedSongs, song.id) },
        onDeleteClick = { song -> model.removeDownload(song.id) },
        onCancelClick = { song -> model.cancelDownload(song.id) },
        onRetryClick = { song -> model.downloadSong(song) },
        onChooseLocation = { locationPicker.launch(null) },
        onResetLocation = { model.resetDownloadLocation() },
    )
}

/**
 * Returns [value], or the last non-null value seen at this call site once it turns null. A detail
 * page whose state was pruned while it is still animating out keeps showing its content.
 */
@Composable
private fun <T : Any> rememberLastNonNull(value: T?): T? {
    val holder = remember { LastValue<T>() }
    if (value != null) holder.value = value
    return holder.value
}

private class LastValue<T : Any> {
    var value: T? = null
}

@Composable
private fun ClientNavigationBar(
    selectedTab: AppTab,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val backdrop = LocalShellBackdrop.current
    val material = GlassMaterials.chrome()
    val dividerColor = glassHairlineColor()
    ShortNavigationBar(
        modifier = modifier.glass(backdrop, RectangleShape, material).drawWithContent {
            drawContent()
            drawLine(dividerColor, Offset(0f, 0.5f), Offset(size.width, 0.5f), strokeWidth = 1f)
        },
        containerColor = Color.Transparent,
    ) {
        ShortNavigationBarItem(
            selected = selectedTab == AppTab.Home,
            onClick = {
                haptics.step()
                onSelect(AppTab.Home)
            },
            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
            label = { Text("首页") },
        )
        ShortNavigationBarItem(
            selected = selectedTab == AppTab.Search,
            onClick = {
                haptics.step()
                onSelect(AppTab.Search)
            },
            icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            label = { Text("搜索") },
        )
        ShortNavigationBarItem(
            selected = selectedTab == AppTab.Library,
            onClick = {
                haptics.step()
                onSelect(AppTab.Library)
            },
            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
            label = { Text("我的") },
        )
    }
}

@Composable
internal fun ClientNavigationRail(
    selectedTab: AppTab,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    NavigationRail(
        modifier = modifier
            .fillMaxHeight()
            .testTag("client-navigation-rail"),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        header = {
            NocturnBrandIcon(Modifier.padding(top = 16.dp, bottom = 12.dp))
        },
    ) {
        Spacer(Modifier.height(12.dp))
        NavigationRailItem(
            selected = selectedTab == AppTab.Home,
            onClick = {
                haptics.step()
                onSelect(AppTab.Home)
            },
            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
            label = { Text("首页") },
            modifier = Modifier.testTag("nav-rail-home"),
        )
        Spacer(Modifier.height(6.dp))
        NavigationRailItem(
            selected = selectedTab == AppTab.Search,
            onClick = {
                haptics.step()
                onSelect(AppTab.Search)
            },
            icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            label = { Text("搜索") },
            modifier = Modifier.testTag("nav-rail-search"),
        )
        Spacer(Modifier.height(6.dp))
        NavigationRailItem(
            selected = selectedTab == AppTab.Library,
            onClick = {
                haptics.step()
                onSelect(AppTab.Library)
            },
            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
            label = { Text("我的") },
            modifier = Modifier.testTag("nav-rail-library"),
        )
    }
}
