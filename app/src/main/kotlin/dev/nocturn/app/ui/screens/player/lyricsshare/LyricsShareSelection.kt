@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.player.lyricsshare

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.components.GeneratedCover
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.theme.NocturnText
import kotlinx.coroutines.flow.first

@Composable
internal fun SelectionModeMenu(editor: LyricsShareState, enabled: Boolean, compact: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    val selectedMode = editor.selection.mode
    fun label(mode: SelectionMode) = if (mode == SelectionMode.Smart) "智能连选" else "逐行选择"
    Box {
        val button = Modifier.testTag("lyrics-share-mode").semantics { stateDescription = label(selectedMode) }
        if (compact) {
            IconButton({ expanded = true }, enabled = enabled, modifier = button.size(48.dp)) {
                Icon(Icons.Rounded.Tune, contentDescription = "选择模式")
            }
        } else {
            TextButton(onClick = { expanded = true }, enabled = enabled, modifier = button.heightIn(min = 48.dp)) {
                Text(label(selectedMode))
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            SelectionMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(label(mode)) },
                    onClick = { editor.changeMode(mode); expanded = false },
                    trailingIcon = {
                        if (mode == selectedMode) Icon(Icons.Rounded.Check, contentDescription = null)
                    },
                    modifier = Modifier.semantics { selected = mode == selectedMode },
                )
            }
        }
    }
}

@Composable
internal fun LyricsShareSelection(
    editor: LyricsShareState,
    assets: ShareAssets?,
    list: LazyListState,
    centerAnchor: Boolean,
    onCentered: () -> Unit,
    enabled: Boolean,
    onLimit: () -> Unit,
    songInToolbar: Boolean,
    modifier: Modifier = Modifier,
) {
    val document = editor.document
    val haptics = rememberHaptics()
    val selection = editor.selection
    val largeText = LocalDensity.current.fontScale > 1.35f
    BoxWithConstraints(modifier) {
        val separateCaptions = !songInToolbar && (largeText ||
            maxWidth < 384.dp && document.hasTranslation && document.hasRomanization)
        Column(Modifier.fillMaxSize()) {
            if (!songInToolbar) SongInfo(editor, assets)
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!separateCaptions) CaptionOptions(editor, enabled, Modifier.weight(1f))
                val count = selection.indices.size
                Text(
                    "已选",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "$count / $MaxSharedLyrics",
                    style = NocturnText.numeric.copy(fontSize = MaterialTheme.typography.labelLarge.fontSize),
                    modifier = Modifier.testTag("lyrics-share-count"),
                )
                if (separateCaptions) Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = editor::clear,
                    enabled = enabled && selection.canExport,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("清空") }
            }
            if (separateCaptions) CaptionOptions(editor, enabled, Modifier.padding(horizontal = 20.dp))
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("lyrics-share-list"),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(document.lines, key = { _, line -> line.sourceIndex }) { index, line ->
                    val selected = index in selection.indices
                    ShareLineRow(
                        line, editor.options, selected, enabled,
                        joinsAbove = selected && index - 1 in selection.indices,
                        joinsBelow = selected && index + 1 in selection.indices,
                        onToggle = {
                            if (editor.select(index)) haptics.toggle(!selected) else onLimit()
                        },
                    )
                }
            }
        }
        LaunchedEffect(list) {
            if (!centerAnchor) return@LaunchedEffect
            val target = document.anchor
            list.scrollToItem(target)
            val info = snapshotFlow { list.layoutInfo }.first { layout ->
                layout.viewportEndOffset > 0 && layout.visibleItemsInfo.any { it.index == target }
            }
            val item = info.visibleItemsInfo.first { it.index == target }
            val offset = (info.viewportEndOffset * 0.4f - item.size / 2f).coerceAtLeast(0f)
            list.scrollBy(item.offset - offset)
            onCentered()
        }
    }
}

@Composable
internal fun SongInfo(
    editor: LyricsShareState,
    assets: ShareAssets?,
    modifier: Modifier = Modifier,
    inToolbar: Boolean = false,
) {
    val song = editor.document
    val cover = assets?.cover?.let { remember(it) { it.asImageBitmap() } } ?: editor.initialCover
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(if (inToolbar) PaddingValues(end = 8.dp)
            else PaddingValues(horizontal = 20.dp, vertical = 8.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val art = Modifier.size(if (inToolbar) 48.dp else 56.dp).clip(MaterialTheme.shapes.small)
        if (cover != null) {
            Image(cover, contentDescription = null, modifier = art, contentScale = ContentScale.Crop)
        } else {
            GeneratedCover(seed = song.songId.hashCode(), modifier = art)
        }
        Column(Modifier.weight(1f)) {
            val condensed = inToolbar && LocalDensity.current.fontScale > 1.3f
            Text(
                if (condensed) "${song.title} · ${song.artist}" else song.title,
                style = if (inToolbar) MaterialTheme.typography.titleMediumEmphasized
                    else MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                maxLines = 1,
            )
            if (!condensed) Text(
                song.artist, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                modifier = Modifier.horizontalScroll(rememberScrollState()), maxLines = 1,
            )
        }
    }
}

@Composable
internal fun CaptionOptions(editor: LyricsShareState, enabled: Boolean, modifier: Modifier = Modifier) {
    val document = editor.document
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (document.hasTranslation) {
            CaptionChip("翻译", editor.options.translation, enabled, editor::setTranslation)
        }
        if (document.hasRomanization) {
            CaptionChip("音译", editor.options.romanization, enabled, editor::setRomanization)
        }
    }
}

@Composable
private fun CaptionChip(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    FilterChip(
        selected = checked,
        onClick = { change(!checked) },
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = if (checked) {
            { Icon(Icons.Rounded.Done, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else null,
        modifier = Modifier.heightIn(min = 48.dp).testTag("lyrics-share-$label"),
    )
}

@Composable
private fun ShareLineRow(
    line: ShareLine,
    options: ArtworkOptions,
    checked: Boolean,
    enabled: Boolean,
    joinsAbove: Boolean,
    joinsBelow: Boolean,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val shape = MaterialTheme.shapes.medium
    val normal = with(LocalDensity.current) { shape.topStart.toPx(Size.Zero, this).toDp() }
    val top by animateDpAsState(if (joinsAbove) 4.dp else normal, motion.fastSpatialSpec(), label = "group-top")
    val bottom by animateDpAsState(if (joinsBelow) 4.dp else normal, motion.fastSpatialSpec(), label = "group-bottom")
    val fill by animateColorAsState(
        if (checked) colors.primaryContainer else colors.primaryContainer.copy(alpha = 0f),
        motion.fastEffectsSpec(), label = "line-selection",
    )
    val ink by animateColorAsState(
        if (checked) colors.onPrimaryContainer else colors.onSurface, motion.fastEffectsSpec(), label = "line-ink",
    )
    val caption = if (checked) colors.onPrimaryContainer else colors.onSurfaceVariant
    val tick by animateFloatAsState(if (checked) 1f else 0f, motion.fastEffectsSpec(), label = "line-check")
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clip(RoundedCornerShape(top, top, bottom, bottom)).background(fill)
            .testTag("lyrics-share-line-${line.sourceIndex}")
            .semantics { selected = checked }
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // Use the same glyph metrics in both states. A thin stroke adds optical weight
            // without reflowing text near a wrap boundary or moving the next row.
            var layout by remember(line.sourceIndex) { mutableStateOf<TextLayoutResult?>(null) }
            Text(
                line.original, color = ink,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                onTextLayout = { layout = it },
                modifier = Modifier.drawWithContent {
                    drawContent()
                    val text = layout
                    if (tick > 0f && text != null) {
                        drawText(text, color = ink, alpha = tick, drawStyle = Stroke(width = 0.38.dp.toPx()))
                    }
                },
            )
            if (options.translation) line.translation?.let {
                Text(it, color = caption, style = MaterialTheme.typography.bodyLarge)
            }
            if (options.romanization) line.romanization?.let {
                Text(it, color = caption, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.width(10.dp))
        Icon(
            Icons.Rounded.Check, contentDescription = null, tint = ink,
            modifier = Modifier.size(24.dp).graphicsLayer {
                alpha = tick
                scaleX = 0.8f + tick * 0.2f
                scaleY = scaleX
            },
        )
    }
}
