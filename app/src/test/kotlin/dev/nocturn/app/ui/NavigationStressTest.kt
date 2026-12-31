package dev.nocturn.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.dropUnlessResumed
import dev.nocturn.app.ui.state.AppTab
import dev.nocturn.app.ui.state.NavState
import dev.nocturn.app.ui.state.Screen
import dev.nocturn.app.ui.theme.NocturnTheme
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
class NavigationStressTest {
    @get:Rule
    val compose = createComposeRule()

    private var disp: OnBackPressedDispatcher? = null

    private val pushSequence = listOf(
        Screen.Album(11),
        Screen.Artist(22),
        Screen.Playlist(33),
        Screen.Album(44),
        Screen.Artist(55),
    )

    @Test
    fun newPageAcceptsLifecycleGuardedClicksImmediatelyDuringAndAfterAnimation() {
        var navigation by mutableStateOf(NavState())
        val dropActions = mutableMapOf<Screen, () -> Unit>()
        val resumedActions = mutableMapOf<Screen, () -> Unit>()
        val lifecycles = mutableMapOf<Screen, androidx.lifecycle.LifecycleOwner>()

        compose.setContent {
            CaptureDispatcher()
            NocturnTheme {
                ScreenNavigationHost(
                    navigation = navigation,
                    backEnabled = true,
                    onBack = { navigation = navigation.copy(stack = navigation.stack.dropLast(1)) },
                ) { screen ->
                    val nextTarget = nextScreenAfter(screen)
                    val drop = dropUnlessResumed {
                        navigation = navigation.copy(stack = navigation.stack + nextTarget)
                    }
                    val resumed = rememberResumedNavigation<Unit> {
                        navigation = navigation.copy(stack = navigation.stack + nextTarget)
                    }
                    TrackLifecycle(screen, lifecycles)
                    SideEffect {
                        dropActions[screen] = drop
                        resumedActions[screen] = { resumed(Unit) }
                    }
                    Button(
                        onClick = { navigation = navigation.copy(stack = navigation.stack + nextTarget) },
                        modifier = Modifier.testTag("push-${screen}"),
                    ) { Text(screen.toString()) }
                }
            }
        }

        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { dropActions.getValue(Screen.Home)() }
            assertEquals(listOf(Screen.Album(11)), navigation.stack)
            advanceFrames(2)

            // dropUnlessResumed (app pattern) accepts clicks on the incoming page mid-push; once the
            // second push starts, rememberResumedNavigation on Artist(22) also works mid-push.
            compose.runOnIdle { dropActions.getValue(Screen.Album(11))() }
            assertEquals(listOf(Screen.Album(11), Screen.Artist(22)), navigation.stack)
            advanceFrames(2)
            compose.runOnIdle { resumedActions.getValue(Screen.Artist(22))() }
            assertEquals(
                listOf(Screen.Album(11), Screen.Artist(22), Screen.Playlist(33)),
                navigation.stack,
            )
            advanceFrames(2)
            compose.runOnIdle { assertEquals(Lifecycle.State.RESUMED, lifecycles[Screen.Playlist(33)]?.lifecycle?.currentState) }

            // Predictive back cancel -> click during cancel settlement must also be accepted.
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            beginGesture(BackEventCompat.EDGE_RIGHT)
            dragTo(0.6f, BackEventCompat.EDGE_RIGHT)
            compose.runOnIdle { dispatcher().dispatchOnBackCancelled() }
            advanceFrames(3)
            val beforeClickSize = navigation.stack.size
            compose.runOnIdle { dropActions.getValue(Screen.Playlist(33))() }
            assertEquals(beforeClickSize + 1, navigation.stack.size)
            assertEquals(Screen.Album(44), navigation.stack.last())
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()

        // Real touch click on the settled page after all animations completed.
        val settledTop = navigation.current
        compose.onNodeWithTag("push-$settledTop").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals("Real performClick after settle pushes exactly one page", nextScreenAfter(settledTop), navigation.stack.last())
        compose.runOnIdle { assertEquals(Lifecycle.State.RESUMED, lifecycles[navigation.current]?.lifecycle?.currentState) }
    }

    @Test
    fun rapidConsecutiveBackPressesPopExactCountAndLeaveRemainingPageInteractive() {
        var navigation by mutableStateOf(NavState(stack = pushSequence.take(4)))
        var pops = 0
        val lifecycles = mutableMapOf<Screen, androidx.lifecycle.LifecycleOwner>()
        compose.setContent {
            CaptureDispatcher()
            NocturnTheme {
                ScreenNavigationHost(navigation, true, {
                    pops++
                    navigation = navigation.copy(stack = navigation.stack.dropLast(1))
                }) { screen ->
                    var localCount by remember { mutableIntStateOf(0) }
                    TrackLifecycle(screen, lifecycles)
                    Box(Modifier.fillMaxSize().testTag("page-marker")) {
                        Button(
                            onClick = { localCount++ },
                            modifier = Modifier.testTag("action-${screen}"),
                        ) { Text("Page $screen count=$localCount") }
                    }
                }
            }
        }

        compose.mainClock.autoAdvance = false
        try {
            repeat(3) {
                compose.runOnIdle { dispatcher().onBackPressed() }
                advanceFrames(2)
            }
            compose.runOnIdle {
                assertEquals("Each back pops once, none dropped or duplicated", 3, pops)
                assertEquals(listOf(Screen.Album(11)), navigation.stack)
            }
            advanceFrames(45)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()

        compose.runOnIdle { assertEquals(Lifecycle.State.RESUMED, lifecycles[Screen.Album(11)]?.lifecycle?.currentState) }
        compose.onAllNodesWithTag("page-marker").assertCountEquals(1)
        compose.onNodeWithTag("action-${Screen.Album(11)}").assertIsDisplayed().performClick()
        compose.onNodeWithText("Page ${Screen.Album(11)} count=1").assertIsDisplayed()

        compose.runOnIdle { dispatcher().onBackPressed() }
        compose.onNodeWithText("Page ${Screen.Home} count=0").assertIsDisplayed()
        assertEquals(emptyList<Screen>(), navigation.stack)
        assertEquals(4, pops)
    }

    @Test
    fun sixtyStepRandomInterruptionStormConvergesToExactBackStackWithSingleLivePage() {
        var navigation by mutableStateOf(NavState())
        var expected by mutableStateOf(NavState())
        val lifecycles = mutableMapOf<Screen, androidx.lifecycle.LifecycleOwner>()
        compose.setContent {
            CaptureDispatcher()
            NocturnTheme {
                ScreenNavigationHost(
                    navigation = navigation,
                    backEnabled = true,
                    onBack = {
                        navigation = navigation.copy(stack = navigation.stack.dropLast(1))
                        expected = navigation
                    },
                ) { screen ->
                    TrackLifecycle(screen, lifecycles)
                    Box(Modifier.fillMaxSize().testTag("page-marker")) { Text(screen.toString()) }
                }
            }
        }
        val random = Random(20270101)
        var gestureActive = false

        compose.mainClock.autoAdvance = false
        try {
            repeat(60) {
                when (random.nextInt(6)) {
                    0, 1 -> {
                        val target = nextScreenAfter(navigation.current)
                        compose.runOnIdle {
                            navigation = navigation.copy(stack = navigation.stack + target)
                            expected = navigation
                        }
                    }
                    2 -> {
                        // Back button: non-predictive pop, or completes an active predictive gesture.
                        if (navigation.stack.isNotEmpty()) {
                            compose.runOnIdle { dispatcher().onBackPressed() }
                            gestureActive = false
                        }
                    }
                    3 -> {
                        val edge = if (random.nextBoolean()) BackEventCompat.EDGE_LEFT else BackEventCompat.EDGE_RIGHT
                        if (!gestureActive && navigation.stack.isNotEmpty()) {
                            compose.runOnIdle {
                                dispatcher().dispatchOnBackStarted(backEvent(0.02f, edge))
                            }
                            gestureActive = true
                        }
                        if (gestureActive) {
                            val p = random.nextFloat().coerceIn(0.15f, 0.85f)
                            compose.runOnIdle {
                                dispatcher().dispatchOnBackProgressed(backEvent(p, edge))
                            }
                        }
                    }
                    4 -> {
                        if (gestureActive) {
                            compose.runOnIdle { dispatcher().dispatchOnBackCancelled() }
                            gestureActive = false
                        }
                    }
                    else -> {
                        val nextTab = AppTab.entries[(navigation.tab.ordinal + 1) % AppTab.entries.size]
                        compose.runOnIdle {
                            navigation = navigation.copy(tab = nextTab)
                            expected = navigation
                        }
                    }
                }
                repeat(random.nextInt(1, 5)) {
                    compose.mainClock.advanceTimeByFrame()
                    compose.runOnIdle {}
                }
            }
        } finally {
            compose.runOnIdle {
                if (gestureActive) dispatcher().dispatchOnBackCancelled()
            }
            gestureActive = false
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        advanceFrames(30)
        compose.waitForIdle()

        assertEquals("Back stack after 60 random interruptions", expected, navigation)
        compose.onNodeWithText(navigation.current.toString()).assertIsDisplayed()
        compose.onAllNodesWithTag("page-marker").assertCountEquals(1)
        compose.runOnIdle { assertEquals(Lifecycle.State.RESUMED, lifecycles[navigation.current]?.lifecycle?.currentState) }
    }

    @Test
    fun crossEdgeRestartDuringCancellationKeepsDirectionAndCancelsBackToRest() {
        var navigation by mutableStateOf(NavState(stack = listOf(Screen.Album(11))))
        var pops = 0
        compose.setContent {
            CaptureDispatcher()
            NocturnTheme {
                ScreenNavigationHost(navigation, true, {
                    pops++
                    navigation = navigation.copy(stack = navigation.stack.dropLast(1))
                }) { screen ->
                    val tag = if (screen is Screen.Album) "album-card" else "home-card"
                    Box(Modifier.fillMaxSize().testTag(tag)) { Text(screen.toString()) }
                }
            }
        }

        compose.mainClock.autoAdvance = false
        try {
            beginGesture(BackEventCompat.EDGE_RIGHT)
            dragTo(0.6f, BackEventCompat.EDGE_RIGHT)
            val rightDragLeft = compose.onNodeWithTag("album-card").fetchSemanticsNode().boundsInRoot.left
            assertEquals(true, rightDragLeft < -1f)

            compose.runOnIdle { dispatcher().dispatchOnBackCancelled() }
            advanceFrames(2)

            // Immediately start a left-edge gesture while the right-edge cancel is still settling.
            beginGesture(BackEventCompat.EDGE_LEFT)
            dragTo(0.3f, BackEventCompat.EDGE_LEFT)
            val leftDragLeft = compose.onNodeWithTag("album-card").fetchSemanticsNode().boundsInRoot.left
            assertEquals(true, leftDragLeft > 1f)

            compose.runOnIdle { dispatcher().dispatchOnBackCancelled() }
            advanceFrames(40)
            assertEquals(0f, compose.onNodeWithTag("album-card").fetchSemanticsNode().boundsInRoot.left, 0.5f)
            assertEquals(0, pops)
            assertEquals(listOf(Screen.Album(11)), navigation.stack)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun disablingPageBackMidGestureDoesNotPopBehindPlayerAndRestoresInteraction() {
        var navigation by mutableStateOf(NavState(stack = listOf(Screen.Album(11))))
        var backEnabled by mutableStateOf(true)
        var pops = 0
        compose.setContent {
            CaptureDispatcher()
            NocturnTheme {
                ScreenNavigationHost(navigation, backEnabled, {
                    pops++
                    navigation = navigation.copy(stack = navigation.stack.dropLast(1))
                }) { screen ->
                    Text(screen.toString())
                }
            }
        }
        compose.mainClock.autoAdvance = false
        try {
            beginGesture(BackEventCompat.EDGE_LEFT)
            dragTo(0.5f, BackEventCompat.EDGE_LEFT)
            compose.runOnIdle { backEnabled = false }
            advanceFrames(25)
            compose.runOnIdle { dispatcher().onBackPressed() }
            advanceFrames(25)
            assertEquals(0, pops)
            assertEquals(listOf(Screen.Album(11)), navigation.stack)

            compose.runOnIdle { backEnabled = true }
            advanceFrames(2)
            compose.runOnIdle { dispatcher().onBackPressed() }
            advanceFrames(30)
            assertEquals(1, pops)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithText(Screen.Home.toString()).assertIsDisplayed()
    }

    @Test
    fun tabSwitchDuringTransitionsPreservesPerTabBackStacksAndScrollState() {
        var navigation by mutableStateOf(
            NavState(
                tab = AppTab.Home,
                stacks = mapOf(
                    AppTab.Home to listOf(Screen.Album(11)),
                    AppTab.Search to listOf(Screen.Artist(22)),
                ),
            )
        )
        lateinit var homeListState: LazyListState
        compose.setContent {
            CaptureDispatcher()
            NocturnTheme {
                ScreenNavigationHost(navigation, true, {}) { screen ->
                    when (screen) {
                        is Screen.Home -> {
                            val state = rememberLazyListState()
                            SideEffect { homeListState = state }
                            LazyColumn(state = state, modifier = Modifier.testTag("home-list")) {
                                items(40) { Text("Row $it") }
                            }
                        }
                        is Screen.Album -> Text("Home album ${screen.id}", Modifier.testTag("home-album"))
                        is Screen.Artist -> Text("Search artist ${screen.id}", Modifier.testTag("search-artist"))
                        else -> Text(screen.toString())
                    }
                }
            }
        }
        compose.onNodeWithTag("home-album").assertIsDisplayed()
        // Switch to Home root first so we can scroll it, then push and switch tabs mid-push.
        compose.runOnIdle { navigation = navigation.copy(tab = AppTab.Home, stack = emptyList()) }
        compose.waitForIdle()
        compose.onNodeWithTag("home-list").performScrollToIndex(14)
        compose.runOnIdle { navigation = navigation.copy(stack = listOf(Screen.Album(11))) }
        compose.mainClock.autoAdvance = false
        try {
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle { navigation = navigation.copy(tab = AppTab.Search) }
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle { navigation = navigation.copy(tab = AppTab.Library) }
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle { navigation = navigation.copy(tab = AppTab.Home) }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        // Home's pushed album stack was preserved.
        compose.onNodeWithTag("home-album").assertIsDisplayed()

        // Pop Home album to reveal Home root: scroll position survived tab switches.
        compose.runOnIdle { navigation = navigation.copy(stacks = navigation.stacks - AppTab.Home) }
        compose.waitForIdle()
        assertEquals("Home scroll index preserved across tab switches", 14, homeListState.firstVisibleItemIndex)

        // Search's independent stack was also preserved.
        compose.runOnIdle { navigation = navigation.copy(tab = AppTab.Search) }
        compose.waitForIdle()
        compose.onNodeWithTag("search-artist").assertIsDisplayed()
    }

    @Composable
    private fun CaptureDispatcher() {
        val owner = LocalOnBackPressedDispatcherOwner.current
        SideEffect { disp = owner!!.onBackPressedDispatcher }
    }

    @Composable
    private fun TrackLifecycle(screen: Screen, sink: MutableMap<Screen, androidx.lifecycle.LifecycleOwner>) {
        val owner = LocalLifecycleOwner.current
        SideEffect { sink[screen] = owner }
    }

    private fun nextScreenAfter(current: Screen): Screen =
        when (current) {
            is Screen.Home, is Screen.Search, is Screen.Library -> pushSequence[0]
            else -> pushSequence[(pushSequence.indexOf(current) + 1) % pushSequence.size]
        }

    private fun dispatcher(): OnBackPressedDispatcher = checkNotNull(disp)

    private fun advanceFrames(count: Int) {
        repeat(count) {
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle {}
        }
    }

    private fun beginGesture(edge: Int) {
        compose.runOnIdle {
            dispatcher().dispatchOnBackStarted(backEvent(0f, edge))
            dispatcher().dispatchOnBackProgressed(backEvent(0f, edge))
        }
        advanceFrames(1)
    }

    private fun dragTo(target: Float, edge: Int) {
        var progress = 0f
        while (progress < target - 1e-4f) {
            progress = minOf(progress + 0.05f, target)
            compose.runOnIdle { dispatcher().dispatchOnBackProgressed(backEvent(progress, edge)) }
            advanceFrames(1)
        }
        advanceFrames(2)
    }

    private fun backEvent(progress: Float, edge: Int) = BackEventCompat(0f, 100f, progress, edge)
}
