package dev.nocturn.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.NocturnSnackbarHost
import dev.nocturn.app.ui.components.SnackbarMessage
import dev.nocturn.app.ui.theme.NocturnTheme
import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NocturnSnackbarTest {
    @get:Rule
    val compose = createComposeRule()

    private val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    @Test
    fun snackbarEntersFromBelowAndSettlesAtItsAnchor() {
        setContent()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { assertTrue(messages.tryEmit("已保存")) }
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        val entering = snackbar().fetchSemanticsNode().boundsInRoot.center

        compose.mainClock.advanceTimeBy(600)
        val settled = snackbar().fetchSemanticsNode().boundsInRoot.center
        assertTrue("the snackbar should rise as it enters", entering.y - settled.y > with(compose.density) {
            8.dp.toPx()
        })
        assertEquals(settled.x, entering.x, 1f)
    }

    @Test
    fun closeButtonHasATouchTargetAndDismissesTheMessage() {
        setContent()
        show("已收藏歌曲")

        compose.onNodeWithContentDescription("Dismiss message")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performTouchInput { click() }

        compose.onNodeWithText("已收藏歌曲").assertDoesNotExist()
    }

    @Test
    fun horizontalSwipeDismissesInEitherDirectionIncludingRepeatedMessages() {
        setContent()
        show("已加入播放队列")
        snackbar().performTouchInput { swipeLeft(startX = width * 0.75f, endX = width * 0.12f) }
        compose.onNodeWithText("已加入播放队列").assertDoesNotExist()

        show("已加入播放队列")
        snackbar().performTouchInput { swipeRight(startX = width * 0.25f, endX = width * 0.88f) }
        compose.onNodeWithText("已加入播放队列").assertDoesNotExist()
    }

    @Test
    fun shortDragSettlesBackAndTheMessageStillTimesOut() {
        setContent()
        show("已保存")
        snackbar().performTouchInput {
            swipe(center, center + Offset(36.dp.toPx(), 0f), durationMillis = 600)
        }
        compose.onNodeWithText("已保存").assertIsDisplayed()

        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText("已保存").assertDoesNotExist()
    }

    @Test
    fun newestFeedbackReplacesVisibleFeedbackWithoutQueueingIt() {
        setContent()
        show("已开始播放")
        compose.runOnIdle {
            assertTrue(messages.tryEmit("已收藏歌曲"))
            assertTrue(messages.tryEmit("已取消收藏"))
        }

        compose.onNodeWithText("已取消收藏").assertIsDisplayed()
        compose.onNodeWithText("已开始播放").assertDoesNotExist()
        compose.onNodeWithText("已收藏歌曲").assertDoesNotExist()
    }

    @Test
    fun emptySpaceAroundFeedbackDoesNotBlockOtherControls() {
        var clicks = 0
        setContent { clicks++ }
        show("已保存")
        compose.onNodeWithText("Page control").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    @Config(qualifiers = "en-w960dp-h700dp-xhdpi")
    fun wideWindowsKeepTheSnackbarAtAReadableWidth() {
        setContent()
        show("已保存")
        assertEquals(480.dp, snackbar().fetchSemanticsNode().let { node ->
            with(compose.density) { node.size.width.toDp() }
        })
    }

    @Test
    fun longMessageWrapsWithLargeTextAndKeepsTheDismissButtonVisible() {
        val theme = mutableStateOf(ThemeMode.Light)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                NocturnTheme(themeMode = theme.value) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize()) {
                            NocturnSnackbarHost(messages, modifier = Modifier.align(Alignment.BottomCenter))
                        }
                    }
                }
            }
        }
        val message = "暂时无法更新歌单，请检查网络连接后重试。"
        show(message)
        snackbar().assertHeightIsAtLeast(72.dp)
        compose.onNodeWithContentDescription("Dismiss message").assertIsDisplayed()
        capture("snackbar-light-large-text.png")

        compose.runOnIdle { theme.value = ThemeMode.Dark }
        capture("snackbar-dark-large-text.png")
    }

    @Test
    fun actionButtonHasMinimumTouchTargetAndTriggersCallbackOnce() {
        val richMessages = MutableSharedFlow<SnackbarMessage>(extraBufferCapacity = 8)
        var undoClicks = 0
        compose.setContent {
            NocturnTheme {
                Box(Modifier.fillMaxSize()) {
                    NocturnSnackbarHost(richMessages, modifier = Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        compose.runOnIdle {
            assertTrue(
                richMessages.tryEmit(
                    SnackbarMessage(
                        message = "主页推荐已更新",
                        actionLabel = "撤销",
                        onAction = { undoClicks++ },
                    ),
                ),
            )
        }
        compose.onNodeWithText("主页推荐已更新").assertIsDisplayed()
        compose.onNodeWithTag("nocturn-snackbar-action")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performTouchInput { click() }

        compose.runOnIdle { assertEquals(1, undoClicks) }
        compose.onNodeWithText("主页推荐已更新").assertDoesNotExist()
    }

    @Test
    fun dismissingActionSnackbarDoesNotTriggerActionCallback() {
        val richMessages = MutableSharedFlow<SnackbarMessage>(extraBufferCapacity = 8)
        var undoClicks = 0
        compose.setContent {
            NocturnTheme {
                Box(Modifier.fillMaxSize()) {
                    NocturnSnackbarHost(richMessages, modifier = Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        compose.runOnIdle {
            assertTrue(
                richMessages.tryEmit(
                    SnackbarMessage(
                        message = "主页推荐已更新",
                        actionLabel = "撤销",
                        onAction = { undoClicks++ },
                    ),
                ),
            )
        }
        compose.onNodeWithText("主页推荐已更新").assertIsDisplayed()
        compose.onNodeWithContentDescription("Dismiss message").performTouchInput { click() }

        compose.runOnIdle { assertEquals(0, undoClicks) }
        compose.onNodeWithText("主页推荐已更新").assertDoesNotExist()
    }

    private fun capture(name: String) {
        val image = snackbar().captureToImage().asAndroidBitmap()
        val directory = File("build/screenshots").apply { mkdirs() }
        File(directory, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun setContent(onPageClick: () -> Unit = {}) {
        compose.setContent {
            NocturnTheme {
                Box(Modifier.fillMaxSize()) {
                    TextButton(onClick = onPageClick, modifier = Modifier.align(Alignment.BottomCenter)) {
                        Text("Page control")
                    }
                    NocturnSnackbarHost(messages, modifier = Modifier.align(Alignment.Center))
                }
            }
        }
    }

    private fun show(message: String) {
        compose.runOnIdle { assertTrue(messages.tryEmit(message)) }
        compose.onNodeWithText(message).assertIsDisplayed()
    }

    private fun snackbar() = compose.onNodeWithTag("nocturn-snackbar")
}
