@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.player.lyricsshare

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt

internal sealed interface PreviewResult {
    data object Loading : PreviewResult
    class Ready(val renderer: LyricsShareRenderer, val bitmap: Bitmap) : PreviewResult
    class Error(val message: String, val suggestAuto: Boolean) : PreviewResult
}

@Composable
internal fun LyricsSharePreview(
    editor: LyricsShareState,
    result: PreviewResult,
    enabled: Boolean,
    retry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)
                .testTag("lyrics-share-preview"),
            contentAlignment = Alignment.Center,
        ) {
            when {
                !editor.selection.canExport -> Text("选择歌词后在这里预览", color = MaterialTheme.colorScheme.onSurfaceVariant)
                result is PreviewResult.Ready -> ZoomablePoster(result.bitmap, editor.document.title)
                result is PreviewResult.Error -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                ) {
                    Text(result.message, style = MaterialTheme.typography.bodyLarge)
                    TextButton(
                        onClick = {
                            if (result.suggestAuto) editor.changeRatio(ArtworkRatio.Auto) else retry()
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(if (result.suggestAuto) "切换为自适应" else "重试") }
                }
                else -> CircularProgressIndicator(Modifier.semantics { contentDescription = "正在生成预览" })
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ArtworkRatio.entries.forEach { ratio ->
                val selected = editor.options.ratio == ratio
                FilterChip(
                    selected = selected,
                    onClick = { editor.changeRatio(ratio) },
                    enabled = enabled,
                    label = { Text(ratio.label) },
                    leadingIcon = if (selected) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else null,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("lyrics-ratio-${ratio.name}"),
                )
            }
        }
    }
}

/** Keep the pinch centroid fixed in poster space. At 1×, hand vertical overscroll to the sheet. */
private class PosterViewport(view: Size, aspect: Float) {
    private val width = view.width
    private val height = view.height
    // Show the whole composition by default, including on a short landscape phone. Long images
    // scroll from the top at a readable width, bounded so the first line remains in view.
    private val fit = if (aspect > 2f) minOf(width, height * 1.5f) else minOf(width, height / aspect)
    private val image = Size(fit, fit * aspect)
    var zoom by mutableFloatStateOf(1f)
        private set
    var origin by mutableStateOf(Offset.Zero)
        private set
    val size get() = image * zoom
    val scrollRange get() = (size.height - height).coerceAtLeast(0f)

    init { reset() }

    fun reset() {
        zoom = 1f
        origin = clamp(Offset.Zero)
    }

    private fun clamp(offset: Offset): Offset {
        fun axis(position: Float, remaining: Float) =
            if (remaining >= 0) remaining / 2f else position.coerceIn(remaining, 0f)
        return Offset(axis(offset.x, width - size.width), axis(offset.y, height - size.height))
    }

    fun transform(center: Offset, scale: Float, pan: Offset) {
        val previous = zoom
        zoom = (zoom * scale).coerceIn(1f, 4f)
        origin = clamp(center + (origin - center) * (zoom / previous) + pan)
    }

    fun scroll(delta: Float): Float {
        val was = origin.y
        origin = clamp(origin + Offset(0f, delta))
        return origin.y - was
    }
}

@Composable
private fun ZoomablePoster(bitmap: Bitmap, title: String) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val view = remember(bounds, bitmap) { PosterViewport(bounds.toSize(), image.height.toFloat() / image.width) }
    val scroll = rememberScrollableState { delta -> view.scroll(delta) }
    val transform = rememberTransformableState { center, scale, pan, _ -> view.transform(center, scale, pan) }
    Canvas(
        Modifier.fillMaxSize().onSizeChanged { bounds = it }.clipToBounds().testTag("lyrics-share-poster")
            .semantics {
                contentDescription = "$title 歌词海报"
                stateDescription = "缩放 ${(view.zoom * 100).roundToInt()}%"
                onClick("恢复适配") { view.reset(); true }
                verticalScrollAxisRange = ScrollAxisRange({ (-view.origin.y).coerceAtLeast(0f) }, { view.scrollRange })
                scrollBy { _, y -> view.scroll(-y) != 0f }
            }
            .pointerInput(view) { detectTapGestures(onDoubleTap = { view.reset() }) }
            .scrollable(scroll, Orientation.Vertical, enabled = view.zoom == 1f)
            .transformable(transform, canPan = { view.zoom > 1f }),
    ) {
        drawImage(
            image,
            dstOffset = IntOffset(view.origin.x.roundToInt(), view.origin.y.roundToInt()),
            dstSize = IntSize(view.size.width.roundToInt(), view.size.height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}
