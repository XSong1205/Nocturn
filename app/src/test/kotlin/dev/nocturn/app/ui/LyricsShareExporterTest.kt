package dev.nocturn.app.ui

import android.app.job.JobScheduler
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import dev.nocturn.app.ui.screens.player.lyricsshare.artworkFileName
import dev.nocturn.app.ui.screens.player.lyricsshare.cacheForSharing
import dev.nocturn.app.ui.screens.player.lyricsshare.cleanShareCache
import dev.nocturn.app.ui.screens.player.lyricsshare.prunePosters
import dev.nocturn.app.ui.screens.player.lyricsshare.saveToGallery
import dev.nocturn.app.ui.screens.player.lyricsshare.sharePosterIntent
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsShareExporterTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val image = createBitmap(48, 63).apply { eraseColor(Color.MAGENTA) }
    private val name = artworkFileName("中文 / 夜曲", 1234L)

    @Test
    fun fileNameIsSafeAndDoesNotCutSupplementaryCharactersInHalf() {
        assertEquals("Nocturn_中文 _ 夜曲_1234.png", name)
        assertEquals("Nocturn_歌词_12.png", artworkFileName("... ", 12))
        assertEquals("Nocturn_a_b_1.png", artworkFileName("a/\\:*?\"<>|\nb", 1))
        val long = "甲".repeat(47)
        assertEquals("Nocturn_${long}_1.png", artworkFileName(long + "🎤", 1))
    }

    @Test
    fun sharesAPngOnlyFromTheDedicatedCacheAndKeepsItForTheRecipient() = runBlocking {
        val media = RecordingMediaStore()
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, media)
        val file = cacheForSharing(context, name, image)
        assertEquals(File(context.cacheDir, "lyrics-share/$name"), file)
        val authority = context.packageName + ".lyrics-share"
        val manager = context.packageManager
        @Suppress("DEPRECATION") // Robolectric only shadows the int overload used by FileProvider.
        val provider = checkNotNull(manager.resolveContentProvider(authority, PackageManager.GET_META_DATA))
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)
        checkNotNull(provider.loadXmlMetaData(manager, "android.support.FILE_PROVIDER_PATHS")).use { xml ->
            val roots = mutableListOf<String>()
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name != "paths") {
                    roots += listOf(xml.name, xml.getAttributeValue(null, "name"), xml.getAttributeValue(null, "path"))
                }
            }
            assertEquals(listOf("cache-path", "posters", "lyrics-share/"), roots)
        }
        // AndroidX FileProvider checks for a literal '/' after the canonical root. Robolectric
        // on Windows uses '\' for host files. Exercise the URI mapping on Unix and on Android.
        val uri = Uri.withAppendedPath(Uri.parse("content://$authority/posters"), Uri.encode(name))
        if (File.separatorChar == '/') assertEquals(uri, FileProvider.getUriForFile(context, authority, file))
        assertTrue(image.sameAs(BitmapFactory.decodeFile(file.absolutePath)))
        assertThrows(IllegalArgumentException::class.java) {
            FileProvider.getUriForFile(context, authority, File(context.cacheDir, "private.png"))
        }
        val intent = sharePosterIntent(uri)
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("image/png", intent.type)
        assertEquals(uri, intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals(uri, intent.clipData!!.getItemAt(0).uri)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        assertTrue(media.events.isEmpty())

        val scheduler = checkNotNull(context.getSystemService(JobScheduler::class.java))
        val first = scheduler.allPendingJobs.single()
        assertTrue(first.minLatencyMillis >= TimeUnit.HOURS.toMillis(23))
        cleanShareCache(context, first.id)
        scheduler.cancel(first.id)
        assertTrue(scheduler.allPendingJobs.single().id != first.id)
        assertTrue(file.exists())
    }

    @Test
    fun cleanupOnlyRemovesExpiredPostersAndReturnsTheNextExpiry() {
        val dir = File(context.cacheDir, "expired").apply { mkdirs() }
        val now = System.currentTimeMillis()
        val day = TimeUnit.DAYS.toMillis(1)
        fun put(name: String, age: Long) = File(dir, name).apply {
            writeText("entry")
            assertTrue(setLastModified(now - age))
        }
        val expired = put(artworkFileName("old", 1), day + 1)
        val fresh = put(name, day / 2)
        val unrelated = put("another.png", day * 2)
        val otherFormat = put("Nocturn_archive.txt", day * 2)
        assertEquals(day / 2, prunePosters(dir, now))
        assertFalse(expired.exists())
        assertTrue(fresh.exists())
        assertNull(prunePosters(dir, now + day))
        assertFalse(fresh.exists())
        assertTrue(unrelated.exists() && otherFormat.exists())
    }

    @Test
    @Config(sdk = [28])
    fun androidNineWritesThePublicPicturesPathWithoutPendingColumns() = runBlocking {
        val media = RecordingMediaStore()
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, media)
        val buffer = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStreamSupplier(media.item) { buffer }
        assertEquals(media.item, saveToGallery(context, name, image))
        val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        assertEquals(File(pictures, "Nocturn/$name").absolutePath, media.entry.getAsString(MediaStore.Images.Media.DATA))
        assertFalse(media.entry.containsKey("is_pending"))
        assertFalse(media.entry.containsKey("relative_path"))
        assertEquals(listOf("insert"), media.events)
        assertTrue(image.sameAs(BitmapFactory.decodeByteArray(buffer.toByteArray(), 0, buffer.size())))
    }

    @Test
    fun galleryPublishesOnlyAfterPngEncodingAndRollsBackAFailedPublish() = runBlocking {
        val media = RecordingMediaStore()
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, media)
        val buffer = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStreamSupplier(media.item) { buffer }
        assertEquals(media.item, saveToGallery(context, name, image))
        assertEquals(name, media.entry.getAsString(MediaStore.Images.Media.DISPLAY_NAME))
        assertEquals("image/png", media.entry.getAsString(MediaStore.Images.Media.MIME_TYPE))
        assertEquals("Pictures/Nocturn/", media.entry.getAsString(MediaStore.Images.Media.RELATIVE_PATH))
        assertEquals(1, media.entry.getAsInteger(MediaStore.Images.Media.IS_PENDING))
        assertEquals(listOf("insert", "publish"), media.events)
        val bytes = buffer.toByteArray()
        assertTrue(image.sameAs(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)))

        media.reject = true
        media.events.clear()
        val error = runCatching { saveToGallery(context, name, image) }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(listOf("insert", "publish", "rollback"), media.events)
    }

    private class RecordingMediaStore : ContentProvider() {
        private val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val item: Uri = Uri.withAppendedPath(images, "321")
        val events = mutableListOf<String>()
        lateinit var entry: ContentValues
        var reject = false

        override fun onCreate() = true
        override fun getType(uri: Uri) = "image/png"
        override fun query(
            uri: Uri, projection: Array<out String>?, selection: String?,
            selectionArgs: Array<out String>?, sortOrder: String?,
        ): Cursor? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            assertEquals(images, uri)
            entry = ContentValues(checkNotNull(values))
            events += "insert"
            return item
        }

        override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<out String>?): Int {
            assertEquals(item, uri)
            assertEquals(0, values?.getAsInteger(MediaStore.Images.Media.IS_PENDING))
            events += "publish"
            return if (reject) 0 else 1
        }

        override fun delete(uri: Uri, where: String?, args: Array<out String>?): Int {
            assertEquals(item, uri)
            events += "rollback"
            return 1
        }
    }
}
