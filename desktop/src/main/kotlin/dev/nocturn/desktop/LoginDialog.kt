package dev.nocturn.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import dev.nocturn.localapi.client.QrLoginState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.skia.Image

@Composable
internal fun LoginDialog(ui: DesktopState) {
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember(attempt) { mutableStateOf("正在获取二维码…") }
    var image by remember(attempt) { mutableStateOf<ImageBitmap?>(null) }
    var retry by remember(attempt) { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        try {
            val (key, bytes) = ui.music.qr()
            image = Image.makeFromEncoded(bytes).toComposeImageBitmap()
            status = "使用网易云音乐 App 扫码登录"
            repeat(90) {
                delay(2000)
                when (ui.music.poll(key)) {
                    QrLoginState.Authorized -> {
                        ui.login = false
                        ui.reload()
                        ui.notify(if (ui.music.sessionSaved) "已登录网易云音乐" else "已登录，但未能保存登录状态")
                        return@LaunchedEffect
                    }
                    QrLoginState.WaitingForConfirmation -> status = "请在手机上确认登录"
                    QrLoginState.WaitingForScan -> Unit
                    else -> {
                        status = "二维码已失效"
                        retry = true
                        return@LaunchedEffect
                    }
                }
            }
            status = "二维码已过期"
            retry = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = "登录服务暂不可用，请重试"
            retry = true
        }
    }
    AlertDialog(
        onDismissRequest = { ui.login = false }, title = { Text("扫码登录") },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!retry) {
                    image?.let { Image(it, "登录二维码", Modifier.size(202.dp)) } ?: CircularProgressIndicator()
                }
                Text(status)
                Text("登录状态将加密保存在当前 Windows 账户下", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { if (retry) TextButton({ attempt++ }) { Text("重新获取") } },
        dismissButton = { TextButton({ ui.login = false }) { Text("取消") } },
    )
}
