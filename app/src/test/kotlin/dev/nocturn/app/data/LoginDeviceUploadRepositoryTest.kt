package dev.nocturn.app.data

import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.localapi.client.LocalApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginDeviceUploadRepositoryTest {
    private class InMemorySessions : AccountSessions() {
        private val store = mutableMapOf<String, String>()
        override fun readStoredCookie(key: String): String? = store[key]
        override fun writeStoredCookie(key: String, cookie: String) { store[key] = cookie }
        override fun remove(vararg keys: String) { keys.forEach(store::remove) }
    }

    private fun fixture(
        loggedIn: Boolean = true,
        status: Int = 200,
        response: String = """{"code":200}""",
    ): Pair<SharedMusicRepository, MutableList<Pair<String, JsonObject>>> {
        val calls = mutableListOf<Pair<String, JsonObject>>()
        val client = LocalApiClient(HttpClient(MockEngine { request ->
            val route = request.url.encodedPath.removePrefix("/api/")
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            calls += route to body
            respond(response, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
        }), "http://127.0.0.1:1145", "nocturn-test-token-0123456789abcdef")
        val sessions = InMemorySessions()
        if (loggedIn) {
            runBlocking {
                sessions.save("MUSIC_U=token; __csrf=csrf", AccountProfile(id = 7L, nickname = "Tester", avatarUrl = null, vipLevel = 1))
            }
        }
        return SharedMusicRepository(sessions, { client }) to calls
    }

    @Test
    fun uploadsTrimmedNameWithAccountCookieOnly() = runBlocking {
        val (repo, calls) = fixture()
        val applied = repo.uploadLoginDeviceName("  REDMI K90 · Nocturn  ")
        assertEquals("REDMI K90 · Nocturn", applied)
        assertEquals(1, calls.size)
        val (route, body) = calls.single()
        assertEquals("deviceinfo/center/upload", route)
        assertEquals(setOf("deviceName", "cookie"), body.keys)
        assertEquals("REDMI K90 · Nocturn", body["deviceName"]?.jsonPrimitive?.content)
        assertTrue(body["cookie"]?.jsonPrimitive?.content.orEmpty().contains("MUSIC_U=token"))
    }

    @Test
    fun requiresLoginBeforeCallingNetwork() = runBlocking {
        val (repo, calls) = fixture(loggedIn = false)
        try {
            repo.uploadLoginDeviceName("REDMI K90 · Nocturn")
            throw AssertionError("Expected MusicRepositoryException")
        } catch (error: MusicRepositoryException) {
            assertEquals("登录后才能使用此功能。", error.message)
        }
        assertTrue(calls.isEmpty())
    }

    @Test
    fun businessFailuresAreMappedWithoutRetryOrLeakingUpstreamText() = runBlocking {
        // server.mjs returns HTTP 200 with the upstream business JSON body for codes < 500.
        val (badNameRepo, badNameCalls) = fixture(status = 200, response = """{"code":400,"msg":"internal secret detail"}""")
        try {
            badNameRepo.uploadLoginDeviceName("BAD")
            throw AssertionError("Expected failure for code 400")
        } catch (error: MusicRepositoryException) {
            assertEquals("设备名称不符合要求，请缩短或更换文案。", error.message)
        }
        assertEquals(1, badNameCalls.size)

        val (rateLimitRepo, rateLimitCalls) = fixture(status = 200, response = """{"code":509}""")
        try {
            rateLimitRepo.uploadLoginDeviceName("REDMI K90 · Nocturn")
            throw AssertionError("Expected failure for code 509")
        } catch (error: MusicRepositoryException) {
            assertEquals("操作太频繁，请稍后再试。", error.message)
        }
        assertEquals(1, rateLimitCalls.size)

        val (expiredRepo, _) = fixture(status = 200, response = """{"code":301}""")
        try {
            expiredRepo.uploadLoginDeviceName("REDMI K90 · Nocturn")
            throw AssertionError("Expected failure for code 301")
        } catch (error: MusicRepositoryException) {
            assertEquals("登录状态已失效，请重新登录。", error.message)
        }
    }

    @Test
    fun invalidLocalInputFailsBeforeSendingAnyRequest() = runBlocking {
        val (repo, calls) = fixture()
        try {
            repo.uploadLoginDeviceName("   ")
            throw AssertionError("Expected IllegalArgumentException to be mapped")
        } catch (error: MusicRepositoryException) {
            assertFalse(error.message.orEmpty().isBlank())
        }
        assertTrue(calls.isEmpty())
    }
}
