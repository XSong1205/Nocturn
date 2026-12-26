package dev.nocturn.desktop

import dev.nocturn.app.data.model.HomeFeed

import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.WinCrypt.CRYPTPROTECT_UI_FORBIDDEN
import dev.nocturn.app.data.MusicRepositoryException
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.QrLoginState
import kotlinx.coroutines.*
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files
import kotlin.test.*

class WindowsSessionTest {
    @get:Rule val temporary = TemporaryFolder()
    private val file get() = temporary.root.toPath().resolve("session.dpapi")
    private val synthetic = "MUSIC_U=synthetic-session-for-offline-test"

    @Test
    fun allLoginMethodsValidateAndProtectOnlyTheCookieUntilLogout() = runBlocking {
        val requests = mutableListOf<String>()
        val client = mockClient { route, body ->
            requests += route
            when (route) {
                "login/qr/key" -> """{"code":200,"data":{"unikey":"new-key"}}"""
                "login/qr/create" -> """{"code":200,"data":{"qrimg":"data:image/png;base64,AA=="}}"""
                "login/qr/check" -> """{"code":803,"cookie":"$synthetic"}"""
                "login/cellphone" -> """{"code":200,"cookie":"$synthetic"}"""
                "login/status" -> {
                    assertEquals(synthetic, body.getValue("cookie").jsonPrimitive.content)
                    TEST_PROFILE
                }
                else -> error("Unexpected request $route")
            }
        }
        try {
            repeat(3) { method ->
                val first = temporary.music { client }
                when (method) {
                    0 -> {
                        val challenge = first.createQrChallenge()
                        assertEquals("AA==", challenge.imageBase64)
                        assertEquals(QrLoginState.Authorized, first.pollQrLogin(challenge.key).state)
                    }
                    1 -> first.loginWithPassword("13800138000", "fixture-password")
                    else -> first.loginWithCode("13800138000", "123456")
                }
                assertEquals(TEST_ID, first.session.value?.id)
                assertTrue(first.sessionSaved)
                val encrypted = Files.readAllBytes(file)
                assertFalse(encrypted.decodeToString().contains(synthetic))
                val opened = Crypt32Util.cryptUnprotectData(encrypted, CRYPTPROTECT_UI_FORBIDDEN)
                assertEquals(synthetic, opened.decodeToString())
                val next = temporary.music { client }
                assertNull(next.session.value)
                assertEquals(TEST_ID, next.restoreSession()?.id)
                assertEquals(11, next.session.value?.vipLevel)
                assertTrue(next.sessionSaved)
                next.logout()
                assertNull(next.session.value)
                assertFalse(Files.exists(file))
                assertNull(temporary.music { error("No request without a record") }.restoreSession())
            }
            assertEquals(6, requests.count { it == "login/status" })
        } finally {
            client.close()
        }
    }

    @Test
    fun previousPreviewRecordSurvivesOfflineAndProtocolFailuresUntilConfirmedExpiry() = runBlocking {
        Files.write(file, Crypt32Util.cryptProtectData(synthetic.encodeToByteArray(), CRYPTPROTECT_UI_FORBIDDEN))
        val original = Files.readAllBytes(file)
        val offline = temporary.music { throw IOException("offline") }
        assertFailsWith<MusicRepositoryException> { offline.restoreSession() }
        assertTrue(offline.sessionSaved)
        assertNull(offline.session.value)
        var response = """{"code":200}"""
        val client = mockClient { _, _ -> response }
        try {
            val music = temporary.music { client }
            for (invalid in listOf("""{"code":200}""", """{"code":500}""", """{"data":{"code":200,"profile":{}}}""")) {
                response = invalid
                assertFailsWith<MusicRepositoryException> { music.restoreSession() }
                assertContentEquals(original, Files.readAllBytes(file))
            }
            response = TEST_PROFILE
            assertEquals(TEST_ID, music.restoreSession()?.id)
            response = """{"data":{"code":301}}"""
            assertNull(music.restoreSession())
            assertNull(music.session.value)
            assertFalse(Files.exists(file))
        } finally {
            client.close()
        }
    }

    @Test
    fun optingOutReplacesOldRecordWithMemoryOnlyAndRejectedLoginDoesNotPersist() = runBlocking {
        val store = WindowsSessionStore(file)
        store.save(synthetic, AccountProfile(5, "之前的账号", null))
        var response = """{"code":502,"message":"sensitive upstream details"}"""
        val client = mockClient { route, _ -> if (route == "login/status") TEST_PROFILE else response }
        try {
            val music = temporary.music { client }
            music.rememberLogin = false
            val error = assertFailsWith<MusicRepositoryException> { music.loginWithCode("13800138000", "123456") }
            assertFalse(error.message.orEmpty().contains("sensitive"))
            assertTrue(Files.exists(file))
            assertNull(music.session.value)
            response = """{"code":200,"cookie":"MUSIC_U=temporary"}"""
            music.loginWithCode("13800138000", "123456")
            assertFalse(music.sessionSaved)
            assertFalse(Files.exists(file))
            assertEquals(TEST_ID, music.session.value?.id)
            assertNull(temporary.music { client }.restoreSession())
            music.logout()
            assertNull(music.session.value)
        } finally {
            client.close()
        }
    }

    @Test
    fun lateValidationCannotClearOrRepublishAnAccountAfterLoginOrLogout() = runBlocking {
        for (newLogin in listOf(false, true)) {
            val store = WindowsSessionStore(file)
            store.save(synthetic, null)
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val client = mockClient { _, _ ->
                started.complete(Unit)
                release.await()
                if (newLogin) """{"code":301}""" else TEST_PROFILE
            }
            try {
                val music = Music(store) { client }
                val validation = async { music.restoreSession() }
                withTimeout(5_000) { started.await() }
                if (newLogin) store.save("MUSIC_U=other", AccountProfile(14, "另一个账号", null))
                else music.logout()
                release.complete(Unit)
                validation.await()
                assertEquals(if (newLogin) 14L else null, music.session.value?.id)
                assertEquals(if (newLogin) "MUSIC_U=other" else null, WindowsSessionStore(file).accountCookie())
            } finally {
                release.complete(Unit)
                client.close()
            }
        }
    }

    @Test
    fun failedSaveOrDamagedRecordNeverPublishesAnUnverifiedProfile() = runBlocking {
        val blocked = temporary.newFile("unwritable").toPath().resolve("session.dpapi")
        val store = WindowsSessionStore(blocked)
        assertFailsWith<MusicRepositoryException> { store.save(synthetic, AccountProfile(1, "不能保存", null)) }
        assertNull(store.session.value)
        assertFalse(store.saved)
        Files.write(file, byteArrayOf(1, 2, 3))
        val music = temporary.music { error("Never submit a damaged record") }
        assertFailsWith<MusicRepositoryException> { music.restoreSession() }
        assertNull(music.session.value)
        music.logout()
        assertFalse(Files.exists(file))
    }

    @Test
    fun offlineRecoveryOffersRetryAndPreservesContentOnlyForTheSameAccount() = runBlocking {
        WindowsSessionStore(file).save(synthetic, null)
        var online = false
        val client = mockClient { route, _ ->
            if (route == "login/status") TEST_PROFILE else """{"code":500}"""
        }
        val music = temporary.music { if (online) client else throw IOException("offline") }
        val library = LibraryStore(temporary.root.resolve("library.json")) { error("library write failed") }
        val ui = DesktopState(this, music, library) {}
        try {
            ui.account.restore()
            waitUntilReady { !ui.account.restoring && !ui.home.loading }
            assertNotNull(ui.account.restoreError)
            assertTrue(ui.account.saved)
            val guest = listOf(Track.stored(1, "访客歌曲", "歌手"))
            ui.home.replace(HomeContent(HomeFeed(personalizedSongs = guest.map { it.song })))
            online = true
            ui.account.restore()
            waitUntilReady { !ui.account.restoring && !ui.home.loading }
            assertEquals(TEST_ID, ui.account.profile?.id)
            assertNull(ui.account.restoreError)
            assertTrue(ui.home.value.tracks.isEmpty())
            val personal = listOf(Track.stored(2, "个人推荐", "歌手"))
            ui.home.replace(HomeContent(HomeFeed(personalizedSongs = personal.map { it.song })))
            online = false
            ui.reload()
            waitUntilReady { !ui.home.loading }
            assertNotNull(ui.home.error)
            assertEquals(personal, ui.home.value.tracks)
            ui.account.signOut()
            waitUntilReady { !ui.account.signingOut && !ui.home.loading }
            assertTrue(ui.home.value.tracks.isEmpty())
            assertNull(ui.account.profile)
            assertFalse(Files.exists(file))
        } finally {
            ui.player.close()
            library.close()
            client.close()
        }
    }
}
