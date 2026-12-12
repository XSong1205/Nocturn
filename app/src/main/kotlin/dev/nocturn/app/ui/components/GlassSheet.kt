@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.components

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.theme.LocalIsDarkTheme
import java.util.function.Consumer

/**
 * Whether the platform can frost what sits behind a modal window.
 *
 * Modal sheets and dialogs live in their own window, so they cannot sample the shell's in-window
 * backdrop layer the way the mini player does. Android 12 (API 31) added cross-window blur, which
 * [BlurBehindWindow] turns on; below that every glass surface keeps its opaque container color.
 */
private val windowBlurSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Whether the frosted backdrop will actually render right now: the platform supports cross-window
 * blur and the system has not switched it off (battery saver, low-end devices, developer options).
 * A translucent sheet without the blur behind it would just look like a see-through panel, so
 * callers fall back to the opaque container when this is false.
 */
@Composable
private fun windowBlurEnabled(): Boolean {
    if (!windowBlurSupported) return false
    val context = LocalContext.current
    val windowManager = remember(context) { context.getSystemService(WindowManager::class.java) }
    var enabled by remember(windowManager) {
        mutableStateOf(windowManager?.isCrossWindowBlurEnabled == true)
    }
    DisposableEffect(windowManager) {
        val listener = Consumer<Boolean> { value -> enabled = value }
        windowManager?.addCrossWindowBlurEnabledListener(listener)
        onDispose { windowManager?.removeCrossWindowBlurEnabledListener(listener) }
    }
    return enabled
}

/** Radius of the frosted backdrop behind glass sheets, matching the mini player capsule. */
private val GlassSheetBlurRadius = 32.dp

/** Top corner radius of a glass sheet, matching the expressive shape scale. */
private val GlassSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/**
 * Container tint for a glass sheet: a translucent container tone while the window behind is being
 * blurred, and the plain opaque tone everywhere else.
 */
@Composable
fun glassSheetContainerColor(blur: Boolean = windowBlurEnabled()): Color {
    val dark = LocalIsDarkTheme.current
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    return remember(dark, base, blur) {
        if (blur) base.copy(alpha = if (dark) 0.74f else 0.80f) else base
    }
}

/**
 * Container tint for a glass dialog. Dialogs cover less of the page than sheets, so they keep a
 * slightly denser tint to stay readable over bright artwork.
 */
@Composable
fun glassDialogContainerColor(blur: Boolean = windowBlurEnabled()): Color {
    val dark = LocalIsDarkTheme.current
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    return remember(dark, base, blur) {
        if (blur) base.copy(alpha = if (dark) 0.82f else 0.88f) else base
    }
}

/**
 * A [ModalBottomSheet] that behaves like the mini player capsule: the page behind the sheet window
 * is frosted and the sheet itself is a translucent tinted surface over it, so the two read as the
 * same glass material. On platforms without cross-window blur the sheet is a plain opaque surface.
 *
 * @param onDismissRequest called when the sheet or its scrim is dismissed.
 * @param sheetState state of the sheet, normally created with `rememberBottomSheetState`.
 * @param blurRadius radius of the backdrop blur behind the sheet window.
 */
@Composable
fun GlassModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    blurRadius: Dp = GlassSheetBlurRadius,
    content: @Composable ColumnScope.() -> Unit,
) {
    val blur = windowBlurEnabled()
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = GlassSheetShape,
        containerColor = glassSheetContainerColor(blur),
        contentColor = MaterialTheme.colorScheme.onSurface,
        // A lighter scrim lets the frosted page stay visible around the sheet.
        scrimColor = if (blur) {
            MaterialTheme.colorScheme.scrim.copy(alpha = 0.22f)
        } else {
            BottomSheetDefaults.ScrimColor
        },
    ) {
        BlurBehindWindow(radius = blurRadius)
        content()
    }
}
