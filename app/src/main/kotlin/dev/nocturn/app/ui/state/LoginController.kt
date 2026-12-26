package dev.nocturn.app.ui.state

import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.MusicRepositoryException
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.QrLoginState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** One main-thread login flow for the Android sheet and the desktop dialog.
 * Phone, password and SMS inputs are never put into observable or saved state.
 */
internal class LoginController(
    private val scope: CoroutineScope,
    private val repository: MusicRepository,
    private val publish: (LoginUiState) -> Unit,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    private val onAuthenticated: (AccountProfile) -> Unit,
) {
    private var state = LoginUiState()
        set(value) {
            field = value
            publish(value)
        }
    private var request: Job? = null
    private var cooldown: Job? = null

    fun open() {
        if (state.visible) return
        state = LoginUiState(visible = true, cooldownSeconds = state.cooldownSeconds)
        refreshQr()
    }

    fun close() {
        if (!state.canDismiss) return
        request?.cancel()
        state = LoginUiState(cooldownSeconds = state.cooldownSeconds)
    }

    fun select(mode: LoginMode) {
        if (!state.visible || !state.canDismiss || state.mode == mode || state.authorizedProfile != null) return
        request?.cancel()
        state = LoginUiState(visible = true, mode = mode, cooldownSeconds = state.cooldownSeconds)
        if (mode == LoginMode.Qr) refreshQr()
    }

    fun refreshQr() {
        if (!state.visible || state.mode != LoginMode.Qr || state.authorizedProfile != null) return
        request?.cancel()
        state = state.copy(loading = true, challenge = null, state = QrLoginState.WaitingForScan, error = null)
        request = scope.launch {
            try {
                val challenge = repository.createQrChallenge()
                ensureActive()
                state = state.copy(loading = false, challenge = challenge)
                repeat(90) {
                    delay(2_000)
                    val result = repository.pollQrLogin(challenge.key)
                    ensureActive()
                    state = state.copy(state = result.state, authorizedProfile = result.profile)
                    when (result.state) {
                        QrLoginState.Authorized -> {
                            onAuthenticated(requireNotNull(result.profile))
                            delay(700)
                            state = LoginUiState(cooldownSeconds = state.cooldownSeconds)
                            return@launch
                        }
                        QrLoginState.Expired, QrLoginState.Rejected -> return@launch
                        else -> Unit
                    }
                }
                state = state.copy(state = QrLoginState.Expired)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                showError(error)
            }
        }
    }

    fun sendCode(phone: String, countryCode: String) {
        if (!state.visible || state.mode != LoginMode.Code || !state.canDismiss || state.cooldownSeconds > 0) return
        if (!validPhone(phone, countryCode)) return
        state = state.copy(sendingCode = true, error = null)
        request = scope.launch {
            try {
                repository.sendLoginCode(phone, countryCode)
                ensureActive()
                state = state.copy(sendingCode = false, cooldownSeconds = 60)
                val availableAt = nowMillis() + 60_000L
                cooldown?.cancel()
                cooldown = scope.launch {
                    while (state.cooldownSeconds > 0) {
                        delay(1_000)
                        val remaining = ((availableAt - nowMillis() + 999L) / 1_000L).toInt().coerceAtLeast(0)
                        state = state.copy(cooldownSeconds = remaining)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                showError(error)
            }
        }
    }

    fun submit(phone: String, countryCode: String, credential: String) {
        val mode = state.mode
        if (!state.visible || mode == LoginMode.Qr || !state.canDismiss || !validPhone(phone, countryCode)) return
        if (mode == LoginMode.Code && !Regex("^[0-9]{4,8}$").matches(credential)) {
            state = state.copy(error = "请输入 4 至 8 位验证码。")
            return
        }
        if (mode == LoginMode.Password && credential.length !in 1..128) {
            state = state.copy(error = "请输入密码。")
            return
        }
        state = state.copy(loading = true, error = null)
        request = scope.launch {
            try {
                val profile = if (mode == LoginMode.Code) {
                    repository.loginWithCode(phone, credential, countryCode)
                } else {
                    repository.loginWithPassword(phone, credential, countryCode)
                }
                ensureActive()
                state = LoginUiState(cooldownSeconds = state.cooldownSeconds)
                onAuthenticated(profile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                showError(error)
            }
        }
    }

    private fun validPhone(phone: String, countryCode: String): Boolean {
        if (Regex("^[0-9]{5,15}$").matches(phone) && Regex("^[1-9][0-9]{0,3}$").matches(countryCode)) return true
        state = state.copy(error = "请输入正确的手机号和区号。")
        return false
    }

    private fun showError(error: Exception) {
        val message = (error as? MusicRepositoryException)?.message ?: "网络连接失败，请检查后重试。"
        state = state.copy(loading = false, sendingCode = false, error = message)
    }
}
