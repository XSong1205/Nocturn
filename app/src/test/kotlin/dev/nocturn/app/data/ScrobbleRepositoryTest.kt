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

    private class Harness(
        handler: (String, JsonObject) -> Pair<Int, String>,
    ) {
        val calls = mutableListOf<Pair<String, JsonObject>>()
        var nowMs = 1_000_000L
        val sessions = InMemorySessions()
        val repository: SharedMusicRepository

        init {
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
            runBlocking {
                sessions.save("MUSIC_U=token; __csrf=csrf", AccountProfile(id = 7L, nickname = "Tester", avatarUrl = null, vipLevel = 1))
            }
            repository = SharedMusicRepository(
                sessionStore = sessions,
                api = { client },
                scrobbleClock = { nowMs },
            )
        }
    }

    private val draft = ScrobbleDraft(
        songId = 347230L,
        totalSeconds = 240,
        sourceId = 12345L,
        source = "list",
        songName = "夜曲",
        artistName = "周杰伦",
        fee = 2, // Non-standard fee flag is omitted instead of failing local validation.
        level = AudioQuality.Lossless,
        deviceName = "REDMI K90 · Nocturn",
    )

    @Test
    fun ncblSuccessCarriesNamedDeviceEndReasonAndDocumentedSourceParams() = runBlocking {
        val harness = Harness { route, _ ->
            assertEquals("scrobble/v1", route)
            200 to """{"code":200,"data":"scrobble_v1 上报成功","details":{"plv":{"fileName":"a","payloadSize":10},"pld":{"fileName":"b","payloadSize":10}}}"""
        }
        val ok = harness.repository.finishScrobble("round-1", draft, 120_400L, ScrobbleEnd.Completed)
        assertTrue(ok)
        assertEquals(listOf("scrobble/v1"), harness.calls.map { it.first })
        val body = harness.calls.single().second
        assertEquals("347230", body["id"]?.jsonPrimitive?.content)
        assertEquals("12345", body["sourceid"]?.jsonPrimitive?.content)
        assertEquals("list", body["source"]?.jsonPrimitive?.content)
        assertEquals("120", body["time"]?.jsonPrimitive?.content)
        assertEquals("240", body["total"]?.jsonPrimitive?.content)
        assertEquals("playend", body["end"]?.jsonPrimitive?.content)
        assertEquals("REDMI K90 · Nocturn", body["deviceName"]?.jsonPrimitive?.content)
        assertEquals("999", body["bitrate"]?.jsonPrimitive?.content)
        assertEquals("lossless", body["level"]?.jsonPrimitive?.content)
        assertFalse("fee" in body)
    }

    @Test
    fun interruptedRoundIsQueuedOnceAndRetriedUntilAccepted() = runBlocking {
        var reject = true
        val harness = Harness { _, _ ->
            if (reject) 200 to """{"code":502,"msg":"PLV upload failed"}"""
            else 200 to """{"code":200,"data":"scrobble_v1 上报成功"}"""
        }
        assertFalse(harness.repository.finishScrobble("round-retry", draft, 60_200L, ScrobbleEnd.Interrupted))
        assertEquals(listOf("scrobble/v1"), harness.calls.map { it.first })
        assertEquals("interrupt", harness.calls.single().second["end"]?.jsonPrimitive?.content)
        assertEquals(0, harness.repository.retryPendingScrobbles(force = false))

        reject = false
        assertEquals(1, harness.repository.retryPendingScrobbles(force = true))
        assertEquals(0, harness.repository.retryPendingScrobbles(force = true))
        assertEquals(listOf("scrobble/v1", "scrobble/v1"), harness.calls.map { it.first })
    }

    @Test
    fun offlineFailuresBackOffAndRecoverWithoutLegacyFallback() = runBlocking {
        var online = false
        val harness = Harness { _, _ ->
            if (online) 200 to """{"code":200,"data":"scrobble_v1 上报成功"}"""
            else 502 to """{"error":{"code":"UPSTREAM_FAILURE","message":"failed"}}"""
        }
        assertFalse(harness.repository.finishScrobble("round-offline", draft, 30_000L, ScrobbleEnd.Interrupted))
        assertEquals(listOf("scrobble/v1"), harness.calls.map { it.first })
        assertEquals(0, harness.repository.retryPendingScrobbles(force = false))
        assertEquals(1, harness.calls.size)

        online = true
        harness.nowMs += 15_000L
        assertEquals(1, harness.repository.retryPendingScrobbles(force = false))
        assertEquals(listOf("scrobble/v1", "scrobble/v1"), harness.calls.map { it.first })
        assertEquals(0, harness.repository.retryPendingScrobbles(force = true))
    }

    @Test
    fun partialPlvAcceptanceMakesTheRetryUploadOnlyTheMissingPld() = runBlocking {
        var firstAttempt = true
        val harness = Harness { _, _ ->
            if (firstAttempt) {
                firstAttempt = false
                200 to """{"code":250,"msg":"PLV succeeded but PLD failed","plvAccepted":true}"""
            } else {
                200 to """{"code":200,"data":"scrobble_v1 上报成功","plvAccepted":true}"""
            }
        }
        assertFalse(harness.repository.finishScrobble("round-partial", draft, 45_000L, ScrobbleEnd.Interrupted))
        assertFalse("plv_accepted" in harness.calls.single().second)
        harness.nowMs += 15_000L
        assertEquals(1, harness.repository.retryPendingScrobbles(force = false))
        assertEquals(listOf("scrobble/v1", "scrobble/v1"), harness.calls.map { it.first })
        assertEquals("true", harness.calls[1].second["plv_accepted"]?.jsonPrimitive?.content)
    }

    @Test
    fun missingAuthorizationStaysInTheAccountOutboxInsteadOfFallingBack() = runBlocking {
        val harness = Harness { _, _ ->
            200 to """{"code":401,"msg":"Missing MUSIC_U authorization."}"""
        }
        assertFalse(harness.repository.finishScrobble("round-auth", draft, 30_000L, ScrobbleEnd.Interrupted))
        assertEquals(listOf("scrobble/v1"), harness.calls.map { it.first })
        assertEquals(0, harness.repository.retryPendingScrobbles(force = true))
        assertEquals(listOf("scrobble/v1", "scrobble/v1"), harness.calls.map { it.first })
    }

    @Test
    fun roundsShorterThanHalfASecondAreNotQueuedOrUploaded() = runBlocking {
        val harness = Harness { _, _ -> error("A sub-threshold round must not be sent.") }
        assertFalse(harness.repository.finishScrobble("round-short", draft, 499L, ScrobbleEnd.Interrupted))
        assertTrue(harness.calls.isEmpty())
        assertEquals(0, harness.repository.retryPendingScrobbles(force = true))
    }
}
