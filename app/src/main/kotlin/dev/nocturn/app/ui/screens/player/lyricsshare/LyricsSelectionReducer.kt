package dev.nocturn.app.ui.screens.player.lyricsshare

import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.Song

internal const val MaxSharedLyrics = 14

internal enum class SelectionMode { Smart, Single }

internal data class LyricsSelection(
    val indices: Set<Int>,
    val mode: SelectionMode = SelectionMode.Smart,
) {
    val canExport get() = indices.isNotEmpty()

    /** Indices are positions in the filtered list. A rejected extension is always atomic. */
    fun toggle(index: Int): LyricsSelection? {
        if (index in indices) return copy(indices = indices - index)
        val additions = when {
            indices.isEmpty() || mode == SelectionMode.Single -> index..index
            index < indices.min() -> index until indices.min()
            index > indices.max() -> (indices.max() + 1)..index
            else -> index..index
        }
        // Check before allocating a range of potentially thousands of rows.
        if (additions.last - additions.first + 1 > MaxSharedLyrics - indices.size) return null
        return copy(indices = indices + additions)
    }
}

private val timestamp = Regex(
    """(?:[\[<]?(?:\d{1,2}:)?\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?[\]>]?|\[\d+,\d+]|\(\d+,\d+(?:,\d+)?\))\s*""",
)
private val interlude = Regex(
    """间奏|間奏|前奏|尾奏|纯音乐(?:[，,]?\s*请欣赏)?|純音樂(?:[，,]?\s*請欣賞)?|instrumental|interlude""",
    RegexOption.IGNORE_CASE,
)

internal fun LyricLine.isShareable(): Boolean {
    val original = text.trim()
    val core = original.trim { it.isWhitespace() || it in "[]()（）【】·.。…♪♫♬♩*-—~～\u200B\uFEFF" }
    if (core.isEmpty() || interlude.matches(core)) return false
    // Iterate adjacent LRC/YRC tags without recursive regex backtracking on malformed input.
    var offset = 0
    while (offset < original.length) {
        val tag = timestamp.matchAt(original, offset) ?: return true
        offset = tag.range.last + 1
    }
    return false
}

internal data class ShareLine(
    val sourceIndex: Int,
    val original: String,
    val translation: String?,
    val romanization: String?,
)

/** An immutable document, independent of playback samples, the next track and editor state. */
internal class LyricsShareSnapshot private constructor(
    val songId: Long,
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val lines: List<ShareLine>,
    val anchor: Int,
) {
    val hasTranslation = lines.any { it.translation != null }
    val hasRomanization = lines.any { it.romanization != null }

    fun selected(selection: LyricsSelection): List<ShareLine> =
        selection.indices.sorted().map(lines::get)

    companion object {
        fun create(song: Song, lyrics: Lyrics, sourceIndex: Int): LyricsShareSnapshot? {
            if (lyrics.lines.getOrNull(sourceIndex)?.isShareable() != true) return null
            val lines = lyrics.lines.mapIndexedNotNull { index, line ->
                if (!line.isShareable()) return@mapIndexedNotNull null
                ShareLine(
                    index, line.text.trim(),
                    line.translation?.trim()?.ifEmpty { null },
                    line.romanization?.trim()?.ifEmpty { null },
                )
            }
            return LyricsShareSnapshot(
                song.id, song.name, song.artistText, song.cover, lines,
                anchor = lines.indexOfFirst { it.sourceIndex == sourceIndex },
            )
        }
    }
}

internal enum class ArtworkRatio(val label: String, val height: Int?) {
    Auto("自适应", null),
    Square("1:1", 1080),
    Portrait("3:4", 1440),
    Story("9:16", 1920),
}

internal data class ArtworkOptions(
    val translation: Boolean,
    val romanization: Boolean,
    val ratio: ArtworkRatio = ArtworkRatio.Auto,
)
