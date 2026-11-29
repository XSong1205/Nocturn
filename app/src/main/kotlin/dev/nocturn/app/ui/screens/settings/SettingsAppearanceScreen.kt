@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
                    SettingsHero(
                        title = "个性化",
                        subtitle = "主题模式与 Material 3 调色板偏好",
                    )
                }

                item(key = "theme-mode") {
                    SectionHeader(
                        title = "主题模式",
                        subtitle = "设置界面的明暗显示风格",
                    )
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
                        subtitle = "用于壁纸取色与自定义种子色。每个引擎分别保存取色风格。",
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
                                        text = if (wallpaperSeed != null) "根据当前系统壁纸生成主题色" else "暂时无法读取壁纸色，使用默认种子色",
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

// -------------------------------------------------------------------------------------------------
// Circular Color Palette Swatch Component
// -------------------------------------------------------------------------------------------------

enum class ColorSwatchBadge { None, M3E, M3, Eyedropper, Wallpaper }

@Composable
fun ColorPaletteSwatch(
    preview: dev.nocturn.app.ui.theme.PalettePreviewColors,
    isSelected: Boolean,
    badge: ColorSwatchBadge,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val outerSize = 58.dp
    val innerSize = 48.dp

    Box(
        modifier = modifier
            .size(outerSize)
            .semantics { this.contentDescription = contentDescription }
            .then(
                if (isSelected) {
                    Modifier
                        .border(
                            width = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                        )
                        .padding(4.dp)
                } else {
                    Modifier.padding(4.dp)
                },
            )
            .clip(CircleShape)
            .clickable(role = Role.Button) {
                haptics.step()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        // Draw the 3-quadrant pie
        Canvas(modifier = Modifier.size(innerSize)) {
            // Left half: 180 deg (start from 90 deg down to 270 deg up)
            drawArc(
                color = preview.primary,
                startAngle = 90f,
                sweepAngle = 180f,
                useCenter = true,
            )
            // Top-right quarter: 90 deg (start from 270 deg up to 360/0 deg right)
            drawArc(
                color = preview.secondary,
                startAngle = 270f,
                sweepAngle = 90f,
                useCenter = true,
            )
            // Bottom-right quarter: 90 deg (start from 0 deg right to 90 deg down)
            drawArc(
                color = preview.tertiary,
                startAngle = 0f,
                sweepAngle = 90f,
                useCenter = true,
            )
        }

        // Center Checkmark if selected
        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        // Badge at bottom-end if dynamic: displays M3E or M3 clearly
        if (badge != ColorSwatchBadge.None) {
            val badgeText = when (badge) {
                ColorSwatchBadge.M3E, ColorSwatchBadge.Eyedropper -> "M3E"
                ColorSwatchBadge.M3, ColorSwatchBadge.Wallpaper -> "M3"
                ColorSwatchBadge.None -> ""
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.2.dp, MaterialTheme.colorScheme.surface, RoundedCornerShape(6.dp))
                    .padding(horizontal = 3.5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.sp,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
fun CustomColorAddButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = modifier
            .size(58.dp)
            .padding(4.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = Role.Button) {
                haptics.step()
                onClick()
            }
            .semantics { contentDescription = "自定义种子色彩" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

// -------------------------------------------------------------------------------------------------
// Custom Seed Color Dialog
// -------------------------------------------------------------------------------------------------

@Composable
fun CustomSeedColorDialog(
    initialColor: Color,
    onDismiss: () -> Unit,
    onConfirm: (Color) -> Unit,
    engine: ColorEngine,
    variant: DynamicVariant,
) {
    CustomSeedColorContent(
        initialColor = initialColor,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
        asDialog = true,
        engine = engine,
        variant = variant,
    )
}

@Composable
fun CustomSeedColorContent(
    initialColor: Color,
    onDismiss: () -> Unit,
    onConfirm: (Color) -> Unit,
    asDialog: Boolean = false,
    engine: ColorEngine = ColorEngine.Default,
    variant: DynamicVariant = engine.defaultVariant,
) {
    val presetSeeds = listOf(
        Color(0xFFE53935), // Red
        Color(0xFFD81B60), // Pink
        Color(0xFF8E24AA), // Purple
        Color(0xFF5E35B1), // Deep Purple
        Color(0xFF3949AB), // Indigo
        Color(0xFF1E88E5), // Blue
        Color(0xFF00ACC1), // Cyan
        Color(0xFF00897B), // Teal
        Color(0xFF43A047), // Green
        Color(0xFFFDD835), // Yellow
        Color(0xFFFB8C00), // Orange
        Color(0xFF6D4C41), // Brown
    )

    var selectedColor by remember { mutableStateOf(initialColor) }
    var hexText by remember {
        val argb = initialColor.toArgb()
        mutableStateOf(String.format("%06X", 0xFFFFFF and argb))
    }

    val dark = LocalIsDarkTheme.current
    val preview = remember(selectedColor, dark, engine, variant) {
        resolvePalettePreview(ColorSchemeKey.Custom, selectedColor.toArgb().toLong(), dark, engine, variant, null)
    }

    val bodyContent = @Composable {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(
                text = "选择预设种子色彩或输入 HEX 颜色代码",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            // Swatches row
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                presetSeeds.forEach { seed ->
                    val isChosen = selectedColor == seed
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(seed)
                            .clickable {
                                selectedColor = seed
                                val argb = seed.toArgb()
                                hexText = String.format("%06X", 0xFFFFFF and argb)
                            }
                            .then(
                                if (isChosen) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else Modifier,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isChosen) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Hex input field with preview box
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(selectedColor)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(12.dp))
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { input ->
                        val sanitized = input.removePrefix("#").filter { it.isLetterOrDigit() }.take(6)
                        hexText = sanitized
                        if (sanitized.length == 6) {
                            runCatching {
                                val parsed = (sanitized.toLong(16) or 0xFF000000L).toInt()
                                selectedColor = Color(parsed)
                            }
                        }
                    },
                    label = { Text("HEX 代码") },
                    prefix = { Text("#") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onConfirm(selectedColor) }),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text("应用后预览", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().height(32.dp)
                    .clip(MaterialTheme.shapes.small)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
                    .testTag("settings-custom-color-preview"),
            ) {
                for (roleColor in listOf(preview.primary, preview.secondary, preview.tertiary, preview.surface)) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(roleColor))
                }
            }
        }
    }

    if (asDialog) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(text = "自定义色彩", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            },
            text = bodyContent,
            confirmButton = {
                Button(onClick = { onConfirm(selectedColor) }) {
                    Text("应用")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            },
        )
    } else {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "自定义色彩", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            bodyContent()
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onConfirm(selectedColor) }) {
                    Text("应用")
                }
            }
        }
    }
}

@Preview(name = "个性化 · 浅色", showBackground = true)
@Composable
private fun SettingsAppearanceScreenPreview() {
    NocturnTheme {
        SettingsAppearanceScreen(state = PreviewData.settingsState)
    }
}
