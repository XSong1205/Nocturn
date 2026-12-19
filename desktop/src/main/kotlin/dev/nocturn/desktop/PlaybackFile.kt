package dev.nocturn.desktop

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// JavaFX's native HTTPS reader can terminate the JVM on otherwise valid MP3s.
// The caller owns the file until it hands playback over to DesktopAudio.
internal suspend fun preparePlaybackFile(source: URI, target: Path) = withContext(Dispatchers.IO) {
    require(source.scheme == "https")
    val connection = source.toURL().openConnection() as HttpURLConnection
    connection.connectTimeout = 8_000
    connection.readTimeout = 15_000
    try {
        if (connection.responseCode != 200) throw IOException("Audio request failed")
        val expected = connection.contentLengthLong
        connection.inputStream.use { input ->
            Files.newOutputStream(target).buffered().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > 128L * 1024 * 1024) throw IOException("Audio exceeds temporary storage limit")
                    output.write(buffer, 0, count)
                }
                if (total == 0L || expected >= 0 && total != expected) throw IOException("Incomplete audio")
            }
        }
    } finally {
        connection.disconnect()
    }
}
