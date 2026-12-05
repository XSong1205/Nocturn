package dev.nocturn.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The process-wide, observable account favorite state used by the app and media session. */
data class FavoriteStateSnapshot(
    val likedSongIds: Set<Long> = emptySet(),
    val loaded: Boolean = false,
    val loggedIn: Boolean = false,
    val accountId: Long? = null,
)

/**
 * Serializes favorite mutations so app UI and external media-session controls share one source of
 * truth. Results are scoped to an account identity, so a suspended request from a previous login
 * cannot publish its state into the current account.
 */
class FavoriteStateStore(
    private val isLoggedIn: () -> Boolean,
    private val currentAccountId: () -> Long?,
    private val loadLikedSongIds: suspend () -> Set<Long>,
    private val persistLiked: suspend (accountId: Long, songId: Long, liked: Boolean) -> Boolean,
) {
    private val mutex = Mutex()
    private val mutableSnapshot = MutableStateFlow(FavoriteStateSnapshot())

    val snapshot: StateFlow<FavoriteStateSnapshot> = mutableSnapshot.asStateFlow()

    suspend fun refresh(): FavoriteStateSnapshot = mutex.withLock {
        refreshLocked(currentAccountId())
    }

    suspend fun ensureLoaded() {
        mutex.withLock {
            val current = syncAccount()
            if (!current.loaded) refreshLocked(current.accountId)
        }
    }

    /** Returns the persisted state, or null if the requested account or favorite list is unavailable. */
    suspend fun toggle(
        songId: Long,
        expectedAccountId: Long? = currentAccountId(),
        requireLoaded: Boolean = false,
    ): Boolean? = mutex.withLock {
        require(songId > 0L) { "A positive song id is required." }

        val current = syncAccount()
        val accountId = current.accountId ?: return@withLock null
        if (accountId != expectedAccountId || (requireLoaded && !current.loaded)) return@withLock null

        val ready = if (current.loaded) current else refreshLocked(accountId)
        if (!ready.loggedIn || ready.accountId != accountId || !isCurrentAccount(accountId)) {
            syncAccount()
            return@withLock null
        }

        val desiredState = songId !in ready.likedSongIds
        val resultingState = persistLiked(accountId, songId, desiredState)
        if (!isCurrentAccount(accountId)) {
            syncAccount()
            return@withLock null
        }

        val updatedIds = buildSet {
            if (resultingState) add(songId)
            addAll(ready.likedSongIds)
            if (!resultingState) remove(songId)
        }
        resultingState.takeIf { mutableSnapshot.compareAndSet(ready, ready.copy(likedSongIds = updatedIds)) }
    }

    /** Invalidates the cached snapshot when the repository's active account changes. */
    fun syncAccount(): FavoriteStateSnapshot {
        while (true) {
            val current = mutableSnapshot.value
            val activeAccountId = currentAccountId().takeIf { isLoggedIn() }
            val loggedIn = activeAccountId != null
            if (current.accountId == activeAccountId && (loggedIn || current.loaded)) return current
            val updated = FavoriteStateSnapshot(
                loaded = !loggedIn,
                loggedIn = loggedIn,
                accountId = activeAccountId,
            )
            if (mutableSnapshot.compareAndSet(current, updated)) return updated
        }
    }

    private suspend fun refreshLocked(expectedAccountId: Long?): FavoriteStateSnapshot {
        if (expectedAccountId == null || !isCurrentAccount(expectedAccountId)) {
            syncAccount()
            return mutableSnapshot.value
        }
        val current = syncAccount()
        if (current.accountId != expectedAccountId) return current

        val likedIds = loadLikedSongIds().filterTo(linkedSetOf()) { it > 0L }
        if (!isCurrentAccount(expectedAccountId)) {
            syncAccount()
            return mutableSnapshot.value
        }
        mutableSnapshot.compareAndSet(current, current.copy(likedSongIds = likedIds, loaded = true))
        return mutableSnapshot.value
    }

    private fun isCurrentAccount(expectedAccountId: Long): Boolean =
        isLoggedIn() && currentAccountId() == expectedAccountId
}
