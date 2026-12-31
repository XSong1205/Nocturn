package dev.nocturn.app.data

import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.PlaylistEditResult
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

class PlaylistRepositoryTest {
    private class InMemorySessions : AccountSessions() {
        private val store = mutableMapOf<String, String>()
        override fun readStoredCookie(key: String): String? = store[key]
        override fun writeStoredCookie(key: String, cookie: String) { store[key] = cookie }
        override fun remove(vararg keys: String) { keys.forEach(store::remove) }
    }

    private fun fixture(
        loggedIn: Boolean = true,
        responder: (route: String, body: JsonObject) -> String = { _, _ -> """{"code":200}""" },
    ): Pair<SharedMusicRepository, MutableList<Pair<String, JsonObject>>> {
        val calls = mutableListOf<Pair<String, JsonObject>>()
        val client = LocalApiClient(HttpClient(MockEngine { request ->
            val route = request.url.encodedPath.removePrefix("/api/")
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()) as JsonObject
            calls += route to body
            respond(responder(route, body), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }), "http://127.0.0.1:1145", "nocturn-test-token-0123456789abcdef")
        val sessions = InMemorySessions()
        if (loggedIn) {
            runBlocking {
                sessions.save(
                    "MUSIC_U=token; __csrf=csrf",
                    AccountProfile(id = 7L, nickname = "Tester", avatarUrl = null, vipLevel = 1),
                )
            }
        }
        return SharedMusicRepository(sessions, { client }) to calls
    }

    @Test
    fun createPlaylistSendsTrimmedNameAndPrivacyAndReadsTheNewSummary() = runBlocking {
        val (repo, calls) = fixture { _, _ ->
            """{"code":200,"id":888,"playlist":{"id":888,"name":"夜行选集","trackCount":0,"creator":{"userId":7,"nickname":"Tester"}}}"""
        }
        val created = repo.createPlaylist("  夜行选集  ", privatePlaylist = true)
        assertEquals(888L, created?.id)
        assertEquals("夜行选集", created?.name)
        assertEquals(7L, created?.creatorId)
        val (route, body) = calls.single()
        assertEquals("playlist/create", route)
        assertEquals("夜行选集", body["name"]?.jsonPrimitive?.content)
        assertEquals("10", body["privacy"]?.jsonPrimitive?.content)
        assertEquals("NORMAL", body["type"]?.jsonPrimitive?.content)
        assertTrue(body["cookie"]?.jsonPrimitive?.content.orEmpty().contains("MUSIC_U=token"))
    }

    @Test
    fun metadataUpdatesUseDedicatedRoutesAndAllowExplicitClearing() = runBlocking {
        val (repo, calls) = fixture()
        repo.updatePlaylistName(5L, "  新名字  ")
        repo.updatePlaylistDescription(5L, "")
        repo.updatePlaylistTags(5L, listOf("华语", "夜晚"))
        assertEquals(listOf("playlist/name/update", "playlist/desc/update", "playlist/tags/update"), calls.map { it.first })
        assertEquals("新名字", calls[0].second["name"]?.jsonPrimitive?.content)
        assertEquals("", calls[1].second["desc"]?.jsonPrimitive?.content)
        assertEquals("华语;夜晚", calls[2].second["tags"]?.jsonPrimitive?.content)
        calls.forEach { (_, body) -> assertEquals("5", body["id"]?.jsonPrimitive?.content) }
    }

    @Test
    fun deleteAndMetadataMutationsRequireALoggedInAccount() = runBlocking {
        val (repo, calls) = fixture(loggedIn = false)
        for (action in listOf<suspend () -> Unit>(
            { repo.createPlaylist("测试") },
            { repo.updatePlaylistName(1L, "测试") },
            { repo.deletePlaylist(1L) },
            { repo.removeFromPlaylist(1L, listOf(2L)) },
            { repo.reorderPlaylistSongs(1L, listOf(2L)) },
        )) {
            try {
                action()
                throw AssertionError("Expected login failure")
            } catch (error: MusicRepositoryException) {
                assertEquals("登录后才能使用此功能。", error.message)
            }
        }
        assertTrue(calls.isEmpty())
    }

    @Test
    fun removeFromPlaylistPreservesBusinessCodesAndChunksLargeBatches() = runBlocking {
        val (deniedRepo, deniedCalls) = fixture { _, _ -> """{"code":512,"msg":"hidden"}""" }
        val denied = deniedRepo.removeFromPlaylist(9L, listOf(11L, 12L))
        assertFalse(denied.success)
        assertEquals(512, denied.code)
        val (route, body) = deniedCalls.single()
        assertEquals("playlist/tracks", route)
        assertEquals("del", body["op"]?.jsonPrimitive?.content)
        assertEquals("11,12", body["tracks"]?.jsonPrimitive?.content)

        val (repo, calls) = fixture()
        val result = repo.removeFromPlaylist(9L, (1L..201L).toList())
        assertTrue(result.success)
        assertEquals(2, calls.size)
        assertEquals(200, calls[0].second["tracks"]?.jsonPrimitive?.content?.split(',')?.size)
        assertEquals(1, calls[1].second["tracks"]?.jsonPrimitive?.content?.split(',')?.size)
    }

    @Test
    fun reorderSendsTheCompleteOrderAndPreservesBusinessCodes() = runBlocking {
        val (repo, calls) = fixture { _, _ -> """{"code":502}""" }
        val result = repo.reorderPlaylistSongs(42L, listOf(3L, 1L, 2L))
        assertEquals(PlaylistEditResult(success = false, code = 502), result)
        val (route, body) = calls.single()
        assertEquals("song/order/update", route)
        assertEquals("42", body["pid"]?.jsonPrimitive?.content)
        assertEquals("3,1,2", body["ids"]?.jsonPrimitive?.content)
        assertTrue(body["cookie"]?.jsonPrimitive?.content.orEmpty().contains("MUSIC_U=token"))
    }

    @Test
    fun playlistTrackIdsReadsTheCompleteTrackIdList() = runBlocking {
        val (repo, _) = fixture { _, _ ->
            """{"code":200,"playlist":{"id":42,"name":"歌单","trackIds":[{"id":11},{"id":12},{"id":13}]}}"""
        }
        assertEquals(listOf(11L, 12L, 13L), repo.playlistTrackIds(42L))
    }

    @Test
    fun deletePlaylistUsesTheAccountEndpoint() = runBlocking {
        val (repo, calls) = fixture()
        assertTrue(repo.deletePlaylist(77L))
        val (route, body) = calls.single()
        assertEquals("playlist/delete", route)
        assertEquals("77", body["id"]?.jsonPrimitive?.content)
    }
}
