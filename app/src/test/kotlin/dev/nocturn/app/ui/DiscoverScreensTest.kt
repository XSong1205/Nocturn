package dev.nocturn.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import dev.nocturn.app.data.model.FreeListenRights
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.FreeListenDialog
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.home.DailySongsScreen
import dev.nocturn.app.ui.screens.home.HomeScreen
import dev.nocturn.app.ui.screens.playlist.AlbumScreen
import dev.nocturn.app.ui.screens.playlist.ArtistScreen
import dev.nocturn.app.ui.screens.playlist.PlaylistScreen
import dev.nocturn.app.ui.state.HomeUiState
import dev.nocturn.app.ui.state.PlaylistUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.util.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric 渲染测试：只使用 [PreviewData] 的离线状态，不发网络请求。
 * 覆盖发现页/歌单详情/专辑/歌手的关键渲染与回调接线。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
class DiscoverScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setScreen(content: @Composable () -> Unit) {
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                content()
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Home
    // -----------------------------------------------------------------------------------------

    @Test
    fun homeRendersGreetingHeroCardsAndRecommendations() {
        setScreen { HomeScreen(state = PreviewData.homeState) }

        compose.onNodeWithTag("home-greeting").assertExists()
        compose.onNodeWithText("晚上好").assertExists()
        // Top banner retains daily, radar, and roaming hero cards.
        compose.onNodeWithTag("home-hero-daily").assertExists()
        compose.onNodeWithTag("home-hero-radar").assertExists()
        compose.onNodeWithTag("home-hero-roaming").assertExists()

        // Charts are rendered in their own dedicated section further down.
        compose.onNodeWithTag("home-feed").performScrollToNode(hasTestTag("home-charts-row"))
        compose.onNodeWithTag("home-hero-chart-${PreviewData.charts.first().id}").assertExists()

        // The editorial banner row was removed: the feed ends with the recommended playlists.
        compose.onNodeWithTag("home-feed").performScrollToNode(hasTestTag("home-playlists"))
        compose.onNodeWithTag("home-banner").assertDoesNotExist()
        compose.onNodeWithText("编辑精选").assertDoesNotExist()
    }

    @Test
    fun homeFreeListenButtonIsHiddenByDefaultEvenForNonVip() {
        setScreen {
            HomeScreen(
                state = PreviewData.homeState.copy(isVip = false, freeListenEntryUnlocked = false),
            )
        }
        compose.onNodeWithTag("home-greeting").assertExists()
        compose.onNodeWithTag("home-free-listen").assertDoesNotExist()
        compose.onNodeWithText("免费听").assertDoesNotExist()
    }

    @Test
    fun homeFreeListenButtonShowsAfterRevealForNonVip() {
        var clicked = false
        setScreen {
            HomeScreen(
                state = PreviewData.homeState.copy(isVip = false, freeListenEntryUnlocked = true),
                onFreeListenClick = { clicked = true },
            )
        }
        compose.onNodeWithTag("home-free-listen").assertExists().performClick()
        assertTrue(clicked)
    }

    @Test
    fun homeFreeListenButtonStaysHiddenForVipEvenAfterReveal() {
        setScreen {
            HomeScreen(
                state = PreviewData.homeState.copy(isVip = true, freeListenEntryUnlocked = true),
            )
        }
        compose.onNodeWithTag("home-greeting").assertExists()
        compose.onNodeWithTag("home-free-listen").assertDoesNotExist()
    }

    @Test
    fun freeListenDialogInteractionsWork() {
        var claimed = false
        var autoClaimChecked = false
        var dismissed = false

        setScreen {
            FreeListenDialog(
                visible = true,
                rights = FreeListenRights(
                    remainingMs = 1800000L,
                    title = "免费听时长剩余",
                    vipInfoContent = "已解锁今日时长",
                    actionTitle = "领取30分钟",
                ),
                isLoading = false,
                autoClaim = false,
                onAutoClaimChange = { autoClaimChecked = it },
                onClaim = { claimed = true },
                onDismiss = { dismissed = true },
            )
        }

        compose.onNodeWithTag("free-listen-dialog").assertExists()
        compose.onNodeWithTag("free-listen-claim-button").performClick()
        assertTrue(claimed)

        compose.onNodeWithTag("free-listen-autoclaim-checkbox").performClick()
        assertTrue(autoClaimChecked)

        compose.onNodeWithTag("free-listen-dismiss-button").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun homeDoesNotListDailySongsInline() {
        setScreen { HomeScreen(state = PreviewData.homeState) }

        // The full daily list lives on its own page; the feed only links to it.
        compose.onNodeWithTag("home-daily-song-0").assertDoesNotExist()
        compose.onNodeWithTag("daily-song-0").assertDoesNotExist()
        compose.onNodeWithTag("home-feed").performScrollToNode(hasTestTag("home-song-grid"))
        compose.onNodeWithText("根据你喜欢的内容推荐").assertExists()
    }

    @Test
    fun homeDailyCardOpensDailyPageAndPlayGlyphPlaysIt() {
        var opened = 0
        var played = 0
        setScreen {
            HomeScreen(
                state = PreviewData.homeState,
                onOpenDaily = { opened += 1 },
                onPlayAllDaily = { played += 1 },
            )
        }

        compose.onNodeWithTag("home-hero-daily").performClick()
        compose.onNodeWithContentDescription("播放每日推荐").performClick()

        compose.runOnIdle {
            assertEquals(1, opened)
            assertEquals(1, played)
        }
    }

    @Test
    fun homeChartCardOpensThatChart() {
        var clicked: Long? = null
        val chart = PreviewData.charts.first()
        setScreen {
            HomeScreen(
                state = PreviewData.homeState,
                onChartClick = { clicked = it.id },
            )
        }

        compose.onNodeWithTag("home-feed").performScrollToNode(hasTestTag("home-charts-row"))
        compose.onNodeWithTag("home-hero-chart-${chart.id}").performClick()

        compose.runOnIdle { assertEquals(chart.id, clicked) }
    }

    @Test
    fun homeRadarOpensAndPlaysSeparatelyWhileRoamingOnlyOpens() {
        val opened = mutableListOf<Long>()
        val played = mutableListOf<Long>()
        var roamingClicked = false
        setScreen {
            HomeScreen(
                state = PreviewData.homeState,
                onPlaylistClick = { opened += it },
                onPlayPlaylist = { played += it },
                onRoamingClick = { roamingClicked = true },
            )
        }

        val radar = PreviewData.radarPlaylist
        compose.onNodeWithContentDescription("播放${radar.name}").performClick()
        compose.runOnIdle {
            assertEquals(listOf(radar.id), played)
            assertTrue(opened.isEmpty())
        }
        compose.onNodeWithTag("home-hero-radar").performClick()
        compose.onNodeWithTag("home-hero-roaming").performClick()
        compose.onNodeWithContentDescription("播放私人漫游").assertDoesNotExist()

        compose.runOnIdle {
            assertEquals(listOf(radar.id), opened)
            assertEquals(listOf(radar.id), played)
            assertTrue(roamingClicked)
        }
    }

    @Test
    fun homeMissingRadarCanBeRefreshedWhenSignedIn() {
        var refreshCount = 0
        setScreen {
            HomeScreen(
                state = PreviewData.homeState.copy(radarPlaylist = null),
                onRefresh = { refreshCount++ },
            )
        }

        compose.onNodeWithTag("home-hero-radar").performClick()
        compose.runOnIdle { assertEquals(1, refreshCount) }
    }

    @Test
    fun homeRadarWhenAnonymousPromptsLoginAndUsesFallback() {
        var accountClicked = false
        var clickedPlaylist: Long? = null
        setScreen {
            HomeScreen(
                state = PreviewData.homeStateAnonymous.copy(
                    radarPlaylist = PreviewData.radarPlaylist.copy(coverUrl = "https://example.test/radar.jpg"),
                ),
                onAccountClick = { accountClicked = true },
                onPlaylistClick = { clickedPlaylist = it },
            )
        }

        compose.onNodeWithTag("home-hero-radar").assertExists().performClick()

        compose.runOnIdle {
            assertTrue(accountClicked)
            assertNull(clickedPlaylist)
        }
    }

    @Test
    fun homePlaylistCardClickInvokesCallback() {
        var clickedPlaylistId: Long? = null
        val playlist = PreviewData.playlists.first()
        setScreen {
            HomeScreen(
                state = PreviewData.homeState,
                onPlaylistClick = { clickedPlaylistId = it },
            )
        }

        compose.onNodeWithTag("home-feed").performScrollToNode(hasTestTag("home-playlists"))
        compose.onNodeWithText(playlist.name).performClick()

        compose.runOnIdle {
            assertEquals(playlist.id, clickedPlaylistId)
        }
    }

    @Test
    fun homeSongGridPlaysPersonalizedSongsAsTheQueue() {
        var clickedSong: Song? = null
        var queue: List<Song> = emptyList()
        val recommended = PreviewData.personalizedSongs
        setScreen {
            HomeScreen(
                state = PreviewData.homeState,
                onSongClick = { song, songs ->
                    clickedSong = song
                    queue = songs
                },
            )
        }

        compose.onNodeWithTag("home-feed").performScrollToNode(hasTestTag("home-song-grid"))
        compose.onNodeWithText("根据你喜欢的内容推荐").assertExists()
        compose.onNodeWithText("新歌推荐").assertDoesNotExist()
        compose.onNodeWithText("近期新歌").assertDoesNotExist()
        compose.onNodeWithText("热歌速递").assertDoesNotExist()
        compose.onNodeWithTag("song-tile-${recommended.first().id}").performClick()

        compose.runOnIdle {
            assertEquals(recommended.first().id, clickedSong?.id)
            assertEquals(recommended.map { it.id }, queue.map { it.id })
        }
    }

    @Test
    fun restoredGuestPicksKeepTheirPublicHeadingAfterLogin() {
        val guestFeed = PreviewData.homeStateAnonymous.copy(personalizedSongs = PreviewData.personalizedSongs)
        setScreen { HomeScreen(state = guestFeed.copy(isLoggedIn = true)) }

        compose.onNodeWithTag("home-feed").performScrollToNode(hasTestTag("home-song-grid"))
        compose.onNodeWithText("歌曲推荐").assertExists()
        compose.onNodeWithText("根据你喜欢的内容推荐").assertDoesNotExist()
    }

    @Test
    fun homeSongGridFallsBackToChartTracksWithoutPersonalizedSongs() {
        var queue: List<Song> = emptyList()
        val hot = PreviewData.charts.flatMap { it.tracks }.distinctBy { it.id }
        setScreen {
            HomeScreen(
                state = PreviewData.homeStateAnonymous,
                onSongClick = { _, songs -> queue = songs },
            )
        }

        compose.onNodeWithTag("home-feed").performScrollToNode(hasTestTag("home-song-grid"))
        compose.onNodeWithText("热歌速递").assertExists()
        compose.onNodeWithText("根据你喜欢的内容推荐").assertDoesNotExist()
        compose.onNodeWithTag("song-tile-${hot.first().id}").performClick()

        compose.runOnIdle { assertEquals(hot.map { it.id }, queue.map { it.id }) }
    }

    // -----------------------------------------------------------------------------------------
    // Daily recommendations page
    // -----------------------------------------------------------------------------------------

    @Test
    fun dailyPageListsSongsAndPlaysAll() {
        var played = 0
        var clicked: Song? = null
        setScreen {
            DailySongsScreen(
                state = PreviewData.homeState,
                onPlayAll = { played += 1 },
                onSongClick = { song, _ -> clicked = song },
            )
        }

        compose.onNodeWithTag("daily-play-all").performClick()
        compose.onNodeWithTag("daily-list").performScrollToNode(hasTestTag("daily-song-0"))
        compose.onNodeWithTag("daily-song-0").performClick()

        compose.runOnIdle {
            assertEquals(1, played)
            assertEquals(PreviewData.homeState.dailySongs.first().id, clicked?.id)
        }
    }

    @Test
    fun dailyPageRowsExposeOnlyMoreWithoutDuration() {
        val first = PreviewData.homeState.dailySongs.first()
        var moreSong: Song? = null
        setScreen {
            DailySongsScreen(
                state = PreviewData.homeState,
                onSongMore = { moreSong = it },
            )
        }

        compose.onNodeWithTag("daily-list").performScrollToNode(hasTestTag("daily-song-0"))
        // 行内只保留「更多」：爱心与时长都不再出现在歌曲行里。
        compose.onAllNodesWithContentDescription("取消喜欢").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("喜欢").assertCountEquals(0)
        compose.onAllNodesWithText(formatDuration(first.durationMs)).assertCountEquals(0)
        compose.onNodeWithContentDescription("更多 · ${first.name}").performClick()

        compose.runOnIdle {
            assertEquals(first.id, moreSong?.id)
        }
    }

    @Test
    fun dailyPageSignedOutExplainsLogin() {
        setScreen { DailySongsScreen(state = PreviewData.homeStateAnonymous) }

        compose.onNodeWithTag("daily-empty").assertExists()
        compose.onNodeWithTag("daily-back").assertExists()
    }

    @Test
    fun homeLoadingWithoutContentShowsLoadingIndicator() {
        setScreen {
            HomeScreen(
                state = HomeUiState(loading = true, recommendedPlaylists = emptyList()),
            )
        }

        compose.onNodeWithText("正在加载").assertExists()
        compose.onNodeWithText("暂时没有内容").assertDoesNotExist()
    }

    @Test
    fun homeRefreshingWithoutContentKeepsShowingLoadingIndicator() {
        setScreen {
            HomeScreen(
                state = HomeUiState(loading = false, refreshing = true, recommendedPlaylists = emptyList()),
            )
        }

        compose.onNodeWithText("正在加载").assertExists()
        compose.onNodeWithText("暂时没有内容").assertDoesNotExist()
    }

    @Test
    fun homeEmptyWithoutContentAndNotLoadingShowsEmptyState() {
        setScreen {
            HomeScreen(
                state = HomeUiState(loading = false, refreshing = false, recommendedPlaylists = emptyList()),
            )
        }

        compose.onNodeWithText("暂时没有内容").assertExists()
        compose.onNodeWithText("正在加载").assertDoesNotExist()
    }

    @Test
    fun homeErrorKeepsSearchAccountAndRetryAvailable() {
        var refreshCount = 0
        var searchOpened = false
        var accountOpened = false
        setScreen {
            HomeScreen(
                state = HomeUiState(loading = false, error = "网络似乎开小差了"),
                onRefresh = { refreshCount += 1 },
                onSearchClick = { searchOpened = true },
                onAccountClick = { accountOpened = true },
            )
        }

        compose.onNodeWithText("加载失败").assertExists()
        compose.onNodeWithText("网络似乎开小差了").assertExists()
        compose.onNodeWithTag("home-search").assertIsDisplayed().performClick()
        compose.onNodeWithTag("home-account").assertIsDisplayed().performClick()
        compose.onNodeWithText("重试").performClick()

        compose.runOnIdle {
            assertTrue(searchOpened)
            assertTrue(accountOpened)
            assertEquals(1, refreshCount)
        }
    }

    @Test
    fun homeAnonymousLoginPromptOpensAccount() {
        var accountOpened = false
        setScreen {
            HomeScreen(state = PreviewData.homeStateAnonymous, onAccountClick = { accountOpened = true })
        }

        compose.onNodeWithTag("home-feed").performScrollToNode(hasTestTag("home-login-prompt"))
        compose.onNodeWithText("登录后查看每日推荐").assertExists()
        compose.onNodeWithTag("home-login-prompt").performClick()
        compose.runOnIdle { assertTrue(accountOpened) }
    }

    // -----------------------------------------------------------------------------------------
    // Playlist detail
    // -----------------------------------------------------------------------------------------

    @Test
    fun playlistRendersImmersiveHeaderAndTracks() {
        setScreen { PlaylistScreen(state = PreviewData.playlistState) }

        compose.onNodeWithTag("playlist-header").assertExists()
        compose.onNodeWithText(PreviewData.playlistsDetail.name).assertExists()
        compose.onNodeWithText("Nocturn 编辑部").assertExists()

        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-0"))
        compose.onNodeWithTag("playlist-song-0").assertExists()
        compose.onNodeWithText(PreviewData.songs.first().name).assertExists()
    }

    @Test
    fun playlistMarksVipTracksWithAccessibleBadge() {
        setScreen { PlaylistScreen(state = PreviewData.playlistState) }

        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-1"))
        compose.onNodeWithContentDescription("VIP 专属").assertExists()
    }

    @Test
    fun playlistPlayAllPassesLoadedSongs() {
        var playedSongs: List<Song>? = null
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState,
                onPlayAll = { playedSongs = it },
            )
        }

        compose.onNodeWithTag("playlist-list").performScrollToNode(hasText("播放全部"))
        compose.onNodeWithText("播放全部").performClick()

        compose.runOnIdle {
            assertEquals(PreviewData.playlistState.songs.map { it.id }, playedSongs?.map { it.id })
        }
    }

    @Test
    fun playlistSubscribeToggleInvokesCallback() {
        var toggleCount = 0
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState,
                onSubscribeToggle = { toggleCount += 1 },
            )
        }

        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-subscribe"))
        compose.onNodeWithTag("playlist-subscribe").performClick()

        compose.runOnIdle {
            assertEquals(1, toggleCount)
        }
    }

    @Test
    fun playlistPrimaryActionsFormM3HierarchyOnOneLine() {
        setScreen { PlaylistScreen(state = PreviewData.playlistState) }

        val playAllNode = compose.onNodeWithTag("playlist-play-all")
            .assertIsDisplayed()
        val playAllButton = playAllNode.fetchSemanticsNode().boundsInRoot
        val heartbeat = compose.onNodeWithTag("playlist-heartbeat").fetchSemanticsNode().boundsInRoot
        val subscribe = compose.onNodeWithTag("playlist-subscribe").fetchSemanticsNode().boundsInRoot
        val group = compose.onNodeWithTag("playlist-actions").fetchSemanticsNode().boundsInRoot
        val density = compose.density.density

        assertTrue(
            "播放全部, 心动模式 and 收藏 share one line",
            kotlin.math.abs(playAllButton.center.y - heartbeat.center.y) <= 4f * density &&
                kotlin.math.abs(subscribe.center.y - heartbeat.center.y) <= 4f * density,
        )
        assertTrue("播放全部 is the dominant primary CTA", playAllButton.width > heartbeat.width)
        assertTrue(
            "touch targets stay >= 48dp",
            playAllButton.height >= 48f * density &&
                heartbeat.height >= 48f * density &&
                subscribe.height >= 48f * density &&
                subscribe.width >= 48f * density,
        )
        assertTrue(
            "all three actions stay inside playlist-actions",
            playAllButton.left >= group.left - 1f && playAllButton.right <= group.right + 1f &&
                subscribe.left >= group.left - 1f && subscribe.right <= group.right + 1f &&
                heartbeat.left >= group.left - 1f && heartbeat.right <= group.right + 1f,
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [36], qualifiers = "w320dp-h600dp-xhdpi")
    fun playlistPinnedActionsStayStillAtThresholdAndFitLabel() {
        setScreen { PlaylistScreen(state = PreviewData.playlistState) }
        val list = compose.onNodeWithTag("playlist-list")
        val actions = compose.onNodeWithTag("playlist-actions")
        val target = 32f * compose.density.density
        val delta = actions.fetchSemanticsNode().boundsInRoot.bottom -
            list.fetchSemanticsNode().boundsInRoot.top - target
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
        compose.waitForIdle()
        assertEquals(target, actions.fetchSemanticsNode().boundsInRoot.bottom -
            list.fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.onNodeWithTag("playlist-pinned-bar").assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("playlist-play-all-pinned")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val label = layouts.single()
        assertEquals("播放全部", label.layoutInput.text.text)
        assertEquals(4, label.getLineEnd(0, visibleEnd = true))
        assertTrue("Label width ${label.getLineRight(0)} exceeds ${label.size.width}", label.getLineRight(0) <= label.size.width)
        assertTrue(!label.isLineEllipsized(0))
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -delta) }
        compose.onNodeWithTag("playlist-pinned-bar").assertDoesNotExist()
    }

    @Test
    fun playlistPlayAllStaysPinnedWhileScrollingDeepIntoTracks() {
        var playAllCalls = 0
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState,
                onPlayAll = { playAllCalls += 1 },
            )
        }

        compose.onNodeWithTag("playlist-pinned-bar").assertDoesNotExist()
        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-9"))
        compose.waitForIdle()

        compose.onNodeWithTag("playlist-pinned-bar").assertIsDisplayed()
        compose.onNodeWithTag("playlist-play-all-pinned").assertIsDisplayed().performClick()
        assertEquals(1, playAllCalls)
    }

    @Test
    fun playlistSortAndShuffleRespectVisibleOrder() {
        var played: List<Long>? = null
        var shuffled = 0
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState,
                onPlayAll = { songs -> played = songs.map { it.id } },
                onShufflePlay = { shuffled += 1 },
            )
        }

        compose.onNodeWithTag("playlist-sort").performClick()
        compose.onNodeWithTag("playlist-sort-Reverse").performClick()
        compose.onNodeWithTag("playlist-song-0").assertExists()

        val lastSongName = PreviewData.songs.last().name
        compose.onNodeWithTag("playlist-song-0").assert(hasText(lastSongName))

        compose.onNodeWithTag("playlist-play-all").performClick()
        compose.runOnIdle {
            assertEquals(PreviewData.songs.asReversed().map { it.id }, played)
        }

        compose.onNodeWithTag("playlist-shuffle").performClick()
        assertEquals(1, shuffled)
    }

    @Test
    fun playlistTagsShownAndSubscribeHiddenWhenCannotSubscribe() {
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState.copy(
                    detail = PreviewData.playlistsDetail.copy(canSubscribe = false),
                ),
            )
        }
        PreviewData.playlistsDetail.tags.forEach { tag ->
            compose.onNodeWithText(tag).assertExists()
        }
        compose.onNodeWithTag("playlist-subscribe").assertDoesNotExist()
    }

    @Test
    fun playlistOverflowMenuCopyAndRefreshWork() {
        var refreshCount = 0
        val notifications = mutableListOf<String>()
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState,
                onRefresh = { refreshCount += 1 },
                onNotify = { notifications.add(it) },
            )
        }

        compose.onNodeWithTag("playlist-more").performClick()
        compose.onNodeWithTag("playlist-menu-copy-link").performClick()
        assertTrue(notifications.contains("已复制歌单链接"))

        compose.onNodeWithTag("playlist-more").performClick()
        compose.onNodeWithTag("playlist-menu-refresh").performClick()
        assertEquals(1, refreshCount)
    }

    @Test
    fun playlistSearchClearButtonMeetsMinimumTouchTarget() {
        setScreen { PlaylistScreen(state = PreviewData.playlistState) }
        compose.onNodeWithTag("playlist-search").performClick()
        compose.onNodeWithTag("playlist-search-field").performTextInput("晴")
        val clear = compose.onNodeWithTag("playlist-search-clear").fetchSemanticsNode().boundsInRoot
        val minPx = 48f * compose.density.density
        assertTrue("clear target >= 48dp, was $clear", clear.width >= minPx - 1f && clear.height >= minPx - 1f)
    }

    @Test
    @Config(qualifiers = "w200dp-h800dp")
    fun playlistActionGroupOverflowsWithoutCrashing() {
        setScreen {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 1.5f)) {
                PlaylistScreen(state = PreviewData.playlistState.copy(preparingPlayback = true))
            }
        }

        compose.onNodeWithTag("playlist-list")
            .performScrollToNode(hasTestTag("playlist-actions"))
        compose.waitForIdle()
        compose.onNodeWithTag("playlist-actions").assertExists()
    }

    @Test
    fun playlistPreparingPlaybackKeepsActionLabelsAndControlsStable() {
        setScreen {
            PlaylistScreen(state = PreviewData.playlistState.copy(preparingPlayback = true))
        }

        compose.onNodeWithTag("playlist-list").performScrollToNode(hasText("播放全部"))
        compose.waitForIdle()
        compose.onNodeWithText("播放全部").assertExists().assertIsNotEnabled()
        compose.onNodeWithText("正在准备队列…").assertDoesNotExist()
        compose.onNodeWithContentDescription("正在准备队列").assertExists()
        compose.onNodeWithText("心动模式").assertExists()
        compose.onNodeWithTag("playlist-subscribe").assertExists()
    }

    @Test
    fun playlistErrorStateShowsRetry() {
        setScreen {
            PlaylistScreen(
                state = PlaylistUiState(
                    loading = false,
                    error = "歌单加载失败",
                ),
            )
        }

        compose.onNodeWithText("重试").assertExists()
        compose.onNodeWithTag("playlist-back").assertExists()
        // Nothing is loaded yet, so there is nothing to search inside this playlist.
        compose.onNodeWithTag("playlist-search").assertDoesNotExist()
    }

    @Test
    fun playlistSearchOpensInPageSearchAndStaysOnThePlaylist() {
        setScreen { PlaylistScreen(state = PreviewData.playlistState) }

        compose.onNodeWithTag("playlist-search").assertExists().performClick()

        // The in-page search replaces the page content; the hero and track list leave the screen.
        compose.onNodeWithTag("playlist-search-field").assertExists()
        compose.onNodeWithTag("playlist-search-close").assertExists()
        compose.onNodeWithTag("playlist-header").assertDoesNotExist()
        compose.onNodeWithTag("playlist-list").assertDoesNotExist()

        compose.onNodeWithTag("playlist-search-close").performClick()

        // Closing the search lands back on the same playlist page, never the global search tab.
        compose.onNodeWithTag("playlist-header").assertExists()
        compose.onNodeWithTag("playlist-list").assertExists()
        compose.onNodeWithTag("playlist-search-field").assertDoesNotExist()
    }

    @Test
    fun playlistSearchOnlyFiltersThisPlaylistsTracks() {
        setScreen { PlaylistScreen(state = PreviewData.playlistState) }

        compose.onNodeWithTag("playlist-search").performClick()
        compose.onNodeWithTag("playlist-search-field").performTextInput("周杰伦")

        // 「晴天」is the only track of this playlist by 周杰伦, so exactly one result remains.
        compose.onNodeWithTag("playlist-search-result-0").assertExists()
        compose.onNodeWithText("晴天").assertExists()
        compose.onNodeWithTag("playlist-search-result-1").assertDoesNotExist()
        compose.onNodeWithText("成都").assertDoesNotExist()
    }

    @Test
    fun playlistSearchKeepsScrollPositionOnExit() {
        setScreen { PlaylistScreen(state = PreviewData.playlistState) }

        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-9"))
        compose.onNodeWithTag("playlist-search").performClick()
        compose.onNodeWithTag("playlist-search-close").performClick()

        // The list was never re-anchored: the song the user scrolled to is still on screen.
        compose.onNodeWithTag("playlist-song-9").assertExists()
    }

    @Test
    fun playlistSearchAutomaticallyWidensScopeUntilWholePlaylistIsSearched() {
        val firstPage = PreviewData.songs
        val target = PreviewData.songs.first().copy(id = 990001, name = "夜行曲")
        var state by mutableStateOf(
            PreviewData.playlistState.copy(
                songs = firstPage,
                hasMore = true,
                nextOffset = firstPage.size,
                detail = PreviewData.playlistsDetail.copy(trackCount = firstPage.size + 1),
            ),
        )
        var loadMoreCalls = 0
        setScreen {
            PlaylistScreen(
                state = state,
                onLoadMore = {
                    loadMoreCalls += 1
                    state = state.copy(
                        songs = state.songs + target,
                        hasMore = false,
                        nextOffset = null,
                    )
                },
            )
        }

        compose.onNodeWithTag("playlist-search").performClick()
        compose.waitForIdle()
        // Merely opening the empty search screen must not page the playlist.
        assertEquals(0, loadMoreCalls)

        compose.onNodeWithTag("playlist-search-field").performTextInput("夜行")
        compose.waitForIdle()

        // No match is loaded yet, so search pulls the next page on its own and finds the track.
        assertEquals(1, loadMoreCalls)
        compose.onNodeWithTag("playlist-search-result-0").assertIsDisplayed()
        compose.onNodeWithText("夜行曲").assertIsDisplayed()
        compose.onNodeWithText("已显示全部歌曲").assertExists()
    }

    @Test
    fun playlistSearchAutoPagingKeepsTheUsersScrollPosition() {
        val firstPage = List(20) { index ->
            PreviewData.songs.first().copy(id = 880000L + index, name = "夜行曲 ${index + 1}")
        }
        val secondPage = List(20) { index ->
            PreviewData.songs.first().copy(id = 890000L + index, name = "夜行曲 ${index + 21}")
        }
        var state by mutableStateOf(
            PreviewData.playlistState.copy(
                songs = firstPage,
                hasMore = true,
                loadingMore = true,
                detail = PreviewData.playlistsDetail.copy(trackCount = 40),
            ),
        )
        var loadMoreCalls = 0
        setScreen {
            PlaylistScreen(
                state = state,
                onLoadMore = {
                    loadMoreCalls += 1
                    state = state.copy(
                        songs = state.songs + secondPage,
                        hasMore = false,
                        loadingMore = false,
                        nextOffset = null,
                    )
                },
            )
        }

        compose.onNodeWithTag("playlist-search").performClick()
        compose.onNodeWithTag("playlist-search-field").performTextInput("夜行")
        compose.waitForIdle()
        assertEquals(0, loadMoreCalls)

        compose.onNodeWithTag("playlist-search-results")
            .performScrollToNode(hasTestTag("playlist-search-result-19"))
        compose.waitForIdle()
        val before = compose.onNodeWithTag("playlist-search-result-19")
            .fetchSemanticsNode().boundsInRoot

        // The next page arrives while the user is already deep in the results.
        compose.runOnIdle {
            state = state.copy(loadingMore = false)
        }
        compose.waitForIdle()

        assertEquals(1, loadMoreCalls)
        val after = compose.onNodeWithTag("playlist-search-result-19")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(before.top, after.top, 1f)
        compose.onNodeWithTag("playlist-search-result-0").assertIsNotDisplayed()
        compose.onNodeWithTag("playlist-search-result-19").assertIsDisplayed()
    }

    // -----------------------------------------------------------------------------------------
    // Album / artist detail
    // -----------------------------------------------------------------------------------------

    @Test
    fun albumRendersHeaderAndTrackList() {
        setScreen { AlbumScreen(state = PreviewData.albumState) }

        compose.onAllNodesWithText(PreviewData.albumDetail.name).onFirst().assertExists()
        compose.onNodeWithTag("album-list").performScrollToNode(hasTestTag("album-song-0"))
        compose.onNodeWithTag("album-song-0").assertExists()
    }

    @Test
    fun artistRendersHotSongsAndAlbums() {
        setScreen { ArtistScreen(state = PreviewData.artistState) }

        compose.onAllNodesWithText(PreviewData.artistDetail.name).onFirst().assertExists()
        compose.onNodeWithTag("artist-list").performScrollToNode(hasTestTag("artist-song-0"))
        compose.onNodeWithTag("artist-song-0").assertExists()

        compose.onNodeWithTag("artist-list").performScrollToNode(hasTestTag("artist-albums"))
        compose.onNodeWithTag("artist-albums").assertExists()
    }

    @Test
    fun albumSongClickInvokesCallback() {
        var clicked: Song? = null
        setScreen {
            AlbumScreen(
                state = PreviewData.albumState,
                onSongClick = { song, _ -> clicked = song },
            )
        }

        compose.onNodeWithTag("album-list").performScrollToNode(hasTestTag("album-song-0"))
        compose.onNodeWithTag("album-song-0").performClick()

        compose.runOnIdle {
            assertEquals(PreviewData.albumDetail.songs.first().id, clicked?.id)
        }
    }

    @Test
    fun previewStatesAreRenderable() {
        // 浅色主题 + 匿名首页，确认主题切换路径不会崩溃。
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Light) {
                HomeScreen(state = PreviewData.homeStateAnonymous)
            }
        }
        compose.onNodeWithTag("home-feed").assertExists()
        assertTrue(PreviewData.homeState.hasContent)
    }

    @Test
    fun homeSongTileMoreReportsTheSong() {
        var moreSong: Song? = null
        val recommended = PreviewData.personalizedSongs
        setScreen {
            HomeScreen(
                state = PreviewData.homeState,
                onSongMore = { moreSong = it },
            )
        }

        compose.onNodeWithTag("home-feed")
            .performScrollToNode(hasTestTag("song-tile-more-${recommended.first().id}"))
        compose.onNodeWithTag("song-tile-more-${recommended.first().id}").performClick()

        compose.runOnIdle {
            assertEquals(recommended.first().id, moreSong?.id)
        }
    }

    @Test
    fun playlistSongRowMoreReportsTheSong() {
        var moreSong: Song? = null
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState,
                onSongMore = { moreSong = it },
            )
        }

        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-0"))
        compose.onAllNodesWithTag("song-more").onFirst().performClick()

        compose.runOnIdle {
            assertEquals(PreviewData.playlistState.songs.first().id, moreSong?.id)
        }
    }

    @Test
    fun playlistRowsKeepOnlyTheMoreActionAndHideDuration() {
        val first = PreviewData.playlistState.songs.first()
        var moreSong: Song? = null
        setScreen {
            PlaylistScreen(
                state = PreviewData.playlistState,
                onSongMore = { moreSong = it },
            )
        }

        compose.onNodeWithTag("playlist-list").performScrollToNode(hasTestTag("playlist-song-0"))
        compose.onAllNodesWithContentDescription("取消喜欢").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("喜欢").assertCountEquals(0)
        compose.onAllNodesWithText(formatDuration(first.durationMs)).assertCountEquals(0)
        compose.onNodeWithContentDescription("更多 · ${first.name}").assertExists().performClick()

        compose.runOnIdle {
            assertEquals(first.id, moreSong?.id)
        }
    }
}
