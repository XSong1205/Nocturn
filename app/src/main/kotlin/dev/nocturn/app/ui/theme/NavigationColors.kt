package dev.nocturn.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The colors used for a selected navigation destination.
 *
 * Material's component default paints the active indicator with `secondaryContainer`. Under the
 * SPEC 2025 Expressive palette the secondary accent is deliberately hue-rotated away from the
 * seed (a purple seed produces a green secondary), which made the navigation pill read as an
 * unrelated green accent. Navigation chrome follows the primary accent instead.
 */
@Immutable
internal data class NavigationSelectionColors(
    val indicator: Color,
    val icon: Color,
    val label: Color,
)

internal fun navigationSelectionColors(colors: ColorScheme): NavigationSelectionColors =
    NavigationSelectionColors(
        indicator = colors.primaryContainer,
        icon = colors.onPrimaryContainer,
        label = colors.primary,
    )
