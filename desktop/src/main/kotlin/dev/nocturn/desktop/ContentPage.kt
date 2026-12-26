package dev.nocturn.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.nocturn.app.data.MusicRepositoryException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Keep the last successful content on refresh. Clear it explicitly when its owner changes. */
internal open class ContentPage<T>(private val initial: T) {
    var value by mutableStateOf(initial)
        private set
    var loading by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var request: Job? = null
    private var retry: (() -> Unit)? = null

    fun retry() {
        if (!loading) retry?.invoke()
    }

    fun clear() {
        request?.cancel()
        retry = null
        value = initial
        loaded = false
        loading = false
        error = null
    }

    fun replace(items: T) {
        request?.cancel()
        retry = null
        value = items
        loaded = true
        loading = false
        error = null
    }

    fun load(scope: CoroutineScope, fetch: suspend () -> T) {
        request?.cancel()
        retry = null
        loading = true
        error = null
        request = scope.launch {
            try {
                val items = fetch()
                ensureActive()
                value = items
                loaded = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ensureActive()
                error = failure.displayMessage()
                retry = { load(scope, fetch) }
            } finally {
                if (isActive) loading = false
            }
        }
    }
}

internal class SongPage : ContentPage<List<Track>>(emptyList()) {
    val tracks get() = value
}

internal fun Exception.displayMessage(): String = when {
    this is MusicRepositoryException && cause is ServiceStorageException ->
        "本地音乐服务无法写入数据，请将 Nocturn 解压到可写目录后重试"
    this is MusicRepositoryException -> message ?: "音乐服务暂不可用，请稍后重试"
    else -> "加载失败，请检查网络后重试"
}
