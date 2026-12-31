@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.data.model.description
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.ui.components.BarBackButton
import dev.nocturn.app.ui.components.BarTitle
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.LargeTitle
import dev.nocturn.app.ui.components.SectionHeader
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.rememberUnfilteredHaptics
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.SettingsUiState
import dev.nocturn.app.ui.theme.LocalIsDarkTheme
import dev.nocturn.app.ui.theme.LocalWallpaperSeed
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.theme.resolvePalettePreview

/**
 * Secondary settings page: Personalization & Appearance, theme mode, Material 3 Expressive
 * color schemes and Monet dynamic color customization.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAppearanceScreen(
    state: SettingsUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onColorSchemeChange: (ColorSchemeKey, Long?) -> Unit = { _, _ -> },
    onColorEngineChange: (ColorEngine) -> Unit = {},
    onDynamicVariantChange: (DynamicVariant) -> Unit = {},
    onResetColorScheme: () -> Unit = {},
    onDynamicColorChange: (Boolean) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val collapsed by listState.scrolledPast(140)
    val haptics = rememberHaptics()
    val switchHaptics = rememberUnfilteredHaptics()
    val dark = LocalIsDarkTheme.current
    val wallpaperSeed = LocalWallpaperSeed.current
    val engine = state.colorEngine
    val variant = engine.resolve(state.dynamicVariant)

    var showVariantDialog by remember { mutableStateOf(false) }
    var showCustomColorDialog by remember { mutableStateOf(false) }

    GlassScaffold(
        modifier = modifier,
        topBar = {
            GlassTopBar(scrolled = collapsed) {
                BarBackButton(onBack = onBack, testTag = "settings-appearance-back")
                BarTitle(text = "个性化", visible = collapsed)
            }
        },
    ) { topPadding ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .testTag("settings-appearance-screen"),
                contentPadding = PaddingValues(top = topPadding + 4.dp, bottom = bottomContentPadding()),
            ) {
                item(key = "hero") {
                    LargeTitle("个性化")
                    Spacer(Modifier.height(12.dp))
                }

                item(key = "theme-mode") {
                    SectionHeader(title = "主题模式")
                    Spacer(Modifier.height(10.dp))
                    val modes = ThemeMode.entries
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    ) {
                        modes.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = state.themeMode == mode,
                                onClick = {
                                    haptics.step()
                                    onThemeModeChange(mode)
                                },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = modes.size,
                                ),
                                icon = {},
                                label = { Text(mode.displayName(), maxLines = 1) },
                                modifier = Modifier.testTag("settings-theme-${mode.name.lowercase()}"),
                            )
                        }
                    }
                }

                item(key = "color-engine") {
                    Spacer(Modifier.height(24.dp))
                    SectionHeader(
                        title = "取色引擎",
                        subtitle = "壁纸取色与自定义颜色使用的配色引擎",
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .selectableGroup(),
                    ) {
                        ColorEngine.entries.forEach { choice ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .selectable(
                                        selected = choice == engine,
                                        role = Role.RadioButton,
                                        onClick = {
                                            if (choice != engine) {
                                                haptics.step()
                                                onColorEngineChange(choice)
                                            }
                                        },
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("settings-color-engine-${choice.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = choice == engine, onClick = null)
                                Spacer(Modifier.width(12.dp))
                                Text(choice.label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }

                // ---------------------------------------------------------------------------------
                // Theme Colors (主题色彩) Card
                // ---------------------------------------------------------------------------------
                item(key = "theme-colors") {
                    Spacer(Modifier.height(24.dp))
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                        ) {
                            // Color controls can wrap on narrow windows or at larger font sizes.
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(
                                        imageVector = Icons.Rounded.Palette,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "主题色彩",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }

                                FilledTonalButton(
                                    onClick = {
                                        haptics.step()
                                        showVariantDialog = true
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings-dynamic-variant-chip"),
                                ) {
                                    Text(
                                        text = variant.displayName(),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }

                                FilledTonalIconButton(
                                    onClick = {
                                        haptics.toggle(true)
                                        onResetColorScheme()
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("settings-reset-colors"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RestartAlt,
                                        contentDescription = "恢复默认配色",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.height(20.dp))

                            // Grid of Color Palette Swatches
                            val paletteKeys = listOf(
                                engine.wallpaperScheme,
                                ColorSchemeKey.M3eOfficial,
                                ColorSchemeKey.M3Baseline,
                                ColorSchemeKey.Amber,
                                ColorSchemeKey.Ocean,
                                ColorSchemeKey.Mint,
                                ColorSchemeKey.Rose,
                                ColorSchemeKey.NocturnClassic,
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                paletteKeys.forEach { key ->
                                    val isSelected = state.colorSchemeKey == key
                                    val previewColors = remember(key, dark, engine, variant, wallpaperSeed) {
                                        resolvePalettePreview(key, state.customSeedColor, dark, engine, variant, wallpaperSeed)
                                    }

                                    ColorPaletteSwatch(
                                        preview = previewColors,
                                        isSelected = isSelected,
                                        badge = when (key) {
                                            ColorSchemeKey.M3eDynamic -> ColorSwatchBadge.M3E
                                            ColorSchemeKey.M3Dynamic -> ColorSwatchBadge.M3
                                            else -> ColorSwatchBadge.None
                                        },
                                        contentDescription = "${key.displayName()}${if (isSelected) "，已选择" else ""}",
                                        onClick = {
                                            haptics.step()
                                            onColorSchemeChange(key, null)
                                        },
                                    )
                                }

                                // Custom Color "+" Swatch Button
                                val isCustomSelected = state.colorSchemeKey == ColorSchemeKey.Custom
                                if (isCustomSelected) {
                                    val customPreview = remember(state.customSeedColor, dark, engine, variant) {
                                        resolvePalettePreview(ColorSchemeKey.Custom, state.customSeedColor, dark, engine, variant, null)
                                    }
                                    ColorPaletteSwatch(
                                        preview = customPreview,
                                        isSelected = true,
                                        badge = ColorSwatchBadge.None,
                                        contentDescription = "自定义色彩，已选择",
                                        onClick = {
                                            haptics.step()
                                            showCustomColorDialog = true
                                        },
                                    )
                                } else {
                                    CustomColorAddButton(
                                        onClick = {
                                            haptics.step()
                                            showCustomColorDialog = true
                                        },
                                    )
                                }
                            }

                            Spacer(Modifier.height(18.dp))

                            // Switch and label share one accessibility action.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .toggleable(
                                        value = state.dynamicColor,
                                        role = Role.Switch,
                                        onValueChange = { enabled ->
                                            switchHaptics.toggle(enabled)
                                            onDynamicColorChange(enabled)
                                        },
                                    )
                                    .testTag("settings-dynamic-color-switch")
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "使用壁纸取色",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (wallpaperSeed != null) "跟随当前系统壁纸" else "无法读取壁纸颜色，将使用默认配色",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Switch(
                                    checked = state.dynamicColor,
                                    onCheckedChange = null,
                                )
                            }
                        }
                    }
                }

            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Dynamic Scheme Variant Dialog
    // ---------------------------------------------------------------------------------------------
    if (showVariantDialog) {
        AlertDialog(
            onDismissRequest = { showVariantDialog = false },
            title = {
                Text(text = "选择取色风格", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).selectableGroup(),
                ) {
                    engine.variants.forEach { choice ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .selectable(
                                    selected = variant == choice,
                                    role = Role.RadioButton,
                                    onClick = {
                                        haptics.step()
                                        onDynamicVariantChange(choice)
                                        showVariantDialog = false
                                    },
                                )
                                .padding(vertical = 10.dp, horizontal = 4.dp)
                                .testTag("settings-variant-${choice.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = variant == choice,
                                onClick = null,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = choice.displayName(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = choice.description(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVariantDialog = false }) {
                    Text("完成")
                }
            },
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Custom Seed Color Dialog
    // ---------------------------------------------------------------------------------------------
    if (showCustomColorDialog) {
        CustomSeedColorDialog(
            initialColor = Color(state.customSeedColor),
            engine = engine,
            variant = variant,
            onDismiss = { showCustomColorDialog = false },
            onConfirm = { chosenColor ->
                onColorSchemeChange(ColorSchemeKey.Custom, chosenColor.toArgb().toLong() and 0xFFFFFFFFL)
                showCustomColorDialog = false
            },
        )
    }
}

@Preview(name = "个性化 · 浅色", showBackground = true)
@Composable
private fun SettingsAppearanceScreenPreview() {
    NocturnTheme {
        SettingsAppearanceScreen(state = PreviewData.settingsState)
    }
}
