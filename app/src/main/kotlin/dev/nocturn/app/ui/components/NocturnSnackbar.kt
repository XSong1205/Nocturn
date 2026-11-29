@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.nocturn.app.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun NocturnSnackbarHost(
    messages: Flow<String>,
    modifier: Modifier = Modifier,
) {
    val hostState = remember { SnackbarHostState() }
    LaunchedEffect(messages) {
        messages.collectLatest { message ->
            hostState.showSnackbar(message, withDismissAction = true)
        }
    }

    val entranceSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    SnackbarHost(hostState = hostState, modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { data ->
        key(data) {
            // Add a short lift to the host's existing fade and scale transition.
            val entranceOffset = remember { Animatable(1f) }
            LaunchedEffect(entranceSpec) { entranceOffset.animateTo(0f, entranceSpec) }

            val swipeThreshold = with(LocalDensity.current) { 96.dp.toPx() }
            // Transient feedback gets fresh gesture state, including when message text repeats.
            val swipeState = remember(swipeThreshold) {
                SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { distance ->
                    minOf(swipeThreshold, distance * 0.4f)
                }
            }
            val isCurrent = hostState.currentSnackbarData === data
            SwipeToDismissBox(
                state = swipeState,
                backgroundContent = {},
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .offset { IntOffset(0, (14.dp.toPx() * entranceOffset.value).roundToInt()) }
                    .testTag("nocturn-snackbar"),
                gesturesEnabled = isCurrent,
                onDismiss = { data.dismiss() },
            ) {
                Snackbar(
                    modifier = Modifier.graphicsLayer {
                        val displacement = if (swipeState.dismissDirection == SwipeToDismissBoxValue.Settled) {
                            0f
                        } else {
                            abs(swipeState.requireOffset())
                        }
                        // Keep the message readable during a short drag, then fade out as it leaves.
                        val fraction = displacement / size.width.coerceAtLeast(1f)
                        alpha = 1f - ((fraction - 0.25f) / 0.75f).coerceIn(0f, 1f)
                    },
                    shape = MaterialTheme.shapes.medium,
                    dismissAction = {
                        IconButton(
                            onClick = data::dismiss,
                            enabled = isCurrent,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.snackbar_dismiss))
                        }
                    },
                ) {
                    Text(text = data.visuals.message)
                }
            }
        }
    }
}
