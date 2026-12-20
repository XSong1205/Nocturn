package dev.nocturn.app.ui.screens.player.lyricsshare

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ClipData
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LyricsShareProvider : FileProvider()

private const val Png = "image/png"
private const val Folder = "lyrics-share"
private const val CleanupJobId = 0x4C5952
private const val NextCleanupJobId = CleanupJobId + 1
private val retentionMillis = TimeUnit.HOURS.toMillis(24)

internal fun artworkFileName(title: String, now: Long): String {
    val stem = title.replace(Regex("""[\\/:*?"<>|\p{Cc}]+"""), "_")
        .trim(' ', '.').take(48).dropLastWhile { it.isHighSurrogate() }.ifBlank { "歌词" }
    return "Nocturn_${stem}_$now.png"
}

internal enum class ExportAction { Save, Share }

/** Render, encode and write in one scope. A cancelled job never hands off a half-written URI. */
internal suspend fun exportLyricsShare(
    context: Context,
    renderer: LyricsShareRenderer,
    title: String,
    action: ExportAction,
): Uri = withContext(Dispatchers.Default) {
    val bitmap = renderer.render(preview = false)
    try {
        withContext(Dispatchers.IO) {
            val name = artworkFileName(title, System.currentTimeMillis())
            when (action) {
                ExportAction.Save -> saveToGallery(context, name, bitmap)
                ExportAction.Share -> {
                    val file = cacheForSharing(context, name, bitmap)
                    FileProvider.getUriForFile(context, context.packageName + ".lyrics-share", file)
                }
            }
        }
    } finally {
        bitmap.recycle()
    }
}

private suspend fun Bitmap.writePng(stream: OutputStream) {
    stream.buffered().use {
        currentCoroutineContext().ensureActive()
        if (!compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG 编码失败")
    }
    currentCoroutineContext().ensureActive()
}

@Suppress("DEPRECATION") // DATA and public storage paths are only used on Android 7–9.
internal suspend fun saveToGallery(context: Context, name: String, bitmap: Bitmap): Uri {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, Png)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Nocturn/")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        } else {
            val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            val dir = File(root, "Nocturn")
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("无法创建图片目录")
            val file = File(dir, name)
            if (file.exists()) throw IOException("同名图片已存在")
            put(MediaStore.Images.Media.DATA, file.absolutePath)
        }
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw IOException("无法在相册中创建图片")
    try {
        bitmap.writePng(resolver.openOutputStream(uri) ?: throw IOException("无法写入图片"))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            if (resolver.update(uri, ready, null, null) != 1) throw IOException("无法完成图片保存")
        }
        return uri
    } catch (error: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        throw error
    }
}

internal suspend fun cacheForSharing(context: Context, name: String, bitmap: Bitmap): File {
    val dir = File(context.cacheDir, Folder)
    if (!dir.isDirectory && !dir.mkdirs()) throw IOException("无法创建分享缓存")
    val next = prunePosters(dir) ?: retentionMillis
    val file = File(dir, name)
    if (!file.createNewFile()) throw IOException("分享图片已存在")
    try {
        bitmap.writePng(file.outputStream())
        // A full scheduler queue should not prevent sharing. The next session also prunes.
        scheduleCleanup(context, next)
        return file
    } catch (error: Throwable) {
        file.delete()
        throw error
    }
}

internal fun sharePosterIntent(uri: Uri): Intent = Intent(Intent.ACTION_SEND).apply {
    type = Png
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newRawUri("Nocturn", uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

/** Only our own expired PNGs. The earliest remaining expiry determines the next one-shot job. */
internal fun prunePosters(dir: File, now: Long = System.currentTimeMillis()): Long? {
    var next: Long? = null
    for (file in dir.listFiles().orEmpty()) {
        if (!file.isFile || !file.name.startsWith("Nocturn_") || file.extension != "png") continue
        val age = (now - file.lastModified()).coerceAtLeast(0)
        if (age >= retentionMillis && file.delete()) continue
        val remaining = (retentionMillis - age).coerceAtLeast(TimeUnit.MINUTES.toMillis(15))
        next = minOf(next ?: remaining, remaining)
    }
    return next
}

internal fun cleanShareCache(context: Context, runningJob: Int? = null) {
    val next = prunePosters(File(context.cacheDir, Folder)) ?: return
    scheduleCleanup(context, next, runningJob)
}

private fun scheduleCleanup(context: Context, delay: Long, runningJob: Int? = null) {
    // JobScheduler can still report the finishing job as pending after jobFinished(). Alternate
    // two IDs so the successor is never mistaken for, or cancelled with, the current job.
    val id = if (runningJob == CleanupJobId) NextCleanupJobId else CleanupJobId
    runCatching {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(id) != null ||
            (runningJob == null && scheduler.getPendingJob(NextCleanupJobId) != null)
        ) return
        val component = ComponentName(context, LyricsShareCleanup::class.java)
        scheduler.schedule(JobInfo.Builder(id, component).setMinimumLatency(delay).build())
    }
}

class LyricsShareCleanup : JobService() {
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        job = CoroutineScope(Dispatchers.Main).launch {
            withContext(Dispatchers.IO) { cleanShareCache(this@LyricsShareCleanup, params.jobId) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true
    }
}
