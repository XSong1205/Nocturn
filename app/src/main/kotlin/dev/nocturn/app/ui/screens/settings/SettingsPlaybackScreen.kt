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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    onImmerseTypeChange: (ImmerseType) -> Unit = {},
    onUnblockEnabledChange: (Boolean) -> Unit = {},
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
                item { SettingsHero("播放与音质", "为不同网络选择音源，调整设备的音频解码方式") }
                item { SectionHeader(title = "网络音质", subtitle = "从左到右依次尝试。切换网络后，下一次加载歌曲时生效。") }
                item {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth >= 600.dp) {
                            Row {
                                for (network in StreamingNetwork.entries) {
                                    ProfileRow(network, order(network), { editing = network }, Modifier.weight(1f))
                                }
                            }
                        } else {
                            Column {
                                for (network in StreamingNetwork.entries) {
                                    ProfileRow(network, order(network), { editing = network })
                                }
                            }
                        }
                    }
                }
                if (AudioQuality.Sky in state.wifiOrder || AudioQuality.Sky in state.mobileOrder) {
                    item { EditSetting("沉浸环绕声类型", state.immerseType.displayName(), { showImmersion = true }) }
                }
                item { SectionHeader(title = "ExoPlayer 解码", subtitle = "重新启动应用后生效") }
                item { EditSetting("音频解码器", state.decoderPreference.label, { showDecoder = true }) }
                item {
                    ToggleSetting("备用解码器", "首选解码器初始化失败时，尝试设备提供的下一种解码器",
                        state.decoderFallback, onDecoderFallbackChange, "settings-decoder-fallback")
                }
                item { SectionHeader(title = "音源与同步", subtitle = "管理备用音源和网易云播放记录") }
                item {
                    ToggleSetting("第三方音源匹配", "官方音源不可用时，允许匹配其他来源",
                        state.unblockEnabled, onUnblockEnabledChange, "settings-playback-unblock-switch")
                }
                item {
                    ToggleSetting("听歌打卡", "自动上报符合时长要求的播放记录",
                        state.scrobbleEnabled, onScrobbleEnabledChange, "settings-playback-scrobble-switch")
                }
                item {
                    ToggleSetting("同步播放状态", "向网易云同步正在播放的歌曲和进度",
                        state.relayPlayStateEnabled, onRelayPlayStateEnabledChange, "settings-playback-relay-switch")
                }
            }
        }
    }

    editing?.let { network ->
        QualityOrderDialog(network, order(network), onDismiss = { editing = null }) {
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
    EditSetting(network.label, order.joinToString(" → ") { it.displayName() }, edit,
        modifier.testTag("quality-profile-" + network.name))
}

@Composable
private fun EditSetting(title: String, summary: String, edit: () -> Unit, modifier: Modifier = Modifier) {
    ListItem(
        content = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = { Icon(Icons.Rounded.Edit, contentDescription = null) },
        modifier = modifier.clickable(role = Role.Button, onClickLabel = "编辑", onClick = edit),
    )
}

@Composable
private fun ToggleSetting(title: String, summary: String, checked: Boolean, change: (Boolean) -> Unit, tag: String) {
    val haptics = rememberHaptics()
    ListItem(
        content = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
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
