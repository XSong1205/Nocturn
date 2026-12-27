package dev.nocturn.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nocturn.app.data.model.MusicMembership

/**
 * Desktop counterpart of the Android vector badge. Uses the same semantic roles and dimensions
 * so the shared library hero keeps its membership marker on Windows without Android resources.
 */
@Composable
fun NeteaseMembershipBadge(
    membership: MusicMembership,
    modifier: Modifier = Modifier,
    height: Dp = 20.dp,
    contentDescription: String? = null,
) {
    when (membership) {
        MusicMembership.Vip -> DesktopMembershipBadge(
            label = "VIP",
            description = contentDescription ?: "当前身份：黑胶 VIP",
            width = height * 1.8f,
            height = height,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = modifier,
        )
        MusicMembership.Svip -> DesktopMembershipBadge(
            label = "SVIP",
            description = contentDescription ?: "当前身份：黑胶 SVIP",
            width = height * 2.25f,
            height = height,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = modifier,
        )
        MusicMembership.Free -> Unit
    }
}

@Composable
private fun DesktopMembershipBadge(
    label: String,
    description: String,
    width: Dp,
    height: Dp,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .size(width = width, height = height)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = contentColor,
                fontSize = (height.value * 0.46f).sp,
                lineHeight = (height.value * 0.56f).sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
        }
    }
}
