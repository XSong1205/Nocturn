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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.SongTitleText
import dev.nocturn.app.ui.components.VipTag
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.SearchTab
import dev.nocturn.app.ui.state.SearchUiState
import dev.nocturn.app.ui.theme.NocturnTheme

private const val DEFAULT_SEARCH_PLACEHOLDER = "搜索歌曲、歌手、歌单或专辑"

/** How many hot keywords the ranked card shows, two per row. */
private const val HOT_KEYWORD_LIMIT = 10

/** Leading edge of a card row's text: 6 dp row margin + 6 dp padding + 40 dp tile + 12 dp gap. */
private val CardRowTextInset = 64.dp

/**
 * The three surfaces one search page can show.
 *
 * They are phases of a single page, not separate destinations: the field at the top stays put and
 * the body below crossfades between them.
 */
private enum class SearchPhase {
    /** The landing page: history chips, the picks shelf and the ranked hot keywords. */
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
 * The body follows the same container language as the home and library tabs: every section has a
 * title and its content sits in surface-toned cards. The landing page shows the history chips, the
 * "猜你喜欢" shelf (cover, title, artist in two columns) and the ranked hot keywords. In search
 * mode the suggestions form one card with a direct "search for …" action, highlighted suggestion
 * rows with a fill action, and the matching history; with an empty query it lists the history as
 * removable rows and the same ranked hot card.
 *
 * Back steps through the phases in order — results first, then the suggestions, then the landing
 * page — and the keyword survives every step.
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
            .padding(horizontal = 20.dp, vertical = 8.dp),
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
                        // AnimatedContent hands its children tight constraints, which would
                        // stretch the plain glyph to the full 48 dp box; the Box loosens them
                        // back so the search glyph keeps its 24 dp size. The platform already
                        // wraps this slot in a 48 dp touch target.
                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            if (isExpanded) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier.testTag("search-back"),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "返回",
                                    )
                                }
                            } else {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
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
                                Icons.Rounded.Close,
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
 * Three sections in the order a listener looks for them: the local history chips, the "猜你喜欢"
 * shelf that fills the page with cover art, and the ranked hot keywords. Each one is a card in the
 * same surface tone the home and library tabs use, so the page reads as part of the same app
 * instead of a stack of generic chips.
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
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("search-landing"),
        contentPadding = PaddingValues(bottom = bottomContentPadding(28.dp)),
    ) {
        if (state.history.isNotEmpty()) {
            item(key = "history-header") {
                SearchSectionHeader(
                    title = "搜索历史",
                    modifier = Modifier.padding(top = 4.dp),
                    trailing = {
                        SearchHeaderAction(
                            label = "清空",
                            tag = "search-clear-history",
                            onClick = onClearHistory,
                        )
                    },
                )
            }
            item(key = "history-chips") {
                HistoryChips(
                    history = state.history,
                    onKeywordClick = onHistoryClick,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        if (state.recommendedSongs.isNotEmpty()) {
            item(key = "picks-header") {
                SearchSectionHeader(
                    title = "猜你喜欢",
                    modifier = Modifier.padding(top = 16.dp),
                    trailing = {
                        SearchHeaderAction(
                            label = "换一组",
                            tag = "search-refresh",
                            icon = Icons.Rounded.Autorenew,
                            onClick = onRefresh,
                        )
                    },
                )
            }
            item(key = "picks-card") {
                SearchPicksCard(
                    songs = state.recommendedSongs,
                    nowPlayingSongId = state.nowPlayingSongId,
                    onSongClick = onSongClick,
                )
            }
        }

        if (state.hotKeywords.isNotEmpty()) {
            item(key = "hot-header") {
                SearchSectionHeader(
                    title = "热门搜索",
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            item(key = "hot-card") {
                HotSearchCard(
                    keywords = state.hotKeywords,
                    onKeywordClick = onHotClick,
                )
            }
        }
    }
}

/** Large section title with an optional trailing action, aligned like the home and library tabs. */
@Composable
private fun SearchSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        trailing?.invoke()
    }
}

/** Low-emphasis section action ("清空", "换一组"); the 48 dp height keeps its target full. */
@Composable
private fun SearchHeaderAction(
    label: String,
    tag: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    val haptics = rememberHaptics()
    TextButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag),
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** Tonal history capsules. The wrapper pads each chip out to a 48 dp touch target. */
@Composable
private fun HistoryChips(
    history: List<String>,
    onKeywordClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        history.forEach { keyword ->
            Box(modifier = Modifier.minimumInteractiveComponentSize()) {
                SuggestionChip(
                    onClick = {
                        haptics.tap()
                        onKeywordClick(keyword)
                    },
                    label = {
                        Text(
                            text = keyword,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 240.dp),
                        )
                    },
                    shape = CircleShape,
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        labelColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    border = null,
                    modifier = Modifier.testTag("search-history"),
                )
            }
        }
    }
}

/**
 * The "猜你喜欢" shelf as a card with two columns of compact song entries.
 *
 * Each entry carries its cover, title and artist — enough to recognise a track — so the shelf
 * brings colour and density to the landing page instead of another list of plain text.
 */
@Composable
private fun SearchPicksCard(
    songs: List<Song>,
    nowPlayingSongId: Long?,
    onSongClick: (Song, List<Song>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
            songs.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    pair.forEach { song ->
                        SearchPicksEntry(
                            song = song,
                            isPlaying = song.id == nowPlayingSongId,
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
}

@Composable
private fun SearchPicksEntry(
    song: Song,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            imageUrl = song.cover,
            modifier = Modifier.size(40.dp),
            shape = MaterialTheme.shapes.small,
            seed = song.id.hashCode(),
            contentDescription = null,
            placeholderIcon = Icons.Rounded.MusicNote,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            SongTitleText(
                title = song.name,
                style = MaterialTheme.typography.titleSmall,
                color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song.isVipOnly) {
                    VipTag()
                    Spacer(Modifier.width(4.dp))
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
    }
}

/**
 * The ranked hot keywords as a card with two columns of numbered rows.
 *
 * The first three ranks carry the accent colour and weight so the ranking reads at a glance
 * without a second leaderboard card.
 */
@Composable
private fun HotSearchCard(
    keywords: List<String>,
    onKeywordClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val visible = keywords.take(HOT_KEYWORD_LIMIT)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
            visible.chunked(2).forEachIndexed { rowIndex, pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    pair.forEachIndexed { columnIndex, keyword ->
                        HotKeywordRow(
                            rank = rowIndex * 2 + columnIndex + 1,
                            keyword = keyword,
                            onClick = {
                                haptics.tap()
                                onKeywordClick(keyword)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("search-hot"),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun HotKeywordRow(
    rank: Int,
    keyword: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val emphasized = rank <= 3
    val colors = MaterialTheme.colorScheme
    val rankStyle = if (emphasized) {
        MaterialTheme.typography.titleMediumEmphasized
    } else {
        MaterialTheme.typography.titleMedium
    }.copy(fontFeatureSettings = "tnum")
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = rank.toString(),
            style = rankStyle,
            color = if (emphasized) colors.primary else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.width(26.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = keyword,
            style = if (emphasized) {
                MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
            } else {
                MaterialTheme.typography.bodyLarge
            },
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Suggestions
// ---------------------------------------------------------------------------------------------

/**
 * The body of the search mode.
 *
 * With a keyword it shows one card: the direct "search for …" action, the live suggestions with
 * the matched fragment highlighted and a "填入" action per row, then the history entries that
 * match. Without a keyword it lists the history as removable rows and the ranked hot card.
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
    val query = state.query.trim()
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("search-suggestions"),
        contentPadding = PaddingValues(bottom = bottomContentPadding(20.dp)),
    ) {
        if (query.isNotEmpty()) {
            item(key = "suggestion-card") {
                SuggestionCard(
                    query = query,
                    suggestions = state.suggestions,
                    matchingHistory = matchingHistory(state.history, query, state.suggestions),
                    onSuggestionClick = onSuggestionClick,
                    onFillQuery = onFillQuery,
                    onHistoryClick = onHistoryClick,
                )
            }
        } else {
            if (state.history.isNotEmpty()) {
                item(key = "history-header") {
                    SearchSectionHeader(
                        title = "搜索历史",
                        modifier = Modifier.padding(top = 4.dp),
                        trailing = {
                            SearchHeaderAction(
                                label = "清空",
                                tag = "search-clear-history",
                                onClick = onClearHistory,
                            )
                        },
                    )
                }
                item(key = "history-card") {
                    HistoryRowsCard(
                        history = state.history,
                        onHistoryClick = onHistoryClick,
                        onRemoveHistory = onRemoveHistory,
                    )
                }
            }
            if (state.hotKeywords.isNotEmpty()) {
                item(key = "hot-header") {
                    SearchSectionHeader(
                        title = "热门搜索",
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
                item(key = "hot-card") {
                    HotSearchCard(
                        keywords = state.hotKeywords,
                        onKeywordClick = onHotClick,
                    )
                }
            }
        }
    }
}

/** History entries that match [query] but are neither the query itself nor already suggested. */
private fun matchingHistory(
    history: List<String>,
    query: String,
    suggestions: List<String>,
): List<String> = history.filter {
    it.contains(query, ignoreCase = true) &&
        !it.equals(query, ignoreCase = true) &&
        it !in suggestions
}

/** The single card that holds the direct query, live suggestions and matching history. */
@Composable
private fun SuggestionCard(
    query: String,
    suggestions: List<String>,
    matchingHistory: List<String>,
    onSuggestionClick: (String) -> Unit,
    onFillQuery: (String) -> Unit,
    onHistoryClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            DirectQueryRow(
                query = query,
                onClick = {
                    haptics.tap()
                    onSuggestionClick(query)
                },
            )
            if (suggestions.isNotEmpty() || matchingHistory.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }
            suggestions.forEach { keyword ->
                SuggestionRow(
                    icon = Icons.Rounded.Search,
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
            if (matchingHistory.isNotEmpty()) {
                Text(
                    text = "历史匹配",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = CardRowTextInset, top = 8.dp, bottom = 2.dp),
                )
                matchingHistory.forEach { keyword ->
                    SuggestionRow(
                        icon = Icons.Rounded.History,
                        keyword = keyword,
                        query = query,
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(start = 6.dp, end = 10.dp)
            .testTag("search-direct-query"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = "搜索「$query」",
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** One suggestion (or matching history) row inside [SuggestionCard]. */
@Composable
private fun SuggestionRow(
    keyword: String,
    query: String,
    icon: ImageVector,
    onClick: () -> Unit,
    onFillQuery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(start = 6.dp)
            .testTag("search-suggestion"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = highlightKeyword(keyword, query, MaterialTheme.colorScheme.primary),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onFillQuery,
            modifier = Modifier
                .size(48.dp)
                .testTag("search-suggestion-fill"),
        ) {
            Icon(
                Icons.Rounded.NorthWest,
                contentDescription = "填入搜索框",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** History entries as removable rows for the search mode with an empty query. */
@Composable
private fun HistoryRowsCard(
    history: List<String>,
    onHistoryClick: (String) -> Unit,
    onRemoveHistory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            history.forEachIndexed { index, keyword ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = CardRowTextInset, end = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                HistoryRow(
                    keyword = keyword,
                    onClick = { onHistoryClick(keyword) },
                    onRemove = { onRemoveHistory(keyword) },
                )
            }
        }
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable {
                haptics.tap()
                onClick()
            }
            .padding(start = 6.dp)
            .testTag("search-history-row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.History,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = keyword,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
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
                Icons.Rounded.Close,
                contentDescription = "删除「$keyword」",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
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
