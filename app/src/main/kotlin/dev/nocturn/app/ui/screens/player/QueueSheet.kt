@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.components.EmptyState
import dev.nocturn.app.ui.components.SongRow
import dev.nocturn.app.ui.state.PlayerUiState
import kotlinx.coroutines.launch

/**
 * Bottom-sheet view of the play queue. The current row is highlighted (and animated by
 * [dev.nocturn.app.ui.components.PlaybackBars]) and selecting any row reports its index so the
 * shell can jump the engine to it.
 */
@Composable
internal fun PlayerQueueSheet(
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onSongClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onSongMore: (Song) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded),
    )
    // Open with the current song in view, one row of context above it.
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (state.currentIndex - 1).coerceAtLeast(0),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "播放队列",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("player-queue-sheet"),
                    )
                    Text(
                        text = "共 ${state.queue.size} 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.currentIndex in state.queue.indices) {
                    TextButton(onClick = {
                        scope.launch { listState.animateScrollToItem(state.currentIndex) }
                    }) {
                        Text("定位当前 ${state.currentIndex + 1} / ${state.queue.size}")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (state.queue.isEmpty()) {
                EmptyState(
                    title = "队列是空的",
                    message = "从任意歌单开始播放，队列就会出现在这里",
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 600.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    itemsIndexed(state.queue) { index, song ->
                        SongRow(
                            song = song,
                            onClick = { onSongClick(index) },
                            index = index + 1,
                            isPlaying = index == state.currentIndex && state.playing,
                            onMoreClick = { onSongMore(song) },
                            showCover = false,
                            showDuration = true,
                        )
                    }
                }
            }
        }
    }
}
