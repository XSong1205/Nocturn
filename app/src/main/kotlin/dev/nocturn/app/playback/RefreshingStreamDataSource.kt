package dev.nocturn.app.playback

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InterruptedIOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Reopens a progressive stream with a fresh URL while preserving the load's byte range. */
@OptIn(UnstableApi::class)
internal class RefreshingStreamDataSource(
    private val upstream: DataSource,
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
    private val selectStream: suspend (StreamRequest) -> Pair<StreamRequest, String>? = { null },
    private val onOpened: (StreamRequest) -> Unit = {},
    private val resolveUrl: suspend (StreamRequest) -> String?,
) : DataSource by upstream {
    private data class StreamUrl(val uri: Uri, val requestedAtMs: Long)
    private data class Resolution(val request: StreamRequest, val url: StreamUrl)

    private var initialRequest: StreamRequest? = null
    private var selected: Resolution? = null
    private var renewed: Resolution? = null
    private var sourceOpenAttempted = false

    override fun open(dataSpec: DataSpec): Long {
        val seed = StreamRequest.fromDataSourceKey(dataSpec.key) ?: return openUpstream(dataSpec)
        if (initialRequest != seed) {
            // Choose a rendition once per progressive source. Subsequent byte ranges use that same file.
            selected = if (dataSpec.position == 0L && seed.order.isNotEmpty()) {
                resolve(PROFILE_TIMEOUT_MS) { selectStream(seed) }?.let { (request, url) ->
                    val uri = MediaItemMapping.normalizeUrl(url)?.toUri() ?: throw unavailableStream()
                    Resolution(request, StreamUrl(uri, request.requestedAtMs))
                }
            } else null
            initialRequest = seed
            renewed = null
        }
        val request = selected?.request ?: seed
        val cached = renewed?.takeIf { it.request == request }?.url
            ?: selected?.url ?: StreamUrl(dataSpec.uri, request.requestedAtMs)
        val shouldRenew = elapsedRealtime() - cached.requestedAtMs >= MAX_URL_AGE_MS
        var renewalError: IOException? = null
        val url = if (shouldRenew) {
            try {
                renew(request)
            } catch (error: InterruptedIOException) {
                throw error
            } catch (error: IOException) {
                // A previously issued URL can still work while the music API is unreachable.
                renewalError = error
                cached
            }
        } else {
            cached
        }
        try {
            return openUpstream(dataSpec.withUri(url.uri)).also { onOpened(request) }
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            if (error.responseCode !in REJECTED_URL_STATUS_CODES) throw error
            close()
            renewed = null
            if (shouldRenew) throw renewalError ?: unavailableStream()
        }

        val fresh = renew(request)
        if (fresh.uri == url.uri) {
            renewed = null
            throw unavailableStream()
        }
        try {
            return openUpstream(dataSpec.withUri(fresh.uri)).also { onOpened(request) }
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            if (error.responseCode !in REJECTED_URL_STATUS_CODES) throw error
            renewed = null
            throw unavailableStream()
        }
    }

    private fun openUpstream(dataSpec: DataSpec): Long {
        sourceOpenAttempted = true
        return upstream.open(dataSpec)
    }

    override fun close() {
        if (!sourceOpenAttempted) return
        sourceOpenAttempted = false
        upstream.close()
    }

    private fun renew(request: StreamRequest): StreamUrl {
        val requestedAtMs = elapsedRealtime()
        val rawUrl = resolve { resolveUrl(request) }
        val url = MediaItemMapping.normalizeUrl(rawUrl) ?: throw unavailableStream()
        return StreamUrl(url.toUri(), requestedAtMs).also { renewed = Resolution(request, it) }
    }

    private fun <T> resolve(timeoutMs: Long = RENEWAL_TIMEOUT_MS, block: suspend () -> T): T {
        // Media3 calls open() on its loader thread. Keep the suspend request interruptible on seek/release.
        return try {
            runBlocking { withTimeout(timeoutMs) { block() } }
        } catch (_: InterruptedException) {
            throw InterruptedIOException("Stream URL renewal interrupted.")
        } catch (_: TimeoutCancellationException) {
            throw DataSourceException("Stream URL renewal timed out.", PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            throw DataSourceException("Stream URL renewal failed.", PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        }
    }

    private fun unavailableStream() = DataSourceException(
        "No playable stream URL after renewal.",
        FileNotFoundException(), // Media3 skips repeated load attempts for a missing source.
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
    )

    class Factory(
        private val upstream: DataSource.Factory,
        private val selectStream: suspend (StreamRequest) -> Pair<StreamRequest, String>?,
        private val onOpened: (StreamRequest) -> Unit,
        private val resolveUrl: suspend (StreamRequest) -> String?,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            RefreshingStreamDataSource(upstream.createDataSource(), selectStream = selectStream, onOpened = onOpened, resolveUrl = resolveUrl)
    }

    private companion object {
        const val MAX_URL_AGE_MS = 120_000L
        const val PROFILE_TIMEOUT_MS = 45_000L
        const val RENEWAL_TIMEOUT_MS = 8_000L
        val REJECTED_URL_STATUS_CODES = setOf(401, 403, 404, 410)
    }
}
