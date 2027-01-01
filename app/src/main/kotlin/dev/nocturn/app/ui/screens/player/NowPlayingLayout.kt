@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.components.GeneratedCover
import dev.nocturn.app.ui.components.LikeButton
import dev.nocturn.app.ui.components.MarqueeText
import dev.nocturn.app.ui.components.SongTitleText
import dev.nocturn.app.ui.components.rememberHaptics

@Suppress("ModifierParameter") // Apply sheet drag to the header and cover, leaving lyrics scrollable.
@Composable
internal fun NowPlayingLayout(
    hasSong: Boolean,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    onCollapse: () -> Unit,
    dismissDrag: Modifier,
    error: String?,
    artwork: @Composable (modifier: Modifier, thumbnail: Boolean, onClick: (() -> Unit)?) -> Unit,
    details: @Composable (Boolean) -> Unit,
    lyrics: @Composable (Modifier) -> Unit,
    captions: (@Composable () -> Unit)?,
    controls: @Composable (compact: Boolean, showLyricsToggle: Boolean, dockStyle: PlayerDockStyle) -> Unit,
    immersion: LyricsImmersion,
    modifier: Modifier = Modifier,
) {
    var rootTop by remember { mutableFloatStateOf(0f) }
    var lyricsBodyTop by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    // Returning from the hidden lyrics controls must reserve the dock before the shared cover
    // starts growing; animating that space at the same time would drag the target bounds.
    var snapDockLayout by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier.onGloballyPositioned { rootTop = it.positionInRoot().y }
            .revealOnBlankTap(immersion, showLyrics && immersion.eligible && immersion.hidden) { lyricsBodyTop - rootTop },
        contentAlignment = Alignment.TopCenter,
    ) {
        val lyricsBesidePlayback = maxWidth >= 840.dp && maxHeight >= 500.dp
        SideEffect { immersion.eligible = !lyricsBesidePlayback }
        val hidden = showLyrics && !lyricsBesidePlayback && immersion.hidden
        LaunchedEffect(hidden) { if (hidden) snapDockLayout = false }
        val morph = LocalPlayerMorphBridge.current
        val morphTravelPx = with(LocalDensity.current) { 20.dp.toPx() }
        val controlsActivity = Modifier.controlActivity(immersion)
        val landscape = !lyricsBesidePlayback && maxWidth >= 540.dp && maxWidth > maxHeight
        val compact = maxHeight < 500.dp
        val gutter = when {
            maxWidth < 360.dp -> 16.dp
            maxWidth >= 600.dp -> 32.dp
            else -> 24.dp
        }
        val contentWidth = when {
            lyricsBesidePlayback -> 1040.dp
            landscape -> 820.dp
            else -> 496.dp
        }
        val showHeaderToggle = hasSong && compact && !landscape
        val headerHeight = when {
            landscape -> 20.dp
            showHeaderToggle -> 48.dp
            else -> 32.dp
        }
        val contentBounds = if (landscape) {
            val landscapeGutter = if (maxWidth < 600.dp) 20.dp else 24.dp
            Modifier.fillMaxWidth().padding(horizontal = landscapeGutter)
        } else {
            Modifier.widthIn(max = contentWidth + gutter * 2)
                .fillMaxWidth().padding(horizontal = gutter)
        }
        Column(contentBounds.fillMaxHeight().padding(top = headerHeight)) {
            if (error != null) PlayerErrorBanner(error)

            if (!hasSong) {
                PlayerEmptyState(Modifier.weight(1f))
                return@Column
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val bottomInset = when {
                    landscape -> 12.dp
                    compact -> 12.dp
                    lyricsBesidePlayback -> 24.dp
                    else -> (maxHeight * 0.045f).coerceIn(28.dp, 40.dp)
                }
                // Keep portrait transport anchored until immersion actually hides it.
                val snapReveal = snapDockLayout && !hidden
                val lowerInset = animateDpAsState(
                    targetValue = if (!landscape && hidden) 0.dp else bottomInset,
                    animationSpec = if (snapReveal) snap() else tween(if (hidden) 400 else 300, easing = ImmersionEasing),
                    label = "player-bottom-inset",
                )
                val bottomPadding = Modifier.layout { measurable, constraints ->
                    val inset = lowerInset.value.roundToPx().coerceAtMost(constraints.maxHeight)
                    val child = measurable.measure(constraints.offset(vertical = -inset))
                    layout(child.width, child.height + inset) { child.placeRelative(0, 0) }
                }
                when {
                    lyricsBesidePlayback -> Row(
                        modifier = Modifier.fillMaxSize().padding(top = 8.dp, bottom = bottomInset),
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxHeight().testTag("player-playback-pane"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp),
                        ) {
                            CoverAndDetails(
                                artwork = artwork,
                                details = details,
                                onArtworkClick = null,
                                compact = compact,
                                modifier = Modifier.weight(1f).fillMaxWidth().then(dismissDrag),
                            )
                            controls(compact, false, PlayerDockStyle.Standard)
                        }
                        Surface(
                            modifier = Modifier.weight(1.12f).fillMaxHeight().testTag("player-lyrics-pane"),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = Color.Transparent,
                        ) {
                            PlayerLyricsPane(
                                lyrics = lyrics,
                                captions = captions,
                                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }

                    landscape -> LandscapeNowPlayingContent(
                        modifier = Modifier.fillMaxSize().then(bottomPadding),
                        showLyrics = showLyrics,
                        onShowLyricsChange = onShowLyricsChange,
                        dismissDrag = dismissDrag,
                        artwork = artwork,
                        details = details,
                        lyrics = lyrics,
                        captions = captions,
                        controls = controls,
                        controlsActivity = controlsActivity,
                        immersion = immersion,
                        hidden = hidden,
                        onLyricsBodyTopChange = { lyricsBodyTop = it },
                    )

                    else -> {
                        val fontScale = LocalDensity.current.fontScale
                        val extraTextScale = (fontScale - 1f).coerceAtLeast(0f)
                        val inlineTimeline = useInlineTimeline(compact, maxWidth, fontScale)
                        val minimumHeight = when {
                            !compact -> 428.dp
                            inlineTimeline -> 294.dp
                            maxWidth < 264.dp -> 382.dp
                            else -> 334.dp
                        } + 92.dp * extraTextScale
                        val scroll = maxHeight < minimumHeight
                        val scrollStageHeight = 236.dp + 64.dp * extraTextScale
                        val availableStageHeight = maxHeight
                        val stageHeight = animateDpAsState(
                            targetValue = if (scroll && hidden) {
                                maxHeight
                            } else {
                                scrollStageHeight
                            },
                            animationSpec = if (snapReveal) snap() else tween(if (hidden) 400 else 300, easing = ImmersionEasing),
                            label = "immersive-scroll-stage-height",
                        )
                        val sectionGap = if (compact) 8.dp else 16.dp
                        val extraCoverSpacing = maxHeight >= 680.dp && fontScale <= 1.3f
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                                .then(bottomPadding),
                        ) {
                            PlayerStage(
                                showLyrics = showLyrics,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (scroll) Modifier.layout { measurable, constraints ->
                                        val height = stageHeight.value.roundToPx()
                                        val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                                        layout(child.width, child.height) { child.placeRelative(0, 0) }
                                    } else Modifier.weight(1f)),
                                cover = {
                                    CoverAndDetails(
                                        artwork = artwork,
                                        details = details,
                                        onArtworkClick = { onShowLyricsChange(true) },
                                        compact = compact,
                                        extraCoverSpacing = extraCoverSpacing,
                                        modifier = Modifier.fillMaxSize().then(dismissDrag),
                                    )
                                },
                                lyrics = {
                                    SinglePaneLyrics(
                                        artwork, details, lyrics, captions, compact, dismissDrag,
                                        onArtworkClick = {
                                            if (hidden) snapDockLayout = true
                                            onShowLyricsChange(false)
                                        },
                                        immersion = immersion, hidden = hidden,
                                        renderHeight = if (scroll) maxOf(availableStageHeight, scrollStageHeight) else availableStageHeight,
                                        featherHeight = if (compact) 20.dp else 32.dp,
                                    ) { lyricsBodyTop = it }
                                },
                            )
                            AnimatedVisibility(
                                visible = !hidden,
                                enter = if (snapDockLayout) {
                                    fadeIn(tween(240)) +
                                        slideInVertically(tween(300, easing = ImmersionEasing)) { it }
                                } else {
                                    expandVertically(tween(300, easing = ImmersionEasing), expandFrom = Alignment.Top) +
                                        fadeIn(tween(240)) + slideInVertically(tween(300, easing = ImmersionEasing)) { it }
                                },
                                exit = shrinkVertically(tween(400, easing = ImmersionEasing), shrinkTowards = Alignment.Top) +
                                    fadeOut(tween(240, delayMillis = 40)) +
                                    slideOutVertically(tween(360, delayMillis = 40, easing = ImmersionEasing)) { it },
                            ) {
                                Column(
                                    Modifier
                                        .then(controlsActivity)
                                        .padding(top = sectionGap)
                                        .morphChromeEntrance(morph, morphTravelPx),
                                ) {
                                    controls(compact, !compact, PlayerDockStyle.Standard)
                                }
                            }
                        }
                    }
                }
            }
        }
        PlayerHeader(
            showLyricsToggle = showHeaderToggle,
            showLyrics = showLyrics,
            onShowLyricsChange = onShowLyricsChange,
            onCollapse = onCollapse,
            headerHeight = headerHeight,
            dismissDrag = dismissDrag,
            modifier = contentBounds,
        )
    }
}

/**
 * Phone landscape layout modeled on two-pane reference players:
 * - Start side: a single large square cover that keeps its position in cover and lyrics modes.
 * - End side: song title/artist once at the top, followed by the playback dock (cover mode) or
 *   by the lyrics flow with an auto-hiding floating transport dock (lyrics mode).
 */
@Suppress("ModifierParameter")
@Composable
private fun LandscapeNowPlayingContent(
    modifier: Modifier,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    dismissDrag: Modifier,
    artwork: @Composable (Modifier, Boolean, (() -> Unit)?) -> Unit,
    details: @Composable (Boolean) -> Unit,
    lyrics: @Composable (Modifier) -> Unit,
    captions: (@Composable () -> Unit)?,
    controls: @Composable (Boolean, Boolean, PlayerDockStyle) -> Unit,
    controlsActivity: Modifier,
    immersion: LyricsImmersion,
    hidden: Boolean,
    onLyricsBodyTopChange: (Float) -> Unit,
) {
    val morph = LocalPlayerMorphBridge.current
    val morphTravelPx = with(LocalDensity.current) { 20.dp.toPx() }
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val paneWidth = maxWidth
        val paneHeight = maxHeight
        val coverSide = minOf(paneHeight, paneWidth * 0.44f, 420.dp).coerceAtLeast(96.dp)
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.width(coverSide).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                artwork(Modifier.size(coverSide).then(dismissDrag), false) {
                    immersion.reveal()
                    onShowLyricsChange(!showLyrics)
                }
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(dismissDrag)
                        .morphChromeEntrance(morph, morphTravelPx),
                ) {
                    details(false)
                }
                Spacer(Modifier.height(8.dp))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (!showLyrics) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .then(controlsActivity)
                                .morphChromeEntrance(morph, morphTravelPx),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            controls(true, true, PlayerDockStyle.LandscapeCover)
                        }
                    } else {
                        LandscapeLyricsContent(
                            lyrics = lyrics,
                            captions = captions,
                            controls = controls,
                            controlsActivity = controlsActivity,
                            morph = morph,
                            morphTravelPx = morphTravelPx,
                            immersion = immersion,
                            hidden = hidden,
                            onLyricsBodyTopChange = onLyricsBodyTopChange,
                        )
                    }
                }
            }
        }
    }
}

@Suppress("ModifierParameter")
@Composable
private fun LandscapeLyricsContent(
    lyrics: @Composable (Modifier) -> Unit,
    captions: (@Composable () -> Unit)?,
    controls: @Composable (Boolean, Boolean, PlayerDockStyle) -> Unit,
    controlsActivity: Modifier,
    morph: PlayerMorphBridge?,
    morphTravelPx: Float,
    immersion: LyricsImmersion,
    hidden: Boolean,
    onLyricsBodyTopChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { onLyricsBodyTopChange(it.positionInRoot().y) },
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            lyrics(
                Modifier.fillMaxSize()
                    .lyricEdgeFeather(if (hidden) 0.dp else 20.dp)
                    .clipToBounds(),
            )
            if (captions != null) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !hidden,
                    modifier = Modifier.align(Alignment.TopEnd),
                    enter = fadeIn(tween(220, delayMillis = 60)),
                    exit = fadeOut(tween(200)),
                ) {
                    Surface(
                        modifier = Modifier.testTag("player-caption-actions"),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = SecondaryControlContainerAlpha),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            captions()
                        }
                    }
                }
            }
            // Blank-area recovery target while the compact transport bar is hidden.
            Box(Modifier.align(Alignment.BottomCenter)) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = hidden,
                    enter = fadeIn(tween(400, easing = ImmersionEasing)),
                    exit = fadeOut(tween(300, easing = ImmersionEasing)),
                ) {
                    Spacer(
                        Modifier.fillMaxWidth().height(48.dp)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "显示播放控件",
                            ) { immersion.reveal() }
                            .semantics { contentDescription = "显示播放控件" }
                            .testTag("player-reveal-controls"),
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = !hidden,
            modifier = Modifier.fillMaxWidth(),
            enter = fadeIn(tween(200)) + expandVertically(tween(280, easing = ImmersionEasing), expandFrom = Alignment.Bottom),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(240, easing = ImmersionEasing), shrinkTowards = Alignment.Bottom),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(controlsActivity)
                    .morphChromeEntrance(morph, morphTravelPx),
            ) {
                controls(true, true, PlayerDockStyle.LandscapeLyrics)
            }
        }
    }
}

@Suppress("ModifierParameter") // Restrict sheet dragging to the song header, preserving lyric scrolling.
@Composable
private fun SinglePaneLyrics(
    artwork: @Composable (Modifier, Boolean, (() -> Unit)?) -> Unit,
    details: @Composable (Boolean) -> Unit,
    lyrics: @Composable (Modifier) -> Unit,
    captions: (@Composable () -> Unit)?,
    compact: Boolean,
    dismissDrag: Modifier,
    onArtworkClick: () -> Unit,
    immersion: LyricsImmersion,
    hidden: Boolean,
    renderHeight: Dp,
    renderWidth: Dp? = null,
    featherHeight: Dp = 0.dp,
    onBodyTopChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(top = if (compact) 4.dp else 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().then(dismissDrag),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            artwork(Modifier.size(if (compact) 48.dp else 64.dp), true) { onArtworkClick() }
            Box(Modifier.weight(1f)) { details(true) }
        }
        Box(Modifier.weight(1f).padding(top = 8.dp).onGloballyPositioned { onBodyTopChange(it.positionInRoot().y) }) {
            PlayerLyricsPane(
                lyrics = lyrics,
                captions = captions,
                modifier = Modifier.fillMaxSize(),
                hidden = hidden,
                // Reveal more of the same viewport while the dock moves. Only a final
                // landscape width change needs new line breaks and prepared rasters.
                rendererModifier = Modifier.lyricEdgeFeather(if (hidden) 0.dp else featherHeight)
                    .clipToBounds().layout { measurable, constraints ->
                        val width = renderWidth?.roundToPx() ?: constraints.maxWidth
                        val header = if (compact) 60.dp else 84.dp
                        val height = (renderHeight - header).roundToPx().coerceAtLeast(1)
                        val child = measurable.measure(Constraints.fixed(width, height))
                        layout(constraints.maxWidth, constraints.maxHeight) { child.placeRelative(0, 0) }
                    },
                captionActivity = Modifier.controlActivity(immersion),
            )
            // The renderer fades its own bottom edge, so recovery is an overlay instead of a
            // reserved strip: lyrics render all the way to the viewport bottom. The blank
            // target still exposes recovery to keyboard and screen readers.
            Box(Modifier.align(Alignment.BottomCenter)) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = hidden,
                    enter = fadeIn(tween(400, easing = ImmersionEasing)),
                    exit = fadeOut(tween(300, easing = ImmersionEasing)),
                ) {
                    Spacer(
                        Modifier.fillMaxWidth().height(48.dp)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "显示播放控件",
                            ) { immersion.reveal() }
                            .semantics { contentDescription = "显示播放控件" }
                            .testTag("player-reveal-controls"),
                    )
                }
            }
        }
    }
}

internal val ImmersionEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * Draw-phase bridge to the Android mini-player sheet host. Lives in this shared file (compiled by
 * the desktop source set too) so NowPlayingLayout and PlayerArtwork never depend on the Android
 * sheet class directly. Null on desktop and standalone previews.
 */
internal interface PlayerMorphBridge {
    fun chromeAlpha(): Float
    fun miniContentAlpha(): Float
    fun coverSlotAlpha(): Float
    fun reportCoverBounds(thumbnail: Boolean, coords: LayoutCoordinates)
    fun releaseCoverBounds(thumbnail: Boolean)
    fun reportMiniCover(bounds: Rect, cornerRadiusPx: Float)
    fun updatePlayerMeta(lyricsVisible: Boolean, coverBitmap: ImageBitmap?)
}

internal val LocalPlayerMorphBridge = staticCompositionLocalOf<PlayerMorphBridge?> { null }

/** Sheet morph only: draw-phase alpha and lift of full-screen chrome, null-safe off the sheet. */
private fun Modifier.morphChromeEntrance(morph: PlayerMorphBridge?, travelPx: Float): Modifier =
    if (morph == null) this else graphicsLayer {
        val alpha = morph.chromeAlpha()
        this.alpha = alpha
        translationY = (1f - alpha) * travelPx
    }

@Composable
private fun PlayerHeader(
    showLyricsToggle: Boolean,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    onCollapse: () -> Unit,
    headerHeight: Dp,
    modifier: Modifier = Modifier,
    dismissDrag: Modifier,
) {
    val haptics = rememberHaptics()
    val morph = LocalPlayerMorphBridge.current
    val morphTravelPx = with(LocalDensity.current) { 16.dp.toPx() }
    Box(modifier.morphChromeEntrance(morph, morphTravelPx)) {
        Spacer(Modifier.fillMaxWidth().height(headerHeight).then(dismissDrag).testTag("player-header"))
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(64.dp, 48.dp)
                .then(dismissDrag)
                .clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button) { haptics.step(); onCollapse() }
                .semantics { contentDescription = "收起播放器" }
                .testTag("player-collapse"),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .size(40.dp, 4.5.dp)
                    .testTag("player-drag-handle")
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f), CircleShape),
            )
        }
        if (showLyricsToggle) {
            PlayerHeaderToggle(
                checked = showLyrics,
                onCheckedChange = onShowLyricsChange,
                description = if (showLyrics) "收起歌词" else "查看歌词",
                modifier = Modifier.align(Alignment.CenterEnd).testTag("player-toggle-lyrics"),
            ) {
                Icon(Icons.Rounded.Lyrics, contentDescription = null)
            }
        }
    }
}

@Composable
private fun PlayerLyricsPane(
    lyrics: @Composable (Modifier) -> Unit,
    captions: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    hidden: Boolean = false,
    captionActivity: Modifier = Modifier,
    rendererModifier: Modifier = Modifier,
) {
    Box(modifier) {
        lyrics(rendererModifier)
        if (captions != null) {
            AnimatedVisibility(
                visible = !hidden,
                modifier = Modifier.align(Alignment.BottomEnd),
                enter = fadeIn(tween(220, delayMillis = 80)) +
                    slideInVertically(tween(220, delayMillis = 80, easing = ImmersionEasing)) { it },
                exit = fadeOut(tween(200)) +
                    slideOutVertically(tween(280, easing = ImmersionEasing)) { it * 2 },
            ) {
                Surface(
                    modifier = Modifier.then(captionActivity).testTag("player-caption-actions"),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = SecondaryControlContainerAlpha),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        captions()
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerErrorBanner(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val LocalArtworkTransition = staticCompositionLocalOf<Modifier> { Modifier }
// Critically damped: the spatial spring is nonlinear but must never overshoot the cover bounds.
private val artworkBoundsTransform = BoundsTransform {
    _, _ -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)
}

@Composable
private fun PlayerStage(
    showLyrics: Boolean,
    modifier: Modifier = Modifier,
    cover: @Composable () -> Unit,
    lyrics: @Composable () -> Unit,
) {
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val size = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val travel = with(LocalDensity.current) { 16.dp.roundToPx() }
    SharedTransitionLayout(modifier) {
        AnimatedContent(
            targetState = showLyrics,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val offset = if (targetState) travel else -travel
                ((fadeIn(effects) + slideInVertically(spatial) { offset }) togetherWith
                    (fadeOut(effects) + slideOutVertically(spatial) { -offset })) using
                    SizeTransform { _, _ -> size }
            },
            label = "now-playing-stage",
        ) { lyricsShown ->
            val artworkTransition = Modifier.sharedElement(
                rememberSharedContentState(key = "player-artwork"),
                animatedVisibilityScope = this@AnimatedContent,
                boundsTransform = artworkBoundsTransform,
            )
            Box(
                Modifier.fillMaxWidth().then(
                    if (lyricsShown != showLyrics) Modifier.clearAndSetSemantics {} else Modifier,
                ),
            ) {
                CompositionLocalProvider(LocalArtworkTransition provides artworkTransition) {
                    if (lyricsShown) lyrics() else cover()
                }
            }
        }
    }
}

@Composable
private fun CoverAndDetails(
    artwork: @Composable (modifier: Modifier, thumbnail: Boolean, onClick: (() -> Unit)?) -> Unit,
    details: @Composable (Boolean) -> Unit,
    onArtworkClick: (() -> Unit)?,
    compact: Boolean,
    modifier: Modifier = Modifier,
    extraCoverSpacing: Boolean = false,
) {
    val spacing = when {
        compact -> 8.dp
        extraCoverSpacing -> 40.dp
        else -> 16.dp
    }
    val morph = LocalPlayerMorphBridge.current
    val morphTravelPx = with(LocalDensity.current) { 16.dp.toPx() }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            spacing,
            BiasAlignment.Vertical(if (extraCoverSpacing) 0.50f else 0.24f),
        ),
    ) {
        artwork(Modifier.weight(1f, fill = false).fillMaxWidth(), false, onArtworkClick)
        Box(Modifier.fillMaxWidth().morphChromeEntrance(morph, morphTravelPx)) {
            details(compact)
        }
    }
}

@Composable
internal fun PlayerArtwork(
    song: Song,
    artwork: PlayerArtworkState,
    swap: PlayerSwapEngine,
    playing: Boolean,
    buffering: Boolean,
    modifier: Modifier,
    thumbnail: Boolean,
    onClick: (() -> Unit)?,
) {
    val haptics = rememberHaptics()
    val morph = LocalPlayerMorphBridge.current
    if (morph != null) {
        DisposableEffect(morph, thumbnail) {
            onDispose { morph.releaseCoverBounds(thumbnail) }
        }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight, 440.dp)
        val shape = RoundedCornerShape(percent = 10)
        // A lightly under-damped spatial spring makes play/pause feel alive without being noisy.
        val playbackScale by animateFloatAsState(
            targetValue = if (playing || buffering || thumbnail) 1f else 0.96f,
            animationSpec = spring(
                dampingRatio = 0.68f,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "artwork-playback-scale",
        )
        val shadow = with(LocalDensity.current) { if (thumbnail) 0f else 4.dp.toPx() }
        val clickModifier = if (onClick == null) {
            Modifier
        } else {
            Modifier
                .semantics { contentDescription = "${song.name} 封面" }
                .clickable(
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = if (thumbnail) "查看封面" else "查看歌词",
                ) { haptics.tap(); onClick() }
        }
        // The container owns clicks, semantics and the shared cover morph; the swap conveyor
        // rides inside it, so a track change can never disturb the lyrics hand-off bounds.
        Box(
            modifier = Modifier
                .size(side)
                .then(LocalArtworkTransition.current)
                .testTag(if (thumbnail) "player-cover-thumbnail" else "player-cover")
                .graphicsLayer {
                    scaleX = playbackScale
                    scaleY = playbackScale
                }
                .then(
                    if (morph != null) {
                        Modifier.onGloballyPositioned { coords -> morph.reportCoverBounds(thumbnail, coords) }
                    } else {
                        Modifier
                    },
                )
                .then(clickModifier),
            contentAlignment = Alignment.Center,
        ) {
            TrackSwapLayers(
                swap = swap,
                travelScale = if (thumbnail) DockSwapTravelScale else 1f,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = morph?.coverSlotAlpha() ?: 1f },
            ) { track, _ ->
                PlayerArtworkLayer(track, artwork, shape, shadow)
            }
        }
    }
}

@Composable
private fun PlayerArtworkLayer(
    song: Song,
    artwork: PlayerArtworkState,
    shape: RoundedCornerShape,
    shadow: Float,
) {
    // While a track's bitmap is still loading, the newest committed presentation stands in so
    // the gliding layer never flashes a generated placeholder between songs.
    val presentation = artwork.presentationFor(song) ?: artwork.presentation
    Box(
        modifier = Modifier.fillMaxSize().graphicsLayer {
            this.shape = shape
            clip = true
            shadowElevation = shadow
        },
        contentAlignment = Alignment.Center,
    ) {
        if (presentation != null) {
            val image = presentation.image
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                GeneratedCover(
                    seed = presentation.key.songId.hashCode(),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
internal fun PlayerSongDetails(
    liked: Boolean,
    onToggleLike: () -> Unit,
    compact: Boolean,
    swap: PlayerSwapEngine,
    onMore: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().testTag("player-track-details"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Title and artist ride the same conveyor as the cover: one track unit, one motion.
        TrackSwapLayers(
            swap = swap,
            travelScale = if (compact) DockSwapTravelScale else 1f,
            modifier = Modifier.weight(1f),
        ) { track, current ->
            PlayerTrackText(track, compact, current)
        }
        LikeButton(liked = liked, onToggle = onToggleLike, modifier = Modifier.size(48.dp).testTag("player-like"))
        if (onMore != null) {
            val haptics = rememberHaptics()
            IconButton(
                onClick = {
                    haptics.tap()
                    onMore()
                },
                modifier = Modifier.size(48.dp).testTag("player-more"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "更多",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PlayerTrackText(song: Song, compact: Boolean, current: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Single line with an Apple Music style auto scroll: overlong titles and artists
        // glide instead of being cut with an ellipsis, in every player layout.
        SongTitleText(
            title = song.name,
            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = if (current) Modifier.testTag("player-track-title") else Modifier,
            marquee = true,
        )
        MarqueeText(
            text = song.artistText,
            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun PlayerLyricsOptions(
    hasTranslation: Boolean,
    hasRomanization: Boolean,
    showTranslation: Boolean,
    showRomanization: Boolean,
    onShowTranslationChange: (Boolean) -> Unit,
    onShowRomanizationChange: (Boolean) -> Unit,
) {
    if (hasRomanization) {
        PlayerCaptionToggle(
            checked = showRomanization,
            label = "音",
            onCheckedChange = onShowRomanizationChange,
            description = if (showRomanization) "隐藏音译" else "显示音译",
            modifier = Modifier.testTag("lyrics-romanization"),
        )
    }
    if (hasTranslation) {
        PlayerCaptionToggle(
            checked = showTranslation,
            label = "译",
            onCheckedChange = onShowTranslationChange,
            description = if (showTranslation) "隐藏译文" else "显示译文",
            modifier = Modifier.testTag("lyrics-translation"),
        )
    }
}

@Composable
private fun PlayerCaptionToggle(
    checked: Boolean,
    label: String,
    onCheckedChange: (Boolean) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    IconToggleButton(
        checked = checked,
        onCheckedChange = { haptics.toggle(it); onCheckedChange(it) },
        modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { contentDescription = description },
        colors = IconButtonDefaults.iconToggleButtonColors(
            containerColor = Color.Transparent,
            checkedContainerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            checkedContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(
            text = label,
            style = if (checked) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun PlayerHeaderToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val haptics = rememberHaptics()
    val colors = MaterialTheme.colorScheme
    FilledTonalIconToggleButton(
        checked = checked,
        onCheckedChange = { haptics.toggle(it); onCheckedChange(it) },
        modifier = modifier.size(48.dp).semantics { contentDescription = description },
        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
            containerColor = Color.Transparent,
            contentColor = colors.onSurfaceVariant,
            checkedContainerColor = colors.secondaryContainer,
            checkedContentColor = colors.onSecondaryContainer,
        ),
        content = content,
    )
}

@Composable
private fun PlayerEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(92.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "还没有正在播放的歌曲",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "去首页挑一首歌开始播放",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
