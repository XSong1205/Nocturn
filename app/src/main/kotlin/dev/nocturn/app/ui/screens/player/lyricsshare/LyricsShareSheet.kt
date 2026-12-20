@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.player.lyricsshare

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.nocturn.app.ui.adaptive.currentWindowWidthClass
import dev.nocturn.app.ui.components.GlassModalBottomSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data object PreviewBackInfo : NavigationEventInfo()

@Composable
internal fun LyricsShareSheet(editor: LyricsShareState, onDismiss: () -> Unit) {
    val widthClass = currentWindowWidthClass()
    val expanded = widthClass.isExpanded
    val preview = editor.preview && !expanded
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    GlassModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        sheetMaxWidth = if (expanded) 1160.dp else 600.dp,
        modifier = Modifier.testTag("lyrics-share-sheet"),
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !preview),
    ) {
        val navigation = rememberNavigationEventState(currentInfo = PreviewBackInfo)
        NavigationBackHandler(
            state = navigation,
            isBackEnabled = preview,
            onBackCompleted = { editor.preview = false },
        )
        val progress = (navigation.transitionState as? NavigationEventTransitionState.InProgress)
            ?.latestEvent?.progress ?: 0f
        val scale by animateFloatAsState(
            1f - progress * 0.035f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "preview-back",
        )
        // Leave the draggable anchor's constraints at full window height so the gap stays above
        // the sheet, even on edge-to-edge devices. Material reserves the handle and safe insets.
        BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight(0.94f).graphicsLayer { scaleX = scale; scaleY = scale }) {
            ShareContent(editor, expanded, preview, short = maxHeight < 420.dp, onClose = {
                scope.launch {
                    sheet.hide()
                    if (!sheet.isVisible) onDismiss()
                }
            })
        }
    }
}

@Composable
private fun ShareContent(
    editor: LyricsShareState,
    expanded: Boolean,
    preview: Boolean,
    short: Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val colors = MaterialTheme.colorScheme
    val palette = ArtworkPalette(colors.primary.toArgb(), colors.tertiary.toArgb(), colors.surfaceContainerHighest.toArgb())
    var assets by remember(editor, palette) { mutableStateOf<ShareAssets?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var assetError by remember { mutableStateOf(false) }
    LaunchedEffect(editor) {
        // Also expire old files if Android discarded a pending job during a reboot.
        withContext(Dispatchers.IO) { cleanShareCache(context) }
    }
    LaunchedEffect(editor, palette, attempt) {
        if (assets == null) {
            assetError = false
            try {
                assets = ShareAssets.prepare(context, editor, palette)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                assetError = true
            }
        }
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = editor.document.anchor)
    var centered by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val selection = editor.selection
    val request = remember(editor, selection.indices, editor.options, assets) {
        assets?.takeIf { selection.canExport }?.let {
            ArtworkRequest(editor.document, editor.document.selected(selection), editor.options, it)
        }
    }
    val showPoster = preview || expanded
    var result by remember(request, attempt) { mutableStateOf<PreviewResult>(PreviewResult.Loading) }
    LaunchedEffect(request, showPoster, attempt, assetError) {
        if (assetError) {
            result = PreviewResult.Error("封面处理失败，请重试", false)
        } else if (showPoster && request != null && result !is PreviewResult.Ready) {
            delay(100)
            result = try {
                withContext(Dispatchers.Default) {
                    val renderer = request.renderer(context)
                    PreviewResult.Ready(renderer, renderer.render(preview = true))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ArtworkException) {
                PreviewResult.Error(failure.reason, failure.suggestAuto)
            } catch (_: Exception) {
                PreviewResult.Error("预览生成失败，请重试", false)
            }
        }
    }
    val export = rememberExport(editor, request, result, snackbar)
    val enabled = !export.busy
    val canShare = enabled && request != null && (!showPoster || result is PreviewResult.Ready)
    val onLimit: () -> Unit = {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar("最多可选择 ${MaxSharedLyrics} 行歌词")
        }
    }
    val selectionPane: @Composable (Modifier) -> Unit = { modifier ->
        LyricsShareSelection(
            editor, assets, list, centerAnchor = !centered, onCentered = { centered = true },
            enabled, onLimit, songInToolbar = short, modifier = modifier,
        )
    }
    val previewPane: @Composable (Modifier) -> Unit = { modifier ->
        LyricsSharePreview(editor, result, enabled, retry = { attempt++ }, modifier)
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        ShareHeader(editor, assets, preview, short, enabled, onClose)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (expanded) {
                Row(Modifier.fillMaxSize()) {
                    selectionPane(Modifier.weight(1f).fillMaxHeight())
                    previewPane(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                val motion = MaterialTheme.motionScheme
                val movement = motion.fastSpatialSpec<IntOffset>()
                val fade = motion.fastEffectsSpec<Float>()
                AnimatedContent(
                    targetState = preview,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val direction = if (targetState) 1 else -1
                        (fadeIn(fade) + slideInHorizontally(movement) { it / 10 * direction }) togetherWith
                            (fadeOut(fade) + slideOutHorizontally(movement) { -it / 10 * direction })
                    },
                    label = "lyrics-share-preview",
                ) { displaying ->
                    if (displaying) previewPane(Modifier.fillMaxSize()) else selectionPane(Modifier.fillMaxSize())
                }
            }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
        }
        if (assetError && !showPoster) {
            androidx.compose.material3.TextButton(onClick = { attempt++ }) { Text("封面处理失败，点此重试") }
        }
        if (export.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "正在导出图片" })
        }
        ShareActions(
            showPoster, enabled && selection.canExport, canShare,
            onPreview = { editor.preview = true },
            onExport = export.start,
        )
    }
}

@Composable
private fun ShareHeader(
    editor: LyricsShareState,
    assets: ShareAssets?,
    preview: Boolean,
    short: Boolean,
    enabled: Boolean,
    onClose: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 355.dp || LocalDensity.current.fontScale > 1.3f
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().padding(start = if (preview) 8.dp else 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (preview) {
                    IconButton(onClick = { editor.preview = false }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回选择歌词")
                    }
                }
                if (short && !preview) {
                    SongInfo(editor, assets, Modifier.weight(1f).semantics { heading() }, inToolbar = true)
                } else {
                    Text(
                        if (preview) "图片预览" else "分享歌词",
                        style = if (compact) MaterialTheme.typography.titleLargeEmphasized
                            else MaterialTheme.typography.headlineSmallEmphasized,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                }
                if (!preview) SelectionModeMenu(editor, enabled, compact)
                if (preview && (!compact || short)) {
                    CaptionOptions(editor, enabled, Modifier.widthIn(max = this@BoxWithConstraints.maxWidth * 0.42f))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭歌词分享")
                }
            }
            if (preview && compact && !short) CaptionOptions(editor, enabled, Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun ShareActions(
    showingPoster: Boolean,
    canPreview: Boolean,
    canShare: Boolean,
    onPreview: () -> Unit,
    onExport: (ExportAction) -> Unit,
) {
    BoxWithConstraints(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        val compact = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.3f
        val button = Modifier.heightIn(min = 50.dp)
        val label = if (showingPoster) "保存图片" else "预览"
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(
                onClick = { if (showingPoster) onExport(ExportAction.Save) else onPreview() },
                enabled = if (showingPoster) canShare else canPreview,
                modifier = button.weight(1f).testTag(if (showingPoster) "lyrics-share-save" else "lyrics-share-open-preview"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 10.dp),
            ) {
                if (!compact) {
                    Icon(if (showingPoster) Icons.Rounded.Download else Icons.Rounded.Visibility, null)
                    Spacer(Modifier.width(8.dp))
                }
                Text(label)
            }
            Button(
                onClick = { onExport(ExportAction.Share) }, enabled = canShare,
                modifier = button.weight(1.12f).testTag("lyrics-share-send"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 10.dp),
            ) {
                if (!compact) {
                    Icon(Icons.Rounded.Share, null)
                    Spacer(Modifier.width(8.dp))
                }
                Text("分享图片")
            }
        }
    }
}
