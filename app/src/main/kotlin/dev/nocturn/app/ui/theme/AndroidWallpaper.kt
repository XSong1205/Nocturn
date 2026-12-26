package dev.nocturn.app.ui.theme

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.ui.graphics.Color

@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.O_MR1)
fun isDynamicColorSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1

/** Use the wallpaper source color, rather than feeding a generated system accent into MCU again. */
internal fun readWallpaperSeed(context: Context): Color? {
    if (!isDynamicColorSupported()) return null
    return runCatching {
        context.getSystemService(WallpaperManager::class.java)
            ?.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            ?.primaryColor?.toArgb()?.let(::Color)
    }.getOrNull()
}
