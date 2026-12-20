package dev.nocturn.app.ui.screens.player

import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.ui.components.rememberHaptics

internal fun lyricsNanoTime() = SystemClock.elapsedRealtimeNanos()
internal val lyricsBlurAvailable get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
internal fun PlatformLyricsContent(
    lyrics: Lyrics,
    position: IntState,
    onLineClick: ((LyricLine) -> Unit)?,
    onLineLongClick: ((Int) -> Unit)?,
    showTranslation: Boolean,
    showRomanization: Boolean,
    content: @Composable (LyricLineInteraction?) -> Unit,
) {
    val latestLongClick by rememberUpdatedState(onLineLongClick)
    val haptics by rememberUpdatedState(rememberHaptics())
    val presses = if (onLineLongClick == null) null else remember(lyrics) {
        LyricLinePresses { index ->
            latestLongClick?.let { share ->
                haptics.tap()
                share(index)
            }
        }
    }
    Box(Modifier.fillMaxSize().then(presses?.viewport ?: Modifier)) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            content(presses?.let { handler ->
                { index, click ->
                    with(handler) { Modifier.line(index, lyrics.lines[index], click, showTranslation, showRomanization) }
                }
            })
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val compact = maxHeight < 320.dp || maxWidth < 300.dp
                val typography = MaterialTheme.typography
                LegacyLyricsView(
                    lyrics, position, onLineClick, showTranslation, showRomanization,
                    typography.lyricLineStyle(compact),
                    typography.lyricCaptionStyle(compact, MaterialTheme.colorScheme.onSurface),
                    presses,
                )
            }
        }
    }
}
