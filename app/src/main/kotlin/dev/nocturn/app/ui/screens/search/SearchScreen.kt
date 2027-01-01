@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.AlbumSummary
import dev.nocturn.app.data.model.ArtistSummary
import dev.nocturn.app.data.model.DefaultSearchKeyword
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.EmptyState
import dev.nocturn.app.ui.components.LocalBottomChromePadding
import dev.nocturn.app.ui.components.PlaylistCard
import dev.nocturn.app.ui.components.ScreenError
import dev.nocturn.app.ui.components.ScreenLoading
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.songListColumns
import dev.nocturn.app.ui.components.songListItems
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.SearchTab
import dev.nocturn.app.ui.state.SearchUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.util.formatCount

private const val DEFAULT_SEARCH_PLACEHOLDER = "搜索歌曲、歌手、歌单或专辑"

/**
 * Search screen built from the Material 3 Expressive search components.
 *
 * Collapsed, the standard [SearchBar] pill rests above the discover landing page (hot keywords
 * and local history). Tapping it hands the same [SearchBarState] to
 * [ExpandedFullScreenSearchBar], which grows out of the pill into a full-screen surface and hosts
 * suggestions or tabbed results; the landing page stays behind that surface, so the two never
 * draw the same content on top of each other.
 *
 * Input affordances follow the M3 search pattern: the leading slot is the search glyph while
 * collapsed and a back arrow that steps back while expanded, the trailing slot only ever holds
 * the clear action, and committing a keyword drops the keyboard so results are never hidden
 * behind it.
 */
@Composable
fun SearchScreen(
    state: SearchUiState,
    modifier: Modifier = Modifier,
    onQueryChange: (String) -> Unit = {},
    onSearch: (String) -> Unit = {},
    onSuggestionClick: (String) -> Unit = {},
    onHotClick: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onRemoveHistory: (String) -> Unit = {},
    onTabChange: (SearchTab) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onSongClick: (Song, List<Song>) -> Unit = { _, _ -> },
    onSongMore: (Song) -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onAlbumClick: (Long) -> Unit = {},
    onArtistClick: (Long) -> Unit = {},
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onExpand: () -> Unit = {},
    onCollapse: () -> Unit = {},
) {
    val haptics = rememberHaptics()
    val focusManager = LocalFocusManager.current
    val textFieldState = rememberTextFieldState(state.query)
    // Results live inside the expanded surface, so a committed keyword keeps the bar expanded
    // even when the hoisted flag has not caught up yet.
    val wantsExpanded = state.expanded || state.submittedKeyword != null
    val searchBarState = rememberSearchBarState(
        initialValue = if (wantsExpanded) SearchBarValue.Expanded else SearchBarValue.Collapsed,
    )

    // Hoisted state -> M3 component state.
    LaunchedEffect(wantsExpanded) {
        if (wantsExpanded) {
            searchBarState.animateToExpanded()
        } else {
            searchBarState.animateToCollapsed()
        }
    }

    // M3 component state -> hoisted state.
    val currentExpanded by rememberUpdatedState(state.expanded)
    LaunchedEffect(searchBarState) {
        snapshotFlow { searchBarState.targetValue }.collect { target ->
            val localExpanded = target == SearchBarValue.Expanded
            if (localExpanded != currentExpanded) {
                if (localExpanded) onExpand() else onCollapse()
            }
        }
    }

    // Hoisted query -> text field.
    LaunchedEffect(state.query) {
        if (textFieldState.text.toString() != state.query) {
            textFieldState.setTextAndPlaceCursorAtEnd(state.query)
        }
    }

    // Text field -> hoisted query.
    val currentQuery by rememberUpdatedState(state.query)
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { value ->
            if (value != currentQuery) onQueryChange(value)
        }
    }

    // Committing a keyword always releases the keyboard, so results are visible right away.
    val commitSearch: (String) -> Unit = { keyword ->
        focusManager.clearFocus()
        onSearch(keyword)
    }
    val pickSuggestion: (String) -> Unit = { keyword ->
        focusManager.clearFocus()
        onSuggestionClick(keyword)
    }
    val pickHot: (String) -> Unit = { keyword ->
        focusManager.clearFocus()
        onHotClick(keyword)
    }

    val collapsedInputField = @Composable {
        SearchInputField(
            textFieldState = textFieldState,
            searchBarState = searchBarState,
            defaultKeyword = state.defaultKeyword,
            expanded = false,
            onSearch = commitSearch,
            onClear = {
                haptics.tap()
                onQueryChange("")
            },
            onExit = {},
            modifier = Modifier.testTag("search-input"),
        )
    }
    val expandedInputField = @Composable {
        SearchInputField(
            textFieldState = textFieldState,
            searchBarState = searchBarState,
            defaultKeyword = state.defaultKeyword,
            expanded = true,
            onSearch = commitSearch,
            onClear = {
                haptics.tap()
                onQueryChange("")
            },
            onExit = {
                haptics.tap()
                focusManager.clearFocus()
                onBack()
            },
            modifier = Modifier.testTag("search-expanded-input"),
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("search-screen-root"),
    ) {
        SearchBar(
            state = searchBarState,
            inputField = collapsedInputField,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .testTag("search-top-bar"),
        )

        SearchExploreContent(
            state = state,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            topPadding = 4.dp,
            onSuggestionClick = { keyword ->
                onExpand()
                pickSuggestion(keyword)
            },
            onHotClick = { keyword ->
                onExpand()
                pickHot(keyword)
            },
            onClearHistory = onClearHistory,
            onRemoveHistory = onRemoveHistory,
            onQueryChange = { keyword ->
                onExpand()
                onQueryChange(keyword)
            },
        )
    }

    ExpandedFullScreenSearchBar(
        state = searchBarState,
        inputField = expandedInputField,
        modifier = Modifier.testTag("search-expanded"),
    ) {
        // The expanded surface dismisses itself on back; results step back to suggestions first
        // so a single gesture is always visible.
        BackHandler(enabled = state.submittedKeyword != null) { onBack() }

        // The expanded surface focuses its input field on entry. Results must not open behind the
        // keyboard, so that focus is dropped on the next frame once a keyword is committed.
        LaunchedEffect(state.submittedKeyword) {
            if (state.submittedKeyword != null) {
                withFrameNanos { }
                focusManager.clearFocus()
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding(),
        ) {
            CompositionLocalProvider(LocalBottomChromePadding provides 16.dp) {
                if (state.submittedKeyword == null) {
                    SearchExploreContent(
                        state = state,
                        modifier = Modifier.fillMaxSize(),
                        historyAsRows = true,
                        onSuggestionClick = pickSuggestion,
                        onHotClick = pickHot,
                        onClearHistory = onClearHistory,
                        onRemoveHistory = onRemoveHistory,
                        onQueryChange = onQueryChange,
                    )
                } else {
                    SearchResultsContent(
                        state = state,
                        modifier = Modifier.fillMaxSize(),
                        onTabChange = onTabChange,
                        onLoadMore = onLoadMore,
                        onRetry = onRetry,
                        onSongClick = onSongClick,
                        onSongMore = onSongMore,
                        onPlaylistClick = onPlaylistClick,
                        onAlbumClick = onAlbumClick,
                        onArtistClick = onArtistClick,
                        onBack = onBack,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Search bar input
// ---------------------------------------------------------------------------------------------

/**
 * The input field shared by the collapsed pill and the expanded surface.
 *
 * [expanded] only changes the affordances, never the text: the leading slot becomes the back
 * arrow that steps back out of the search, and the trailing slot gains the clear action. The
 * collapsed pill keeps the plain search glyph, since the whole pill is the tap target there.
 */
@Composable
private fun SearchInputField(
    textFieldState: TextFieldState,
    searchBarState: SearchBarState,
    defaultKeyword: DefaultSearchKeyword?,
    expanded: Boolean,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val placeholderText = defaultKeyword?.display?.takeIf { it.isNotBlank() }
        ?: defaultKeyword?.keyword?.takeIf { it.isNotBlank() }
        ?: DEFAULT_SEARCH_PLACEHOLDER
    val trailingIcon: (@Composable () -> Unit)? = if (expanded && textFieldState.text.isNotEmpty()) {
        {
            IconButton(onClick = onClear, modifier = Modifier.testTag("search-clear-query")) {
                Icon(
                    Icons.Filled.Cancel,
                    contentDescription = "清除搜索内容",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    } else {
        null
    }
    SearchBarDefaults.InputField(
        textFieldState = textFieldState,
        searchBarState = searchBarState,
        onSearch = { keyword ->
            val effective = keyword.trim().ifEmpty { defaultKeyword?.keyword?.trim().orEmpty() }
            if (effective.isNotBlank()) onSearch(effective)
        },
        modifier = modifier,
        placeholder = {
            Text(
                text = placeholderText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            if (expanded) {
                IconButton(onClick = onExit, modifier = Modifier.testTag("search-expanded-close")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "退出搜索")
                }
            } else {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        },
        trailingIcon = trailingIcon,
    )
}

// ---------------------------------------------------------------------------------------------
// Explore content: suggestions, hot keywords and local history
// ---------------------------------------------------------------------------------------------

/**
 * The explore surface used by both states: the landing page under the collapsed pill and the body
 * of the expanded surface. Only one of the two is on screen at a time.
 *
 * With an active query it lists the direct "search for …" entry, live suggestions and matching
 * history. Without one it shows ranked hot keywords and the local history — as chips on the
 * landing page and as rows with a per-item delete action inside the expanded surface.
 */
@Composable
private fun SearchExploreContent(
    state: SearchUiState,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
    scrollState: ScrollState = rememberScrollState(),
    historyAsRows: Boolean = false,
    onSuggestionClick: (String) -> Unit,
    onHotClick: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRemoveHistory: (String) -> Unit,
    onQueryChange: (String) -> Unit,
) {
    val haptics = rememberHaptics()
    val query = state.query.trim()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
            .testTag("search-explore"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 840.dp),
        ) {
            Spacer(Modifier.height(topPadding))
            if (query.isNotEmpty()) {
                SearchSectionTitle(title = "搜索建议")
                Spacer(Modifier.height(2.dp))

                DirectQueryRow(
                    query = query,
                    onClick = {
                        haptics.tap()
                        onSuggestionClick(query)
                    },
                )

                state.suggestions.forEach { keyword ->
                    SuggestionRow(
                        keyword = keyword,
                        query = query,
                        onClick = {
                            haptics.tap()
                            onSuggestionClick(keyword)
                        },
                        onFillQuery = {
                            haptics.tap()
                            onQueryChange(keyword)
                        },
                    )
                }

                val matchingHistory = state.history.filter {
                    it.contains(query, ignoreCase = true) &&
                        !it.equals(query, ignoreCase = true) &&
                        it !in state.suggestions
                }
                if (matchingHistory.isNotEmpty()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    SearchSectionTitle(title = "历史匹配")
                    Spacer(Modifier.height(2.dp))
                    matchingHistory.forEach { keyword ->
                        SuggestionRow(
                            keyword = keyword,
                            query = query,
                            icon = Icons.Filled.History,
                            onClick = {
                                haptics.tap()
                                onSuggestionClick(keyword)
                            },
                            onFillQuery = {
                                haptics.tap()
                                onQueryChange(keyword)
                            },
                        )
                    }
                }
            } else {
                if (state.hotKeywords.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    SearchSectionTitle(title = "热门搜索")
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.hotKeywords.forEachIndexed { index, keyword ->
                            HotKeywordChip(
                                rank = index + 1,
                                keyword = keyword,
                                onClick = {
                                    haptics.tap()
                                    onHotClick(keyword)
                                },
                                modifier = Modifier.testTag("search-hot"),
                            )
                        }
                    }
                }

                if (state.history.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SearchSectionTitle(
                        title = "搜索历史",
                        trailing = {
                            TextButton(
                                onClick = {
                                    haptics.tap()
                                    onClearHistory()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("search-clear-history"),
                            ) {
                                Text("清空")
                            }
                        },
                    )
                    if (historyAsRows) {
                        Spacer(Modifier.height(2.dp))
                        state.history.forEach { keyword ->
                            HistoryRow(
                                keyword = keyword,
                                onClick = {
                                    haptics.tap()
                                    onHotClick(keyword)
                                },
                                onRemove = {
                                    haptics.tap()
                                    onRemoveHistory(keyword)
                                },
                            )
                        }
                    } else {
                        Spacer(Modifier.height(2.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            state.history.forEach { keyword ->
                                SuggestionChip(
                                    onClick = {
                                        haptics.tap()
                                        onHotClick(keyword)
                                    },
                                    label = {
                                        Text(
                                            text = keyword,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    icon = {
                                        Icon(
                                            Icons.Filled.History,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    modifier = Modifier.testTag("search-history"),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(bottomContentPadding(24.dp)))
        }
    }
}

/** "Search for …" entry that always commits exactly what the user typed. */
@Composable
private fun DirectQueryRow(
    query: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    ListItem(
        onClick = onClick,
        modifier = modifier.testTag("search-direct-query"),
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = colors.primary,
            leadingContentColor = colors.primary,
            trailingContentColor = colors.primary,
        ),
        contentPadding = PaddingValues(horizontal = 4.dp),
        leadingContent = {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingContent = {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Text(
            text = "搜索「$query」",
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Hot keyword chip with its rank. The top three carry the accent colour and weight so the
 * ranking reads without a separate leaderboard list.
 */
@Composable
private fun HotKeywordChip(
    rank: Int,
    keyword: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val top = rank <= 3
    SuggestionChip(
        onClick = onClick,
        label = {
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = if (top) colors.primary else colors.onSurfaceVariant,
                            fontWeight = if (top) FontWeight.Bold else FontWeight.Medium,
                        ),
                    ) {
                        append(rank.toString())
                    }
                    append("  ")
                    append(keyword)
                },
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
        },
        icon = if (rank == 1) {
            {
                Icon(
                    Icons.AutoMirrored.Filled.TrendingUp,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            null
        },
        modifier = modifier,
    )
}

@Composable
private fun SuggestionRow(
    keyword: String,
    query: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Filled.Search,
    onFillQuery: (() -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    ListItem(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier.testTag("search-suggestion"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(horizontal = 4.dp),
        leadingContent = {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingContent = {
            if (onFillQuery != null) {
                IconButton(
                    onClick = {
                        haptics.tap()
                        onFillQuery()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("search-suggestion-fill"),
                ) {
                    Icon(
                        Icons.Filled.NorthWest,
                        contentDescription = "填入搜索框",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
    ) {
        Text(
            text = highlightKeyword(keyword, query, MaterialTheme.colorScheme.primary),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** History entry with a per-item delete action, used inside the expanded surface. */
@Composable
private fun HistoryRow(
    keyword: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    ListItem(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier.testTag("search-history-row"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(horizontal = 4.dp),
        leadingContent = {
            Icon(
                Icons.Filled.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingContent = {
            IconButton(
                onClick = {
                    haptics.tap()
                    onRemove()
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("search-history-remove"),
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "删除「$keyword」",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
    ) {
        Text(
            text = keyword,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Emphasises every occurrence of [query] inside [text] so the match is visible while typing. */
private fun highlightKeyword(text: String, query: String, color: Color): AnnotatedString {
    val needle = query.trim()
    if (needle.isEmpty()) return AnnotatedString(text)
    val haystack = text.lowercase()
    val lowerNeedle = needle.lowercase()
    return buildAnnotatedString {
        var start = 0
        while (true) {
            val index = haystack.indexOf(lowerNeedle, start)
            if (index < 0) {
                append(text.substring(start))
                break
            }
            append(text.substring(start, index))
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) {
                append(text.substring(index, index + lowerNeedle.length))
            }
            start = index + lowerNeedle.length
        }
    }
}

@Composable
private fun SearchSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        trailing?.invoke()
    }
}

// ---------------------------------------------------------------------------------------------
// Results: segmented tabs + paginated lists
// ---------------------------------------------------------------------------------------------

@Composable
private fun SearchResultsContent(
    state: SearchUiState,
    modifier: Modifier = Modifier,
    onTabChange: (SearchTab) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onBack: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        SearchResultTabs(selected = state.tab, onTabChange = onTabChange)
        val errorMessage = state.error
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                state.loading -> ScreenLoading(label = "正在搜索「${state.submittedKeyword.orEmpty()}」")
                errorMessage != null -> ScreenError(
                    message = errorMessage.orEmpty(),
                    onRetry = onRetry,
                    modifier = Modifier.testTag("search-error"),
                )
                state.resultCount(state.tab) == 0 -> EmptyState(
                    title = "没有找到相关内容",
                    message = "换个关键词试试",
                    actionLabel = "重新搜索",
                    onAction = onBack,
                    modifier = Modifier.testTag("search-empty"),
                )
                else -> when (state.tab) {
                    SearchTab.Songs -> SearchSongsTab(
                        state = state,
                        onSongClick = onSongClick,
                        onSongMore = onSongMore,
                        onLoadMore = onLoadMore,
                    )
                    SearchTab.Playlists -> SearchPlaylistsTab(
                        state = state,
                        onPlaylistClick = onPlaylistClick,
                        onLoadMore = onLoadMore,
                    )
                    SearchTab.Albums -> SearchAlbumsTab(
                        state = state,
                        onAlbumClick = onAlbumClick,
                        onLoadMore = onLoadMore,
                    )
                    SearchTab.Artists -> SearchArtistsTab(
                        state = state,
                        onArtistClick = onArtistClick,
                        onLoadMore = onLoadMore,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSongsTab(
    state: SearchUiState,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    onLoadMore: () -> Unit,
) {
    // The row inset comes from the shared density, so the column edges here match the playlist
    // and daily lists instead of stacking an extra 8 dp on top of the row padding.
    val columns = songListColumns()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("search-results-songs"),
        contentPadding = PaddingValues(top = 0.dp, bottom = bottomContentPadding()),
    ) {
        songListItems(
            songs = state.songs,
            keyPrefix = "search-result",
            nowPlayingSongId = state.nowPlayingSongId,
            onSongClick = onSongClick,
            onSongMore = onSongMore,
            columns = columns,
            itemTag = { _, _ -> "search-result-song" },
        )
        item(key = "paging-songs") {
            SearchPagingFooter(state = state, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun SearchPlaylistsTab(
    state: SearchUiState,
    onPlaylistClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 140.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("search-results-playlists"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomContentPadding()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        gridItems(state.playlists, key = { it.id }) { playlist ->
            PlaylistCard(
                playlist = playlist,
                onClick = { onPlaylistClick(playlist.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search-result-playlist"),
                showCreator = true,
            )
        }
        item(key = "paging-playlists") {
            SearchPagingFooter(state = state, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun SearchAlbumsTab(
    state: SearchUiState,
    onAlbumClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("search-results-albums"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 0.dp, bottom = bottomContentPadding()),
    ) {
        items(state.albums, key = { it.id }) { album ->
            SearchAlbumRow(album = album, onClick = { onAlbumClick(album.id) })
        }
        item(key = "paging-albums") {
            SearchPagingFooter(state = state, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun SearchAlbumRow(
    album: AlbumSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    ListItem(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier
            .heightIn(min = 56.dp)
            .testTag("search-result-album"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        leadingContent = {
            CoverArt(
                imageUrl = album.coverUrl,
                modifier = Modifier.size(48.dp),
                shape = MaterialTheme.shapes.small,
                seed = album.id.hashCode(),
                contentDescription = album.name,
            )
        },
        supportingContent = {
            Text(
                text = buildString {
                    if (album.artistText.isNotBlank()) append(album.artistText)
                    if (album.trackCount > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("${album.trackCount} 首")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Text(
            text = album.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchArtistsTab(
    state: SearchUiState,
    onArtistClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("search-results-artists"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 0.dp, bottom = bottomContentPadding()),
    ) {
        items(state.artists, key = { it.id }) { artist ->
            SearchArtistRow(artist = artist, onClick = { onArtistClick(artist.id) })
        }
        item(key = "paging-artists") {
            SearchPagingFooter(state = state, onLoadMore = onLoadMore)
        }
    }
}

@Composable
private fun SearchArtistRow(
    artist: ArtistSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    ListItem(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = modifier
            .heightIn(min = 56.dp)
            .testTag("search-result-artist"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        leadingContent = {
            CoverArt(
                imageUrl = artist.avatarUrl,
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                seed = artist.id.hashCode(),
                contentDescription = artist.name,
            )
        },
        supportingContent = {
            Text(
                text = buildString {
                    if (artist.songCount > 0) append("${artist.songCount} 首单曲")
                    if (artist.fansCount > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("${formatCount(artist.fansCount)} 粉丝")
                    }
                    if (isEmpty()) append("歌手")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Text(
            text = artist.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Infinite-scroll footer. It asks for the next page as soon as it enters the composition; the view
 * model de-duplicates requests through [SearchUiState.loadingMore] and [SearchUiState.hasMore].
 * Once the last page has arrived it states that the list is complete instead of vanishing.
 */
@Composable
private fun SearchPagingFooter(
    state: SearchUiState,
    onLoadMore: () -> Unit,
) {
    if (!state.hasMore && !state.loadingMore) {
        if (state.resultCount(state.tab) == 0) return
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .testTag("search-paging-end"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "已显示全部结果",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LaunchedEffect(state.tab, state.resultCount(state.tab), state.hasMore) {
        if (state.hasMore && !state.loadingMore) onLoadMore()
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("search-paging"),
        contentAlignment = Alignment.Center,
    ) {
        if (state.loadingMore) {
            CircularWavyProgressIndicator(
                modifier = Modifier.size(32.dp),
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            Text(
                text = "正在加载更多…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews (light / dark, deterministic in-memory data, no network artwork)
// ---------------------------------------------------------------------------------------------

@Preview(name = "搜索首页 · 深色", showBackground = true)
@Composable
private fun SearchLandingPreviewDark() {
    NocturnTheme(themeMode = ThemeMode.Dark) {
        SearchScreen(state = PreviewData.searchIdle)
    }
}

@Preview(name = "搜索首页 · 浅色", showBackground = true)
@Composable
private fun SearchLandingPreviewLight() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        SearchScreen(state = PreviewData.searchIdle)
    }
}

@Preview(name = "搜索结果 · 深色", showBackground = true)
@Composable
private fun SearchResultsPreviewDark() {
    // Previews cannot render the full-screen search dialog, so the same result surface is shown
    // inline from the collapsed state.
    NocturnTheme(themeMode = ThemeMode.Dark) {
        SearchScreen(state = PreviewData.searchResults.copy(expanded = false))
    }
}