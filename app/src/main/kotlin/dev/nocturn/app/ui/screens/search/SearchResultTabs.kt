@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.search

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.SearchTab

@Composable
internal fun SearchResultTabs(
    selected: SearchTab,
    onTabChange: (SearchTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val tabs = SearchTab.entries
    SingleChoiceSegmentedButtonRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("search-tabs"),
    ) {
        tabs.forEachIndexed { index, tab ->
            SegmentedButton(
                selected = selected == tab,
                onClick = {
                    haptics.step()
                    onTabChange(tab)
                },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                icon = {},
                label = { Text(tab.label, maxLines = 1) },
                modifier = Modifier.heightIn(min = 48.dp).testTag(searchTabTag(tab)),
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
