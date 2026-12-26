package dev.nocturn.desktop

import dev.nocturn.localapi.client.LocalApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.rules.TemporaryFolder

internal fun TemporaryFolder.music(start: suspend () -> LocalApiClient) =
    Music(WindowsSessionStore(root.toPath().resolve("session.dpapi")), start = start)

internal fun mockClient(handler: suspend (String, JsonObject) -> String): LocalApiClient =
    LocalApiClient(HttpClient(MockEngine { request ->
        val route = request.url.encodedPath.removePrefix("/api/")
        val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
        respond(handler(route, body), headers = headersOf(HttpHeaders.ContentType, "application/json"))
    }), "http://127.0.0.1:1145", "nocturn-fixture-0123456789abcdef")

internal suspend fun waitUntilReady(condition: () -> Boolean) {
    withTimeout(10_000) { while (!condition()) delay(10) }
}

internal const val TEST_PROFILE = """{"data":{"code":200,"profile":{"userId":"9007199254740993","nickname":"夜航","vipType":11}}}"""
internal const val TEST_ID = 9_007_199_254_740_993L
