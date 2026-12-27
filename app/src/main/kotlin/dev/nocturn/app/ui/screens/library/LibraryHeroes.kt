@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.NeteaseMembershipBadge
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.util.formatCount

// ---------------------------------------------------------------------------------------------
// Signed out hero
// ---------------------------------------------------------------------------------------------
// Callers own outer margins so compact and wide layouts can place heroes freely.

@Composable
internal fun SignedOutHero(
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("library-signed-out"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = MaterialShapes.Cookie4Sided.toShape(),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(104.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.Headphones,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = "登录网易云音乐",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "登录后同步歌单、收藏和播放记录",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                haptics.confirm()
                onLoginClick()
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("library-login-button"),
        ) {
            Icon(
                Icons.Filled.QrCodeScanner,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text("选择登录方式", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(20.dp))
        ThirdPartyNotice()
    }
}

/** The disclosure the product needs: this is not the official client and credentials stay local. */
@Composable
private fun ThirdPartyNotice(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("library-third-party-notice"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(modifier = Modifier.padding(16.dp)) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "第三方客户端",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Nocturn 与网易云音乐官方无关。登录信息会提交给网易云音乐，会话仅保存在本机。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Signed in hero
// ---------------------------------------------------------------------------------------------

/**
 * Identity and account stats in one calm tonal card.
 *
 * The profile avatar and nickname lead the hierarchy; active 黑胶 VIP / SVIP members show a single
 * inline membership badge beside the nickname rather than a separate highlight block.
 */
@Composable
internal fun SignedInHero(
    profile: AccountProfile,
    stats: AccountStats?,
    modifier: Modifier = Modifier,
    membership: MusicMembership = MusicMembership.Free,
) {
    val effectiveMembership = when {
        membership == MusicMembership.Svip -> MusicMembership.Svip
        membership == MusicMembership.Vip -> MusicMembership.Vip
        profile.vipLevel > 0 -> MusicMembership.Vip
        else -> MusicMembership.Free
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("library-profile"),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverArt(
                    imageUrl = profile.avatarUrl,
                    modifier = Modifier.size(72.dp),
                    shape = CircleShape,
                    seed = profile.id.hashCode(),
                    contentDescription = "${profile.nickname} 的头像",
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = profile.nickname,
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .semantics { heading() },
                        )
                        if (effectiveMembership != MusicMembership.Free) {
                            Spacer(Modifier.width(8.dp))
                            NeteaseMembershipBadge(
                                membership = effectiveMembership,
                                height = 18.dp,
                                modifier = Modifier.testTag("library-membership-badge"),
                            )
                        }
                    }
                    profile.signature?.takeIf { it.isNotBlank() }?.let { signature ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = signature,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (stats != null) {
                Spacer(Modifier.height(24.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    AccountStatItem(
                        value = formatCount(stats.followingCount.toLong()),
                        label = "关注",
                        modifier = Modifier.weight(1f),
                    )
                    AccountStatItem(
                        value = formatCount(stats.followerCount.toLong()),
                        label = "粉丝",
                        modifier = Modifier.weight(1f),
                    )
                    AccountStatItem(
                        value = "Lv.${stats.level}",
                        label = "等级",
                        modifier = Modifier.weight(1f),
                    )
                    if (stats.listenHours > 0) {
                        AccountStatItem(
                            value = formatCount(stats.listenHours.toLong()),
                            label = "小时",
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        AccountStatItem(
                            value = formatCount(stats.listenSongs),
                            label = "首",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountStatItem(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
