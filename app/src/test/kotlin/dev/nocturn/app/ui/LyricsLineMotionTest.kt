package dev.nocturn.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsLineItem
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsMotionConfig
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsLineMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun motionConfigDrivesRowAlphaDurationCurveAndAlphaTargets() {
        val focused = mutableStateOf(false)
        val motion = LyricsMotionConfig(
            alphaInDurationMillis = 800,
            alphaOutDurationMillis = 800,
            alphaEasing = LinearEasing,
        )
        compose.setContent {
            NocturnTheme {
                Box(Modifier.size(220.dp, 80.dp).background(Color.Black)) {
                    LyricsLineItem(
                        isFocused = focused.value,
                        isRightAligned = false,
                        onLineClicked = {},
                        onLinePressed = {},
                        blurRadius = { 0f },
                        modifier = Modifier.testTag("alpha-row"),
                        inactiveAlpha = 0.4f,
                        activeAlpha = 1f,
                        isInteractive = false,
                        motionConfig = motion,
                    ) {
                        Box(Modifier.fillMaxSize().background(Color.White))
                    }
                }
            }
        }
        compose.waitForIdle()
        val initial = compose.onNodeWithTag("alpha-row").captureToImage().toPixelMap()[110, 40].red
        assertEquals(0.4f, initial, 0.04f)

        compose.mainClock.autoAdvance = false
        compose.runOnIdle { focused.value = true }
        var crossMillis: Long? = null
        var lastAlpha = initial
        for (frame in 1..70) {
            compose.mainClock.advanceTimeByFrame()
            val a = compose.onNodeWithTag("alpha-row").captureToImage().toPixelMap()[110, 40].red
            if (crossMillis == null && a >= 0.62f) crossMillis = frame * 16L
            lastAlpha = a
        }
        assertTrue("alpha did not animate toward activeAlpha: last=$lastAlpha", lastAlpha > 0.95f)
        val cross = crossMillis ?: error("alpha never crossed 0.62")
        // Linear 0.4 -> 1.0 over 800 ms crosses 0.62 at (0.62-0.4)/0.6 * 800 = 293 ms;
        // the old stiffness-1500 default spring would cross within ~30 ms.
        assertTrue("alpha crossed 0.62 at $cross ms, expected 180..430 ms", cross in 180L..430L)
    }

    @Test
    fun originalLyricsLineItemSignatureAndTrailingLambdaRemainCompatible() {
        var clicks = 0
        compose.setContent {
            NocturnTheme {
                Column {
                    LyricsLineItem(
                        true,
                        false,
                        { clicks++ },
                        {},
                        { 0f },
                        Modifier.testTag("legacy-row"),
                    ) {
                        Box(
                            Modifier.size(160.dp, 48.dp).background(Color.White),
                        )
                    }
                }
            }
        }
        compose.onNodeWithTag("legacy-row").assertExists()
        compose.onAllNodes(hasClickAction()).onFirst().performClick()
        assertEquals(1, clicks)
    }
}
