package dev.nocturn.app.ui.screens.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.ui.screens.player.lyricsshare.isShareable

private const val HoldMillis = 500L

/**
 * A row reports the actual hit during Main, before its clickable consumes down. The stationary
 * viewport owns the timer and measures motion there, so a moving (even recycled) row cannot
 * change the target or manufacture finger travel. No touch coordinates are used to find a row.
 */
internal class LyricLinePresses(private val share: (Int) -> Unit) {
    private var hit = -1
    private val pressed = mutableIntStateOf(-1)

    val viewport = Modifier.pointerInput(this) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            hit = -1
            awaitPointerEvent(PointerEventPass.Main)
            val index = hit
            if (index < 0) return@awaitEachGesture
            pressed.intValue = index
            val outcome = try {
                if ((currentEvent.motionEvent?.pointerCount ?: 1) > 1) Outcome.Cancel
                else withTimeoutOrNull(HoldMillis) { trackPress(down) } ?: Outcome.Share
            } finally {
                pressed.intValue = -1
            }
            if (outcome == Outcome.Tap) return@awaitEachGesture
            if (outcome == Outcome.Share) share(index)

            // End the pending click before release reaches clickable. Cancelled drags keep
            // all their motion events for scrollable and the player's parent gestures.
            while (true) {
                val change = currentEvent.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed || outcome == Outcome.Share) change.consume()
                if (!change.pressed) break
                awaitPointerEvent(PointerEventPass.Initial)
            }
        }
    }

    @Composable
    fun Modifier.line(
        index: Int,
        line: LyricLine,
        click: (() -> Unit)?,
        showTranslation: Boolean,
        showRomanization: Boolean,
    ): Modifier {
        val action = if (click == null) this else clickable(onClick = click)
        if (!remember(line) { line.isShareable() }) return action
        val label = remember(line, showTranslation, showRomanization) {
            listOfNotNull(
                line.text,
                line.translation?.takeIf { showTranslation },
                line.romanization?.takeIf { showRomanization },
            ).joinToString("\n")
        }
        val feedback = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        return action
            .semantics {
                contentDescription = label
                onLongClick("分享歌词") { share(index); true }
            }
            .drawBehind { if (pressed.intValue == index) drawRect(feedback) }
            .pointerInput(this@LyricLinePresses, index) {
                awaitEachGesture {
                    awaitFirstDown()
                    hit = index
                }
            }
    }

    private enum class Outcome { Tap, Share, Cancel }

    private suspend fun AwaitPointerEventScope.trackPress(down: PointerInputChange): Outcome {
        val slop = viewConfiguration.touchSlop
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.singleOrNull() ?: return Outcome.Cancel
            // Compose filters changes by hit path. A second finger can be over the player chrome.
            if ((event.motionEvent?.pointerCount ?: 1) > 1 || change.id != down.id || change.isConsumed ||
                (change.position - down.position).getDistance() > slop ||
                change.historical.any { (it.position - down.position).getDistance() > slop }
            ) return Outcome.Cancel
            if (change.uptimeMillis - down.uptimeMillis >= HoldMillis) return Outcome.Share
            if (!change.pressed) return Outcome.Tap
            if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) return Outcome.Cancel
        }
    }
}
