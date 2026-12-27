package dev.nocturn.app.data

import android.content.Context
import dev.nocturn.localapi.client.LocalApiClient
import dev.nocturn.localapi.client.createLocalApi
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Android owns one embedded runtime and a single lazily created client per repository. */
class LocalMusicRepository(context: Context) : MusicRepository by androidRepository(context.applicationContext)

private fun androidRepository(context: Context): MusicRepository {
    val settings = SettingsStore(context)
    val runtime = AndroidMusicClient(context)
    return SharedMusicRepository(
        sessionStore = SessionStore(context),
        api = runtime::start,
        qqLyricFallbackEnabled = { settings.qqLyricFallbackEnabled },
        scrobbleQueue = ScrobbleQueue(File(context.filesDir, "scrobble-queue")),
        closeClient = runtime::close,
    )
}

private class AndroidMusicClient(private val context: Context) {
    private val lock = Mutex()

    @Volatile
    private var client: LocalApiClient? = null

    suspend fun start(): LocalApiClient = lock.withLock {
        client ?: try {
            createLocalApi(context).also { client = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw MusicRepositoryException(
                MusicRepositoryException.Kind.Unavailable,
                "播放服务启动失败，请重新打开应用。",
                error,
            )
        }
    }

    fun close() {
        val current = client
        client = null
        runCatching { current?.close() }
    }
}
