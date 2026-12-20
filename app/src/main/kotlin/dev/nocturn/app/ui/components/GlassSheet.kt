@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.components

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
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
internal fun windowBlurEnabled(): Boolean {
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

/** Keep the last visible content until its Material sheet finishes hiding. */
@Composable
internal fun <T : Any> GlassSheetHost(value: T?, content: @Composable (T) -> Unit) {
    var retained by remember { mutableStateOf(value) }
    val displayed = value ?: retained ?: return
    SideEffect { if (value != null) retained = value }
    val exit = remember(value == null) {
        if (value == null) ({ retained = null }) else null
    }
    CompositionLocalProvider(LocalSheetExit provides exit) { content(displayed) }
}

private val LocalSheetExit = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Shares the measured sheet travel between the window blur and Material's drag animation. */
internal class SheetBlurGeometry {
    private var windowHeight by mutableIntStateOf(0)
    private var sheetHeight by mutableIntStateOf(0)
    val modifier = Modifier.onGloballyPositioned {
        windowHeight = it.findRootCoordinates().size.height
        sheetHeight = it.size.height
    }

    fun fraction(state: SheetState): Float {
        val travel = minOf(windowHeight, sheetHeight)
        if (travel == 0 || !state.hasExpandedState) return 0f
        return ((windowHeight - state.requireOffset()) / travel).coerceIn(0f, 1f)
    }
}

@Composable
internal fun SheetWindowBlur(state: SheetState, geometry: SheetBlurGeometry, radius: Dp) {
    val exit = LocalSheetExit.current
    var wasClosing by remember { mutableStateOf(false) }
    LaunchedEffect(state, exit) {
        if (exit != null) {
            wasClosing = true
            state.hide()
            exit()
        } else if (wasClosing) {
            wasClosing = false
            state.show()
        }
    }
    BlurBehindWindow(radius) { geometry.fraction(state) }
}

/** Defers a single dismissal or navigation action until this dialog's blur has faded. */
@Composable
internal fun rememberDialogBlur(enabled: Boolean = windowBlurEnabled()): DialogBlur {
    val blur = remember { DialogBlur() }
    val spec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val action = blur.exitAction
    LaunchedEffect(blur, action, enabled) {
        val target = if (action == null) 1f else 0f
        if (enabled) blur.progress.animateTo(target, spec) else blur.progress.snapTo(target)
        action?.invoke()
    }
    return blur
}

internal class DialogBlur {
    val progress = Animatable(0f)
    var exitAction by mutableStateOf<(() -> Unit)?>(null)
        private set

    fun close(action: () -> Unit) {
        if (exitAction == null) exitAction = action
    }

    @Composable
    fun Apply() {
        BlurBehindWindow(28.dp) { progress.value }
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
 * @param sheetMaxWidth maximum width for adaptive, multi-pane sheets.
 * @param properties modal behavior, including whether a nested preview handles back first.
 */
@Composable
fun GlassModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    blurRadius: Dp = GlassSheetBlurRadius,
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val blur = windowBlurEnabled()
    val geometry = remember { SheetBlurGeometry() }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier.then(geometry.modifier),
        sheetState = sheetState,
        sheetMaxWidth = sheetMaxWidth,
        properties = properties,
        shape = MaterialTheme.shapes.large.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
        containerColor = glassSheetContainerColor(blur),
        contentColor = MaterialTheme.colorScheme.onSurface,
        // A lighter scrim lets the frosted page stay visible around the sheet.
        scrimColor = if (blur) {
            MaterialTheme.colorScheme.scrim.copy(alpha = 0.22f)
        } else {
            BottomSheetDefaults.ScrimColor
        },
    ) {
        SheetWindowBlur(sheetState, geometry, blurRadius)
        content()
    }
}
