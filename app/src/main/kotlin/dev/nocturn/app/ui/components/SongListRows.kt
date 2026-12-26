package dev.nocturn.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** One indexed layout for remote songs and desktop file-backed tracks, without copying the list. */
fun <T> LazyListScope.songListItems(
    items: List<T>,
    columns: Int,
    key: (T) -> Any,
    row: @Composable (item: T, index: Int, modifier: Modifier) -> Unit,
) {
    val count = columns.coerceAtLeast(1)
    items((items.size + count - 1) / count, key = { key(items[it * count]) }) { line ->
        if (count == 1) {
            row(items[line], line, Modifier.padding(horizontal = SongListDensity.listHorizontalPadding))
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(
                    horizontal = SongListDensity.listHorizontalPadding,
                    vertical = SongListDensity.pairVerticalPadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(SongListDensity.pairGutter),
            ) {
                repeat(count) { column ->
                    val index = line * count + column
                    if (index < items.size) row(items[index], index, Modifier.weight(1f))
                    else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
