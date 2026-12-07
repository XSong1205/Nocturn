@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.ui.components.BarBackButton
import dev.nocturn.app.ui.components.BarTitle
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.state.SettingsUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.util.formatFileSize

/**
 * Root settings destination presenting secondary sub-menus:
 * playback/quality, appearance, general/interaction, storage/cache and about.
 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onNavigatePlayback: () -> Unit = {},
    onNavigateAppearance: () -> Unit = {},
    onNavigateGeneral: () -> Unit = {},
    onNavigateStorage: () -> Unit = {},
    onNavigateAbout: () -> Unit = {},
    onNavigateDebug: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    val collapsed by listState.scrolledPast(140)

    GlassScaffold(
        modifier = modifier,
        topBar = {
            GlassTopBar(scrolled = collapsed) {
                BarBackButton(onBack = onBack, testTag = "settings-back")
                BarTitle(text = "设置", visible = collapsed)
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
                    .widthIn(max = 840.dp)
                    .fillMaxSize()
                    .testTag("settings-screen"),
                contentPadding = PaddingValues(top = topPadding + 4.dp, bottom = bottomContentPadding()),
            ) {
                item(key = "hero") {
                    SettingsHero(
                        title = "设置",
                        subtitle = "个性化偏好、播放选项与系统管理",
                    )
                }

                item(key = "preferences") {
                    SettingsSection(title = "使用偏好", modifier = Modifier.testTag("settings-preferences-group")) {
                        SettingsMenuRow(
                            icon = Icons.Rounded.Headphones,
                            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            title = "播放与音质",
                            subtitle = "Wi-Fi ${state.wifiOrder.first().displayName()} · 移动数据 ${state.mobileOrder.first().displayName()}",
                            testTag = "settings-menu-playback",
                            onClick = onNavigatePlayback,
                        )
                        SettingsDivider()
                        SettingsMenuRow(
                            icon = Icons.Rounded.Palette,
                            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            title = "个性化",
                            subtitle = "${state.themeMode.displayName()} · ${state.colorSchemeKey.displayName()}",
                            testTag = "settings-menu-appearance",
                            onClick = onNavigateAppearance,
                        )
                        SettingsDivider()
                        SettingsMenuRow(
                            icon = Icons.Rounded.TouchApp,
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            title = "通用与交互",
                            subtitle = "触感${if (state.hapticsEnabled) "开启" else "关闭"} · 词幕歌词${if (state.lyriconEnabled) "开启" else "关闭"}",
                            testTag = "settings-menu-general",
                            onClick = onNavigateGeneral,
                        )
                    }
                }

                item(key = "app") {
                    SettingsSection(title = "应用管理", modifier = Modifier.testTag("settings-management-group")) {
                        SettingsMenuRow(
                            icon = Icons.Rounded.Storage,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = "存储与缓存",
                            subtitle = "${state.searchHistoryCount} 条搜索历史 · ${formatFileSize(state.cacheSizeBytes)} 缓存",
                            testTag = "settings-menu-storage",
                            onClick = onNavigateStorage,
                        )
                        SettingsDivider()
                        SettingsMenuRow(
                            icon = Icons.Rounded.BugReport,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = "运行诊断",
                            subtitle = "内置 Node 服务状态与设备运行时信息",
                            testTag = "settings-menu-debug",
                            onClick = onNavigateDebug,
                        )
                        SettingsDivider()
                        SettingsMenuRow(
                            icon = Icons.Rounded.Info,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = "关于",
                            subtitle = "Nocturn ${state.version} · 开源与技术架构",
                            testTag = "settings-menu-about",
                            onClick = onNavigateAbout,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsHero(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SettingsMenuRow(
    icon: ImageVector,
    iconContainerColor: Color,
    iconContentColor: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    ListItem(
        modifier = modifier.testTag(testTag).clickable(role = Role.Button) {
            haptics.tap()
            onClick()
        },
        content = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Text(subtitle) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        leadingContent = {
            Surface(shape = CircleShape, color = iconContainerColor, contentColor = iconContentColor) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(10.dp).size(22.dp))
            }
        },
        trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
    )
}

@Preview(name = "设置 · 浅色", showBackground = true)
@Composable
private fun SettingsScreenPreviewLight() {
    NocturnTheme {
        SettingsScreen(state = PreviewData.settingsState)
    }
}
