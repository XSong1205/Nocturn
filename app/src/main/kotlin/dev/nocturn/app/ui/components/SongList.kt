package dev.nocturn.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass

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

    /** Horizontal padding on both sides of the duration label. */
    val durationGap = 8.dp

    /** Gutter between the two columns of a wide list. */
    val pairGutter = 8.dp

    /** Extra vertical air between paired rows so the two columns read as one line. */
    val pairVerticalPadding = 2.dp

    /**
     * A paired column narrower than this squeezes the title against the duration and the two
     * trailing 48 dp targets, so wide lists stay single-column until it fits: two columns need
     * `2 × 360 + 2 × 8 + 8 = 744 dp` of list width.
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

/**
 * How many song rows share a line at the current window width.
 *
 * Rule: one row per line until the list actually offers [SongListDensity.minColumnWidth] per
 * column, then two. Deriving it from width instead of only the window class keeps a narrow window
 * (split screen, stale class override) from squeezing two columns into a phone. Every song list
 * derives its column count from here so the break happens at the same width everywhere.
 */
@Composable
fun songListColumns(): Int {
    val widthClass = LocalWindowWidthClass.current
    val windowWidth = LocalConfiguration.current.screenWidthDp.dp
    val listWidth = SongListDensity.contentWidth(
        windowWidth = windowWidth,
        hasRail = widthClass.isAtLeastMedium,
    )
    return if (listWidth >= SongListDensity.pairThreshold) 2 else 1
}

/**
 * Emits the rows of a song list with the shared [SongListDensity] rhythm.
 *
 * Callers keep ownership of tags, keys and click wiring; the width, spacing, column count and row
 * padding stay in this one place. A list must not add its own horizontal `contentPadding` — the
 * row inset already lives in [SongListDensity.listHorizontalPadding].
 */
fun LazyListScope.songListItems(
    songs: List<Song>,
    keyPrefix: String,
    nowPlayingSongId: Long?,
    likedSongIds: Set<Long>,
    onSongClick: (Song, List<Song>) -> Unit,
    onLikeClick: (Song) -> Unit,
    onSongMore: (Song) -> Unit,
    columns: Int,
    itemTag: (song: Song, index: Int) -> String,
) {
    val indexed = songs.withIndex().toList()
    if (columns <= 1) {
        items(
            items = indexed,
            key = { (_, song) -> song.id },
        ) { (index, song) ->
            SongListRow(
                song = song,
                index = index,
                tag = itemTag(song, index),
                nowPlayingSongId = nowPlayingSongId,
                likedSongIds = likedSongIds,
                songs = songs,
                onSongClick = onSongClick,
                onLikeClick = onLikeClick,
                onSongMore = onSongMore,
                modifier = Modifier.padding(horizontal = SongListDensity.listHorizontalPadding),
            )
        }
        return
    }
    items(
        items = indexed.chunked(columns),
        key = { row -> "$keyPrefix-pair-${row.first().value.id}" },
    ) { row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = SongListDensity.listHorizontalPadding,
                    vertical = SongListDensity.pairVerticalPadding,
                ),
            horizontalArrangement = Arrangement.spacedBy(SongListDensity.pairGutter),
        ) {
            row.forEach { (index, song) ->
                SongListRow(
                    song = song,
                    index = index,
                    tag = itemTag(song, index),
                    nowPlayingSongId = nowPlayingSongId,
                    likedSongIds = likedSongIds,
                    songs = songs,
                    onSongClick = onSongClick,
                    onLikeClick = onLikeClick,
                    onSongMore = onSongMore,
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** One track line wired to the shared density; [modifier] carries column weight and test tag. */
@Composable
private fun SongListRow(
    song: Song,
    index: Int,
    tag: String,
    nowPlayingSongId: Long?,
    likedSongIds: Set<Long>,
    songs: List<Song>,
    onSongClick: (Song, List<Song>) -> Unit,
    onLikeClick: (Song) -> Unit,
    onSongMore: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    SongRow(
        song = song,
        onClick = { onSongClick(song, songs) },
        modifier = modifier.testTag(tag),
        index = index + 1,
        isPlaying = song.id == nowPlayingSongId,
        isLiked = song.id in likedSongIds,
        onLikeClick = { onLikeClick(song) },
        onMoreClick = { onSongMore(song) },
    )
}
