package dev.nocturn.app.ui.theme

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.dynamiccolor.ColorSpec.SpecVersion
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.defaultColorEngine

internal fun createMonetScheme(
    source: Hct,
    dark: Boolean,
    engine: ColorEngine,
    variant: DynamicVariant,
): DynamicScheme {
    val spec = when (engine) {
        ColorEngine.Expressive2025 -> SpecVersion.SPEC_2025
        ColorEngine.Material2021 -> SpecVersion.SPEC_2021
    }
    return when (engine.resolve(variant)) {
        DynamicVariant.TonalSpot -> SchemeTonalSpot(source, dark, 0.0, spec)
        DynamicVariant.Neutral -> SchemeNeutral(source, dark, 0.0, spec)
        DynamicVariant.Expressive -> SchemeExpressive(source, dark, 0.0, spec)
        DynamicVariant.Vibrant -> SchemeVibrant(source, dark, 0.0, spec)
        DynamicVariant.Monochrome -> SchemeMonochrome(source, dark, 0.0, spec)
        DynamicVariant.Content -> SchemeContent(source, dark, 0.0, spec)
        DynamicVariant.Fidelity -> SchemeFidelity(source, dark, 0.0, spec)
        DynamicVariant.Rainbow -> SchemeRainbow(source, dark, 0.0, spec)
        DynamicVariant.FruitSalad -> SchemeFruitSalad(source, dark, 0.0, spec)
    }
}

/** Send the MCU roles through unchanged, including their paired foregrounds and fixed colors. */
internal fun generateMonetColorScheme(
    seedColor: Color,
    dark: Boolean,
    engine: ColorEngine,
    variant: DynamicVariant = engine.defaultVariant,
): ColorScheme {
    val scheme = createMonetScheme(Hct.fromInt(seedColor.toArgb()), dark, engine, variant)
    return ColorScheme(
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        inversePrimary = Color(scheme.inversePrimary),
        secondary = Color(scheme.secondary),
        onSecondary = Color(scheme.onSecondary),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary),
        onTertiary = Color(scheme.onTertiary),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        background = Color(scheme.background),
        onBackground = Color(scheme.onBackground),
        surface = Color(scheme.surface),
        onSurface = Color(scheme.onSurface),
        surfaceVariant = Color(scheme.surfaceVariant),
        onSurfaceVariant = Color(scheme.onSurfaceVariant),
        surfaceTint = Color(scheme.surfaceTint),
        inverseSurface = Color(scheme.inverseSurface),
        inverseOnSurface = Color(scheme.inverseOnSurface),
        error = Color(scheme.error),
        onError = Color(scheme.onError),
        errorContainer = Color(scheme.errorContainer),
        onErrorContainer = Color(scheme.onErrorContainer),
        outline = Color(scheme.outline),
        outlineVariant = Color(scheme.outlineVariant),
        scrim = Color(scheme.scrim),
        surfaceBright = Color(scheme.surfaceBright),
        surfaceContainer = Color(scheme.surfaceContainer),
        surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
        surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        surfaceContainerLow = Color(scheme.surfaceContainerLow),
        surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
        surfaceDim = Color(scheme.surfaceDim),
        primaryFixed = Color(scheme.primaryFixed),
        primaryFixedDim = Color(scheme.primaryFixedDim),
        onPrimaryFixed = Color(scheme.onPrimaryFixed),
        onPrimaryFixedVariant = Color(scheme.onPrimaryFixedVariant),
        secondaryFixed = Color(scheme.secondaryFixed),
        secondaryFixedDim = Color(scheme.secondaryFixedDim),
        onSecondaryFixed = Color(scheme.onSecondaryFixed),
        onSecondaryFixedVariant = Color(scheme.onSecondaryFixedVariant),
        tertiaryFixed = Color(scheme.tertiaryFixed),
        tertiaryFixedDim = Color(scheme.tertiaryFixedDim),
        onTertiaryFixed = Color(scheme.onTertiaryFixed),
        onTertiaryFixedVariant = Color(scheme.onTertiaryFixedVariant),
    )
}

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

internal fun resolveColorScheme(
    key: ColorSchemeKey,
    dark: Boolean,
    customSeed: Long,
    engine: ColorEngine = key.defaultColorEngine,
    dynamicVariant: DynamicVariant = engine.defaultVariant,
    wallpaperSeed: Color? = null,
): ColorScheme = when (key) {
    ColorSchemeKey.M3eDynamic, ColorSchemeKey.M3Dynamic -> generateMonetColorScheme(
        wallpaperSeed ?: Color(0xFF6750A4), dark, engine, dynamicVariant,
    )
    ColorSchemeKey.Custom -> generateMonetColorScheme(Color(customSeed), dark, engine, dynamicVariant)
    ColorSchemeKey.M3eOfficial -> if (dark) M3eDarkColors else M3eLightColors
    ColorSchemeKey.M3Baseline -> if (dark) M3BaselineDarkColors else M3BaselineLightColors
    ColorSchemeKey.Amber -> if (dark) AmberDarkColors else AmberLightColors
    ColorSchemeKey.Ocean -> if (dark) OceanDarkColors else OceanLightColors
    ColorSchemeKey.Mint -> if (dark) MintDarkColors else MintLightColors
    ColorSchemeKey.Rose -> if (dark) RoseDarkColors else RoseLightColors
    ColorSchemeKey.NocturnClassic -> if (dark) NocturnDarkColors else NocturnLightColors
}

data class PalettePreviewColors(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val surface: Color,
)

internal fun resolvePalettePreview(
    key: ColorSchemeKey,
    customSeed: Long,
    dark: Boolean,
    engine: ColorEngine,
    variant: DynamicVariant,
    wallpaperSeed: Color?,
): PalettePreviewColors {
    val scheme = resolveColorScheme(key, dark, customSeed, engine, variant, wallpaperSeed)
    return PalettePreviewColors(scheme.primary, scheme.secondary, scheme.tertiary, scheme.surface)
}
