package dev.nocturn.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Navigation rail and desktop sidebar use the same artwork as the About screen. */
@Composable
internal fun NocturnBrandIcon(
    modifier: Modifier = Modifier,
    contentDescription: String? = "Nocturn 标志",
) {
    Box(
        modifier.size(44.dp).background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = nocturnMarkPainter(),
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.fillMaxSize(0.82f),
        )
    }
}
