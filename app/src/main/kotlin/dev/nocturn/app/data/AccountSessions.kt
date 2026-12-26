package dev.nocturn.app.data

import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.localapi.client.LocalApiClient
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The repository owns the only account cookie. Callers see a validated profile, never the
 * credential. Platform stores implement synchronous encrypted operations under [lock] on IO.
 * Network validation deliberately runs outside the lock so sign-out can invalidate it.
 */
internal abstract class AccountSessions(private val requireVerifiedAccount: Boolean = false) {
    private val lock = Mutex()
    private val mutableSession = MutableStateFlow<AccountProfile?>(null)
    val session: StateFlow<AccountProfile?> = mutableSession.asStateFlow()

    private var cachedCookie: String? = null
    private var cachedAnonymousCookie: String? = null
    private var revision = 0L

    protected abstract fun readStoredCookie(key: String): String?
    protected abstract fun writeStoredCookie(key: String, cookie: String)
    protected abstract fun remove(vararg keys: String)

    suspend fun cookie(): String? = lock.withLock {
        val account = if (requireVerifiedAccount && session.value == null) null else accountCookieLocked()
        account ?: anonymousCookieLocked()
    }

    suspend fun accountCookie(): String? = lock.withLock { accountCookieLocked() }

    suspend fun accountIdentity(): Pair<String, AccountProfile>? = lock.withLock {
        val profile = mutableSession.value ?: return@withLock null
        val value = accountCookieLocked() ?: return@withLock null
        value to profile
    }

    suspend fun anonymousCookie(): String? = lock.withLock { anonymousCookieLocked() }

    private fun accountCookieLocked(): String? =
        cachedCookie ?: readStoredCookie(KEY_COOKIE)?.also { cachedCookie = it }

    private fun anonymousCookieLocked(): String? =
        cachedAnonymousCookie ?: readStoredCookie(KEY_ANONYMOUS_COOKIE)?.also { cachedAnonymousCookie = it }

    suspend fun save(cookie: String, profile: AccountProfile?) = lock.withLock {
        require(cookie.isNotBlank()) { "An account cookie is required." }
        currentCoroutineContext().ensureActive()
        writeStoredCookie(KEY_COOKIE, cookie)
        revision++
        cachedCookie = cookie
        mutableSession.value = profile
    }

    suspend fun saveAnonymousCookie(cookie: String) = lock.withLock {
        require(cookie.isNotBlank()) { "An anonymous cookie is required." }
        writeStoredCookie(KEY_ANONYMOUS_COOKIE, cookie)
        cachedAnonymousCookie = cookie
    }

    suspend fun clearAnonymousCookie() = lock.withLock {
        remove(KEY_ANONYMOUS_COOKIE)
        cachedAnonymousCookie = null
    }

    suspend fun restore(api: suspend () -> LocalApiClient): AccountProfile? {
        val (saved, expected) = lock.withLock { (accountCookieLocked() ?: return null) to revision }
        val profile = NeteaseJson.parseLoginStatus(api().loginStatus(saved))
        return lock.withLock {
            currentCoroutineContext().ensureActive()
            if (revision != expected) return@withLock mutableSession.value
            if (profile == null) {
                remove(KEY_COOKIE)
                cachedCookie = null
                revision++
            }
            mutableSession.value = profile
            profile
        }
    }

    suspend fun clear() = lock.withLock {
        revision++
        remove(KEY_COOKIE, KEY_ANONYMOUS_COOKIE)
        cachedCookie = null
        cachedAnonymousCookie = null
        mutableSession.value = null
    }

    protected companion object {
        const val KEY_COOKIE = "sealed-cookie"
        const val KEY_ANONYMOUS_COOKIE = "sealed-anonymous-cookie"
    }
}
