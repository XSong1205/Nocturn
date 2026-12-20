package dev.nocturn.app.ui

import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.player.lyricsshare.LyricsSelection
import dev.nocturn.app.ui.screens.player.lyricsshare.LyricsShareSnapshot
import dev.nocturn.app.ui.screens.player.lyricsshare.MaxSharedLyrics
import dev.nocturn.app.ui.screens.player.lyricsshare.SelectionMode
import dev.nocturn.app.ui.screens.player.lyricsshare.isShareable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSelectionReducerTest {
    @Test
    fun extendsBothWaysWithoutRefillingHolesUntilExplicitlyTapped() {
        var selection = LyricsSelection(setOf(5))
        fun tap(index: Int, expected: Set<Int>) {
            selection = checkNotNull(selection.toggle(index))
            assertEquals(expected, selection.indices)
        }
        tap(6, setOf(5, 6))
        tap(9, (5..9).toSet())
        tap(7, setOf(5, 6, 8, 9))
        tap(3, (3..9).toSet() - 7)
        tap(11, (3..11).toSet() - 7)
        tap(7, (3..11).toSet())
        tap(3, (4..11).toSet())
        tap(2, (2..11).toSet())
    }

    @Test
    fun freeSelectionModeKeepsSelectionAndClearResetsAnchor() {
        val initial = LyricsSelection(setOf(1, 2))
        val single = initial.copy(mode = SelectionMode.Single)
        val disjoint = checkNotNull(single.toggle(12))
        assertEquals(setOf(1, 2, 12), disjoint.indices)
        assertEquals(setOf(1, 2, 7, 12), disjoint.copy(mode = SelectionMode.Smart).toggle(7)?.indices)
        val empty = checkNotNull(LyricsSelection(setOf(2)).toggle(2))
        assertFalse(empty.canExport)
        assertEquals(setOf(35), empty.toggle(35)?.indices)
        assertEquals((31..35).toSet(), empty.toggle(35)?.toggle(31)?.indices)
    }

    @Test
    fun exceedingLimitRejectsTheEntireRangeInBothDirections() {
        val initial = LyricsSelection(setOf(20))
        assertNull(initial.toggle(20 + MaxSharedLyrics))
        assertNull(initial.toggle(20 - MaxSharedLyrics))
        val full = checkNotNull(initial.toggle(20 + MaxSharedLyrics - 1))
        assertEquals(14, full.indices.size)
        assertNull(full.toggle(19))
        assertNull(full.copy(mode = SelectionMode.Single).toggle(50))
        val missing = checkNotNull(full.toggle(25))
        assertEquals(14, missing.toggle(19)?.indices?.size)
        assertNull(missing.toggle(18))
        assertEquals(13, missing.indices.size)
    }

    @Test
    fun ignoresTimeAndInterludePlaceholdersButKeepsDuplicateOriginalIndicesInSongOrder() {
        val invalid = listOf("", "  ", "[00:17.20]", "[01:02.30][02:03.40]", "1:23", "[241,231]",
            "（间奏）", "[Instrumental]", "纯音乐，请欣赏", "纯音乐，请欣赏。", "【間奏】", "···", "♪ ♫", "…",
            "[00:01.000] ".repeat(1000), "<00:00:03.06>", "(123,311,0)", "\u200B")
        for (text in invalid) assertFalse(text, LyricLine(0, text).isShareable())
        for (text in listOf("不到 1:23", "[00:01.02]词", "音乐间奏之后", "2026")) {
            assertTrue(text, LyricLine(0, text).isShareable())
        }
        val lyrics = Lyrics(listOf(
            LyricLine(0, "same", "译文"),
            LyricLine(0, "  "),
            LyricLine(0, "same", romanization = "音译"),
            LyricLine(0, "最后一句"),
        ))
        val song = PreviewData.songs.first()
        assertNull(LyricsShareSnapshot.create(song, lyrics, 1))
        assertNull(LyricsShareSnapshot.create(song, lyrics, -1))
        val document = checkNotNull(LyricsShareSnapshot.create(song, lyrics, 2))
        val selection = LyricsSelection(setOf(document.anchor))
        assertEquals(1, document.anchor)
        assertEquals(2, document.selected(selection).single().sourceIndex)
        assertTrue(document.hasTranslation && document.hasRomanization)
        val all = checkNotNull(selection.toggle(2)?.toggle(0))
        assertEquals(listOf(0, 2, 3), document.selected(all).map { it.sourceIndex })
    }
}
