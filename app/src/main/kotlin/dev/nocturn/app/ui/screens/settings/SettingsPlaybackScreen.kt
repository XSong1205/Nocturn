@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.app.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.DecoderPreference
import dev.nocturn.app.data.model.StreamingNetwork
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.data.model.selectableImmerseTypes
import dev.nocturn.app.ui.components.*
import dev.nocturn.app.ui.state.SettingsUiState
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType

@Composable
fun SettingsPlaybackScreen(
    state: SettingsUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onQualityOrderChange: (StreamingNetwork, List<AudioQuality>) -> Unit = { _, _ -> },
    onDecoderPreferenceChange: (DecoderPreference) -> Unit = {},
    onDecoderFallbackChange: (Boolean) -> Unit = {},
    onVolumeBalanceChange: (Boolean) -> Unit = {},
    onImmerseTypeChange: (ImmerseType) -> Unit = {},
    onUnblockEnabledChange: (Boolean) -> Unit = {},
    onPlayInfoUploadChange: (Boolean) -> Unit = {},
    onScrobbleEnabledChange: (Boolean) -> Unit = {},
    onRelayPlayStateEnabledChange: (Boolean) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val collapsed by listState.scrolledPast(140)
    var editing by rememberSaveable { mutableStateOf<StreamingNetwork?>(null) }
    var showDecoder by rememberSaveable { mutableStateOf(false) }
    var showImmersion by rememberSaveable { mutableStateOf(false) }
    fun order(network: StreamingNetwork) = if (network == StreamingNetwork.Wifi) state.wifiOrder else state.mobileOrder

    GlassScaffold(modifier = modifier, topBar = {
        GlassTopBar(scrolled = collapsed) {
            BarBackButton(onBack = onBack, testTag = "settings-playback-back")
            BarTitle(text = "播放与音质", visible = collapsed)
        }
    }) { topPadding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = 840.dp).fillMaxSize().testTag("settings-playback-screen"),
                contentPadding = PaddingValues(top = topPadding + 4.dp, bottom = bottomContentPadding()),
            ) {
                item { SettingsHero("播放与音质") }
                item {
                    SettingsSection(
                        title = "网络音质",
                        subtitle = "按顺序尝试音质，网络切换后从下一首起生效",
                        modifier = Modifier.testTag("settings-quality-group"),
                    ) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            if (maxWidth >= 600.dp && LocalDensity.current.fontScale <= 1.3f) {
                                Row {
                                    for (network in StreamingNetwork.entries) {
                                        ProfileRow(network, order(network), { editing = network }, Modifier.weight(1f))
                                    }
                                }
                            } else {
                                Column {
                                    ProfileRow(StreamingNetwork.Wifi, state.wifiOrder, { editing = StreamingNetwork.Wifi })
                                    SettingsDivider()
                                    ProfileRow(StreamingNetwork.Mobile, state.mobileOrder, { editing = StreamingNetwork.Mobile })
                                }
                            }
                        }
                        if (AudioQuality.Sky in state.wifiOrder || AudioQuality.Sky in state.mobileOrder) {
                            SettingsDivider()
                            EditSetting("沉浸环绕声类型", state.immerseType.displayName(), { showImmersion = true })
                        }
                    }
                }
                item {
                    SettingsSection(
                        title = "声音",
                        modifier = Modifier.testTag("settings-sound-group"),
                    ) {
                        ToggleSetting(
                            "音量平衡",
                            "按每首歌的响度自动调整增益，减小歌曲之间的音量落差",
                            state.volumeBalanceEnabled,
                            onVolumeBalanceChange,
                            "settings-volume-balance-switch",
                        )
                    }
                }
                item {
                    SettingsSection(
                        title = "ExoPlayer 解码",
                        subtitle = "重启应用后生效",
                        modifier = Modifier.testTag("settings-decoder-group"),
                    ) {
                        EditSetting("音频解码器", state.decoderPreference.label, { showDecoder = true })
                        SettingsDivider()
                        ToggleSetting("备用解码器", "首选解码器不可用时尝试其他解码器",
                            state.decoderFallback, onDecoderFallbackChange, "settings-decoder-fallback")
                    }
                }
                item {
                    SettingsSection(title = "音源与同步", modifier = Modifier.testTag("settings-sync-group")) {
                        ToggleSetting("第三方音源匹配", "官方音源不可用时使用其他来源",
                            state.unblockEnabled, onUnblockEnabledChange, "settings-playback-unblock-switch")
                        SettingsDivider()
                        ToggleSetting("播放信息上传", "播放时同步到网易云「最近播放」",
                            state.playInfoUploadEnabled, onPlayInfoUploadChange, "settings-playback-play-info-switch")
                        SettingsDivider()
                        ToggleSetting("听歌打卡", "按实际收听时长记录播放",
                            state.scrobbleEnabled, onScrobbleEnabledChange, "settings-playback-scrobble-switch")
                        SettingsDivider()
                        ToggleSetting("同步播放状态", "同步正在播放的歌曲和进度",
                            state.relayPlayStateEnabled, onRelayPlayStateEnabledChange, "settings-playback-relay-switch")
                    }
                }
            }
        }
    }

    editing?.let { network ->
        QualityOrderDialog(network, order(network), state.membership, onDismiss = { editing = null }) {
            onQualityOrderChange(network, it)
            editing = null
        }
    }
    if (showDecoder) {
        ChoiceDialog("音频解码器", DecoderPreference.entries, state.decoderPreference, { it.label }, { showDecoder = false }) {
            onDecoderPreferenceChange(it)
            showDecoder = false
        }
    }
    if (showImmersion) {
        ChoiceDialog("沉浸环绕声类型", selectableImmerseTypes, state.immerseType, { it.displayName() }, { showImmersion = false }) {
            onImmerseTypeChange(it)
            showImmersion = false
        }
    }
}

@Composable
private fun ProfileRow(network: StreamingNetwork, order: List<AudioQuality>, edit: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    Column(
        modifier = modifier.fillMaxWidth().testTag("quality-profile-" + network.name)
            .clickable(role = Role.Button, onClickLabel = "编辑音质顺序") {
                haptics.tap()
                edit()
            }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (network == StreamingNetwork.Wifi) Icons.Rounded.Wifi else Icons.Rounded.SignalCellularAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(network.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized)
            Icon(Icons.Rounded.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            order.forEachIndexed { index, quality ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (index == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (index == 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Text(
                        text = "${index + 1}  ${quality.displayName()}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EditSetting(title: String, summary: String, edit: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    ListItem(
        content = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Text(summary) },
        trailingContent = { Icon(Icons.Rounded.Edit, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        contentPadding = PaddingValues(16.dp),
        modifier = modifier.clickable(role = Role.Button, onClickLabel = "编辑") {
            haptics.tap()
            edit()
        },
    )
}

@Composable
private fun ToggleSetting(title: String, summary: String, checked: Boolean, change: (Boolean) -> Unit, tag: String) {
    val haptics = rememberHaptics()
    ListItem(
        content = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Text(summary) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.testTag(tag).toggleable(value = checked, role = Role.Switch) {
            haptics.toggle(it)
            change(it)
        },
    )
}

@Composable
private fun <T> ChoiceDialog(title: String, options: List<T>, selected: T, label: (T) -> String, close: () -> Unit, select: (T) -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        LazyColumn(Modifier.selectableGroup()) {
            items(options.size) { index ->
                val option = options[index]
                Row(
                    Modifier.fillMaxWidth().selectable(option == selected, role = Role.RadioButton) { select(option) }
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = option == selected, onClick = null)
                    Text(label(option), Modifier.padding(start = 12.dp))
                }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("关闭") } })
}
