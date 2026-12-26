package dev.nocturn.desktop

import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.QrChallenge
import dev.nocturn.app.data.model.QrLoginState
import dev.nocturn.app.data.model.QrPollResult
import dev.nocturn.app.ui.state.LoginController
import dev.nocturn.app.ui.state.LoginMode
import dev.nocturn.app.ui.state.LoginUiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LoginControllerTest {
    @get:Rule val temp = TemporaryFolder()
    private val profile = AccountProfile(TEST_ID, "测试用户", null)
    private val delegates get() = temp.music { error("Unexpected request") }

    @Test
    fun codeCooldownSurvivesTabAndDialogChangesAndSubmitIsSingleFlight() = runTest {
        var codes = 0
        var submits = 0
        val response = CompletableDeferred<AccountProfile>()
        val api = object : MusicRepository by delegates {
            override suspend fun createQrChallenge() = QrChallenge("fixture", null)
            override suspend fun sendLoginCode(phone: String, countryCode: String) {
                codes++
            }
            override suspend fun loginWithCode(phone: String, captcha: String, countryCode: String): AccountProfile {
                submits++
                return response.await()
            }
        }
        var state = LoginUiState()
        var authenticated: AccountProfile? = null
        val login = LoginController(this, api, { state = it }, { testScheduler.currentTime }) { authenticated = it }
        login.open()
        login.select(LoginMode.Code)
        login.sendCode("abc", "86")
        assertNotNull(state.error)
        login.sendCode("13800138000", "86")
        login.sendCode("13800138000", "86")
        runCurrent()
        assertEquals(1, codes)
        assertEquals(60, state.cooldownSeconds)
        login.select(LoginMode.Password)
        login.close()
        advanceTimeBy(15_000)
        runCurrent()
        login.open()
        login.select(LoginMode.Code)
        assertEquals(45, state.cooldownSeconds)
        login.sendCode("13800138000", "86")
        runCurrent()
        assertEquals(1, codes)
        advanceTimeBy(45_000)
        runCurrent()
        assertEquals(0, state.cooldownSeconds)
        login.submit("13800138000", "86", "12")
        assertNotNull(state.error)
        repeat(2) { login.submit("13800138000", "86", "123456") }
        runCurrent()
        assertEquals(1, submits)
        assertFalse(state.canDismiss)
        login.close()
        assertTrue(state.visible)
        response.complete(profile)
        runCurrent()
        assertEquals(profile, authenticated)
        assertFalse(state.visible)
    }

    @Test
    fun switchingBeforeTheFirstPollCancelsTheOldCodeAndOnlyTheNewCodeCanSignIn() = runTest {
        var sequence = 0
        val polled = mutableListOf<String>()
        val api = object : MusicRepository by delegates {
            override suspend fun createQrChallenge() = QrChallenge("qr-${++sequence}", null)
            override suspend fun pollQrLogin(key: String): QrPollResult {
                polled += key
                return if (polled.size == 1) QrPollResult(QrLoginState.WaitingForConfirmation)
                else QrPollResult(QrLoginState.Authorized, profile)
            }
        }
        var state = LoginUiState()
        var authenticated: AccountProfile? = null
        val login = LoginController(this, api, { state = it }) { authenticated = it }
        login.open()
        runCurrent()
        login.select(LoginMode.Password)
        advanceTimeBy(3_000)
        assertTrue(polled.isEmpty())
        assertNull(state.challenge)
        login.select(LoginMode.Qr)
        advanceTimeBy(2_001)
        assertEquals(QrLoginState.WaitingForConfirmation, state.state)
        advanceTimeBy(2_000)
        assertEquals(profile, authenticated)
        assertEquals(listOf("qr-2", "qr-2"), polled)
        assertEquals(QrLoginState.Authorized, state.state)
        advanceTimeBy(700)
        assertFalse(state.visible)
    }
}
