package dev.nocturn.app.ui.components

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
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
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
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
    songListItems(
        items = songs, columns = columns,
        key = { if (columns <= 1) it.id else "$keyPrefix-pair-${it.id}" },
    ) { song, index, modifier ->
        SongRow(
            song = song,
            onClick = { onSongClick(song, songs) },
            modifier = modifier.testTag(itemTag(song, index)),
            index = index + 1,
            isPlaying = song.id == nowPlayingSongId,
            onMoreClick = { onSongMore(song) },
        )
    }
}
