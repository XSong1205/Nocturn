@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.ui.composable.list.LyricsLazyListState
import com.mocharealm.accompanist.lyrics.ui.composable.list.LyricsScrollChain
import com.mocharealm.accompanist.lyrics.ui.composable.list.rememberLyricsLazyListState
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeBreathingDotsDefaults
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeLyricsView
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsAnchor
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsFade
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsMotionConfig
import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.ui.components.rememberHaptics
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

// Fluid, near-critically-damped scroll with smooth neighbor coupling. Distant rows are slightly
// overdamped so the cascade converges without jelly wobble; `minResponse` 0.5 lets far rows trail
// instead of clamping at 0.75 and bunching behind the leader.
internal val LineScrollChain = LyricsScrollChain(
    stiffness = 280f,
    damping = 32f,
    coupling = 0.28f,
    distanceFalloff = 0.10f,
    minResponse = 0.50f,
)
// Non-zero initial slope (0.12 y handle) moves with the vocal onset, with a long soft tail (0.2, 1)
// so arrival at the reading anchor is gradual rather than a hard stop.
internal val LineScrollAnimation = tween<Float>(560, easing = CubicBezierEasing(0.22f, 0.12f, 0.2f, 1f))

/** Per-line distance step (dp) for progressive row blur; converted to px for upstream `blurDelta`. */
internal val LyricBlurDeltaPerLine = 1.35.dp

/** Pure direction tracker for the renderer's non-observable IntArray [lastIndex, isBackward]. */
internal fun updateLyricDirection(state: IntArray, index: Int) {
    val previous = state[0]
    if (index < previous) state[1] = 1 else if (index > previous) state[1] = 0
    state[0] = index
}

internal fun Typography.lyricLineStyle(compact: Boolean) = if (compact) {
    headlineMedium
} else {
    headlineLarge
}

internal fun Typography.lyricCaptionStyle(compact: Boolean, color: Color) = bodyMedium.copy(
    color = color.copy(alpha = 0.68f),
    fontSize = if (compact) 16.sp else 18.sp,
    lineHeight = if (compact) 21.sp else 24.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
    fontWeight = FontWeight.Medium,
)

internal enum class LyricsStage {
    Loading,
    Empty,
    Content,
}

internal typealias LyricLineInteraction = @Composable (index: Int, click: () -> Unit) -> Modifier

/** Share loading, empty and playback-clock behavior across both lyrics renderers. */
@Composable
internal fun LyricsView(
    lyrics: Lyrics,
    positionMs: Long,
    loading: Boolean,
    modifier: Modifier = Modifier,
    onLineClick: ((LyricLine) -> Unit)? = null,
    durationMs: Long = 0L,
    playing: Boolean = false,
    showTranslation: Boolean = true,
    showRomanization: Boolean = false,
    positionSampledAtNanos: Long = 0L,
    positionDiscontinuity: Long = 0L,
    playbackSpeed: Float = 1f,
    positionOverride: Boolean = false,
    songId: Long? = null,
    onLineLongClick: ((Int) -> Unit)? = null,
    motionConfig: LyricsMotionConfig = LyricsMotionConfig.Default,
) {
    val currentStage = when {
        lyrics.isEmpty && loading -> LyricsStage.Loading
        lyrics.isEmpty -> LyricsStage.Empty
        else -> LyricsStage.Content
    }
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    AnimatedContent(
        targetState = currentStage,
        transitionSpec = {
            (
                fadeIn(animationSpec = effects) +
                    scaleIn(initialScale = 0.96f, animationSpec = spatial)
            ) togetherWith (
                fadeOut(animationSpec = effects) +
                    scaleOut(targetScale = 1.02f, animationSpec = spatial)
            )
        },
        contentAlignment = Alignment.Center,
        label = "lyrics-view-stage",
        modifier = modifier.fillMaxSize(),
    ) { stage ->
        when (stage) {
            LyricsStage.Loading -> LyricsLoading(modifier = Modifier.fillMaxSize())
            LyricsStage.Empty -> LyricsPlaceholder(modifier = Modifier.fillMaxSize())
            LyricsStage.Content -> {
                // Hashing Lyrics directly as a composition key walks every word at each player sample.
                val contentKey = remember(lyrics, songId) { Any() }
                key(contentKey) {
                    val position = rememberLyricsPosition(
                        positionMs, durationMs, playing, positionSampledAtNanos,
                        positionDiscontinuity, playbackSpeed, positionOverride,
                    )
                    PlatformLyricsContent(
                        lyrics, position, onLineClick, onLineLongClick, showTranslation, showRomanization,
                    ) { interaction ->
                        val order = remember(lyrics) { lyrics.lines.indices.sortedBy { lyrics.lines[it].startMs } }
                        val synced = remember(lyrics, durationMs) { lyrics.toAccompanistLyrics(durationMs, order) }
                        val listState = rememberLyricsLazyListState(
                            initialFirstVisibleItemIndex = lyrics.indexAt(positionMs).coerceAtLeast(0),
                        )
                        LyricsRenderer(
                            lyrics, synced, order, listState, position, onLineClick, interaction,
                            showTranslation, showRomanization, positionOverride, motionConfig,
                            Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

/** Stable inputs let controller samples skip the prepared renderer between actual line changes. */
@Composable
private fun LyricsRenderer(
    lyrics: Lyrics,
    synced: SyncedLyrics,
    order: List<Int>,
    listState: LyricsLazyListState,
    position: IntState,
    onLineClick: ((LyricLine) -> Unit)?,
    interaction: LyricLineInteraction?,
    showTranslation: Boolean,
    showRomanization: Boolean,
    scrubbing: Boolean,
    motionConfig: LyricsMotionConfig,
    modifier: Modifier,
) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    // Track [lastIndex, isBackward] in a plain IntArray inside derivedStateOf so no Compose state
    // is written during composition (avoids snapshot churn and keeps chain bypass stateless).
    val directionState = remember(lyrics, position) { intArrayOf(lyrics.indexAt(position.intValue.toLong()), 0) }
    val isBackward by remember(lyrics, position, directionState) {
        derivedStateOf {
            updateLyricDirection(directionState, lyrics.indexAt(position.intValue.toLong()))
            directionState[1] != 0
        }
    }

    val currentLine by remember(lyrics, position) {
        derivedStateOf { lyrics.lines.getOrNull(lyrics.indexAt(position.intValue.toLong())) }
    }
    val timeProvider = remember(position) { { position.intValue } }
    val typography = MaterialTheme.typography
    val onClick = remember(lyrics, synced, order, onLineClick, haptics, directionState) {
        { clicked: ISyncedLine ->
            val index = order.getOrNull(synced.lines.indexOfFirst { it === clicked }) ?: -1
            if (index in lyrics.lines.indices) {
                updateLyricDirection(directionState, index)
                if (onLineClick != null) {
                    lyrics.lines.getOrNull(index)?.let { haptics.confirm(); onLineClick(it) }
                }
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val compact = maxHeight < 320.dp || maxWidth < 300.dp
        val density = LocalDensity.current
        val colors = MaterialTheme.colorScheme
        val mainStyle = typography.lyricLineStyle(compact)
        val captionStyle = typography.lyricCaptionStyle(compact, colors.onSurface)
        KaraokeLyricsView(
            listState = listState,
            lyrics = synced,
            currentPosition = timeProvider,
            onLineClicked = onClick,
            onLinePressed = {},
            lineInteraction = interaction?.let { row -> { index, click -> row(order[index], click) } },
            modifier = Modifier.fillMaxSize().testTag("player-lyrics-list").semantics {
                currentLine?.let { line ->
                    text = AnnotatedString(listOfNotNull(
                        line.text,
                        line.translation?.takeIf { showTranslation && it.isNotBlank() },
                        line.romanization?.takeIf { showRomanization && it.isNotBlank() },
                    ).distinct().joinToString("\n"))
                }
            },
            normalLineTextStyle = mainStyle,
            translationTextStyle = captionStyle,
            phoneticTextStyle = captionStyle,
            textColor = colors.onSurface,
            // Upstream defaults these instrumental "breathing" dots to white, which disappears on
            // the light theme. Follow the lyric text color so they stay visible in both themes.
            breathingDotsDefaults = KaraokeBreathingDotsDefaults(
                breathingDotsColor = colors.onSurface,
            ),
            blendMode = BlendMode.SrcOver,
            // Blur cached row layers, never the whole scrolling viewport. Browsing removes the blur.
            useBlurEffect = lyricsBlurAvailable,
            // Upstream blurDelta is in pixels (per distance step), not dp. Convert explicitly so
            // high-density screens get consistent soft blur instead of sub-pixel step rounding.
            blurDelta = with(density) { LyricBlurDeltaPerLine.toPx() },
            showTranslation = showTranslation,
            showPhonetic = showRomanization,
            anchor = LyricsAnchor.Fraction(if (compact) 0.20f else 0.13f),
            topFade = LyricsFade.Fraction(if (compact) 0.08f else 0.12f),
            bottomFade = LyricsFade.Fraction(if (compact) 0.14f else 0.20f),
            itemSpacing = if (compact) 12.dp else 22.dp,
            keepAliveZone = 48.dp,
            scrollAnimationSpec = LineScrollAnimation,
            scrollChain = if (scrubbing || isBackward) null else LineScrollChain,
            autoScrollResumeDelayMillis = 3_500,
            motionConfig = motionConfig,
        )
        androidx.compose.animation.AnimatedVisibility(
            visible = listState.isManualScrolling,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                TextButton(
                    onClick = {
                        haptics.tap()
                        scope.launch {
                            listState.stopScroll()
                            listState.resumeAutoScroll()
                        }
                    },
                    modifier = Modifier.testTag("lyrics-resume-follow"),
                ) { Text("回到当前歌词") }
            }
        }
    }
}

/** Keep one observable clock for the scene's lifetime. Frame ticks never invalidate the screen. */
@Composable
internal fun rememberLyricsPosition(
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    positionSampledAtNanos: Long = 0L,
    positionDiscontinuity: Long = 0L,
    playbackSpeed: Float = 1f,
    positionOverride: Boolean = false,
): IntState {
    val sample = rememberUpdatedState(LyricsPositionSample(
        positionMs, durationMs, playing, positionSampledAtNanos,
        positionDiscontinuity, playbackSpeed, positionOverride,
    ))
    val position = remember { mutableIntStateOf(interpolatedLyricsPosition(positionMs, 0, playing, durationMs)) }
    val clock = remember { LyricsPlaybackClock(position.intValue) }
    LaunchedEffect(position) {
        snapshotFlow { sample.value }.collectLatest { anchor ->
            val receivedAt = lyricsNanoTime()
            val sampledAt = anchor.sampledAtNanos.takeIf { it > 0L } ?: receivedAt
            var now = receivedAt
            position.intValue = clock.positionAt(anchor, receivedAt, now)
            if (!anchor.playing) return@collectLatest
            val limit = anchor.durationMs.takeIf { it > 0L } ?: Int.MAX_VALUE.toLong()
            var initialFrameTimeNanos: Long? = null
            while ((now - sampledAt).coerceAtLeast(0L) < 750_000_000L && position.intValue < limit) {
                withFrameNanos { frameTimeNanos ->
                    // Choreographer frame timestamps use a different sleep basis. Use the exact
                    // same elapsed-realtime clock as the source, but allow frame-clock delta to
                    // advance simulated test environments deterministically.
                    val frameOrigin = initialFrameTimeNanos ?: frameTimeNanos.also { initialFrameTimeNanos = it }
                    val frameElapsedNanos = (frameTimeNanos - frameOrigin).coerceAtLeast(0L)
                    val realNow = lyricsNanoTime()
                    now = maxOf(realNow, receivedAt + frameElapsedNanos)
                    position.intValue = clock.positionAt(anchor, receivedAt, now)
                }
            }
        }
    }
    return position
}

@Composable
private fun LyricsLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ContainedLoadingIndicator(modifier = Modifier.size(52.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            text = "正在加载歌词",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LyricsPlaceholder(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(84.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "暂无歌词",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "纯音乐，请欣赏",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(width = 54.dp, height = 4.dp)
                .background(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                ),
        )
    }
}
