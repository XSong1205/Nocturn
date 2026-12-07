@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nocturn.app.ui.components.BarBackButton
import dev.nocturn.app.ui.components.BarTitle
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.theme.NocturnText
import dev.nocturn.localapi.LocalApiDiagnostics
import dev.nocturn.localapi.LocalApiRuntime

/**
 * Secondary settings page: embedded LocalAPI runtime diagnostics. Exists so a user on a device
 * where the runtime refuses to start can copy a complete report without adb or a debug build.
 */
@Composable
fun SettingsDebugScreen(
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val runtime = remember(context) { LocalApiRuntime.get(context) }
    val runtimeState by runtime.state.collectAsStateWithLifecycle()
    var diagnostics by remember { mutableStateOf(runtime.diagnostics()) }
    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val haptics = rememberHaptics()
    val listState = rememberLazyListState()
    val collapsed by listState.scrolledPast(140)

    LaunchedEffect(runtimeState) { diagnostics = runtime.diagnostics() }

    GlassScaffold(
        modifier = modifier,
        topBar = {
            GlassTopBar(scrolled = collapsed) {
                BarBackButton(onBack = onBack, testTag = "settings-debug-back")
                BarTitle(text = "运行诊断", visible = collapsed)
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
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .testTag("settings-debug-screen"),
                contentPadding = PaddingValues(top = topPadding + 4.dp, bottom = bottomContentPadding()),
            ) {
                item(key = "hero") {
                    SettingsHero(
                        title = "运行诊断",
                        subtitle = "内置 Node 服务与设备运行时信息",
                    )
                }

                if (!diagnostics.pageSizeSupported) {
                    item(key = "unsupported") {
                        UnsupportedRuntimeNotice(diagnostics)
                    }
                }

                item(key = "state-header") {
                    SettingsSection(
                        title = "运行状态",
                        subtitle = "进程内嵌 Node 服务当前所处阶段",
                    ) {
                        DebugRow("状态", diagnostics.runtimeState)
                        SettingsDivider()
                        DebugRow("服务包", diagnostics.bundleVersion?.take(12) ?: "未安装")
                        SettingsDivider()
                        DebugRow("Node 版本", diagnostics.nodeVersion ?: "未记录")
                    }
                }

                item(key = "device-header") {
                    SettingsSection(
                        title = "设备运行时",
                        subtitle = "决定原生库能否加载的关键参数",
                    ) {
                        DebugRow(
                            "Android",
                            "${diagnostics.androidRelease}（API ${diagnostics.sdkInt}）",
                        )
                        SettingsDivider()
                        DebugRow("ABI", diagnostics.supportedAbis.joinToString(", ").ifBlank { "未知" })
                        SettingsDivider()
                        DebugRow(
                            "内存页",
                            "${diagnostics.pageSizeKib} KiB" +
                                if (diagnostics.pageSizeSupported) "（受支持）" else "（不受支持）",
                        )
                        SettingsDivider()
                        DebugRow("最低页大小", "4 KiB")
                    }
                }

                item(key = "error-header") {
                    SettingsSection(
                        title = "最近一次启动错误",
                        subtitle = "可能包含请求参数，仅用于反馈，请勿公开分享",
                    ) {
                        val error = diagnostics.startupError
                        if (error == null) {
                            Text(
                                text = "暂无启动错误记录。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        } else {
                            SelectionContainer(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = error.take(4_000),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                item(key = "actions") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    haptics.tap()
                                    diagnostics = runtime.diagnostics()
                                    copied = false
                                },
                                modifier = Modifier.testTag("settings-debug-refresh"),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.height(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("重新检测")
                            }
                            FilledTonalButton(
                                onClick = {
                                    haptics.tap()
                                    clipboard.setText(AnnotatedString(diagnostics.toReport(diagnostics.runtimeState)))
                                    copied = true
                                },
                                modifier = Modifier.testTag("settings-debug-copy"),
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.height(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (copied) "已复制" else "复制诊断信息")
                            }
                        }
                        Text(
                            text = "如果内置服务无法启动，强制停止应用后重新打开可重试一次；" +
                                "再次失败请把上面的信息反馈给开发者。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnsupportedRuntimeNotice(diagnostics: LocalApiDiagnostics) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "此设备不受支持",
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "系统使用 ${diagnostics.pageSizeKib} KiB 内存页，而内置 Node 运行时只有 " +
                    "4 KiB 对齐，原生库无法加载。修复需要重新构建 16 KiB 对齐的运行时。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun DebugRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp),
        )
        Spacer(Modifier.width(12.dp))
        SelectionContainer(modifier = Modifier.weight(1f)) {
            Text(
                text = value,
                style = NocturnText.numeric,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun LocalApiDiagnostics.toReport(state: String): String = buildString {
    appendLine("Nocturn 运行诊断")
    appendLine("状态：$state")
    appendLine("服务包：${bundleVersion ?: "未安装"}")
    appendLine("Node：${nodeVersion ?: "未记录"}")
    appendLine("Android：$androidRelease (API $sdkInt)")
    appendLine("ABI：${supportedAbis.joinToString(", ").ifBlank { "未知" }}")
    appendLine("内存页：${pageSizeKib} KiB（${if (pageSizeSupported) "受支持" else "不受支持"}）")
    val error = startupError
    if (error != null) {
        appendLine("启动错误：")
        append(error.take(4_000))
    }
}
