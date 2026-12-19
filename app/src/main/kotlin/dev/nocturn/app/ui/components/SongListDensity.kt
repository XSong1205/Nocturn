package dev.nocturn.app.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One density scale for every full-width song list in the app.
 *
 * Playlist track lists used to run at 44 dp covers with 4 dp padding while the daily/recent lists
 * used 48 dp covers with 8 dp padding, so the same song looked like a different component on each
 * screen. These are the single compromise values between those two scales — dense enough to keep
 * ~14 rows on a 900 dp-tall phone, loose enough that the CJK title never sits on its artist line.
 *
 * Anything that renders [SongRow] in a scrolling list must read the spacing from here instead of
 * inlining its own dp literals, so the rhythm cannot drift per screen again.
 */
object SongListDensity {
    /** Leading cover thumbnail. 44 dp (old dense) .. 48 dp (old roomy) → 46 dp. */
    val coverSize = 46.dp

    /** Vertical air inside a row. Row height is therefore cover + 2 × padding = 58 dp. */
    val itemVerticalPadding = 6.dp

    /** Inner horizontal air, added to [listHorizontalPadding] for the 20 dp content inset. */
    val itemHorizontalPadding = 12.dp

    /** Outer list inset that lines the index up with the 20 dp hero/header gutters. */
    val listHorizontalPadding = 8.dp

    /** Index gutter, wide enough for three digits so every title starts on the same x. */
    val indexWidth = 26.dp

    /** Index → cover gap. */
    val indexGap = 7.dp

    /** Cover → text gap. */
    val coverGap = 11.dp

    /** Title → artist/VIP line gap. */
    val textGap = 2.dp

    /** Horizontal padding on both sides of the optional duration label (playback queue only). */
    val durationGap = 8.dp

    /** Gutter between the two columns of a wide list. */
    val pairGutter = 8.dp

    /** Extra vertical air between paired rows so the two columns read as one line. */
    val pairVerticalPadding = 2.dp

    /**
     * A paired column narrower than this squeezes the title and artist against the cover and the
     * trailing 48 dp overflow target, so wide lists stay single-column until it fits: two columns
     * need `2 × 360 + 2 × 8 + 8 = 744 dp` of list width.
     */
    val minColumnWidth = 360.dp

    /** The rail-bearing shells (Medium/Expanded) spend ~80 dp on navigation plus its inset. */
    private val railAllowance = 88.dp

    /** List width needed before two columns are legible: `2 × column + 2 × inset + gutter`. */
    val pairThreshold: Dp
        get() = minColumnWidth * 2 + listHorizontalPadding * 2 + pairGutter

    /** Window width minus the shell's navigation rail, i.e. the width lists really get. */
    fun contentWidth(windowWidth: Dp, hasRail: Boolean): Dp =
        if (hasRail) (windowWidth - railAllowance).coerceAtLeast(0.dp) else windowWidth
}
