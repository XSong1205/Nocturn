package dev.nocturn.app.data.download

import dev.nocturn.app.data.model.Song
import dev.nocturn.localapi.client.AudioQuality

/**
 * One downloaded (or in-flight) track in the offline library.
 *
 * The original [song] metadata is kept so the download list can render and enqueue the song without
 * extra API round-trips; [filePath] is an absolute path inside the app's private files directory.
 * Instances are immutable snapshots — [DownloadManager] republishes a new list on every change.
 */
data class DownloadEntry(
    val song: Song,
    val quality: AudioQuality? = null,
    val filePath: String? = null,
    val sizeBytes: Long = 0L,
    val createdAt: Long = 0L,
    val state: DownloadState = DownloadState.Queued,
    val progress: Float = 0f,
    val error: String? = null,
) {
    val songId: Long get() = song.id

    /** True while work is pending so the UI can show a progress row instead of a delete action. */
    val isActive: Boolean get() = state == DownloadState.Queued || state == DownloadState.Downloading

    /** True only when the payload is complete and still on disk. */
    val isPlayable: Boolean
        get() = state == DownloadState.Completed && !filePath.isNullOrBlank()

    /** Short state label used by sheets, list rows and snackbars. */
    val statusLabel: String
        get() = when (state) {
            DownloadState.Queued -> "等待下载"
            DownloadState.Downloading -> "下载中 ${(progress * 100).toInt()}%"
            DownloadState.Completed -> "已下载"
            DownloadState.Failed -> error?.takeIf { it.isNotBlank() }?.let { "下载失败：$it" } ?: "下载失败"
        }
}

enum class DownloadState { Queued, Downloading, Completed, Failed }
