package dev.nocturn.app.ui.screens.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.Lyrics

internal fun lyricsNanoTime() = System.nanoTime()
internal const val lyricsBlurAvailable = true

@Composable
internal fun PlatformLyricsContent(
    lyrics: Lyrics,
    position: IntState,
    onLineClick: ((LyricLine) -> Unit)?,
    onLineLongClick: ((Int) -> Unit)?,
    showTranslation: Boolean,
    showRomanization: Boolean,
    content: @Composable (LyricLineInteraction?) -> Unit,
) = content(null)
