@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.theme.CustomColorSeeds
import dev.nocturn.app.ui.theme.LocalIsDarkTheme
import dev.nocturn.app.ui.theme.resolvePalettePreview

// -------------------------------------------------------------------------------------------------
// Custom color picker
// -------------------------------------------------------------------------------------------------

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
                text = "选择预设颜色，或输入 HEX 色值",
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
                CustomColorSeeds.forEach { seed ->
                    val isChosen = selectedColor == seed
                    Box(
                        modifier = Modifier
                            .size(48.dp)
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
            Text("预览", style = MaterialTheme.typography.labelMedium)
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
