package dev.nocturn.app.data

import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.localapi.client.AudioQuality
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

class ScrobbleRepositoryTest {
    private class InMemorySessions : AccountSessions() {
        private val store = mutableMapOf<String, String>()
        override fun readStoredCookie(key: String): String? = store[key]
        override fun writeStoredCookie(key: String, cookie: String) { store[key] = cookie }
        override fun remove(vararg keys: String) { keys.forEach(store::remove) }
    }

    private fun fixture(
        cookie: String = "MUSIC_U=token; __csrf=csrf",
        handler: (String, JsonObject) -> Pair<Int, String>,
    ): Pair<SharedMusicRepository, List<Pair<String, JsonObject>>> {
        val calls = mutableListOf<Pair<String, JsonObject>>()
        val client = LocalApiClient(HttpClient(MockEngine { request ->
            val route = request.url.encodedPath.removePrefix("/api/")
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            calls += route to body
            val (status, text) = handler(route, body)
            respond(
                text,
                HttpStatusCode.fromValue(status),
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }), "http://127.0.0.1:1145", "nocturn-test-token-0123456789abcdef")
        val sessions = InMemorySessions()
        runBlocking { sessions.save(cookie, AccountProfile(id = 7L, nickname = "Tester", avatarUrl = null, vipLevel = 1)) }
        return SharedMusicRepository(sessions, { client }) to calls
    }

    @Test
    fun ncblSuccessUsesDocumentedSourceParamsAndSkipsFallback() = runBlocking {
        val (repo, calls) = fixture { route, _ ->
            assertEquals("scrobble/v1", route)
            200 to """{"code":200,"data":"scrobble_v1 上报成功","details":{"plv":{"fileName":"a","payloadSize":10},"pld":{"fileName":"b","payloadSize":10}}}"""
        }
        val ok = repo.scrobble(
            songId = 347230L,
            timeSeconds = 120,
            totalSeconds = 240,
            sourceId = 12345L,
            source = "list",
            songName = "夜曲",
            artistName = "周杰伦",
            fee = 2, // Non-standard fee flag is omitted instead of failing local 400 validation.
            level = AudioQuality.Lossless,
        )
        assertTrue(ok)
        assertEquals(1, calls.size)
        val body = calls.single().second
        assertEquals("12345", body["sourceid"]?.jsonPrimitive?.content)
        assertEquals("list", body["source"]?.jsonPrimitive?.content)
        assertEquals("120", body["time"]?.jsonPrimitive?.content)
        assertEquals("240", body["total"]?.jsonPrimitive?.content)
        assertFalse("fee" in body)
    }

    @Test
    fun ncbLFailureFallsBackToDesktopScrobbleAndChecksInnerCodes() = runBlocking {
        val (repo, calls) = fixture { route, _ ->
            if (route == "scrobble/v1") {
                200 to """{"code":502,"msg":"PLV succeeded but PLD failed"}"""
            } else {
                assertEquals("scrobble", route)
                200 to """{"code":200,"data":"success","details":{"startplay":{"code":200},"play":{"code":200}}}"""
            }
        }
        assertTrue(repo.scrobble(347230L, 120, 240, 12345L, "list", null, null, null, null))
        assertEquals(listOf("scrobble/v1", "scrobble"), calls.map { it.first })
        assertEquals("12345", calls[1].second["sourceid"]?.jsonPrimitive?.content)

        // Fallback outer 200 with inner play failure must NOT be reported as success.
        val (badRepo, _) = fixture { route, _ ->
            if (route == "scrobble/v1") 200 to """{"code":250,"msg":"rate limited"}"""
            else 200 to """{"code":200,"data":"success","details":{"startplay":{"code":200},"play":{"code":250}}}"""
        }
        assertFalse(badRepo.scrobble(347230L, 120, 240, 12345L, "list", null, null, null, null))
    }

    @Test
    fun missingAuthorizationDoesNotTriggerFallbackOrFalseSuccess() = runBlocking {
        val (repo, calls) = fixture { route, _ ->
            assertEquals("scrobble/v1", route)
            200 to """{"code":401,"msg":"Missing MUSIC_U authorization."}"""
        }
        assertFalse(repo.scrobble(347230L, 120, null, null, "song", null, null, null, null))
        assertEquals(listOf("scrobble/v1"), calls.map { it.first })
    }

    @Test
    fun transportFailuresAndMalformedResponsesReturnFalseInsteadOfThrowing() = runBlocking {
        val (transportFail, calls) = fixture { _, _ -> 502 to """{"error":{"code":"UPSTREAM_FAILURE","message":"failed"}}""" }
        assertFalse(transportFail.scrobble(347230L, 120, null, null, "list", null, null, null, null))
        assertEquals(listOf("scrobble/v1", "scrobble"), calls.map { it.first })

        for (malformed in listOf("""{}""", """{"code":"bad"}""", """{"code":200,"details":"broken"}""")) {
            val (repo, _) = fixture { route, _ ->
                if (route == "scrobble/v1") 200 to """{"code":502}""" else 200 to malformed
            }
            assertFalse(repo.scrobble(347230L, 120, null, null, "list", null, null, null, null))
        }
    }
}
