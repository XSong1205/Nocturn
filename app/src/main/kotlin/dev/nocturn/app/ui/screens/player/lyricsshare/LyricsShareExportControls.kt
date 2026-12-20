package dev.nocturn.app.ui.screens.player.lyricsshare

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class ExportControls(val busy: Boolean, val start: (ExportAction) -> Unit)

@Composable
internal fun rememberExport(
    editor: LyricsShareState,
    request: ArtworkRequest?,
    result: PreviewResult,
    snackbar: SnackbarHostState,
): ExportControls {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var action by remember { mutableStateOf<ExportAction?>(null) }
    var awaitingResult by rememberSaveable { mutableStateOf(false) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        awaitingResult = false
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        awaitingResult = false
        if (granted) action = ExportAction.Save
        else scope.launch {
            if (snackbar.showSnackbar(
                    "未获得存储权限，无法保存图片", "重试", duration = SnackbarDuration.Long,
                ) == SnackbarResult.ActionPerformed
            ) action = ExportAction.Save
        }
    }
    LaunchedEffect(action, request != null) {
        val exporting = action ?: return@LaunchedEffect
        if (request == null) {
            // A restored permission result can arrive before the cover cache has been read.
            if (!editor.selection.canExport) action = null
            return@LaunchedEffect
        }
        snackbar.currentSnackbarData?.dismiss()
        try {
            if (exporting == ExportAction.Save && Build.VERSION.SDK_INT < 29 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                awaitingResult = true
                permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return@LaunchedEffect
            }
            val renderer = (result as? PreviewResult.Ready)?.renderer ?: request.renderer(context)
            val uri = exportLyricsShare(context, renderer, request.document.title, exporting)
            when (exporting) {
                ExportAction.Save -> scope.launch { snackbar.showSnackbar("图片已保存") }
                ExportAction.Share -> {
                    awaitingResult = true
                    chooser.launch(Intent.createChooser(sharePosterIntent(uri), "分享歌词"))
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            awaitingResult = false
            val message = when (failure) {
                is ArtworkException -> failure.reason
                is ActivityNotFoundException -> "找不到可分享图片的应用"
                is SecurityException -> "没有访问图片存储的权限"
                else -> "图片写入失败，请检查可用存储空间"
            }
            val auto = (failure as? ArtworkException)?.suggestAuto == true
            scope.launch {
                val response = snackbar.showSnackbar(message, if (auto) "自适应" else "重试", duration = SnackbarDuration.Long)
                if (response == SnackbarResult.ActionPerformed) {
                    if (auto) editor.changeRatio(ArtworkRatio.Auto) else action = exporting
                }
            }
        } finally {
            action = null
        }
    }
    return ExportControls(action != null || awaitingResult) { requested ->
        if (action == null && !awaitingResult && request != null) action = requested
    }
}
