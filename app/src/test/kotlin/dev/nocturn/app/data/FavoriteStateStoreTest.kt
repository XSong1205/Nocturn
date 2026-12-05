package dev.nocturn.app.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteStateStoreTest {
    @Test
    fun refreshAndToggleKeepSharedFavoriteStateInSyncWithPersistence() = runBlocking {
        val storedIds = linkedSetOf(42L)
        val writes = mutableListOf<Pair<Long, Boolean>>()
        val store = FavoriteStateStore(
            isLoggedIn = { true },
            currentAccountId = { 42L },
            loadLikedSongIds = { storedIds.toSet() },
            persistLiked = { songId, liked ->
                writes += songId to liked
                if (liked) storedIds += songId else storedIds -= songId
                liked
            },
        )

        store.refresh()
        assertTrue(store.snapshot.value.loaded)
        assertEquals(setOf(42L), store.snapshot.value.likedSongIds)

        assertEquals(false, store.toggle(42L))
        assertEquals(setOf<Long>(), store.snapshot.value.likedSongIds)
        assertEquals(true, store.toggle(99L))
        assertEquals(setOf(99L), store.snapshot.value.likedSongIds)
        assertEquals(listOf(42L to false, 99L to true), writes)
    }

    @Test
    fun failedPersistenceLeavesPublishedFavoriteStateUnchanged() = runBlocking {
        val store = FavoriteStateStore(
            isLoggedIn = { true },
            currentAccountId = { 42L },
            loadLikedSongIds = { setOf(42L) },
            persistLiked = { _, _ -> error("network unavailable") },
        )
        store.refresh()

        val failure = runCatching { store.toggle(42L) }.exceptionOrNull()

        assertEquals("network unavailable", failure?.message)
        assertEquals(setOf(42L), store.snapshot.value.likedSongIds)
    }

    @Test
    fun anonymousToggleClearsStaleStateWithoutCallingPersistence() = runBlocking {
        var loggedIn = true
        var accountId: Long? = 42L
        var persistCalled = false
        val store = FavoriteStateStore(
            isLoggedIn = { loggedIn },
            currentAccountId = { accountId },
            loadLikedSongIds = { setOf(42L) },
            persistLiked = { _, _ -> persistCalled = true; true },
        )
        store.refresh()
        loggedIn = false
        accountId = null
        store.syncAccount()

        assertNull(store.toggle(42L))
        assertFalse(persistCalled)
        assertTrue(store.snapshot.value.loaded)
        assertEquals(emptySet<Long>(), store.snapshot.value.likedSongIds)
    }

    @Test
    fun refreshDoesNotApplyOldAccountFavoritesAfterAccountSwitch() = runBlocking {
        var accountId: Long? = 1L
        val loadStarted = CompletableDeferred<Unit>()
        val completeLoad = CompletableDeferred<Set<Long>>()
        var loadCount = 0
        val store = FavoriteStateStore(
            isLoggedIn = { accountId != null },
            currentAccountId = { accountId },
            loadLikedSongIds = {
                if (loadCount++ == 0) {
                    setOf(11L)
                } else {
                    loadStarted.complete(Unit)
                    completeLoad.await()
                }
            },
            persistLiked = { _, liked -> liked },
        )
        store.refresh()

        val refresh = async { store.refresh() }
        withTimeout(5_000) { loadStarted.await() }
        accountId = null
        store.syncAccount()
        accountId = 2L
        store.syncAccount()
        completeLoad.complete(setOf(11L, 22L))
        withTimeout(5_000) { refresh.await() }

        assertEquals(emptySet<Long>(), store.snapshot.value.likedSongIds)
        assertFalse(store.snapshot.value.loaded)
    }
}
