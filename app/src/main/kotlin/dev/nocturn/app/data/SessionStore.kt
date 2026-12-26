package dev.nocturn.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** AndroidKeyStore-backed storage for the shared account lifecycle. */
internal class SessionStore(context: Context) : AccountSessions() {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    // SharedPreferences.edit { } drops the commit result. A failed write must fail login.
    @SuppressLint("UseKtx")
    private inline fun persist(change: SharedPreferences.Editor.() -> Unit) {
        val editor = preferences.edit()
        editor.change()
        check(editor.commit()) { "Unable to persist the account session." }
    }

    override fun remove(vararg keys: String) = persist {
        keys.forEach { remove(it) }
    }

    override fun readStoredCookie(key: String): String? {
        val sealed = preferences.getString(key, null) ?: return null
        val secretKey = runCatching { loadOrCreateKey() }.getOrNull()
            ?: return null
        val plaintext = SessionCipher.open(secretKey, sealed)
        if (plaintext == null) {
            // Key rotated away or value tampered with: drop it instead of retrying every launch.
            runCatching { remove(key) }
            return null
        }
        return plaintext.toString(Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
    }

    override fun writeStoredCookie(key: String, cookie: String) {
        val sealed = SessionCipher.seal(loadOrCreateKey(), cookie.toByteArray(Charsets.UTF_8))
        persist { putString(key, sealed) }
    }

    private fun loadOrCreateKey(): SecretKey {
        val keyStore = runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        }.getOrNull()
        if (keyStore != null) {
            val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
            if (existing != null) return existing.secretKey
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(KEY_SIZE_BITS)
                    // The session must be restorable on launch without a biometric prompt.
                    .setUserAuthenticationRequired(false)
                    .build(),
            )
            return generator.generateKey()
        }
        // Fallback for host tests where AndroidKeyStore is not registered in the JVM runtime.
        return hostTestKey ?: KeyGenerator.getInstance("AES").apply { init(KEY_SIZE_BITS) }.generateKey().also {
            hostTestKey = it
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "nocturn-account-session"
        const val KEY_SIZE_BITS = 256
        const val PREFERENCES = "nocturn-session"

        @Volatile
        private var hostTestKey: SecretKey? = null
    }
}
