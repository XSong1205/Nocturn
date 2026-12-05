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
    private val persistLiked: suspend (songId: Long, liked: Boolean) -> Boolean,
) {
    private val mutex = Mutex()
    private val mutableSnapshot = MutableStateFlow(FavoriteStateSnapshot())

    val snapshot: StateFlow<FavoriteStateSnapshot> = mutableSnapshot.asStateFlow()

    suspend fun refresh(): FavoriteStateSnapshot = mutex.withLock {
        refreshLocked(currentAccountId())
    }

    /** Returns the persisted resulting state, or null when no authenticated account is available. */
    suspend fun toggle(songId: Long): Boolean? = mutex.withLock {
        require(songId > 0L) { "A positive song id is required." }

        val accountId = currentAccountId()
        if (accountId == null || !isLoggedIn()) {
            syncAccount()
            return@withLock null
        }

        val current = mutableSnapshot.value
        val ready = if (!current.loaded || !current.loggedIn || current.accountId != accountId) {
            refreshLocked(accountId)
        } else {
            current
        }
        if (!ready.loggedIn || ready.accountId != accountId || !isCurrentAccount(accountId)) {
            syncAccount()
            return@withLock null
        }

        val desiredState = songId !in ready.likedSongIds
        val resultingState = persistLiked(songId, desiredState)
        if (!isCurrentAccount(accountId)) {
            syncAccount()
            return@withLock null
        }

        val updatedIds = ready.likedSongIds.toMutableSet().apply {
            if (resultingState) add(songId) else remove(songId)
        }
        mutableSnapshot.value = FavoriteStateSnapshot(
            likedSongIds = updatedIds,
            loaded = true,
            loggedIn = true,
            accountId = accountId,
        )
        resultingState
    }

    /** Invalidates the cached snapshot when the repository's active account changes. */
    fun syncAccount() {
        val activeAccountId = currentAccountId().takeIf { isLoggedIn() }
        val loggedIn = activeAccountId != null
        val current = mutableSnapshot.value
        if (current.accountId == activeAccountId && current.loggedIn == loggedIn) {
            if (!loggedIn && !current.loaded) {
                mutableSnapshot.value = FavoriteStateSnapshot(loaded = true)
            }
            return
        }
        mutableSnapshot.value = FavoriteStateSnapshot(
            loaded = !loggedIn,
            loggedIn = loggedIn,
            accountId = activeAccountId,
        )
    }

    private suspend fun refreshLocked(expectedAccountId: Long?): FavoriteStateSnapshot {
        if (expectedAccountId == null || !isCurrentAccount(expectedAccountId)) {
            syncAccount()
            return mutableSnapshot.value
        }
        syncAccount()
        if (mutableSnapshot.value.accountId != expectedAccountId) return mutableSnapshot.value

        val likedIds = loadLikedSongIds().filterTo(linkedSetOf()) { it > 0L }
        if (!isCurrentAccount(expectedAccountId)) {
            syncAccount()
            return mutableSnapshot.value
        }
        return FavoriteStateSnapshot(
            likedSongIds = likedIds,
            loaded = true,
            loggedIn = true,
            accountId = expectedAccountId,
        ).also { mutableSnapshot.value = it }
    }

    private fun isCurrentAccount(expectedAccountId: Long): Boolean =
        isLoggedIn() && currentAccountId() == expectedAccountId
}
