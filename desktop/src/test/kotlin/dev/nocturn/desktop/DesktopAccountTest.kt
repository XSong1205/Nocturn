package dev.nocturn.desktop

import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.ui.state.SearchTab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class DesktopAccountTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun playlistUsesOneSnapshotAndAppendsInOrderWithoutUndoingQueueEdits() = runBlocking {
        val detailRequests = AtomicInteger()
        val batches = CopyOnWriteArrayList<Int>()
        val subscriptions = CopyOnWriteArrayList<String>()
        val loading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val client = mockClient { route, body ->
            when (route) {
                "playlist/detail" -> {
                    detailRequests.incrementAndGet()
                    val ids = (1..405).joinToString { """{"id":"$it"}""" }
                    """{"code":200,"playlist":{"id":"111","name":"夜航","userId":"5","trackIds":[$ids]}}"""
                }
                "song/detail" -> {
                    val ids = body.getValue("ids").jsonPrimitive.content.split(",").map { it.toInt() }
                    batches.add(ids.size)
                    if (ids.first() == 201) {
                        loading.complete(Unit)
                        release.await()
                    }
                    val rows = ids.reversed().filterNot { it == 2 || it == 213 }
                        .joinToString { """{"id":"$it","name":"曲目 $it","dt":180000}""" }
                    """{"code":200,"songs":[$rows]}"""
                }
                "playlist/subscribe" -> {
                    assertEquals("111", body.getValue("id").jsonPrimitive.content)
                    subscriptions.add(body.getValue("t").jsonPrimitive.content)
                    """{"code":200}"""
                }
                "user/playlist" -> """{"code":200,"playlist":[]}"""
                else -> """{"code":500}"""
            }
        }
        val library = LibraryStore(temporary.root.resolve("library.json")) { error("store failure") }
        val store = WindowsSessionStore(temporary.root.resolve("session.dpapi").toPath())
        store.rememberLogin = false
        store.save("fixture", AccountProfile(TEST_ID, "夜航电台", null))
        val ui = DesktopState(this, Music(store) { client }, library) {}
        try {
            ui.open(Playlist(111, "歌单", null))
            waitUntilReady { ui.detail?.loaded == true }
            assertEquals("夜航", ui.detail?.info?.name)
            assertEquals(405, ui.detail?.info?.trackCount)
            assertEquals(99, ui.tracks.size)
            ui.toggleSubscription()
            ui.toggleSubscription()
            waitUntilReady { ui.detail?.info?.subscribed == true }
            ui.toggleSubscription()
            waitUntilReady { ui.detail?.info?.subscribed == false }
            assertEquals(listOf("1", "2"), subscriptions)
            ui.loadDetail(more = true)
            waitUntilReady { ui.detail?.loading == false }
            assertEquals(199, ui.tracks.size)
            ui.playSelection(ui.tracks.first(), ui.tracks)
            waitUntilReady { loading.isCompleted }
            assertEquals(1L, ui.player.current?.id)
            assertTrue(ui.player.loadingQueue)
            ui.player.next()
            assertEquals(3L, ui.player.current?.id)
            ui.player.remove(ui.tracks.first { it.id == 5L })
            ui.player.enqueue(Track.stored(211, "已加入", "歌手"), next = true)
            release.complete(Unit)
            waitUntilReady { !ui.player.loadingQueue }
            val expected = (1L..405L).filterNot { it in setOf(2L, 5L, 211L, 213L) }.toMutableList()
            expected.add(2, 211L)
            assertEquals(expected, ui.player.queue.map { it.id })
            assertEquals(1, detailRequests.get())
            assertEquals(listOf(100, 100, 200, 5), batches)
            ui.filter = "曲目 1"
            ui.playSelection(ui.tracks.first(), listOf(ui.tracks.first()))
            assertFalse(ui.player.loadingQueue)
            assertEquals(1, ui.player.queue.size)
        } finally {
            release.complete(Unit)
            ui.player.close()
            library.close()
            client.close()
        }
    }

    @Test
    fun aReplacedQueueNeverReceivesPendingPlaylistPages() = runBlocking {
        val loading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val client = mockClient { route, _ ->
            if (route == "song/detail") {
                loading.complete(Unit)
                release.await()
                """{"code":200,"songs":[{"id":"2","name":"旧歌单"}]}"""
            } else """{"code":500}"""
        }
        val player = DesktopPlayer(this, temporary.music { client }, {}) { emptyList() }
        try {
            val first = Track.stored(1, "原曲", "夜航")
            val next = Track.stored(3, "新歌单", "钢琴")
            player.play(first, listOf(first), remainingIds = listOf(2))
            waitUntilReady { loading.isCompleted }
            player.play(next, listOf(next))
            release.complete(Unit)
            waitUntilReady { !player.loading && !player.loadingQueue }
            assertEquals(listOf(next), player.queue)
        } finally {
            release.complete(Unit)
            player.close()
            client.close()
        }
    }

    @Test
    fun cloudShelvesLoadAndPageInAccountOrderAndSignOutOnlyRemovesOnlineQueueEntries() = runBlocking {
        val likeRequests = AtomicInteger()
        val edits = AtomicInteger()
        val accountFile = temporary.root.resolve("session.dpapi").toPath()
        WindowsSessionStore(accountFile).save("fixture", null)
        val client = mockClient { route, body ->
            fun text(key: String) = body.getValue(key).jsonPrimitive.content
            when (route) {
                "login/status" -> TEST_PROFILE
                "user/playlist" -> {
                    assertEquals(TEST_ID.toString(), text("uid"))
                    """{"code":200,"playlist":[{"id":"123","name":"夜行","creator":{"userId":"$TEST_ID"}},
                        {"id":"124","name":"收藏","subscribed":true},{"id":"125","name":"喜欢","specialType":5}]}"""
                }
                "likelist" -> {
                    assertEquals("fixture", text("cookie"))
                    """{"code":200,"ids":[${(1..104).joinToString()}]}"""
                }
                "song/detail" -> {
                    val ids = text("ids").split(",").reversed()
                    val songs = ids.joinToString { """{"id":"$it","name":"曲目 $it","dt":180000}""" }
                    """{"code":200,"songs":[$songs]}"""
                }
                "record/recent/song" -> """{"code":200,"data":{"list":[{"data":{"id":"89","name":"夜曲"}}]}}"""
                "like" -> {
                    assertEquals("103", text("id"))
                    assertEquals("false", text("like"))
                    likeRequests.incrementAndGet()
                    """{"code":200}"""
                }
                "playlist/tracks" -> {
                    assertEquals("123", text("pid"))
                    assertEquals("104", text("tracks"))
                    assertEquals("add", text("op"))
                    edits.incrementAndGet()
                    """{"code":512}"""
                }
                else -> """{"code":500}"""
            }
        }
        val local = Track.local(temporary.root.resolve("本地音乐.wav"))
        val library = LibraryStore(temporary.root.resolve("library.json")) { error("store failure") }
        library.toggle(local)
        val ui = DesktopState(this, temporary.music { client }, library) {}
        try {
            ui.navigate(Destination.Liked)
            ui.account.restore()
            waitUntilReady {
                !ui.account.restoring && ui.account.favorites.loaded && ui.account.liked.loaded &&
                    ui.account.playlists.loaded && ui.account.recent.loaded
            }
            val playlists = ui.account.playlists.value
            assertEquals(listOf(123L), playlists.filter { it.editableBy(TEST_ID) }.map { it.id })
            assertFalse(PlaylistSummary(777, "别人的歌单", creatorId = 78L).editableBy(TEST_ID))
            assertTrue(ui.cloud)
            assertEquals((104L downTo 5L).toList(), ui.tracks.map { it.id })
            assertTrue(ui.account.hasMoreLiked)
            ui.account.loadLiked(more = true)
            waitUntilReady { !ui.account.liked.loading }
            assertEquals((104L downTo 1L).toList(), ui.tracks.map { it.id })
            assertFalse(ui.account.hasMoreLiked)
            val favorite = ui.tracks[1]
            ui.like(favorite)
            ui.like(favorite)
            waitUntilReady { !ui.liked(favorite) }
            assertEquals(1, likeRequests.get())
            assertEquals(103, ui.tracks.size)
            val result = ui.music.addToPlaylist(123, listOf(104, 104))
            assertFalse(result.success)
            assertEquals(512, result.code)
            assertEquals(1, edits.get())
            ui.showLocal(true)
            assertEquals(listOf(local), ui.tracks)
            ui.navigate(Destination.Recent)
            assertEquals(89L, ui.tracks.single().id)
            val track = ui.tracks.single()
            ui.player.restore(QueueSnapshot(listOf(track, local), track.key, 0L, 0L))
            ui.saveQueue()
            ui.account.signOut()
            waitUntilReady { !ui.account.signingOut }
            assertNull(ui.account.profile)
            assertTrue(ui.account.playlists.value.isEmpty())
            assertTrue(ui.account.liked.tracks.isEmpty())
            assertTrue(ui.account.recent.tracks.isEmpty())
            assertEquals(listOf(local), ui.player.queue)
            assertEquals(listOf(local), library.data.queue?.tracks)
            assertEquals(listOf(local), library.data.liked)
            assertFalse(accountFile.toFile().exists())
        } finally {
            ui.player.close()
            library.close()
            client.close()
        }
    }

    @Test
    fun searchKeepsTabPagesAndRetriesTheFailedOffsetWithoutDuplicatingItems() = runBlocking {
        var failPage = true
        val calls = CopyOnWriteArrayList<String>()
        val waiting = CompletableDeferred<Unit>()
        val client = mockClient { route, body ->
            if (route == "search/suggest") return@mockClient """{"code":200,"result":{"allMatch":[{"keyword":"云海"}]}}"""
            if (route != "cloudsearch") return@mockClient """{"code":500}"""
            val type = body.getValue("type").jsonPrimitive.content
            val offset = body.getValue("offset").jsonPrimitive.content
            calls.add("$type/$offset")
            if (body.getValue("keywords").jsonPrimitive.content == "旧关键词") waiting.await()
            when (type) {
                "1000" -> """{"code":200,"result":{"playlists":[{"id":"99","name":"歌单"}]}}"""
                "10" -> """{"code":200,"result":{"albums":[{"id":"99","name":"唱片"}]}}"""
                "100" -> """{"code":200,"result":{"artists":[{"id":"99","name":"歌手"}]}}"""
                else -> when {
                    offset == "0" -> """{"code":200,"result":{"songs":[{"id":"77","name":"云海"}],"songCount":31}}"""
                    failPage -> """{"code":500}"""
                    else -> """{"code":200,"result":{"songs":[{"id":"77","name":"云海"},{"id":"78","name":"海浪"}],"songCount":31}}"""
                }
            }
        }
        val library = LibraryStore(temporary.root.resolve("library.json")) { error("store failure") }
        val search = DesktopSearch(this, temporary.music { client }, library)
        try {
            search.edit("云")
            waitUntilReady { search.suggestions.loaded }
            assertEquals("云海", search.suggestions.value.single())
            search.submit("旧关键词")
            waitUntilReady { calls.isNotEmpty() }
            search.submit(" 云海 ")
            waitUntilReady { search.page.loaded }
            waiting.complete(Unit)
            assertEquals(30, search.page.value.nextOffset)
            search.load(more = true)
            waitUntilReady { search.page.error != null }
            assertEquals(77L, search.page.value.tracks.single().id)
            failPage = false
            search.page.retry()
            waitUntilReady { !search.page.loading }
            assertEquals(listOf(77L, 78L), search.page.value.tracks.map { it.id })
            assertNull(search.page.value.nextOffset)
            val songs = search.page
            val scroll = search.scroll
            for ((tab, type) in listOf(
                SearchTab.Playlists to CollectionType.Playlist, SearchTab.Albums to CollectionType.Album,
                SearchTab.Artists to CollectionType.Artist,
            )) {
                search.select(tab)
                waitUntilReady { search.page.loaded }
                assertEquals(type, search.page.value.collections.single().type)
            }
            search.select(SearchTab.Songs)
            assertSame(songs, search.page)
            assertSame(scroll, search.scroll)
            assertEquals(2, calls.count { it == "1/30" })
            assertEquals(listOf("云海", "旧关键词"), library.data.searches)
            search.clear()
            assertTrue(search.page.value.tracks.isEmpty())
        } finally {
            waiting.complete(Unit)
            library.close()
            client.close()
        }
    }

    @Test
    fun retryAfterRefreshFailureRunsRefreshAndClearDiscardsPendingRetry() = runBlocking {
        val page = ContentPage(1)
        var attempt = 0
        page.load(this) {
            if (attempt++ == 0) throw IOException("offline")
            42
        }
        waitUntilReady { !page.loading }
        assertNotNull(page.error)
        page.retry()
        waitUntilReady { !page.loading }
        assertEquals(42, page.value)
        page.load(this) { throw IOException("offline") }
        waitUntilReady { !page.loading }
        page.clear()
        page.retry()
        assertFalse(page.loading)
        assertNull(page.error)
        assertEquals(1, page.value)
    }
}
