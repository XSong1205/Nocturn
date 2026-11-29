package dev.nocturn.app.ui.theme

import android.app.Activity
import android.app.WallpaperManager
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.data.model.defaultColorEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whether the expressive theme currently renders its dark palette. */
val LocalIsDarkTheme = staticCompositionLocalOf { true }

internal val LocalWallpaperSeed = staticCompositionLocalOf<Color?> { null }

@Composable
private fun rememberWallpaperSeed(): Color? {
    val context = LocalContext.current
    if (LocalView.current.isInEditMode || !isDynamicColorSupported()) return null
    var seed by remember(context) { mutableStateOf<Color?>(null) }
    val scope = rememberCoroutineScope()
    DisposableEffect(context) {
        val manager = context.getSystemService(WallpaperManager::class.java)
        var receivedUpdate = false
        val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
            if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {
                receivedUpdate = true
                seed = colors?.primaryColor?.toArgb()?.let(::Color)
            }
        }
        val registered = runCatching {
            manager?.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
            manager != null
        }.getOrDefault(false)
        val initialRead = scope.launch {
            val initialSeed = withContext(Dispatchers.IO) { readWallpaperSeed(context) }
            if (!receivedUpdate) seed = initialSeed
        }
        onDispose {
            initialRead.cancel()
            if (registered) manager?.removeOnColorsChangedListener(listener)
        }
    }
    return seed
}

@Composable
fun NocturnTheme(
    themeMode: ThemeMode = ThemeMode.System,
    colorSchemeKey: ColorSchemeKey = ColorEngine.Default.wallpaperScheme,
    customSeedColor: Long = 0xFF6750A4L,
    colorEngine: ColorEngine = colorSchemeKey.defaultColorEngine,
    dynamicVariant: DynamicVariant = colorEngine.defaultVariant,
    dynamicColor: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val effectiveKey = when (dynamicColor) {
        true -> colorEngine.wallpaperScheme
        false -> ColorSchemeKey.NocturnClassic
        null -> colorSchemeKey
    }
    val wallpaperSeed = rememberWallpaperSeed()
    val colors = remember(effectiveKey, dark, customSeedColor, colorEngine, dynamicVariant, wallpaperSeed) {
        resolveColorScheme(effectiveKey, dark, customSeedColor, colorEngine, dynamicVariant, wallpaperSeed)
    }

    CompositionLocalProvider(LocalIsDarkTheme provides dark, LocalWallpaperSeed provides wallpaperSeed) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            motionScheme = MotionScheme.expressive(),
            shapes = NocturnShapes,
            typography = NocturnTypography,
        ) {
            // Pages draw on transparent containers over the ambient backdrop, so nothing above
            // them sets a content colour; without this, untinted icons default to black in dark.
            CompositionLocalProvider(LocalContentColor provides colors.onSurface, content = content)
        }
    }
}
