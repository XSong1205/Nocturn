package dev.nocturn.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.nocturn.app.ui.screens.library.LoginSheetContent

@Composable
internal fun LoginDialog(account: DesktopAccount) {
    Dialog(onDismissRequest = account.login::close) {
        Surface(
            modifier = Modifier.widthIn(max = 460.dp).heightIn(max = 680.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.large,
        ) {
            DesktopLoginContent(account)
        }
    }
}

@Composable
internal fun DesktopLoginContent(account: DesktopAccount) {
    val login = account.login
    LoginSheetContent(
        state = account.loginState,
        onClose = login::close,
        onRefresh = login::refreshQr,
        onModeChange = login::select,
        onSendCode = login::sendCode,
        onSubmitPhone = login::submit,
        modifier = Modifier.padding(top = 18.dp),
        options = {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                    value = account.rememberLogin,
                    role = Role.Checkbox,
                    enabled = account.loginState.canDismiss,
                    onValueChange = account::remember,
                ).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = account.rememberLogin, onCheckedChange = null)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("在这台电脑上记住登录", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (account.rememberLogin) "登录记录由当前 Windows 账户加密保护" else "关闭应用后需要重新登录",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
    )
}

@Composable
internal fun LogoutDialog(account: DesktopAccount) {
    val signedIn = account.profile != null
    val dismiss = { account.confirmLogout = false }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (signedIn) "退出登录？" else "清除登录记录？") },
        text = {
            Text("将清除这台电脑上的登录记录，并移除队列中的在线歌曲。本机喜欢、最近播放和本地文件会保留。")
        },
        confirmButton = {
            TextButton(onClick = account::signOut) {
                Text(if (signedIn) "退出登录" else "清除记录", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}
