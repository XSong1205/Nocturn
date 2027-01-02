@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.SectionHeader
import dev.nocturn.app.ui.components.SongListDensity
import dev.nocturn.app.ui.components.SongTitleText
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.SearchTab
import dev.nocturn.app.ui.state.SearchUiState
import dev.nocturn.app.ui.theme.NocturnTheme

private const val DEFAULT_SEARCH_PLACEHOLDER = "搜索歌曲、歌手、歌单或专辑"

/**
 * The three surfaces one search page can show.
 *
 * They are phases of a single page, not separate destinations: the field at the top stays put and
 * the body below crossfades between them.
 */
private enum class SearchPhase {
    /** The landing page: quick entries, hot keywords, history and the picks shelf. */
    Landing,

    /** Search mode: what the typed keyword matches, before it is committed. */
    Suggestions,

    /** The committed keyword and its result tabs. */
    Results,
}

/**
 * The search page.
 *
 * There is only one page here. The field at the top is the Material 3 search input; tapping it
 * expands the field in place and crossfades the body into the suggestion list, and committing a
 * keyword crossfades it again into the result tabs. No dialog and no second screen are involved,
 * so the search never jumps away from the page the user is looking at.
 *
 * The body follows three phases: the landing page with quick entries, hot keywords, the history
 * chips and a "猜你喜欢" shelf; the suggestion list with the matching fragments highlighted and a
 * "填入" action per row; and the result tabs. Back steps through them in that order — results
 * first, then the suggestions, then the landing page — and the keyword survives every step.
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
    onRefresh: () -> Unit = {},
    onTabChange: (SearchTab) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onSongClick: (Song, List<Song>) -> Unit = { _, _ -> },
    onSongMore: (Song) -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onAlbumClick: (Long) -> Unit = {},
    onArtistClick: (Long) -> Unit = {},
    onOpenDailySongs: () -> Unit = {},
    onOpenLikedSongs: () -> Unit = {},
    onOpenRecentSongs: () -> Unit = {},
    onOpenRoaming: () -> Unit = {},
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onExpand: () -> Unit = {},
    onCollapse: () -> Unit = {},
) {
    val haptics = rememberHaptics()
    val focusManager = LocalFocusManager.current
    val textFieldState = rememberTextFieldState(state.query)
    val searchBarState = rememberSearchBarState(
        initialValue = if (state.expanded) SearchBarValue.Expanded else SearchBarValue.Collapsed,
    )

    // Hoisted state -> Material search state. The Material state owns the expansion animation.
    LaunchedEffect(state.expanded) {
        if (state.expanded) {
            searchBarState.animateToExpanded()
        } else {
            searchBarState.animateToCollapsed()
        }
    }

    // Material search state -> hoisted state. Touching the field expands it, so the page has to
    // follow the component instead of the other way round.
    val currentExpanded by rememberUpdatedState(state.expanded)
    val latestExpand by rememberUpdatedState(onExpand)
    val latestCollapse by rememberUpdatedState(onCollapse)
    LaunchedEffect(searchBarState) {
        snapshotFlow { searchBarState.targetValue }.collect { target ->
            val expanded = target == SearchBarValue.Expanded
            if (expanded != currentExpanded) {
                if (expanded) latestExpand() else latestCollapse()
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

    // The results are committed, so the keyboard steps aside and the list is fully visible.
    LaunchedEffect(state.submittedKeyword) {
        if (state.submittedKeyword != null) {
            focusManager.clearFocus()
        }
    }

    // One page, three phases: the body crossfades instead of opening another screen.
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val phase = when {
        state.submittedKeyword != null -> SearchPhase.Results
        state.expanded -> SearchPhase.Suggestions
        else -> SearchPhase.Landing
    }

    val placeholder = state.defaultKeyword?.display?.takeIf { it.isNotBlank() }
        ?: state.defaultKeyword?.keyword?.takeIf { it.isNotBlank() }
        ?: DEFAULT_SEARCH_PLACEHOLDER
    val defaultKeyword = state.defaultKeyword?.keyword?.trim().orEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("search-screen-root"),
    ) {
        SearchFieldBar(
            expanded = state.expanded,
            textFieldState = textFieldState,
            searchBarState = searchBarState,
            placeholder = placeholder,
            onSubmit = { keyword ->
                // An empty field still commits the default keyword, so the search action in the
                // field is never a dead end.
                val effective = keyword.trim().ifEmpty { defaultKeyword }
                if (effective.isNotBlank()) {
                    focusManager.clearFocus()
                    onSearch(effective)
                }
            },
            onClear = {
                haptics.tap()
                onQueryChange("")
            },
            onBack = {
                haptics.tap()
                focusManager.clearFocus()
                onBack()
            },
        )

        AnimatedContent(
            targetState = phase,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding(),
            transitionSpec = {
                if (targetState == SearchPhase.Results) {
                    // Results replace the suggestions in place; a slide would fight the tabs.
                    fadeIn(animationSpec = effects) togetherWith fadeOut(animationSpec = effects)
                } else {
                    (fadeIn(animationSpec = effects) +
                        slideInVertically(initialOffsetY = { it / 12 })) togetherWith
                        (fadeOut(animationSpec = effects) +
                            slideOutVertically(targetOffsetY = { -it / 12 }))
                }
            },
            label = "search-phase",
        ) { currentPhase ->
            when (currentPhase) {
                SearchPhase.Landing -> SearchLandingContent(
                    state = state,
                    modifier = Modifier.fillMaxSize(),
                    onHotClick = onHotClick,
                    onHistoryClick = onHotClick,
                    onClearHistory = onClearHistory,
                    onRefresh = onRefresh,
                    onSongClick = onSongClick,
                    onOpenDailySongs = onOpenDailySongs,
                    onOpenLikedSongs = onOpenLikedSongs,
                    onOpenRecentSongs = onOpenRecentSongs,
                    onOpenRoaming = onOpenRoaming,
                )

                SearchPhase.Suggestions -> SearchSuggestionsContent(
                    state = state,
                    modifier = Modifier.fillMaxSize(),
                    onSuggestionClick = onSuggestionClick,
                    onFillQuery = onQueryChange,
                    onHistoryClick = onHotClick,
                    onRemoveHistory = onRemoveHistory,
                    onClearHistory = onClearHistory,
                    onHotClick = onHotClick,
                )

                SearchPhase.Results -> SearchResultsContent(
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

// ---------------------------------------------------------------------------------------------
// Search field
// ---------------------------------------------------------------------------------------------

/**
 * The search field and its row.
 *
 * The field itself is the Material 3 search input, so it keeps the platform's shape, colours and
 * IME behaviour. The row around it carries the differences between the two states: collapsed the
 * leading slot is the search glyph and the row ends at the field; expanded the leading slot becomes
 * the back arrow that steps out of the search, the field rounds off and a "搜索" action joins the
 * row. Both changes are animated, so the page never jumps.
 */
@Composable
private fun SearchFieldBar(
    expanded: Boolean,
    textFieldState: TextFieldState,
    searchBarState: SearchBarState,
    placeholder: String,
    onSubmit: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val corner = animateDpAsState(
        targetValue = if (expanded) 16.dp else 28.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "search-field-corner",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(corner.value),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        ) {
            SearchBarDefaults.InputField(
                textFieldState = textFieldState,
                searchBarState = searchBarState,
                onSearch = { keyword -> onSubmit(keyword) },
                placeholder = {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    AnimatedContent(
                        targetState = expanded,
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center,
                        transitionSpec = {
                            fadeIn(animationSpec = effects) togetherWith fadeOut(animationSpec = effects)
                        },
                        label = "search-leading",
                    ) { isExpanded ->
                        if (isExpanded) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("search-back"),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "返回",
                                )
                            }
                        } else {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                },
                trailingIcon = {
                    if (textFieldState.text.isNotEmpty()) {
                        IconButton(
                            onClick = onClear,
                            modifier = Modifier.testTag("search-clear-query"),
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "清除搜索内容",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search-input"),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(animationSpec = effects) +
                expandHorizontally(expandFrom = Alignment.End),
            exit = fadeOut(animationSpec = effects) +
                shrinkHorizontally(shrinkTowards = Alignment.End),
        ) {
            TextButton(
                onClick = { onSubmit(textFieldState.text.toString()) },
                enabled = textFieldState.text.isNotBlank(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("search-submit"),
            ) {
                Text(
                    text = "搜索",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Landing page
// ---------------------------------------------------------------------------------------------

/**
 * The landing page of the search tab.
 *
 * It follows the reference layout of a music app: a row of quick entries first, then the ranked
 * hot keywords, the history chips and a "猜你喜欢" shelf that fills the page with actual songs
 * instead of more links. Everything is a flat list, so no section competes with another.
 */
@Composable
private fun SearchLandingContent(
    state: SearchUiState,
    modifier: Modifier = Modifier,
    onHotClick: (String) -> Unit,
    onHistoryClick: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRefresh: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onOpenDailySongs: () -> Unit,
    onOpenLikedSongs: () -> Unit,
    onOpenRecentSongs: () -> Unit,
    onOpenRoaming: () -> Unit,
) {
    val haptics = rememberHaptics()
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("search-landing"),
        contentPadding = PaddingValues(bottom = bottomContentPadding(24.dp)),
    ) {
        item(key = "quick-entries") {
            SearchQuickEntries(
                onDailySongs = onOpenDailySongs,
                onLikedSongs = onOpenLikedSongs,
                onRecentSongs = onOpenRecentSongs,
                onRoaming = onOpenRoaming,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (state.hotKeywords.isNotEmpty()) {
            item(key = "hot-header") {
                SectionHeader(
                    title = "热门搜索",
                    compact = true,
                    modifier = Modifier.padding(top = 20.dp),
                )
            }
            item(key = "hot-chips") {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
        }

        if (state.history.isNotEmpty()) {
            item(key = "history-header") {
                SectionHeader(
                    title = "搜索历史",
                    actionLabel = "清空",
                    onAction = {
                        haptics.tap()
                        onClearHistory()
                    },
                    compact = true,
                    modifier = Modifier.padding(top = 20.dp),
                    actionTag = "search-clear-history",
                )
            }
            item(key = "history-chips") {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.history.forEach { keyword ->
                        HistoryChip(
                            keyword = keyword,
                            onClick = {
                                haptics.tap()
                                onHistoryClick(keyword)
                            },
                            modifier = Modifier.testTag("search-history"),
                        )
                    }
                }
            }
        }

        if (state.recommendedSongs.isNotEmpty()) {
            item(key = "picks-header") {
                SectionHeader(
                    title = "猜你喜欢",
                    actionLabel = "换一组",
                    onAction = {
                        haptics.tap()
                        onRefresh()
                    },
                    compact = true,
                    modifier = Modifier.padding(top = 20.dp),
                    actionTag = "search-refresh",
                )
            }
            item(key = "picks-shelf") {
                SearchPicksShelf(
                    songs = state.recommendedSongs,
                    onSongClick = onSongClick,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * The quick entries of the landing page.
 *
 * They open the shelves a listener reaches for most: the daily picks, the favourites, the recent
 * history and the private radio. Each entry keeps a 48 dp target around the icon and its label.
 */
@Composable
private fun SearchQuickEntries(
    onDailySongs: () -> Unit,
    onLikedSongs: () -> Unit,
    onRecentSongs: () -> Unit,
    onRoaming: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SearchQuickEntry(
            label = "每日推荐",
            icon = Icons.Rounded.WbSunny,
            onClick = {
                haptics.tap()
                onDailySongs()
            },
            modifier = Modifier
                .weight(1f)
                .testTag("search-quick-daily"),
        )
        SearchQuickEntry(
            label = "我喜欢的音乐",
            icon = Icons.Rounded.Favorite,
            onClick = {
                haptics.tap()
                onLikedSongs()
            },
            modifier = Modifier
                .weight(1f)
                .testTag("search-quick-liked"),
        )
        SearchQuickEntry(
            label = "最近播放",
            icon = Icons.Rounded.History,
            onClick = {
                haptics.tap()
                onRecentSongs()
            },
            modifier = Modifier
                .weight(1f)
                .testTag("search-quick-recent"),
        )
        SearchQuickEntry(
            label = "随心听",
            icon = Icons.Rounded.Radio,
            onClick = {
                haptics.tap()
                onRoaming()
            },
            modifier = Modifier
                .weight(1f)
                .testTag("search-quick-roaming"),
        )
    }
}

@Composable
private fun SearchQuickEntry(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The "猜你喜欢" shelf.
 *
 * Two columns of compact entries — title over artist, without artwork — so the landing page shows
 * a dozen songs instead of a dozen links. It is a shelf rather than a track list, so it does not
 * use the shared [SongRow] rhythm; the column gutter still comes from [SongListDensity] so the
 * shelf lines up with the rest of the page.
 */
@Composable
private fun SearchPicksShelf(
    songs: List<Song>,
    onSongClick: (Song, List<Song>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        songs.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SongListDensity.pairGutter),
            ) {
                pair.forEach { song ->
                    SearchPicksEntry(
                        song = song,
                        onClick = {
                            haptics.tap()
                            onSongClick(song, songs)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search-picks"),
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SearchPicksEntry(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        SongTitleText(
            title = song.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = song.artistText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        modifier = modifier,
    )
}

/** History entry as a chip on the landing page; the expanded page lists them as rows instead. */
@Composable
private fun HistoryChip(
    keyword: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SuggestionChip(
        onClick = onClick,
        label = {
            Text(
                text = keyword,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
        },
        modifier = modifier,
    )
}

// ---------------------------------------------------------------------------------------------
// Suggestions
// ---------------------------------------------------------------------------------------------

/**
 * The body of the search mode.
 *
 * With a keyword it offers the direct "search for …" entry, the live suggestions with the matched
 * fragment highlighted and a "填入" action per row, and the history entries that match. Without
 * one it lists the history as rows with a per-item delete, and the hot keywords to pick from.
 */
@Composable
private fun SearchSuggestionsContent(
    state: SearchUiState,
    modifier: Modifier = Modifier,
    onSuggestionClick: (String) -> Unit,
    onFillQuery: (String) -> Unit,
    onHistoryClick: (String) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onHotClick: (String) -> Unit,
) {
    val haptics = rememberHaptics()
    val query = state.query.trim()
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("search-suggestions"),
        contentPadding = PaddingValues(bottom = bottomContentPadding(16.dp)),
    ) {
        if (query.isNotEmpty()) {
            item(key = "direct-query") {
                DirectQueryRow(
                    query = query,
                    onClick = {
                        haptics.tap()
                        onSuggestionClick(query)
                    },
                )
            }

            items(state.suggestions) { keyword ->
                SuggestionRow(
                    keyword = keyword,
                    query = query,
                    onClick = {
                        haptics.tap()
                        onSuggestionClick(keyword)
                    },
                    onFillQuery = {
                        haptics.tap()
                        onFillQuery(keyword)
                    },
                )
            }

            val matchingHistory = state.history.filter {
                it.contains(query, ignoreCase = true) &&
                    !it.equals(query, ignoreCase = true) &&
                    it !in state.suggestions
            }
            if (matchingHistory.isNotEmpty()) {
                item(key = "match-header") {
                    SearchSectionTitle(
                        title = "历史匹配",
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                items(matchingHistory) { keyword ->
                    SuggestionRow(
                        keyword = keyword,
                        query = query,
                        icon = Icons.Rounded.History,
                        onClick = {
                            haptics.tap()
                            onHistoryClick(keyword)
                        },
                        onFillQuery = {
                            haptics.tap()
                            onFillQuery(keyword)
                        },
                    )
                }
            }
        } else {
            if (state.history.isNotEmpty()) {
                item(key = "history-header") {
                    SectionHeader(
                        title = "搜索历史",
                        actionLabel = "清空",
                        onAction = {
                            haptics.tap()
                            onClearHistory()
                        },
                        compact = true,
                        modifier = Modifier.padding(top = 8.dp),
                        actionTag = "search-clear-history",
                    )
                }
                items(state.history, key = { "history-$it" }) { keyword ->
                    HistoryRow(
                        keyword = keyword,
                        onClick = {
                            haptics.tap()
                            onHistoryClick(keyword)
                        },
                        onRemove = {
                            haptics.tap()
                            onRemoveHistory(keyword)
                        },
                    )
                }
            }

            if (state.hotKeywords.isNotEmpty()) {
                item(key = "hot-header") {
                    SectionHeader(
                        title = "热门搜索",
                        compact = true,
                        modifier = Modifier.padding(top = 20.dp),
                    )
                }
                item(key = "hot-chips") {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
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
            }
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
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("search-direct-query"),
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = colors.primary,
            leadingContentColor = colors.primary,
            trailingContentColor = colors.primary,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp),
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
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("search-suggestion"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(start = 20.dp, end = 4.dp),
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

/** History entry with a per-item delete action, used inside the search mode. */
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
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("search-history-row"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(start = 20.dp, end = 4.dp),
        leadingContent = {
            Icon(
                Icons.Rounded.History,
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
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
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
    NocturnTheme(themeMode = ThemeMode.Dark) {
        SearchScreen(state = PreviewData.searchResults)
    }
}
