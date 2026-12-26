package dev.nocturn.app.ui.screens.player

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.mediarouter.app.SystemOutputSwitcherDialogController

@Composable
internal fun rememberMediaOutputLauncher(): () -> Boolean {
    val context = LocalContext.current
    return remember(context) {
        {
            try {
                SystemOutputSwitcherDialogController.showDialog(context)
            } catch (_: RuntimeException) {
                // A device can advertise a system handler but deny the launch.
                false
            }
        }
    }
}

@Composable
internal fun MediaOutputRow(onOpen: () -> Boolean) {
    val context = LocalContext.current
    var unavailable by remember { mutableStateOf(false) }
    var settingsFailed by remember { mutableStateOf(false) }
    SettingRow(Icons.Rounded.SpeakerGroup, "媒体共享中心", "切换播放设备", "player-more-output") {
        unavailable = !onOpen()
        settingsFailed = false
    }
    if (unavailable) {
        val feedback = remember { BringIntoViewRequester() }
        LaunchedEffect(feedback) { feedback.bringIntoView() }
        Column(Modifier.bringIntoViewRequester(feedback)) {
            Text(
                text = if (settingsFailed) "请在系统设置中连接播放设备" else "无法打开系统媒体输出面板，可通过蓝牙连接设备",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (!settingsFailed) {
                TextButton(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    onClick = {
                        try {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        } catch (_: RuntimeException) {
                            settingsFailed = true
                        }
                    },
                ) { Text("打开蓝牙设置") }
            }
        }
    }
}
