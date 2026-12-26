@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nocturn.app.ui.components.rememberHaptics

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
            .semantics {
                this.contentDescription = contentDescription
                selected = isSelected
            }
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
