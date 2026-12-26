package dev.nocturn.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.SongListDensity
import dev.nocturn.app.ui.screens.search.SearchResultTabs
import dev.nocturn.app.ui.state.SearchTab

@Composable
internal fun SearchContent(ui: DesktopState) {
    val search = ui.search
    val page = search.page
    if (ui.editing && search.suggestions.value.isNotEmpty()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(search.suggestions.value) { word -> SuggestionChip({ ui.search(word) }, { Text(word) }) }
        }
    }
    if (search.submitted.isEmpty()) {
        SearchLanding(ui)
        return
    }
    SearchResultTabs(search.tab, search::select, Modifier.padding(horizontal = 8.dp))
    if (search.tab == SearchTab.Songs) {
        TrackList(ui)
        return
    }
    val collections = page.value.collections
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth >= SongListDensity.pairThreshold * LocalDensity.current.fontScale) 2 else 1
        LazyColumn(
            Modifier.fillMaxSize(), state = search.scroll,
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            collectionRows(collections, ui, columns)
            if (collections.isEmpty()) item {
                PageStatus(page, "没有找到匹配的${search.tab.label}", page::retry)
            } else item {
                PageFooter(page, page.value.nextOffset != null) { search.load(more = page.value.nextOffset != null) }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(search.scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun SearchLanding(ui: DesktopState) {
    val data = ui.library.data
    val hot = ui.search.hot
    val scroll = ui.lists.getValue(Destination.Search)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = scroll) {
            if (data.searches.isNotEmpty()) item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Section("搜索历史")
                    TextButton({ ui.library.save(ui.library.data.copy(searches = emptyList())) }) { Text("清空历史") }
                }
                FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    data.searches.forEach { word ->
                        SuggestionChip({ ui.search(word) }, { Text(word, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
            }
            item { Section("热搜榜") }
            if (hot.value.isEmpty()) item {
                PageStatus(hot, "输入关键词，按回车搜索") { ui.search.load() }
            }
            itemsIndexed(hot.value.take(20)) { i, word ->
                ListItem(
                    leadingContent = { Text((i + 1).toString(), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { ui.search(word) },
                ) { Text(word) }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

internal fun LazyListScope.collectionRows(items: List<Playlist>, ui: DesktopState, columns: Int) {
    items((items.size + columns - 1) / columns, key = { "collection-${items[it * columns].id}" }) { row ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(columns) { column ->
                val item = items.getOrNull(row * columns + column)
                if (item == null) Spacer(Modifier.weight(1f))
                else CollectionRow(ui, item, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CollectionRow(ui: DesktopState, item: Playlist, modifier: Modifier) {
    Surface(
        onClick = { ui.open(item) }, modifier = modifier, shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoverArt(
                item.cover, Modifier.size(56.dp),
                shape = if (item.type == CollectionType.Artist) CircleShape else MaterialTheme.shapes.small,
            )
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (item.subtitle.isNotEmpty()) {
                    Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            when {
                ui.loadingCard == item.id -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
                item.type == CollectionType.Artist -> Icon(Icons.Outlined.ChevronRight, null)
                else -> ActionIcon(Icons.Filled.PlayArrow, "播放 " + item.name) { ui.playCard(item) }
            }
        }
    }
}
