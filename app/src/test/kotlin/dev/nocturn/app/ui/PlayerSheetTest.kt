package dev.nocturn.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.player.MiniPlayer
import dev.nocturn.app.ui.screens.player.PlayerScreen
import dev.nocturn.app.ui.theme.NocturnTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
class PlayerSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private var visible by mutableStateOf(false)
    private var expands = 0
    private var collapses = 0
    private var playerCompositions = 0
    private lateinit var sheet: PlayerSheetState
    private lateinit var backDispatcher: OnBackPressedDispatcher

    private fun start(shellBackground: Modifier = Modifier, playerColor: Color = Color.Transparent) {
        compose.setContent {
            sheet = rememberPlayerSheetState()
            backDispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            NocturnTheme {
                PlayerNavigationHost(
                    visible = visible,
                    onCollapse = {
                        collapses++
                        visible = false
                    },
                    onExpand = {
                        expands++
                        visible = true
                    },
                    state = sheet,
                    shell = {
                        Box(Modifier.fillMaxSize().then(shellBackground)) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(12.dp)
                                    .fillMaxWidth()
                                    .height(72.dp)
                                    .testTag("mini")
                                    .onGloballyPositioned { sheet.miniBounds = it.boundsInRoot() },
                            )
                        }
                    },
                    player = {
                        SideEffect { playerCompositions++ }
                        Box(Modifier.fillMaxSize().background(playerColor).testTag("player"))
                    },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun playerBounds() = compose.onNodeWithTag("player").fetchSemanticsNode().boundsInRoot

    private fun advanceFrames(frames: Int) {
        repeat(frames) {
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle { }
        }
    }

    @Test
    fun aCollapsedSheetComposesNoPlayer() {
        start()
        compose.onNodeWithTag("player").assertDoesNotExist()
    }

    @Test
    fun expandingMorphsFromTheMiniPlayerOutlineToFullScreen() {
        start()
        val mini = compose.onNodeWithTag("mini").fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { visible = true }
            advanceFrames(2)
            val early = playerBounds()
            assertTrue("The morph starts at the capsule: ${early.width} vs ${mini.width}", early.width < 411f * 0.97f)
            assertTrue("It grows from the capsule: ${early.width} >= ${mini.width}", early.width >= mini.width - 1f)
            advanceFrames(8)
            val mid = playerBounds()
            assertTrue("It keeps growing: ${mid.width} > ${early.width}", mid.width > early.width)
            advanceFrames(90)
            val full = playerBounds()
            assertEquals(411f, full.width, 0.5f)
            assertEquals(914f, full.height, 0.5f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun cornersStayRoundedUntilTheFinalPartOfTheMorph() {
        start(shellBackground = Modifier.background(Color.White), playerColor = Color.Black)
        compose.runOnIdle {
            sheet.onDragStart()
            sheet.onDrag(-sheet.miniBounds!!.top * 0.90f)
        }

        val bounds = playerBounds()
        val x = bounds.left.toInt() + 5
        val y = bounds.top.toInt() + 5
        val nearlyOpen = compose.onRoot().captureToImage().toPixelMap()
        assertTrue("The corner still shows the shell", nearlyOpen[x, y].red > 0.8f)
        assertEquals("The straight edge remains opaque", Color.Black, nearlyOpen[x + 35, y])

        compose.runOnIdle { sheet.onDrag(-sheet.miniBounds!!.top * 0.11f) }
        val fullyOpen = compose.onRoot().captureToImage().toPixelMap()
        assertEquals("The full-screen player covers the corner", Color.Black, fullyOpen[1, 1])
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun onlyTheBackgroundBlursAndSharpensWithTheDrag() {
        val splitBackground = Modifier.background(Color.White).drawBehind {
            drawRect(Color.Black, size = Size(size.width / 2, size.height))
        }
        start(shellBackground = splitBackground, playerColor = Color.Red)
        val sharp = compose.onRoot().captureToImage().toPixelMap()
        val x = sharp.width / 2 + 3
        val y = 40
        assertEquals(Color.White, sharp[x, y])

        compose.runOnIdle {
            sheet.onDragStart()
            sheet.onDrag(-sheet.miniBounds!!.top * 0.60f)
        }
        val halfway = compose.onRoot().captureToImage().toPixelMap()
        assertTrue("The hard background edge softens", halfway[x, y].red in 0.5f..0.9f)
        assertEquals(Color.Red, halfway[x, halfway.height / 2])

        compose.runOnIdle { sheet.onDrag(sheet.miniBounds!!.top * 0.50f) }
        val almostClosed = compose.onRoot().captureToImage().toPixelMap()
        assertTrue("The background sharpens again", almostClosed[x, y].red > halfway[x, y].red)
    }

    @Test
    @Config(sdk = [30])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun olderAndroidDimsTheBackgroundLightlyInBothDirections() {
        start(shellBackground = Modifier.background(Color.White), playerColor = Color.Red)
        val collapsed = compose.onRoot().captureToImage().toPixelMap()
        val x = collapsed.width / 2
        val y = 40
        assertEquals(Color.White, collapsed[x, y])

        compose.runOnIdle {
            sheet.onDragStart()
            sheet.onDrag(-sheet.miniBounds!!.top * 0.60f)
        }
        val partiallyOpen = compose.onRoot().captureToImage().toPixelMap()
        assertEquals("Dim at 60% progress", 1f - 0.12f * 0.60f, partiallyOpen[x, y].red, 0.01f)
        assertEquals(Color.Red, partiallyOpen[x, partiallyOpen.height / 2])

        compose.runOnIdle { sheet.onDrag(sheet.miniBounds!!.top * 0.40f) }
        val almostClosed = compose.onRoot().captureToImage().toPixelMap()
        assertEquals("Dim at 20% progress", 1f - 0.12f * 0.20f, almostClosed[x, y].red, 0.01f)
    }

    @Test
    fun draggingTheMiniPlayerUpFollowsTheFingerAndOpensPastHalf() {
        start()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle {
                sheet.onDragStart()
                sheet.onDrag(-300f)
            }
            advanceFrames(2)
            val partial = playerBounds()
            assertTrue("A partial drag is a partial morph: ${partial.height}", partial.height in 80f..900f)
            val first = partial.top
            compose.runOnIdle { sheet.onDrag(-200f) }
            advanceFrames(2)
            assertTrue("More drag lifts the sheet further", playerBounds().top < first)
            compose.runOnIdle { sheet.onDragEnd(0f) }
            advanceFrames(100)
            assertEquals("A release past half asks to expand once", 1, expands)
            assertEquals(914f, playerBounds().height, 0.5f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun aShortDragReturnsToTheMiniPlayerWithoutExpanding() {
        start()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle {
                sheet.onDragStart()
                sheet.onDrag(-80f)
                sheet.onDragEnd(0f)
            }
            advanceFrames(120)
            assertEquals(0, expands)
            compose.onNodeWithTag("player").assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun aFlingUpOpensEvenFromAShortDrag() {
        start()
        compose.runOnIdle {
            sheet.onDragStart()
            sheet.onDrag(-60f)
            sheet.onDragEnd(-6000f)
        }
        compose.waitForIdle()
        assertEquals(1, expands)
    }

    @Test
    fun grabbingTheSheetAgainBeforeReleaseSettlesKeepsTheDraggedPosition() {
        start()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle {
                sheet.onDragStart()
                sheet.onDrag(-300f)
                val dragged = sheet.progress
                sheet.onDragEnd(0f)
                // A second pointer can arrive before the release coroutine has run.
                sheet.onDragStart()
                assertEquals("Re-grabbing must not jump to the old animated position", dragged, sheet.progress, 0.001f)
                sheet.onDragEnd(0f)
            }
            advanceFrames(120)
            compose.onNodeWithTag("player").assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun reversingAnExpansionKeepsItsMomentumAndEventuallyRemovesThePlayer() {
        start()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { visible = true }
            advanceFrames(6)
            var before = 0f
            compose.runOnIdle {
                before = sheet.progress
                assertTrue("Reverse while still expanding", before in 0.01f..0.7f)
                visible = false
                sheet.settle(0f)
                assertEquals("Changing direction must preserve position", before, sheet.progress, 0.001f)
            }
            advanceFrames(2)
            compose.runOnIdle {
                assertTrue(
                    "The spring carries its incoming velocity through the reversal: $before -> ${sheet.progress}",
                    sheet.progress > before,
                )
            }
            advanceFrames(120)
            compose.onNodeWithTag("player").assertDoesNotExist()
            compose.runOnIdle { assertEquals(0f, sheet.progress, 0.001f) }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun draggingTheOpenPlayerDownCollapsesItOnRelease() {
        start()
        compose.runOnIdle { visible = true }
        compose.waitForIdle()
        compose.runOnIdle {
            sheet.onDragStart()
            sheet.onDrag(700f)
            sheet.onDragEnd(0f)
        }
        compose.waitForIdle()
        assertEquals(1, collapses)
        compose.onNodeWithTag("player").assertDoesNotExist()
    }

    @Test
    fun backCollapsesTheOpenPlayer() {
        start()
        compose.runOnIdle { visible = true }
        compose.waitForIdle()
        compose.runOnIdle { backDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(1, collapses)
    }

    @Test
    fun cancellingABackGestureSpringsTheOpenPlayerBackToFullScreen() {
        start()
        compose.runOnIdle { visible = true }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle {
                backDispatcher.dispatchOnBackStarted(BackEventCompat(0f, 100f, 0f, BackEventCompat.EDGE_LEFT))
                backDispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 100f, 0f, BackEventCompat.EDGE_LEFT))
            }
            advanceFrames(1)
            for (step in 1..25) {
                compose.runOnIdle {
                    backDispatcher.dispatchOnBackProgressed(
                        BackEventCompat(0f, 100f, step * 0.02f, BackEventCompat.EDGE_LEFT),
                    )
                }
                advanceFrames(1)
            }
            assertTrue(
                "The preview pulls the player down (progress=${sheet.progress}, top=${playerBounds().top})",
                playerBounds().top > 1f,
            )
            compose.runOnIdle { backDispatcher.dispatchOnBackCancelled() }
            advanceFrames(120)
            assertEquals(0, collapses)
            assertEquals(914f, playerBounds().height, 0.5f)
            assertEquals(0f, playerBounds().top, 0.5f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun moderateFlingVelocityOpensEvenWhenScreenTravelIsLong() {
        start()
        // Simulate a 3x-density phone where mini.top is ~2400px and 1.2 progress/s flings are hard to reach.
        compose.runOnIdle {
            sheet.miniBounds = Rect(24f, 2400f, 1020f, 2580f)
            sheet.containerSize = Size(1080f, 2700f)
            sheet.onDragStart()
            sheet.onDrag(-120f)
            sheet.onDragEnd(-1500f)
        }
        compose.waitForIdle()
        assertEquals("A brisk upward fling expands from a short drag", 1, expands)
        assertEquals(1f, sheet.progress, 0.001f)
    }

    @Test
    fun moderateFlingDownClosesWithoutRequiringAHalfwayDrag() {
        start()
        compose.runOnIdle {
            sheet.miniBounds = Rect(24f, 2400f, 1020f, 2580f)
            sheet.containerSize = Size(1080f, 2700f)
        }
        compose.runOnIdle { visible = true }
        compose.waitForIdle()
        compose.runOnIdle {
            sheet.onDragStart()
            sheet.onDrag(60f)
            sheet.onDragEnd(1400f)
        }
        compose.waitForIdle()
        assertEquals(1, collapses)
        compose.onNodeWithTag("player").assertDoesNotExist()
    }

    @Test
    fun pullingBeyondTheEndpointsGivesRubberBandFeedbackAndSpringsBack() {
        start()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle {
                sheet.onDragStart()
                sheet.onDrag(400f)
            }
            assertEquals("Progress itself never drops below collapsed", 0f, sheet.progress, 0f)
            assertTrue("Collapsed overscroll gives downward give", sheet.overscrollPx > 0f)
            assertTrue("Overscroll stays bounded", sheet.overscrollPx <= sheet.maxOverscrollPx + 0.5f)
            compose.runOnIdle { sheet.onDragEnd(0f) }
            advanceFrames(150)
            assertEquals("Overscroll springs back to zero", 0f, sheet.overscrollPx, 0.5f)
            compose.onNodeWithTag("player").assertDoesNotExist()

            compose.runOnIdle { visible = true }
            advanceFrames(150)
            compose.runOnIdle {
                sheet.onDragStart()
                sheet.onDrag(-400f)
            }
            assertEquals("Progress itself never exceeds full screen", 1f, sheet.progress, 0f)
            assertTrue("Open overscroll gives upward give", sheet.overscrollPx < 0f)
            compose.runOnIdle { sheet.onDragEnd(0f) }
            advanceFrames(150)
            assertEquals(0f, sheet.overscrollPx, 0.5f)
            assertEquals(914f, playerBounds().height, 0.5f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun coverFlightHandsOverBetweenEndpointsAndStaysSquare() {
        val mini = Rect(22f, 820f, 66f, 864f)
        val hero = Rect(40f, 180f, 370f, 510f)
        assertEquals(mini, coverFlightRect(mini, hero, 0f))
        assertEquals(hero, coverFlightRect(mini, hero, 1f))
        for (step in 1 until 10) {
            val rect = coverFlightRect(mini, hero, step / 10f)
            assertEquals("Cover never stretches out of square", rect.width, rect.height, 0.001f)
        }

        start()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle {
                sheet.onDragStart()
                sheet.onDrag(-sheet.miniBounds!!.top * 0.4f)
            }
            advanceFrames(2)
            assertFalse("Without cover anchors the real slots stay visible", sheet.isCoverInFlight())
            assertEquals(1f, sheet.coverSlotAlpha(), 0f)

            compose.runOnIdle {
                sheet.miniCoverBounds = mini
                sheet.heroCoverBounds = hero
            }
            assertTrue(sheet.isCoverInFlight())
            assertEquals("Real cover slots yield to the flight cover mid-morph", 0f, sheet.coverSlotAlpha(), 0f)
            assertEquals("Mini content fades out by this point", 0f, sheet.miniContentAlpha(), 0f)

            compose.runOnIdle {
                sheet.onDrag(sheet.miniBounds!!.top * 0.4f)
                sheet.onDragEnd(0f)
            }
            advanceFrames(150)
            assertFalse(sheet.isCoverInFlight())
            assertEquals(1f, sheet.coverSlotAlpha(), 0f)
            assertEquals(1f, sheet.miniContentAlpha(), 0f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun shellClicksAndSemanticsAreBlockedDuringTransitionAndRestoredAfterClose() {
        var shellClicks = 0
        compose.setContent {
            sheet = rememberPlayerSheetState()
            NocturnTheme {
                PlayerNavigationHost(
                    visible = visible,
                    onCollapse = { visible = false },
                    onExpand = { visible = true },
                    state = sheet,
                    shell = {
                        Box(Modifier.fillMaxSize()) {
                            Button(
                                onClick = { shellClicks++ },
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 120.dp)
                                    .testTag("shell-button"),
                            ) { Text("Shell action") }
                        }
                    },
                    player = { Box(Modifier.fillMaxSize()) },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("shell-button").performClick()
        assertEquals(1, shellClicks)

        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle {
                sheet.onDragStart()
                sheet.onDrag(-200f)
            }
            advanceFrames(2)
            compose.onNodeWithTag("shell-button").assertDoesNotExist()
            // Tap where the shell button sits, outside the partially opened sheet window.
            compose.onRoot().performTouchInput { click(Offset(205f, 150f)) }
            advanceFrames(2)
            assertEquals("Shell button underneath must not receive taps mid-transition", 1, shellClicks)

            compose.runOnIdle { sheet.onDragEnd(0f) }
            advanceFrames(150)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithTag("shell-button").assertExists().performClick()
        assertEquals(2, shellClicks)
    }

    @Test
    fun completingABackGestureCollapsesAndFullySettlesTheSheet() {
        start()
        compose.runOnIdle { visible = true }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle {
                backDispatcher.dispatchOnBackStarted(BackEventCompat(0f, 100f, 0f, BackEventCompat.EDGE_LEFT))
                backDispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 100f, 0.6f, BackEventCompat.EDGE_LEFT))
            }
            advanceFrames(3)
            assertTrue("Preview pulls the open sheet down", sheet.progress < 0.95f)
            compose.runOnIdle { backDispatcher.onBackPressed() }
            advanceFrames(150)
            assertEquals(1, collapses)
            assertEquals(0f, sheet.progress, 0.001f)
            assertFalse(abs(sheet.overscrollPx) > 0.5f)
            compose.onNodeWithTag("player").assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun realPlayerCoverTargetsMatchTheDrawnHeroAndDockRectsWhenSettled() {
        compose.setContent {
            sheet = rememberPlayerSheetState()
            NocturnTheme {
                PlayerNavigationHost(
                    visible = visible,
                    onCollapse = { visible = false },
                    onExpand = { visible = true },
                    state = sheet,
                    shell = {
                        Box(Modifier.fillMaxSize()) {
                            MiniPlayer(
                                state = PreviewData.miniPlayerState,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .onGloballyPositioned { sheet.miniBounds = it.boundsInRoot() },
                                onExpand = { visible = true },
                                sheetDrag = sheet,
                            )
                        }
                    },
                    player = {
                        PlayerScreen(state = PreviewData.playerState, sheetDrag = sheet)
                    },
                )
            }
        }
        compose.waitForIdle()
        val miniCover = sheet.miniCoverBounds!!
        assertEquals(44f, miniCover.width, 1f)
        assertEquals(44f, miniCover.height, 1f)

        compose.runOnIdle { visible = true }
        compose.waitForIdle()
        assertEquals(1f, sheet.progress, 0.001f)
        val hero = compose.onNodeWithTag("player-cover").fetchSemanticsNode().boundsInRoot
        val reportedHero = sheet.heroCoverBounds!!
        assertEquals(hero.left, reportedHero.left, 2f)
        assertEquals(hero.top, reportedHero.top, 2f)
        assertEquals(hero.width, reportedHero.width, 2f)

        compose.onNodeWithTag("player-toggle-lyrics").performClick()
        compose.waitForIdle()
        val dock = compose.onNodeWithTag("player-cover-thumbnail").fetchSemanticsNode().boundsInRoot
        val reportedDock = sheet.dockCoverBounds!!
        assertEquals(dock.left, reportedDock.left, 2f)
        assertEquals(dock.top, reportedDock.top, 2f)
        assertEquals(dock.width, reportedDock.width, 2f)
    }

    @Test
    fun movingTheSheetDoesNotRecomposeThePlayerContent() {
        start()
        compose.runOnIdle { visible = true }
        compose.waitForIdle()
        val baseline = playerCompositions
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { sheet.onDragStart() }
            for (step in 1..10) {
                compose.runOnIdle { sheet.onDrag(30f) }
                advanceFrames(1)
            }
            compose.runOnIdle { sheet.onDragEnd(0f) }
            advanceFrames(5)
            assertEquals("Sheet progress is read in the draw phase only", baseline, playerCompositions)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
