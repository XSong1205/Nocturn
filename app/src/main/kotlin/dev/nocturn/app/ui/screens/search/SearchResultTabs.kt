@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.search

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.SearchTab

/**
 * Result tabs rendered as a Material tab row.
 *
 * The four result kinds are parallel sub-views of one result set, so they use the tab row rather
 * than a segmented button row or a button group: the primary indicator marks the current sub-view
 * and the row scrolls horizontally when the labels no longer fit.
 */
@Composable
internal fun SearchResultTabs(
    selected: SearchTab,
    onTabChange: (SearchTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val tabs = SearchTab.entries
    PrimaryTabRow(
        selectedTabIndex = tabs.indexOf(selected),
        modifier = modifier
            .fillMaxWidth()
            .testTag("search-tabs"),
    ) {
        tabs.forEach { tab ->
            Tab(
                selected = selected == tab,
                onClick = {
                    haptics.step()
                    onTabChange(tab)
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(searchTabTag(tab)),
                text = {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

private fun searchTabTag(tab: SearchTab): String = when (tab) {
    SearchTab.Songs -> "search-tab-songs"
    SearchTab.Playlists -> "search-tab-playlists"
    SearchTab.Albums -> "search-tab-albums"
    SearchTab.Artists -> "search-tab-artists"
}
