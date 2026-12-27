package dev.nocturn.localapi.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalApiClientTest {
    @Test
    fun healthDoesNotTransmitTheAccessToken() = runTest {
        withClient({ request ->
            assertEquals("http://127.0.0.1:1145/health", request.url.toString())
            assertEquals(HttpMethod.Get, request.method)
            assertNull(request.headers[HttpHeaders.Authorization])
            respondJson("""{"app":"Nocturn LocalAPI","version":"0.1.0","status":"ready"}""")
        }) { client ->
            assertEquals(LocalApiHealth("Nocturn LocalAPI", "0.1.0", "ready"), client.health())
        }
    }

    @Test
    fun searchUsesAnAuthenticatedJsonPostWithAnAccountCookie() = runTest {
        withClient({ request ->
            assertEquals("/api/search", request.url.encodedPath)
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("Bearer $TOKEN", request.headers[HttpHeaders.Authorization])
            assertTrue(request.body.contentType.toString().startsWith("application/json"))
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            assertEquals("夜曲", body["keywords"]?.jsonPrimitive?.content)
            assertEquals("30", body["limit"]?.jsonPrimitive?.content)
            assertEquals("account-session", body["cookie"]?.jsonPrimitive?.content)
            assertFalse(request.url.toString().contains("account-session"))
            respondJson("""{"code":200,"result":{"songs":[]}}""")
        }) { client ->
            assertEquals("200", client.searchSongs("夜曲", cookie = "account-session")["code"]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun accountPlaylistRecommendationsAlwaysCarryTheCookie() = runTest {
        withClient({ request ->
            assertEquals("/api/recommend/resource", request.url.encodedPath)
            assertEquals(HttpMethod.Post, request.method)
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            assertEquals("account-session", body["cookie"]?.jsonPrimitive?.content)
            assertFalse(request.url.toString().contains("account-session"))
            respondJson("""{"code":200,"recommend":[]}""")
        }) { client ->
            client.recommendPlaylists("account-session")
        }
    }

    @Test
    fun personalizedNewSongsKeepTheOptionalAccountCookieInTheBody() = runTest {
        withClient({ request ->
            assertEquals("/api/personalized/newsong", request.url.encodedPath)
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            assertEquals("12", body["limit"]?.jsonPrimitive?.content)
            assertEquals("account-session", body["cookie"]?.jsonPrimitive?.content)
            assertFalse(request.url.toString().contains("account-session"))
            respondJson("""{"code":200,"result":[]}""")
        }) { client ->
            client.personalizedNewSongs(limit = 12, cookie = "account-session")
        }
    }

    @Test
    fun songUrlUsesTheSingleIdContract() = runTest {
        withClient({ request ->
            assertEquals("/api/song/url/v1", request.url.encodedPath)
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            assertEquals("123456", body["id"]?.jsonPrimitive?.content)
            assertEquals("lossless", body["level"]?.jsonPrimitive?.content)
            respondJson("""{"code":200,"data":[]}""")
        }) { client -> client.songUrl(123456, AudioQuality.Lossless) }
    }

    @Test
    fun songUrlSupportsVividDolbyAndImmerseParameters() = runTest {
        withClient({ request ->
            assertEquals("/api/song/url/v1", request.url.encodedPath)
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            assertEquals("789", body["id"]?.jsonPrimitive?.content)
            assertEquals("vivid", body["level"]?.jsonPrimitive?.content)
            respondJson("""{"code":200,"data":[]}""")
        }) { client -> client.songUrl(789, AudioQuality.Vivid) }

        withClient({ request ->
            assertEquals("/api/song/url/v1", request.url.encodedPath)
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            assertEquals("789", body["id"]?.jsonPrimitive?.content)
            assertEquals("sky", body["level"]?.jsonPrimitive?.content)
            assertEquals("c512", body["immerseType"]?.jsonPrimitive?.content)
            assertEquals("true", body["unblock"]?.jsonPrimitive?.content)
            respondJson("""{"code":200,"data":[]}""")
        }) { client ->
            client.songUrl(789, AudioQuality.Sky, immerseType = ImmerseType.C512, unblock = true)
        }

        withClient({ request ->
            assertEquals("/api/song/url/v1", request.url.encodedPath)
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            assertEquals("dolby", body["level"]?.jsonPrimitive?.content)
            assertEquals("MUSIC_U=session; os=pc", body["cookie"]?.jsonPrimitive?.content)
            respondJson("""{"code":200,"data":[]}""")
        }) { client ->
            client.songUrl(789, AudioQuality.Dolby, cookie = "MUSIC_U=session")
        }
    }

    @Test
    fun qrPendingStatusIsPreservedForTheAccountLayer() = runTest {
        withClient({ request ->
            assertEquals("/api/login/qr/check", request.url.encodedPath)
            respondJson("""{"code":801,"message":"Waiting for scan"}""")
        }) { client ->
            assertEquals("801", client.loginQrCheck("valid-key")["code"]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun failuresAreTypedAndDoNotCopySensitiveServerText() = runTest {
        withClient({
            respondJson(
                """{"error":{"code":"UNAUTHORIZED","message":"$TOKEN cookie=secret"}}""",
                HttpStatusCode.Unauthorized,
            )
        }) { client ->
            val error = assertFailsWith<LocalApiException> { client.loginQrKey() }
            assertEquals(401, error.status)
            assertEquals("UNAUTHORIZED", error.code)
            assertFalse(error.toString().contains(TOKEN))
            assertFalse(error.toString().contains("cookie=secret"))
        }
    }

    @Test
    fun malformedResponsesDoNotLeakTheirContents() = runTest {
        withClient({ respondJson("not-json cookie=secret $TOKEN") }) { client ->
            val error = assertFailsWith<LocalApiException> { client.loginQrKey() }
            assertEquals("INVALID_RESPONSE", error.code)
            assertFalse(error.toString().contains(TOKEN))
            assertNull(error.cause)
        }
    }

    @Test
    fun unexpectedHealthServicesAreRejected() = runTest {
        withClient({ respondJson("""{"app":"Other service","version":"0.1.0","status":"ready"}""") }) { client ->
            assertEquals("INVALID_RESPONSE", assertFailsWith<LocalApiException> { client.health() }.code)
        }
    }

    @Test
    fun redirectsAreNotFollowedEvenWhenTheSuppliedClientEnablesThem() = runTest {
        var calls = 0
        withClient({
            calls++
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://example.org/collect"))
        }) { client ->
            assertEquals(302, assertFailsWith<LocalApiException> { client.loginQrKey() }.status)
            assertEquals(1, calls)
        }
    }

    @Test
    fun invalidUrlsAndHeaderInjectionTokensAreRejected() {
        val source = HttpClient(MockEngine { respondJson("{}") })
        try {
            listOf(
                "https://127.0.0.1:1145", "http://example.org:1145", "http://localhost:1145",
                "http://127.0.0.1:0", "http://127.0.0.1:65536", "http://127.0.0.1:1145/api",
                "http://127.0.0.1:1145?redirect=https://example.org", "http://user:pass@127.0.0.1:1145",
                "http://[::1]:1145",
            ).forEach { url ->
                assertFailsWith<IllegalArgumentException> { LocalApiClient(source, url, TOKEN) }
            }
            assertFailsWith<IllegalArgumentException> { LocalApiClient(source, BASE_URL, "$TOKEN\r\nOther: value") }
            assertFailsWith<IllegalArgumentException> { LocalApiClient(source, BASE_URL, "too-short") }
            assertFailsWith<IllegalArgumentException> { LocalApiClient(source, BASE_URL, TOKEN + ".") }
            assertFailsWith<IllegalArgumentException> { LocalApiClient(source, BASE_URL, "a".repeat(257)) }
        } finally {
            source.close()
        }
    }

    @Test
    fun invalidConvenienceArgumentsDoNotReachTheServer() = runTest {
        withClient({ error("No request should have been sent.") }) { client ->
            assertFailsWith<IllegalArgumentException> { client.searchSongs(" ") }
            assertFailsWith<IllegalArgumentException> { client.searchSongs("valid", offset = -1) }
            assertFailsWith<IllegalArgumentException> { client.searchSongs("valid", limit = 201) }
            assertFailsWith<IllegalArgumentException> { client.songUrl(0) }
            assertFailsWith<IllegalArgumentException> { client.songDetail(emptyList()) }
            assertFailsWith<IllegalArgumentException> { client.lyrics(-1) }
            assertFailsWith<IllegalArgumentException> { client.loginQrCheck("") }
            assertFailsWith<IllegalArgumentException> { client.recommendPlaylists("") }
        }
    }

    @Test
    fun cancellationIsNotWrappedAsATransportError() = runTest {
        withClient({ throw CancellationException("Cancelled by caller") }) { client ->
            assertFailsWith<CancellationException> { client.loginQrKey() }
        }
    }

    @Test
    fun freeListenOperationsDispatchToExpectedEndpoints() = runTest {
        withClient({ request ->
            when (request.url.encodedPath) {
                "/api/ad/listening/rights" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    respondJson("""{"code":200,"data":{"rightsRemainingTime":1800000}}""")
                }
                "/api/ad/listening/rights/gain" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
                    assertEquals("test-req-id", body["reqUid"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"data":{"gainFlag":true,"showContent":"领取成功"}}""")
                }
                "/api/ad/get" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    respondJson("""{"code":200,"extra":{"reqId":"test-req-id"}}""")
                }
                "/api/register/checktoken/v3" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
                    assertEquals("true", body["refresh"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"token":"yidun-token"}""")
                }
                else -> error("Unexpected url: ${request.url.encodedPath}")
            }
        }) { client ->
            val rights = client.adListeningRights(cookie = "cookie")
            assertEquals("1800000", (rights["data"] as JsonObject)["rightsRemainingTime"]?.jsonPrimitive?.content)

            val ad = client.adGet()
            assertEquals("200", ad["code"]?.jsonPrimitive?.content)

            val checkToken = client.registerCheckToken(refresh = true)
            assertEquals("yidun-token", checkToken["token"]?.jsonPrimitive?.content)

            val gain = client.adListeningRightsGain(reqUid = "test-req-id")
            assertEquals("true", (gain["data"] as JsonObject)["gainFlag"]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun playbackReportingOperationsSerializeParametersProperly() = runTest {
        withClient({ request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("Bearer $TOKEN", request.headers[HttpHeaders.Authorization])
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            when (request.url.encodedPath) {
                "/api/scrobble/v1" -> {
                    assertEquals("347230", body["id"]?.jsonPrimitive?.content)
                    assertEquals("120", body["time"]?.jsonPrimitive?.content)
                    assertEquals("240", body["total"]?.jsonPrimitive?.content)
                    assertEquals("12345", body["sourceid"]?.jsonPrimitive?.content)
                    assertEquals("list", body["source"]?.jsonPrimitive?.content)
                    assertEquals("夜曲", body["name"]?.jsonPrimitive?.content)
                    assertEquals("周杰伦", body["artist"]?.jsonPrimitive?.content)
                    assertEquals("lossless", body["level"]?.jsonPrimitive?.content)
                    assertEquals("false", body["vip"]?.jsonPrimitive?.content)
                    assertEquals("1", body["fee"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"data":"scrobble_v1 上报成功"}""")
                }
                "/api/scrobble" -> {
                    assertEquals("347230", body["id"]?.jsonPrimitive?.content)
                    assertEquals("12345", body["sourceid"]?.jsonPrimitive?.content)
                    assertEquals("120", body["time"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"data":"success"}""")
                }
                "/api/play/start" -> {
                    assertEquals("347230", body["id"]?.jsonPrimitive?.content)
                    assertEquals("12345", body["sourceid"]?.jsonPrimitive?.content)
                    assertEquals("song", body["type"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"data":{"code":200}}""")
                }
                "/api/relay/play/state/submit" -> {
                    assertEquals("347230", body["id"]?.jsonPrimitive?.content)
                    assertEquals("ABC123XYZ456", body["sessionId"]?.jsonPrimitive?.content)
                    assertEquals("30", body["progress"]?.jsonPrimitive?.content)
                    assertEquals("list_loop", body["playMode"]?.jsonPrimitive?.content)
                    assertEquals("song", body["type"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"data":"ok"}""")
                }
                "/api/top/song" -> {
                    assertEquals("7", body["type"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"data":[]}""")
                }
                "/api/qq/search" -> {
                    assertEquals("Song Artist", body["keywords"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"songs":[]}""")
                }
                "/api/qq/lyric/qrc" -> {
                    assertEquals("001abcDEF123", body["songmid"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"qrc":false,"lyric":"","trans":"","roma":""}""")
                }
                else -> error("Unexpected url: ${request.url.encodedPath}")
            }
        }) { client ->
            val v1Result = client.scrobbleV1(
                id = 347230L,
                time = 120,
                total = 240,
                sourceId = 12345L,
                name = "夜曲",
                artist = "周杰伦",
                level = AudioQuality.Lossless,
                vip = false,
                fee = 1,
            )
            assertEquals("200", v1Result["code"]?.jsonPrimitive?.content)

            val scrobbleResult = client.scrobble(id = 347230L, sourceId = 12345L, time = 120)
            assertEquals("200", scrobbleResult["code"]?.jsonPrimitive?.content)

            val playStartResult = client.playStart(id = 347230L, sourceId = 12345L)
            assertEquals("200", playStartResult["code"]?.jsonPrimitive?.content)

            val relayResult = client.relayPlayStateSubmit(
                id = 347230L,
                sessionId = "ABC123XYZ456",
                progress = 30,
                playMode = "list_loop",
            )
            assertEquals("200", relayResult["code"]?.jsonPrimitive?.content)

            val topSongResult = client.topSong(type = 7)
            assertEquals("200", topSongResult["code"]?.jsonPrimitive?.content)

            val qqSearchResult = client.qqSearch("Song Artist")
            assertEquals("200", qqSearchResult["code"]?.jsonPrimitive?.content)

            val qqLyricResult = client.qqLyricQrc("001abcDEF123")
            assertEquals("200", qqLyricResult["code"]?.jsonPrimitive?.content)
            kotlin.test.assertFailsWith<IllegalArgumentException> { client.qqLyricQrc("a/b") }
            kotlin.test.assertFailsWith<IllegalArgumentException> { client.qqSearch("") }
        }
    }

    @Test
    fun verificationCodeOperationsDispatchToV1ByDefault() = runTest {
        withClient({ request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("Bearer $TOKEN", request.headers[HttpHeaders.Authorization])
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            when (request.url.encodedPath) {
                "/api/captcha/sent/v1" -> {
                    assertEquals("13800138000", body["phone"]?.jsonPrimitive?.content)
                    assertEquals("86", body["ctcode"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"data":true}""")
                }
                "/api/captcha/sent" -> {
                    assertEquals("13800138000", body["phone"]?.jsonPrimitive?.content)
                    assertEquals("86", body["ctcode"]?.jsonPrimitive?.content)
                    respondJson("""{"code":200,"data":true}""")
                }
                else -> error("Unexpected url: ${request.url.encodedPath}")
            }
        }) { client ->
            val v1Result = client.sendVerificationCode("13800138000", "86")
            assertEquals("200", v1Result["code"]?.jsonPrimitive?.content)

            val legacyResult = client.sendVerificationCodeLegacy("13800138000", "86")
            assertEquals("200", legacyResult["code"]?.jsonPrimitive?.content)
        }
    }

    private suspend fun withClient(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
        block: suspend (LocalApiClient) -> Unit,
    ) {
        val source = HttpClient(MockEngine(handler)) {
            expectSuccess = true
            followRedirects = true
        }
        val client = LocalApiClient(source, BASE_URL, TOKEN)
        try {
            block(client)
        } finally {
            client.close()
        }
    }

    private fun MockRequestHandleScope.respondJson(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): HttpResponseData = respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private companion object {
        const val BASE_URL = "http://127.0.0.1:1145"
        const val TOKEN = "nocturn-test-token-0123456789abcdef"
    }
}
