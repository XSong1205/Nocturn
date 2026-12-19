package dev.nocturn.app.data

import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.LyricWord
import dev.nocturn.app.data.model.Lyrics

internal fun List<dev.nocturn.localapi.client.LyricLine>.toPlayerLyrics(): Lyrics {
    val lines = mapNotNull { line ->
        val text = line.text.trim()
        if (text.isEmpty()) return@mapNotNull null
        LyricLine(
            startMs = line.startTimeMs.coerceAtLeast(0L),
            text = text,
            translation = line.translation?.trim()?.takeIf { it.isNotEmpty() },
            durationMs = line.durationMs,
            words = line.words.map { LyricWord(it.startTimeMs, it.durationMs, it.text) },
            romanization = line.romanization?.trim()?.takeIf { it.isNotEmpty() },
        )
    }.sortedBy { it.startMs }
    return if (lines.isEmpty()) Lyrics.EMPTY else Lyrics(lines)
}
