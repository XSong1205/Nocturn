package dev.nocturn.app.ui.screens.library

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import java.util.Base64

internal fun decodeQrBitmap(base64: String?): ImageBitmap? {
    val payload = base64?.substringAfter("base64,")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching {
        Image.makeFromEncoded(Base64.getDecoder().decode(payload)).use { it.toComposeImageBitmap() }
    }.getOrNull()
}
