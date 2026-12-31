package dev.nocturn.app.data.download

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File

/**
 * Payload address helpers for offline downloads.
 *
 * A completed payload lives either in the app-private `downloads` directory (stored as an
 * absolute file path) or in a user-picked Storage Access Framework tree (stored as a
 * `content://` document URI). Both forms travel through [DownloadEntry.filePath]; these helpers
 * centralise existence, size and deletion checks so callers do not have to branch on the scheme.
 */
internal object DownloadPayloads {
    private const val CONTENT_SCHEME = "content://"

    fun isContentUri(path: String?): Boolean = path?.startsWith(CONTENT_SCHEME) == true

    fun exists(context: Context, path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        if (!isContentUri(path)) return File(path).isFile
        val uri = runCatching { Uri.parse(path) }.getOrNull() ?: return false
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                it.moveToFirst()
            }
        }.getOrNull()
        if (queried == true) return true
        // Some providers reject metadata queries; opening the descriptor still proves existence.
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun size(context: Context, path: String?): Long {
        if (path.isNullOrBlank()) return 0L
        if (!isContentUri(path)) {
            return File(path).takeIf { it.isFile }?.length() ?: 0L
        }
        val uri = runCatching { Uri.parse(path) }.getOrNull() ?: return 0L
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use 0L
                val column = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (column < 0 || cursor.isNull(column)) 0L else cursor.getLong(column)
            } ?: 0L
        }.getOrDefault(0L)
    }

    fun delete(context: Context, path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        if (!isContentUri(path)) return runCatching { File(path).delete() }.getOrDefault(false)
        val uri = runCatching { Uri.parse(path) }.getOrNull() ?: return false
        val deleted = runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            .getOrDefault(false)
        if (deleted) return true
        return runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
    }

    /** Creates a new document inside a SAF tree and returns its document URI, or null on failure. */
    fun createDocument(context: Context, treeUri: Uri, displayName: String, mimeType: String): Uri? {
        return runCatching {
            val treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
            val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)
            DocumentsContract.createDocument(
                context.contentResolver,
                parent,
                mimeType,
                displayName,
            )
        }.getOrNull()
    }

    /** Creates or truncates a document output stream, returning null when the provider refuses. */
    fun openDocumentOutput(context: Context, documentUri: Uri) = runCatching {
        context.contentResolver.openOutputStream(documentUri, "w")
    }.getOrNull()

    fun mimeTypeOf(extension: String): String = when (extension.lowercase()) {
        "flac" -> "audio/flac"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "ogg" -> "audio/ogg"
        else -> "audio/mpeg"
    }
}

/** Human-readable folder name and path derived from a persisted SAF tree URI. */
internal data class DownloadTreeDescription(
    val uri: String,
    val name: String,
    val path: String,
)

internal fun describeDownloadTree(treeUri: Uri): DownloadTreeDescription {
    val documentId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
    val volumeId = documentId.substringBefore(':', missingDelimiterValue = "")
    val relativePath = documentId.substringAfter(':', missingDelimiterValue = "").trim('/')
    val volumeLabel = when {
        volumeId.equals("primary", ignoreCase = true) -> "内部存储"
        volumeId.isBlank() -> ""
        else -> "存储卡 $volumeId"
    }
    val fullPath = listOf(volumeLabel, relativePath)
        .filter { it.isNotBlank() }
        .joinToString("/")
    val folderName = relativePath.substringAfterLast('/', missingDelimiterValue = relativePath)
        .ifBlank { volumeLabel.ifBlank { "已选文件夹" } }
    return DownloadTreeDescription(
        uri = treeUri.toString(),
        name = folderName,
        path = fullPath.ifBlank { "已选文件夹" },
    )
}
