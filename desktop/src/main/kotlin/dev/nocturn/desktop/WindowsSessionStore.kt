package dev.nocturn.desktop

import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.WinCrypt.CRYPTPROTECT_UI_FORBIDDEN
import dev.nocturn.app.data.AccountSessions
import dev.nocturn.app.data.MusicRepositoryException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** One user-scoped DPAPI blob, compatible with previous Windows previews. Guest state is ephemeral. */
internal class WindowsSessionStore(private val file: Path) : AccountSessions(requireVerifiedAccount = true) {
    @Volatile
    var rememberLogin = true

    @Volatile
    var saved = Files.isRegularFile(file)
        private set

    override fun writeStoredCookie(key: String, cookie: String) {
        if (key != KEY_COOKIE) return
        if (!rememberLogin) {
            remove(KEY_COOKIE)
            return
        }
        storage("无法加密保存登录状态，请检查目录权限，或取消勾选记住登录。") {
            val bytes = cookie.encodeToByteArray()
            val encrypted = try {
                Crypt32Util.cryptProtectData(bytes, CRYPTPROTECT_UI_FORBIDDEN)
            } finally {
                bytes.fill(0)
            }
            Files.createDirectories(file.parent)
            val temp = Files.createTempFile(file.parent, "session-", ".tmp")
            try {
                Files.write(temp, encrypted)
                Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING)
                saved = true
            } finally {
                Files.deleteIfExists(temp)
            }
        }
    }

    override fun readStoredCookie(key: String): String? {
        if (key != KEY_COOKIE) return null
        return storage("无法读取登录记录，请确认 Windows 账户或重新登录。") {
            if (Files.notExists(file)) return@storage null
            saved = true
            check(Files.size(file) in 1..1_048_576L)
            val bytes = Crypt32Util.cryptUnprotectData(Files.readAllBytes(file), CRYPTPROTECT_UI_FORBIDDEN)
            try {
                bytes.decodeToString(throwOnInvalidSequence = true).also { check(it.isNotBlank()) }
            } finally {
                bytes.fill(0)
            }
        }
    }

    override fun remove(vararg keys: String) {
        if (KEY_COOKIE !in keys) return
        storage("无法清除登录记录，请检查数据目录的写入权限后重试。") {
            Files.deleteIfExists(file)
            saved = false
        }
    }

    private inline fun <T> storage(message: String, operation: () -> T): T = try {
        operation()
    } catch (_: Exception) {
        throw MusicRepositoryException(MusicRepositoryException.Kind.Unavailable, message)
    } catch (_: LinkageError) {
        throw MusicRepositoryException(MusicRepositoryException.Kind.Unavailable, message)
    }
}
