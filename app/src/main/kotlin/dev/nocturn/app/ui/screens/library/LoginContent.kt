@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.nocturn.app.ui.screens.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.QrLoginState
import dev.nocturn.app.ui.components.rememberHaptics
import dev.nocturn.app.ui.state.LoginUiState
import dev.nocturn.app.ui.state.LoginMode

@Composable
internal fun LoginSheetContent(
    state: LoginUiState,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onModeChange: (LoginMode) -> Unit = {},
    onSendCode: (String, String) -> Unit = { _, _ -> },
    onSubmitPhone: (String, String, String) -> Unit = { _, _, _ -> },
    options: (@Composable () -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    var countryCode by remember { mutableStateOf("86") }
    var phone by remember { mutableStateOf("") }
    val credential = remember(state.mode) { TextFieldState() }
    fun submit() = onSubmitPhone(phone, countryCode, credential.text.toString())
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
            .testTag("login-sheet"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "登录网易云音乐",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(
                onClick = {
                    haptics.tap()
                    onClose()
                },
                enabled = state.canDismiss,
                modifier = Modifier.testTag("login-close"),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭登录")
            }
        }

        Spacer(Modifier.height(20.dp))
        PrimaryTabRow(selectedTabIndex = state.mode.ordinal) {
            for (mode in LoginMode.entries) {
                val label = when (mode) {
                    LoginMode.Qr -> "扫码"
                    LoginMode.Code -> "验证码"
                    LoginMode.Password -> "密码"
                }
                Tab(
                    selected = state.mode == mode,
                    onClick = { onModeChange(mode) },
                    modifier = Modifier.testTag("login-mode-${mode.name.lowercase()}"),
                    enabled = state.canDismiss && state.authorizedProfile == null,
                    text = { Text(label) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        if (state.mode == LoginMode.Qr) {
            QrCodePanel(state = state, onRefresh = onRefresh)
            Spacer(Modifier.height(18.dp))
            if (state.state != QrLoginState.Expired && state.state != QrLoginState.Rejected) {
                LoginStatus(state = state)
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = countryCode,
                    onValueChange = { countryCode = it.filter(Char::isDigit).take(4) },
                    label = { Text("区号") },
                    prefix = { Text("+") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(104.dp).testTag("login-country-code"),
                )
                Spacer(Modifier.width(10.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.filter(Char::isDigit).take(15) },
                    label = { Text("手机号") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.weight(1f).testTag("login-phone"),
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedSecureTextField(
                state = credential,
                inputTransformation = InputTransformation {
                    if (length > 128 || (state.mode == LoginMode.Code &&
                            (length > 8 || asCharSequence().any { !it.isDigit() }))) revertAllChanges()
                },
                textObfuscationMode = TextObfuscationMode.Hidden,
                label = { Text(if (state.mode == LoginMode.Code) "短信验证码" else "密码") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (state.mode == LoginMode.Code) KeyboardType.NumberPassword else KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = { submit() },
                modifier = Modifier.fillMaxWidth().testTag("login-credential"),
            )
            Spacer(Modifier.height(12.dp))
            if (state.mode == LoginMode.Code) {
                TextButton(
                    onClick = { onSendCode(phone, countryCode) },
                    enabled = !state.loading && !state.sendingCode && state.cooldownSeconds == 0,
                    modifier = Modifier.testTag("login-send-code"),
                ) {
                    Text(when {
                        state.sendingCode -> "正在发送…"
                        state.cooldownSeconds > 0 -> "${state.cooldownSeconds} 秒后重发"
                        else -> "发送验证码"
                    })
                }
            }
            options?.invoke()
            Button(
                onClick = ::submit,
                enabled = !state.loading && !state.sendingCode,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("login-submit"),
            ) { Text(if (state.loading) "正在登录…" else "登录") }
        }

        val errorText = state.error?.takeIf { it.isNotBlank() }
        if (errorText != null) {
            Spacer(Modifier.height(14.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login-error"),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Row(modifier = Modifier.padding(14.dp)) {
                    Icon(
                        Icons.Rounded.CloudOff,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        if (state.mode == LoginMode.Qr && state.authorizedProfile == null) {
            options?.invoke()
            val needsRefresh = state.state == QrLoginState.Expired ||
                state.state == QrLoginState.Rejected || state.error != null
            if (needsRefresh) {
                Button(
                    onClick = {
                        haptics.tap()
                        onRefresh()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("login-refresh"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("刷新二维码")
                }
            } else {
                TextButton(
                    onClick = {
                        haptics.tap()
                        onRefresh()
                    },
                    modifier = Modifier.testTag("login-refresh"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("重新获取二维码")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "密码仅用于本次登录，不会保存在本机",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun QrCodePanel(
    state: LoginUiState,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val qr: ImageBitmap? = remember(state.challenge?.imageBase64) {
        decodeQrBitmap(state.challenge?.imageBase64)
    }
    Surface(
        modifier = modifier
            .size(236.dp)
            .testTag("login-qr"),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Box(contentAlignment = Alignment.Center) {
            val bitmap = qr
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = "登录二维码",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                )
            } else if (state.loading) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.testTag("login-qr-loading"),
                ) {
                    CircularWavyProgressIndicator(
                        modifier = Modifier.size(44.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "正在获取二维码…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.testTag("login-qr-failed"),
                ) {
                    Icon(
                        Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "二维码加载失败",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    TextButton(onClick = {
                        haptics.tap()
                        onRefresh()
                    }) { Text("重新获取") }
                }
            }

            if (state.state == QrLoginState.Expired || state.state == QrLoginState.Rejected) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                        .testTag("login-qr-mask"),
                ) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (state.state == QrLoginState.Expired) {
                                "二维码已过期"
                            } else {
                                "已取消登录"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "刷新后重新扫码",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (state.state == QrLoginState.Authorized || state.authorizedProfile != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.96f))
                        .testTag("login-qr-authorized"),
                ) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "登录成功",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginStatus(
    state: LoginUiState,
    modifier: Modifier = Modifier,
) {
    val (title, description) = when (state.state) {
        QrLoginState.WaitingForScan -> "等待扫码" to "打开网易云音乐 App，扫描上方二维码"
        QrLoginState.WaitingForConfirmation -> "扫码成功" to "请在手机上确认登录"
        QrLoginState.Authorized -> {
            val profile = state.authorizedProfile
            if (profile != null) "欢迎回来，${profile.nickname}" to "正在同步音乐库"
            else "登录成功" to "正在同步音乐库"
        }
        QrLoginState.Expired -> "二维码已过期" to "刷新二维码后重新扫码"
        QrLoginState.Rejected -> "已取消登录" to "如需继续，请重新扫码"
    }
    Column(
        modifier = modifier.testTag("login-status"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
