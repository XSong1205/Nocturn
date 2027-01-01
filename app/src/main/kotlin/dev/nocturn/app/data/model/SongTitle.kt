package dev.nocturn.app.data.model

/**
 * A song title split into its main name and the trailing bracketed annotations that providers
 * append to it, such as "(Live)", "（翻唱）" or "[Remastered]".
 *
 * [suffixStart] is the index of the first character of [suffix] in the original string, so a
 * renderer can style the annotation without rebuilding or rewriting the title text.
 */
data class SongTitleParts(
    val main: String,
    val suffix: String = "",
    val suffixStart: Int = -1,
) {
    val hasSuffix: Boolean get() = suffix.isNotEmpty()
}

/**
 * NetEase-style song title recognition.
 *
 * Only balanced bracket groups at the very end of the title are treated as auxiliary info. That
 * keeps a parenthetical that belongs to the name itself — "(Everything I Do) I Do It for You" —
 * in [SongTitleParts.main], while titles like "My Mouth (la la la) (真心呓语)" expose every
 * trailing group as one annotation. Both half-width and full-width Chinese brackets are supported
 * and nested brackets are matched by depth.
 */
object SongTitle {
    private val CLOSING_TO_OPENING = mapOf(
        ')' to '(',
        '）' to '（',
        ']' to '[',
        '】' to '【',
        '}' to '{',
        '｝' to '｛',
        '〕' to '〔',
        '」' to '「',
        '』' to '『',
    )

    fun parse(raw: String): SongTitleParts {
        if (raw.isBlank()) return SongTitleParts(raw)
        // Only trailing whitespace is ignored; indices stay aligned with [raw].
        val text = raw.trimEnd()
        var cut = text.length
        var cursor = text.length
        while (cursor > 0) {
            var end = cursor
            while (end > 0 && text[end - 1].isWhitespace()) end--
            if (end == 0) break
            val closer = text[end - 1]
            val opener = CLOSING_TO_OPENING[closer] ?: break
            val open = matchingOpener(text, end - 1, opener, closer) ?: break
            if (text.substring(open + 1, end - 1).isBlank()) break
            cut = open
            cursor = open
        }
        if (cut == text.length) return SongTitleParts(text)
        val main = text.substring(0, cut).trimEnd()
        val suffix = text.substring(cut).trimEnd()
        // A title that is only a bracketed phrase has no main name to emphasise.
        if (main.isEmpty() || suffix.isEmpty()) return SongTitleParts(text)
        return SongTitleParts(main = main, suffix = suffix, suffixStart = cut)
    }

    private fun matchingOpener(text: String, closerIndex: Int, opener: Char, closer: Char): Int? {
        var depth = 1
        var index = closerIndex - 1
        while (index >= 0) {
            val char = text[index]
            if (char == closer) {
                depth++
            } else if (char == opener) {
                depth--
                if (depth == 0) return index
            }
            index--
        }
        return null
    }
}
