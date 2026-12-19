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
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass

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
    onSongClick: (Song, List<Song>) -> Unit,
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
                songs = songs,
                onSongClick = onSongClick,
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
                    songs = songs,
                    onSongClick = onSongClick,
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
    songs: List<Song>,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    SongRow(
        song = song,
        onClick = { onSongClick(song, songs) },
        modifier = modifier.testTag(tag),
        index = index + 1,
        isPlaying = song.id == nowPlayingSongId,
        onMoreClick = { onSongMore(song) },
    )
}
