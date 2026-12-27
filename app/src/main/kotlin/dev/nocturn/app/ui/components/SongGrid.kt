package dev.nocturn.app.ui.components

import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import kotlinx.coroutines.launch

private val TileHeight = 64.dp
private val MoreButtonSize = 48.dp
private val GroupInset = 20.dp

internal fun recommendationColumns(width: Dp, fontScale: Float): Int {
    val columnWidth = SongListDensity.minColumnWidth * fontScale.coerceAtLeast(1f)
    return if (width - GroupInset * 2 >= columnWidth * 2 + SongListDensity.pairGutter) 2 else 1
}

/** A page is one or two complete columns. Swiping and the header action share the same pager. */
@Composable
fun SongGridPager(
    title: String,
    songs: List<Song>,
    onSongClick: (Song) -> Unit,
    modifier: Modifier = Modifier,
    rows: Int = 3,
    nowPlayingSongId: Long? = null,
    onSongMore: ((Song) -> Unit)? = null,
) {
    if (songs.isEmpty()) return
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = if (songs.size > rows) recommendationColumns(maxWidth, scale) else 1
        val compactHeader = maxWidth < SongListDensity.minColumnWidth * scale
        val pageSize = columns * rows
        val pageCount = (songs.size + pageSize - 1) / pageSize
        val pager = rememberPagerState { pageCount }
        val scope = rememberCoroutineScope()
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(title, Modifier.weight(1f).semantics(mergeDescendants = true) { heading() })
                if (pageCount > 1) {
                    val haptics = rememberHaptics()
                    val nextPage: () -> Unit = {
                        haptics.tap()
                        scope.launch {
                            val next = (pager.currentPage + 1) % pageCount
                            pager.animateScrollToPage(next, animationSpec = tween(220))
                        }
                    }
                    if (compactHeader) {
                        IconButton(onClick = nextPage, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Autorenew, "换一组")
                        }
                    } else {
                        TextButton(onClick = nextPage) {
                            Icon(Icons.Rounded.Autorenew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("换一组")
                        }
                    }
                }
            }
            RecommendationGroup {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxWidth(),
                    // Measure the neighbouring full page when the last one is short. This follows
                    // actual row heights, including the platform font metrics and scaled type.
                    beyondViewportPageCount = if (pageCount > 1 && songs.size % pageSize != 0) 1 else 0,
                    verticalAlignment = Alignment.Top,
                ) { page ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(SongListDensity.pairGutter),
                    ) {
                        repeat(columns) { column ->
                            Column(Modifier.weight(1f)) {
                                val start = page * pageSize + column * rows
                                for (index in start until minOf(start + rows, songs.size)) {
                                    val song = songs[index]
                                    val playing = song.id == nowPlayingSongId
                                    SongRow(
                                        song = song,
                                        isPlaying = playing,
                                        onClick = { onSongClick(song) },
                                        modifier = Modifier.testTag("song-tile-${song.id}").semantics {
                                            if (playing) stateDescription = "正在播放"
                                        },
                                        trailing = {
                                            if (playing) {
                                                PlaybackBars(playing = true, modifier = Modifier.size(18.dp, 16.dp))
                                            }
                                            if (onSongMore != null) SongTileMore(song) { onSongMore(song) }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Keep the background in place as the songs change. Each row retains its own ripple. */
@Composable
internal fun RecommendationGroup(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = GroupInset).padding(top = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(vertical = 6.dp)) { content() }
    }
}

/** Compact song row for grids: cover, title, VIP tag and artist, and a play/more action. */
@Composable
fun SongTile(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    onMoreClick: (() -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = TileHeight)
            .clip(MaterialTheme.shapes.medium)
            .clickable {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            imageUrl = song.cover,
            modifier = Modifier.size(56.dp),
            shape = MaterialTheme.shapes.small,
            seed = song.id.hashCode(),
            contentDescription = null,
            placeholderIcon = Icons.Rounded.MusicNote,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.name,
                style = MaterialTheme.typography.titleMedium,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song.isVipOnly) {
                    VipTag()
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = song.artistText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (playing) {
            PlaybackBars(playing = true, modifier = Modifier.size(width = 18.dp, height = 16.dp))
            Spacer(Modifier.width(4.dp))
        } else {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp),
            )
        }
        if (onMoreClick != null) SongTileMore(song, onMoreClick)
    }
}

@Composable
private fun SongTileMore(song: Song, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    IconButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = Modifier.size(MoreButtonSize).testTag("song-tile-more-${song.id}"),
    ) {
        Icon(
            imageVector = Icons.Rounded.MoreHoriz,
            contentDescription = "更多 · ${song.name}",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}
