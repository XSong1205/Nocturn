package dev.nocturn.app.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.materialkolor.dynamiccolor.ColorSpec.SpecVersion
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeTonalSpot
import dev.nocturn.app.data.SettingsStore
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.settings.CustomSeedColorContent
import dev.nocturn.app.ui.screens.settings.SettingsAppearanceScreen
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.theme.PalettePreviewColors
import dev.nocturn.app.ui.theme.createMonetScheme
import dev.nocturn.app.ui.theme.generateMonetColorScheme
import dev.nocturn.app.ui.theme.navigationSelectionColors
import dev.nocturn.app.ui.theme.resolveColorScheme
import dev.nocturn.app.ui.theme.resolvePalettePreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp")
class PersonalizationThemeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun changingEngineKeepsSeparatePreferencesAcrossRestartsAndColorSources() {
        val context = RuntimeEnvironment.getApplication()
        val store = SettingsStore(context)
        assertEquals(ColorSchemeKey.M3eDynamic, store.colorSchemeKey)
        assertEquals(ColorEngine.Expressive2025, store.colorEngine)
        assertEquals(DynamicVariant.TonalSpot, store.dynamicVariant)
        store.dynamicVariant = DynamicVariant.Neutral
        store.colorEngine = ColorEngine.Material2021
        assertEquals(ColorSchemeKey.M3Dynamic, SettingsStore(context).colorSchemeKey)
        assertEquals(DynamicVariant.TonalSpot, SettingsStore(context).dynamicVariant)
        store.dynamicVariant = DynamicVariant.Content
        store.colorSchemeKey = ColorSchemeKey.Custom
        store.customSeedColor = 0xFF1E88E5L

        store.colorEngine = ColorEngine.Expressive2025
        assertEquals(ColorSchemeKey.Custom, SettingsStore(context).colorSchemeKey)
        assertEquals(0xFF1E88E5L, SettingsStore(context).customSeedColor)
        store.dynamicVariant = DynamicVariant.Monochrome
        assertEquals(DynamicVariant.Neutral, SettingsStore(context).dynamicVariant)

        store.colorEngine = ColorEngine.Material2021
        assertEquals(DynamicVariant.Content, SettingsStore(context).dynamicVariant)
        store.dynamicColor = true
        assertEquals(ColorSchemeKey.M3Dynamic, SettingsStore(context).colorSchemeKey)
        store.resetColorScheme()
        val resetStore = SettingsStore(context)
        assertEquals(ColorSchemeKey.M3eDynamic, resetStore.colorSchemeKey)
        assertEquals(ColorEngine.Expressive2025, resetStore.colorEngine)
        assertEquals(DynamicVariant.TonalSpot, resetStore.dynamicVariant)
    }

    @Test
    fun upgradesKeepValidOldSelectionsAndNormalizeIncompatibleOnes() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
        prefs.edit().putString("color-scheme-key", "M3Dynamic").putString("dynamic-variant", "FruitSalad").apply()
        val store = SettingsStore(context)
        assertEquals(ColorEngine.Material2021, store.colorEngine)
        assertEquals(DynamicVariant.FruitSalad, store.dynamicVariant)
        store.colorEngine = ColorEngine.Expressive2025
        assertEquals(DynamicVariant.TonalSpot, store.dynamicVariant)
        store.colorEngine = ColorEngine.Material2021
        assertEquals(DynamicVariant.FruitSalad, store.dynamicVariant)

        prefs.edit().clear().putString("color-scheme-key", "M3eDynamic").putString("dynamic-variant", "Monochrome").apply()
        assertEquals(DynamicVariant.TonalSpot, SettingsStore(context).dynamicVariant)
    }

    @Test
    fun advertisedStylesActuallyRunUnderTheSelectedMcuSpec() {
        assertEquals(
            setOf(DynamicVariant.TonalSpot, DynamicVariant.Neutral, DynamicVariant.Expressive, DynamicVariant.Vibrant),
            ColorEngine.Expressive2025.variants.toSet(),
        )
        val seed = Hct.fromInt(0xFF3399FF.toInt())
        for (style in DynamicVariant.entries) {
            val standard = createMonetScheme(seed, false, ColorEngine.Material2021, style)
            assertEquals(SpecVersion.SPEC_2021, standard.specVersion)
            val expressive = createMonetScheme(seed, false, ColorEngine.Expressive2025, style)
            assertEquals(SpecVersion.SPEC_2025, expressive.specVersion)
            if (style !in ColorEngine.Expressive2025.variants) assertEquals(
                SchemeTonalSpot(seed, false, 0.0, SpecVersion.SPEC_2025).primary,
                expressive.primary,
            )
        }
    }

    @Test
    fun themeAndPreviewUseOfficialRolesWithTheSameSeedInBothModes() {
        val seed = 0xFFFFEA00L
        for (dark in listOf(true, false)) {
            for ((engine, spec) in listOf(
                ColorEngine.Material2021 to SpecVersion.SPEC_2021,
                ColorEngine.Expressive2025 to SpecVersion.SPEC_2025,
            )) {
                val mcu = SchemeTonalSpot(Hct.fromInt(seed.toInt()), dark, 0.0, spec)
                for (key in listOf(engine.wallpaperScheme, ColorSchemeKey.Custom)) {
                    val scheme = resolveColorScheme(key, dark, seed, engine, engine.defaultVariant, Color(seed))
                    assertEquals(Color(mcu.primary), scheme.primary)
                    assertEquals(Color(mcu.onPrimary), scheme.onPrimary)
                    assertEquals(Color(mcu.surfaceContainerLowest), scheme.surfaceContainerLowest)
                    assertEquals(Color(mcu.onSurface), scheme.onSurface)
                    assertEquals(Color(mcu.inverseSurface), scheme.inverseSurface)
                    assertEquals(Color(mcu.errorContainer), scheme.errorContainer)
                    assertEquals(Color(mcu.onTertiaryFixedVariant), scheme.onTertiaryFixedVariant)
                    assertNotEquals(Color(seed), scheme.primary)
                    assertTrue(contrast(scheme.primary, scheme.onPrimary) >= 4.5f)
                    assertTrue(contrast(scheme.surface, scheme.onSurface) >= 4.5f)
                    assertEquals(
                        PalettePreviewColors(scheme.primary, scheme.secondary, scheme.tertiary, scheme.surface),
                        resolvePalettePreview(key, seed, dark, engine, engine.defaultVariant, Color(seed)),
                    )
                }
            }
        }
    }

    @Test
    fun navigationSelectionFollowsPrimaryAccentEvenWhenExpressiveSecondaryIsGreen() {
        val purpleSeed = Color(0xFF6750A4)
        val scheme = generateMonetColorScheme(
            purpleSeed,
            dark = true,
            engine = ColorEngine.Expressive2025,
            variant = DynamicVariant.Expressive,
        )
        // The official SPEC 2025 Expressive palette rotates the secondary accent away from the
        // purple seed, which is what used to leak into the navigation indicator.
        assertNotEquals(scheme.primaryContainer, scheme.secondaryContainer)

        val selection = navigationSelectionColors(scheme)
        assertEquals(scheme.primaryContainer, selection.indicator)
        assertEquals(scheme.onPrimaryContainer, selection.icon)
        assertEquals(scheme.primary, selection.label)
        assertNotEquals(scheme.secondaryContainer, selection.indicator)
    }

    @Test
    fun customSeedColorDialogRendersDirectly() {
        var confirmed: Color? = null
        compose.setContent {
            NocturnTheme {
                CustomSeedColorContent(
                    initialColor = Color(0xFF6750A4),
                    onDismiss = {},
                    onConfirm = { confirmed = it },
                    asDialog = false,
                )
            }
        }
        compose.onNodeWithText("自定义色彩").assertExists()
        compose.onNodeWithTag("settings-custom-color-preview").assertExists()
        compose.onNodeWithText("应用").assertExists()
        compose.onNodeWithText("应用").performClick()
        assertEquals(Color(0xFF6750A4), confirmed)
    }

    @Test
    fun appearanceLetsYouSwitchEngineAndOnlyChooseCompatibleStyles() {
        val store = SettingsStore(RuntimeEnvironment.getApplication())
        var state by mutableStateOf(PreviewData.settingsState)
        fun refresh() {
            state = state.copy(colorEngine = store.colorEngine, colorSchemeKey = store.colorSchemeKey,
                dynamicVariant = store.dynamicVariant)
        }
        compose.setContent {
            NocturnTheme(colorSchemeKey = state.colorSchemeKey, colorEngine = state.colorEngine,
                dynamicVariant = state.dynamicVariant) {
                SettingsAppearanceScreen(
                    state = state,
                    onColorEngineChange = { store.colorEngine = it; refresh() },
                    onDynamicVariantChange = { store.dynamicVariant = it; refresh() },
                    onResetColorScheme = { store.resetColorScheme(); refresh() },
                )
            }
        }
        fun scroll(tag: String) {
            compose.onNodeWithTag("settings-appearance-screen").performScrollToNode(hasTestTag(tag))
        }
        fun openStyles() {
            scroll("settings-dynamic-variant-chip")
            compose.onNodeWithTag("settings-dynamic-variant-chip").performClick()
        }
        openStyles()
        compose.onNodeWithTag("settings-variant-neutral").assertExists()
        compose.onNodeWithTag("settings-variant-content").assertDoesNotExist()
        compose.onNodeWithTag("settings-variant-neutral").performClick()

        val legacy = "settings-color-engine-material2021"
        scroll(legacy)
        compose.onNodeWithTag(legacy).performClick().assertIsSelected()
        openStyles()
        compose.onNodeWithTag("settings-variant-content").performClick()
        assertEquals(DynamicVariant.Content, state.dynamicVariant)

        val modern = "settings-color-engine-expressive2025"
        scroll(modern)
        compose.onNodeWithTag(modern).performClick().assertIsSelected()
        assertEquals(DynamicVariant.Neutral, state.dynamicVariant)
    }

    private fun contrast(a: Color, b: Color): Float {
        val first = a.luminance()
        val second = b.luminance()
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }
}
