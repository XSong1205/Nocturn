@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.library

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.QrLoginState
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.components.GlassSheetHost
import dev.nocturn.app.ui.components.SheetBlurGeometry
import dev.nocturn.app.ui.components.SheetWindowBlur
import dev.nocturn.app.ui.state.LoginUiState
import dev.nocturn.app.ui.state.LoginMode
import dev.nocturn.app.ui.theme.NocturnTheme

/**
 * Account login sheet hosted by the app shell.
 *
 * Renders the QR challenge or phone credentials. Dismissal is delegated to [onClose], and password
 * and verification code text are held in composition memory only.
 */
@Composable
fun LoginSheet(
    state: LoginUiState,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onModeChange: (LoginMode) -> Unit = {},
    onSendCode: (String, String) -> Unit = { _, _ -> },
    onSubmitPhone: (String, String, String) -> Unit = { _, _, _ -> },
) {
    GlassSheetHost(state.takeIf { it.visible }) { login ->
        // The sheet only needs two states: hidden and fully expanded. QR content is always worth the
        // full canvas, and skipping the partially-expanded stop keeps the primary action reachable.
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        val geometry = remember { SheetBlurGeometry() }
        ModalBottomSheet(
            onDismissRequest = {
                if (login.canDismiss) onClose()
            },
            modifier = modifier.then(geometry.modifier),
            sheetState = sheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            SheetWindowBlur(sheetState, geometry, 28.dp)
            LoginSheetContent(
                state = login,
                onClose = onClose,
                onRefresh = onRefresh,
                onModeChange = onModeChange,
                onSendCode = onSendCode,
                onSubmitPhone = onSubmitPhone,
            )
        }
    }
}

/** Decodes the LocalAPI QR challenge, tolerating raw Base64 and `data:` URI payloads alike. */
internal fun decodeQrBitmap(base64: String?): ImageBitmap? {
    if (base64.isNullOrBlank()) return null
    val payload = base64.substringAfter("base64,", base64).trim()
    if (payload.isEmpty()) return null
    return runCatching {
        val bytes = Base64.decode(payload, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

@Preview(name = "扫码登录 · 深色", showBackground = true)
@Composable
private fun LoginSheetPreviewDark() {
    NocturnTheme(themeMode = ThemeMode.Dark) {
        Surface(color = MaterialTheme.colorScheme.background) {
            LoginSheetContent(
                state = LoginUiState(visible = true, loading = true),
                onClose = {},
                onRefresh = {},
            )
        }
    }
}

@Preview(name = "扫码登录 · 已过期 · 浅色", showBackground = true)
@Composable
private fun LoginSheetExpiredPreviewLight() {
    NocturnTheme(themeMode = ThemeMode.Light) {
        Surface(color = MaterialTheme.colorScheme.background) {
            LoginSheetContent(
                state = LoginUiState(
                    visible = true,
                    state = QrLoginState.Expired,
                ),
                onClose = {},
                onRefresh = {},
            )
        }
    }
}
