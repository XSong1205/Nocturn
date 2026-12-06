package dev.nocturn.app.ui.screens.player

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

/** A lyrics session survives track and playback-clock updates. */
internal class LyricsImmersion {
    var hidden by mutableStateOf(false)
        private set
    var eligible by mutableStateOf(false)
    var busyControls by mutableIntStateOf(0)
    var activity by mutableIntStateOf(0)
        private set

    fun reveal() {
        hidden = false
        activity++
    }

    fun hide() {
        hidden = true
    }
}

@Composable
internal fun rememberLyricsImmersion(active: Boolean, blocked: Boolean): LyricsImmersion {
    val immersion = remember { LyricsImmersion() }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val foreground = active && lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = 4_000L,
        containsIcons = true,
        containsText = true,
        containsControls = true,
    ) ?: 4_000L
    LaunchedEffect(foreground, immersion.eligible) {
        immersion.reveal()
    }
    LaunchedEffect(foreground, immersion.eligible, blocked, immersion.busyControls, immersion.activity, timeout) {
        if (foreground && immersion.eligible && !blocked && immersion.busyControls == 0 && !immersion.hidden) {
            delay(timeout)
            immersion.hide()
        }
    }
    return immersion
}

/** Observes controls without consuming slider, button, or accessibility gestures. */
@Composable
internal fun Modifier.controlActivity(immersion: LyricsImmersion): Modifier {
    var pressed by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val busy = pressed || focused
    DisposableEffect(busy) {
        if (busy) immersion.busyControls++
        onDispose {
            if (busy) {
                immersion.busyControls--
                immersion.reveal()
            }
        }
    }
    return this
        .onFocusChanged { focused = it.hasFocus }
        .focusGroup()
        .pointerInput(immersion) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pressed = true
                try {
                    // Children may consume down or movement, so observe the physical release.
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                    } while (event.changes.any { it.pressed })
                } finally {
                    pressed = false
                    immersion.reveal()
                }
            }
        }
}

internal fun Modifier.revealOnBlankTap(
    immersion: LyricsImmersion,
    enabled: Boolean,
    minimumY: () -> Float,
): Modifier =
    pointerInput(immersion, enabled) {
        if (enabled) {
            awaitEachGesture {
                val down = awaitFirstDown()
                // A lyric click or scroll consumes this gesture before its parent sees release.
                val up = waitForUpOrCancellation()
                if (up != null && down.position.y >= minimumY()) immersion.reveal()
            }
        }
    }
