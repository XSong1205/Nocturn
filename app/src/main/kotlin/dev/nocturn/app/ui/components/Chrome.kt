package dev.nocturn.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Height of the shell's floating bottom chrome (mini player, navigation bar and the system
 * navigation inset). Screens draw edge-to-edge behind it and add this value to the bottom content
 * padding of their scroll containers so the last item can still scroll clear of the chrome.
 * Standalone renders (tests, previews) see `0.dp`.
 */
val LocalBottomChromePadding = compositionLocalOf { 0.dp }

/** Bottom content padding for a scroll container: the shell chrome plus [extra] breathing room. */
@Composable
fun bottomContentPadding(extra: Dp = 24.dp): Dp = LocalBottomChromePadding.current + extra

/**
 * Soft fade under the status bar that appears once [visible] (usually "the list has scrolled").
 * Keeps scrolled content from colliding with the status icons without painting an opaque bar over
 * the ambient backdrop while the page rests at the top.
 */
@Composable
fun StatusBarScrim(
    visible: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.background,
) {
    // Inside the shell the progressive status bar blur does this job.
    if (LocalShellBackdrop.current != null) return
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
        if (!visible) return
        val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(inset)
                .background(color),
        )
        return
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "status-scrim",
    )
    val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(inset + 16.dp)
            .graphicsLayer { this.alpha = alpha }
            .background(
                Brush.verticalGradient(
                    0f to color.copy(alpha = 0.94f),
                    0.62f to color.copy(alpha = 0.78f),
                    1f to Color.Transparent,
                ),
            ),
    )
}
