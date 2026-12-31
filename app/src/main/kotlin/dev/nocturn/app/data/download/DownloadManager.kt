package dev.nocturn.app.data.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.SettingsStore
import dev.nocturn.app.data.StreamQualityProfile
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.rankedStreams
import dev.nocturn.app.playback.MediaItemMapping
import dev.nocturn.localapi.client.AudioQuality
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns the offline download queue and the downloaded payload files.
 *
 * Entries are published through [entries] (newest first) so any screen can render downloads
 * without re-reading disk. Each enqueued song resolves its best quality through the same ladder
 * used for streaming ([SettingsStore.qualityOrder]), transfers the payload with
 * [HttpURLConnection] on a private IO scope, and persists only completed entries through
 * [DownloadStore]. Files live in the app-private `downloads` directory by default, or in a
 * user-selected Storage Access Framework folder when one has been chosen. Private files are
 * written to a `.part` temporary before being renamed, so a killed process can never leave a
 * half-written payload that looks playable; SAF documents are removed again if the transfer or
 * final commit fails.
 *
 * The manager is an application-scoped singleton (see [dev.nocturn.app.AppContainer]); call
 * [close] only when the process's download ownership really ends.
 */
class DownloadManager(
    context: Context,
    private val repository: MusicRepository,
    private val settings: SettingsStore,
    private val qualityProfile: StreamQualityProfile,
) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val downloadsDir = File(appContext.filesDir, DOWNLOADS_DIR)
    private val store = DownloadStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val jobs = mutableMapOf<Long, Job>()

    private val mutableEntries = MutableStateFlow<List<DownloadEntry>>(emptyList())
    private val mutableStorage = MutableStateFlow(initialStorage())

    init {
        // Reading the index and pruning orphan payloads touches disk: never do it on the caller's
        // (main) thread. The list publishes as soon as the persisted library is loaded.
        scope.launch {
            val loaded = loadEntries()
            mutex.withLock {
                if (mutableEntries.value.isEmpty()) mutableEntries.value = loaded
            }
            pruneOrphans()
        }
    }

    /** Completed + in-flight entries, newest first (stable across recompositions). */
    val entries: StateFlow<List<DownloadEntry>> = mutableEntries.asStateFlow()

    /** Where new downloads are written: the private directory or a user-selected folder. */
    val storage: StateFlow<DownloadStorageLocation> = mutableStorage.asStateFlow()

    /**
     * Switches future downloads to [treeUri] (from `ACTION_OPEN_DOCUMENT_TREE`) and persists the
     * grant across restarts. Existing downloads keep playing from wherever they were written.
     */
    fun setStorageLocation(treeUri: Uri) {
        val description = describeDownloadTree(treeUri)
        runCatching {
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        settings.downloadLocationUri = treeUri.toString()
        settings.downloadLocationName = description.name
        mutableStorage.value = DownloadStorageLocation(
            treeUri = treeUri.toString(),
            name = description.name,
            path = description.path,
        )
    }

    /** Returns new downloads to the app-private directory and releases the folder grant. */
    fun resetStorageLocation() {
        mutableStorage.value.treeUri?.let { saved ->
            runCatching {
                resolver.releasePersistableUriPermission(
                    Uri.parse(saved),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        settings.downloadLocationUri = null
        settings.downloadLocationName = null
        mutableStorage.value = DownloadStorageLocation()
    }

    /** The entry for [songId], including failed rows, or null when the song was never enqueued. */
    fun find(songId: Long): DownloadEntry? =
        mutableEntries.value.firstOrNull { it.songId == songId }

    /**
     * Playable URI for a completed download, or null when the song was never downloaded.
     *
     * Private payloads resolve to a `file://` URI and SAF payloads to their persisted
     * `content://` document URI. Existence is validated when the entry is completed and when the
     * index is loaded, so the hot path used by queue resolution performs no disk I/O and is safe
     * to call from the main thread.
     */
    fun playbackUri(songId: Long): Uri? {
        val entry = find(songId) ?: return null
        if (entry.state != DownloadState.Completed) return null
        val path = entry.filePath?.takeIf { it.isNotBlank() } ?: return null
        return if (DownloadPayloads.isContentUri(path)) {
            runCatching { Uri.parse(path) }.getOrNull()
        } else {
            Uri.fromFile(File(path))
        }
    }

    /** IDs whose payload is complete and still present on disk. */
    fun downloadedIds(): Set<Long> = mutableEntries.value
        .asSequence()
        .filter { it.state == DownloadState.Completed }
        .filter { entry -> DownloadPayloads.exists(appContext, entry.filePath) }
        .map { it.songId }
        .toSet()

    /**
     * Queues [song] for download unless it is already queued, downloading or completed.
     *
     * A failed entry is replaced by the retry, so callers can safely call this again from a retry
     * action. The actual resolution and transfer happen on the manager's IO scope.
     */
    fun enqueue(song: Song) {
        if (song.id <= 0L) return
        scope.launch {
            val added = mutex.withLock {
                val existing = mutableEntries.value.firstOrNull { it.songId == song.id }
                if (existing != null && existing.state != DownloadState.Failed) {
                    return@withLock false
                }
                mutableEntries.value = listOf(
                    DownloadEntry(
                        song = song,
                        state = DownloadState.Queued,
                        createdAt = System.currentTimeMillis(),
                    ),
                ) + mutableEntries.value.filterNot { it.songId == song.id }
                true
            }
            if (!added) return@launch
            // Lazy start guarantees the job is registered under its song id before it can run, so
            // a cancel racing an enqueue can always find and stop it.
            val job = scope.launch(start = CoroutineStart.LAZY) { runDownload(song.id) }
            mutex.withLock {
                if (mutableEntries.value.none { it.songId == song.id }) {
                    job.cancel()
                } else {
                    jobs[song.id] = job
                    job.start()
                }
            }
        }
    }

    /** Cancels an in-flight download or deletes a completed file + entry. */
    fun cancel(songId: Long) {
        delete(songId)
    }

    /** Deletes a completed download and its file. */
    fun remove(songId: Long) {
        delete(songId)
    }

    /** Total bytes on disk for completed downloads, measured from the actual payloads. */
    fun totalSizeBytes(): Long = mutableEntries.value.sumOf { entry ->
        if (entry.state != DownloadState.Completed) return@sumOf 0L
        DownloadPayloads.size(appContext, entry.filePath).takeIf { it > 0L } ?: entry.sizeBytes
    }

    /** Cancels every running transfer and snapshots the completed entries one last time. */
    fun close() {
        scope.cancel()
        store.save(mutableEntries.value)
    }

    // ---------------------------------------------------------------------------------------
    // Queue state
    // ---------------------------------------------------------------------------------------

    private fun loadEntries(): List<DownloadEntry> = store.load()
        .filter { entry -> DownloadPayloads.exists(appContext, entry.filePath) }
        .sortedByDescending { it.createdAt }

    private suspend fun runDownload(songId: Long) {
        val job = coroutineContext[Job] ?: return
        try {
            transfer(songId, job)
        } finally {
            mutex.withLock {
                if (jobs[songId] === job) jobs.remove(songId)
            }
        }
    }

    private suspend fun transfer(songId: Long, job: Job) {
        val stream = try {
            val network = settings.activeStreamingNetwork()
            repository.rankedStreams(
                ids = listOf(songId),
                order = qualityProfile.order(),
                immerseType = settings.immerseType,
                unblock = settings.unblockEnabled,
            )[songId]
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            markFailed(songId, job, "获取下载地址失败")
            return
        }
        if (!job.isActive) return
        if (stream == null) {
            markFailed(songId, job, "暂时没有可用音源")
            return
        }
        // Reuse the playback URL sanitizer: only HTTPS is reachable under the app's network policy,
        // and an HTTP CDN URL must be upgraded exactly like it is for streaming.
        val sourceUrl = MediaItemMapping.normalizeUrl(stream.url)
        if (sourceUrl == null) {
            markFailed(songId, job, "音源地址无效")
            return
        }
        coroutineContext.ensureActive()
        val extension = extensionOf(sourceUrl)
        val quality = stream.reportedQuality ?: stream.requestedQuality
        if (!markDownloading(songId, job, quality)) return
        val location = mutableStorage.value
        val treeUri = location.treeUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (location.isCustom && treeUri != null) {
            downloadToTree(songId, job, sourceUrl, extension, treeUri)
        } else {
            downloadToPrivate(songId, job, sourceUrl, extension)
        }
    }

    private suspend fun downloadToPrivate(songId: Long, job: Job, sourceUrl: String, extension: String) {
        val target = File(downloadsDir, "$songId.$extension")
        // Each attempt owns a uniquely named partial file, so a cancelled/restarted job can never
        // delete the bytes a concurrent retry is writing.
        val part = File(downloadsDir, "$songId.${job.hashCode()}.$extension$PART_SUFFIX")
        try {
            val sizeBytes = streamAudio(sourceUrl, songId) {
                downloadsDir.mkdirs()
                part.delete()
                part.outputStream()
            }
            if (!job.isActive) {
                part.delete()
                return
            }
            if (target.exists() && !target.delete()) {
                throw IOException("Unable to replace the previous payload.")
            }
            if (!part.renameTo(target)) throw IOException("Unable to publish the downloaded payload.")
            if (!completeDownload(songId, job, target.absolutePath, sizeBytes)) target.delete()
        } catch (cancelled: CancellationException) {
            part.delete()
            throw cancelled
        } catch (error: Exception) {
            part.delete()
            markFailed(songId, job, failureMessage(error))
        }
    }

    private suspend fun downloadToTree(
        songId: Long,
        job: Job,
        sourceUrl: String,
        extension: String,
        treeUri: Uri,
    ) {
        val document = DownloadPayloads.createDocument(
            appContext,
            treeUri,
            "$songId.$extension",
            DownloadPayloads.mimeTypeOf(extension),
        )
        if (document == null) {
            markFailed(songId, job, "无法写入所选文件夹")
            return
        }
        val path = document.toString()
        try {
            val sizeBytes = streamAudio(sourceUrl, songId) {
                DownloadPayloads.openDocumentOutput(appContext, document)
                    ?: throw IOException("Unable to open the selected folder.")
            }
            if (!job.isActive) {
                DownloadPayloads.delete(appContext, path)
                return
            }
            if (!completeDownload(songId, job, path, sizeBytes)) {
                DownloadPayloads.delete(appContext, path)
            }
        } catch (cancelled: CancellationException) {
            DownloadPayloads.delete(appContext, path)
            throw cancelled
        } catch (error: Exception) {
            DownloadPayloads.delete(appContext, path)
            markFailed(songId, job, failureMessage(error))
        }
    }

    private suspend fun markDownloading(songId: Long, job: Job, quality: AudioQuality?): Boolean =
        mutex.withLock {
            if (jobs[songId] !== job) return@withLock false
            val current = mutableEntries.value
            val index = current.indexOfFirst { it.songId == songId }
            if (index < 0 || current[index].state != DownloadState.Queued) return@withLock false
            val entry = current[index]
            mutableEntries.value = current.toMutableList().also {
                it[index] = entry.copy(
                    state = DownloadState.Downloading,
                    quality = quality,
                    progress = 0f,
                    sizeBytes = 0L,
                    totalBytes = 0L,
                    filePath = null,
                    error = null,
                )
            }
            true
        }

    private suspend fun publishProgress(
        songId: Long,
        progress: Float,
        downloadedBytes: Long,
        totalBytes: Long,
    ) {
        mutex.withLock {
            val current = mutableEntries.value
            val index = current.indexOfFirst { it.songId == songId }
            if (index >= 0 && current[index].state == DownloadState.Downloading) {
                val entry = current[index]
                mutableEntries.value = current.toMutableList().also {
                    it[index] = entry.copy(
                        progress = progress,
                        sizeBytes = downloadedBytes,
                        totalBytes = totalBytes,
                    )
                }
            }
        }
    }

    /** Returns false when the entry disappeared (cancel/remove) while the payload was written. */
    private suspend fun completeDownload(
        songId: Long,
        job: Job,
        filePath: String,
        sizeBytes: Long,
    ): Boolean =
        mutex.withLock {
            if (jobs[songId] !== job) return@withLock false
            val current = mutableEntries.value
            val index = current.indexOfFirst { it.songId == songId }
            if (index < 0) return@withLock false
            val updated = current.toMutableList().also {
                it[index] = current[index].copy(
                    state = DownloadState.Completed,
                    progress = 1f,
                    filePath = filePath,
                    sizeBytes = sizeBytes,
                    totalBytes = sizeBytes,
                    error = null,
                )
            }
            mutableEntries.value = updated
            store.save(updated)
            true
        }

    private suspend fun markFailed(songId: Long, job: Job, reason: String) {
        mutex.withLock {
            if (jobs[songId] !== job) return@withLock
            val current = mutableEntries.value
            val index = current.indexOfFirst { it.songId == songId }
            if (index >= 0) {
                mutableEntries.value = current.toMutableList().also {
                    it[index] = current[index].copy(
                        state = DownloadState.Failed,
                        progress = 0f,
                        sizeBytes = 0L,
                        totalBytes = 0L,
                        filePath = null,
                        error = reason,
                    )
                }
            }
        }
    }

    private fun delete(songId: Long) {
        if (songId <= 0L) return
        scope.launch {
            // Cleanup happens inside the same critical section as the bookkeeping removal, so a
            // re-download started right after the click cannot have its payload deleted by this one.
            mutex.withLock {
                val entry = mutableEntries.value.firstOrNull { it.songId == songId } ?: return@withLock
                mutableEntries.value = mutableEntries.value.filterNot { it.songId == songId }
                jobs.remove(songId)?.cancel()
                deletePayloadFiles(songId, entry)
                store.save(mutableEntries.value)
            }
        }
    }

    private fun deletePayloadFiles(songId: Long, entry: DownloadEntry) {
        entry.filePath?.let { path ->
            if (DownloadPayloads.isContentUri(path)) {
                DownloadPayloads.delete(appContext, path)
            } else {
                runCatching { File(path).delete() }
            }
        }
        val prefix = "$songId."
        downloadsDir.listFiles()?.forEach { file ->
            val extension = file.name.substringAfterLast('.', "")
            if (file.name.startsWith(prefix) && (extension == PART_EXTENSION || extension in SUPPORTED_EXTENSIONS)) {
                runCatching { file.delete() }
            }
        }
    }

    /** Removes partial files and payloads no completed index entry references any more. */
    private suspend fun pruneOrphans() {
        mutex.withLock {
            val referenced = mutableEntries.value
                .filter { it.state == DownloadState.Completed }
                .mapNotNull { entry ->
                    val path = entry.filePath ?: return@mapNotNull null
                    if (DownloadPayloads.isContentUri(path)) null else File(path).name
                }
                .toSet()
            downloadsDir.listFiles()?.forEach { file ->
                val extension = file.name.substringAfterLast('.', "")
                val orphanPart = extension == PART_EXTENSION
                val orphanPayload = extension in SUPPORTED_EXTENSIONS && file.name !in referenced
                if (orphanPart || orphanPayload) runCatching { file.delete() }
            }
        }
    }

    private fun initialStorage(): DownloadStorageLocation {
        val saved = settings.downloadLocationUri ?: return DownloadStorageLocation()
        val uri = runCatching { Uri.parse(saved) }.getOrNull()
        if (uri == null) {
            settings.downloadLocationUri = null
            settings.downloadLocationName = null
            return DownloadStorageLocation()
        }
        val persisted = runCatching {
            resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        }.getOrDefault(false)
        if (!persisted) {
            // The folder grant was revoked (folder deleted, data restored): fall back safely.
            settings.downloadLocationUri = null
            settings.downloadLocationName = null
            return DownloadStorageLocation()
        }
        val description = describeDownloadTree(uri)
        return DownloadStorageLocation(
            treeUri = saved,
            name = settings.downloadLocationName ?: description.name,
            path = description.path,
        )
    }

    // ---------------------------------------------------------------------------------------
    // Transfer
    // ---------------------------------------------------------------------------------------

    /** Streams [url] into the output opened by [openOutput] and returns the payload size. */
    private suspend fun streamAudio(
        url: String,
        songId: Long,
        openOutput: () -> OutputStream,
    ): Long {
        val connection = openConnection(url)
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "*/*")
            val status = connection.responseCode
            if (status != HttpURLConnection.HTTP_OK && status != HttpURLConnection.HTTP_PARTIAL) {
                runCatching { connection.errorStream?.close() }
                throw HttpStatusException(status)
            }
            val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: 0L
            var downloadedBytes = 0L
            var lastPublishedAt = 0L
            var lastProgress = -1f
            connection.inputStream.use { input ->
                openOutput().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        val progress = if (totalBytes > 0L) {
                            (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 0.99f)
                        } else {
                            0f
                        }
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastPublishedAt >= PROGRESS_INTERVAL_MS || progress - lastProgress >= PROGRESS_STEP) {
                            lastPublishedAt = now
                            lastProgress = progress
                            publishProgress(songId, progress, downloadedBytes, totalBytes)
                        }
                    }
                    output.flush()
                }
            }
            if (downloadedBytes <= 0L) throw IOException("The audio response was empty.")
            if (totalBytes > 0L && downloadedBytes != totalBytes) {
                throw IOException("Truncated download: $downloadedBytes of $totalBytes bytes.")
            }
            return downloadedBytes
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(url: String): HttpURLConnection {
        val parsed = try {
            URI.create(url).toURL()
        } catch (error: IllegalArgumentException) {
            // A malformed URI (not a malformed URL, which already surfaces as IOException).
            throw IOException("Invalid download URL.", error)
        }
        return parsed.openConnection() as? HttpURLConnection
            ?: throw IOException("Unsupported download URL.")
    }

    private fun extensionOf(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val extension = path.substringAfterLast('/').substringAfterLast('.', "")
        return extension.lowercase().takeIf { it in SUPPORTED_EXTENSIONS } ?: DEFAULT_EXTENSION
    }

    private fun failureMessage(error: Throwable): String = when (error) {
        is HttpStatusException -> "服务器暂不可用（${error.status}）"
        is SecurityException -> "无法访问保存文件夹"
        is MalformedURLException -> "音源地址无效"
        is SocketTimeoutException -> "网络超时，请稍后再试"
        is UnknownHostException -> "网络连接失败，请检查网络"
        is IOException -> "下载中断，请重试"
        else -> "下载失败，请稍后再试"
    }

    private class HttpStatusException(val status: Int) : IOException("HTTP $status")

    private companion object {
        const val DOWNLOADS_DIR = "downloads"
        const val PART_SUFFIX = ".part"
        const val PART_EXTENSION = "part"
        const val USER_AGENT = "Nocturn/1.0"
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val BUFFER_SIZE = 64 * 1024
        const val PROGRESS_INTERVAL_MS = 200L
        const val PROGRESS_STEP = 0.01f
        const val DEFAULT_EXTENSION = "mp3"
        val SUPPORTED_EXTENSIONS = setOf("mp3", "flac", "m4a", "aac", "ogg")
    }
}
