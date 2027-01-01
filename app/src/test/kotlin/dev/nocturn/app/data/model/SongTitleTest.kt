package dev.nocturn.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongTitleTest {

    @Test
    fun plainTitleIsKeptAsMainName() {
        val parts = SongTitle.parse("晴天")
        assertEquals("晴天", parts.main)
        assertEquals("", parts.suffix)
        assertFalse(parts.hasSuffix)
    }

    @Test
    fun halfWidthTrailingParenthesesBecomeSuffix() {
        val parts = SongTitle.parse("Out of Time (feat. Eric Lumiere)")
        assertEquals("Out of Time", parts.main)
        assertEquals("(feat. Eric Lumiere)", parts.suffix)
        assertTrue(parts.hasSuffix)
        assertEquals("Out of Time ".length, parts.suffixStart)
    }

    @Test
    fun fullWidthChineseParenthesesAreRecognized() {
        val parts = SongTitle.parse("晴天（Live）")
        assertEquals("晴天", parts.main)
        assertEquals("（Live）", parts.suffix)
    }

    @Test
    fun multipleTrailingGroupsFormOneSuffix() {
        val parts = SongTitle.parse("My Mouth (la la la) (真心呓语)")
        assertEquals("My Mouth", parts.main)
        assertEquals("(la la la) (真心呓语)", parts.suffix)
        assertEquals("My Mouth ".length, parts.suffixStart)
    }

    @Test
    fun adjacentBracketsAndMixedStylesAreRecognized() {
        val parts = SongTitle.parse("夜曲(Live)（翻唱）[Remastered]")
        assertEquals("夜曲", parts.main)
        assertEquals("(Live)（翻唱）[Remastered]", parts.suffix)
    }

    @Test
    fun nestedParenthesesStayInsideTheSuffix() {
        val parts = SongTitle.parse("Song (feat. A (B))")
        assertEquals("Song", parts.main)
        assertEquals("(feat. A (B))", parts.suffix)
    }

    @Test
    fun leadingParenthesesRemainPartOfTheMainName() {
        val parts = SongTitle.parse("(Everything I Do) I Do It for You")
        assertEquals("(Everything I Do) I Do It for You", parts.main)
        assertFalse(parts.hasSuffix)

        val mixed = SongTitle.parse("(Intro) Song (Live)")
        assertEquals("(Intro) Song", mixed.main)
        assertEquals("(Live)", mixed.suffix)
    }

    @Test
    fun fullyBracketedTitleIsNotSplit() {
        val parts = SongTitle.parse("(Live)")
        assertEquals("(Live)", parts.main)
        assertFalse(parts.hasSuffix)
    }

    @Test
    fun unbalancedOrEmptyParenthesesAreNotSuffixes() {
        val unbalanced = SongTitle.parse("Song (Live")
        assertEquals("Song (Live", unbalanced.main)
        assertFalse(unbalanced.hasSuffix)

        val empty = SongTitle.parse("Song ()")
        assertEquals("Song ()", empty.main)
        assertFalse(empty.hasSuffix)
    }

    @Test
    fun trailingWhitespaceDoesNotHideTheSuffix() {
        val parts = SongTitle.parse("Sway (Cover)  ")
        assertEquals("Sway", parts.main)
        assertEquals("(Cover)", parts.suffix)
        assertEquals("Sway ".length, parts.suffixStart)
    }

    @Test
    fun suffixStartPointsAtTheOpeningBracketInOriginalText() {
        val original = "So Low (Call Me up)"
        val parts = SongTitle.parse(original)
        assertEquals("(Call Me up)", original.substring(parts.suffixStart))
    }
}
