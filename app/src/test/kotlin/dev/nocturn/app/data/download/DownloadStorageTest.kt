package dev.nocturn.app.data.download

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadStorageTest {

    @Test
    fun primaryTreeResolvesToInternalStoragePathAndFolderName() {
        val description = describeDownloadTree(
            Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic%2FNocturn"),
        )

        assertEquals("Nocturn", description.name)
        assertEquals("内部存储/Music/Nocturn", description.path)
    }

    @Test
    fun removableVolumeTreeUsesVolumeLabel() {
        val description = describeDownloadTree(
            Uri.parse("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3APodcasts"),
        )

        assertEquals("Podcasts", description.name)
        assertEquals("存储卡 1A2B-3C4D/Podcasts", description.path)
    }

    @Test
    fun rootTreeFallsBackToVolumeName() {
        val description = describeDownloadTree(
            Uri.parse("content://com.android.externalstorage.documents/tree/primary%3A"),
        )

        assertEquals("内部存储", description.name)
        assertEquals("内部存储", description.path)
    }

    @Test
    fun settingsStorePersistsAndClearsDownloadFolder() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val settings = dev.nocturn.app.data.SettingsStore(context)
        settings.downloadLocationUri = null
        settings.downloadLocationName = null

        settings.downloadLocationUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        settings.downloadLocationName = "Music"
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3AMusic",
            settings.downloadLocationUri,
        )
        assertEquals("Music", settings.downloadLocationName)

        settings.downloadLocationUri = null
        settings.downloadLocationName = null
        org.junit.Assert.assertNull(settings.downloadLocationUri)
        org.junit.Assert.assertNull(settings.downloadLocationName)
    }

    @Test
    fun payloadSchemeHelpersClassifyPathsAndMimeTypes() {
        assertTrue(DownloadPayloads.isContentUri("content://docs/1"))
        assertFalse(DownloadPayloads.isContentUri("/data/user/0/dev.nocturn.app/files/downloads/1.flac"))
        assertFalse(DownloadPayloads.isContentUri(null))
        assertEquals("audio/flac", DownloadPayloads.mimeTypeOf("flac"))
        assertEquals("audio/mpeg", DownloadPayloads.mimeTypeOf("mp3"))
        assertEquals("audio/mp4", DownloadPayloads.mimeTypeOf("m4a"))
        assertFalse(DownloadStorageLocation().isCustom)
        assertTrue(DownloadStorageLocation(treeUri = "content://docs/1").isCustom)
    }
}
