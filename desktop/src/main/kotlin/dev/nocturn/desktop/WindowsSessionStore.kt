package dev.nocturn.desktop

import com.sun.jna.platform.win32.Crypt32Util
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Windows user-scoped DPAPI. The library JSON and backups never contain account credentials. */
internal class WindowsSessionStore(private val file: Path) {
    fun save(value: String) {
        val bytes = value.encodeToByteArray()
        val encrypted = try {
            Crypt32Util.cryptProtectData(bytes, 1) // CRYPTPROTECT_UI_FORBIDDEN
        } finally {
            bytes.fill(0)
        }
        Files.createDirectories(file.parent)
        val temp = Files.createTempFile(file.parent, "session-", ".tmp")
        try {
            Files.write(temp, encrypted)
            Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    fun read(): String? {
        if (Files.notExists(file)) return null
        val bytes = Crypt32Util.cryptUnprotectData(Files.readAllBytes(file), 1)
        return try {
            bytes.decodeToString()
        } finally {
            bytes.fill(0)
        }
    }

    fun clear() {
        Files.deleteIfExists(file)
    }
}
