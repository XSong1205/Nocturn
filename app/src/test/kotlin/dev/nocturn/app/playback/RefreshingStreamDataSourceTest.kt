package dev.nocturn.app.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@OptIn(UnstableApi::class)
class RefreshingStreamDataSourceTest {
    private val seedUri = Uri.parse("https://example.com/seed.mp3")
    private val renewedUri = Uri.parse("https://example.com/renewed.mp3")
    private val request = StreamRequest(Long.MAX_VALUE, AudioQuality.Sky, ImmerseType.C512, true, 1_000L)
    private val dataSpec = DataSpec.Builder()
        .setUri(seedUri)
        .setKey(request.toDataSourceKey())
        .setPosition(24_000L)
        .setLength(16_000L)
        .setHttpRequestHeaders(mapOf("If-Range" to "test-etag"))
        .build()

    @Test
    fun newProfileIsAppliedOnFirstOpenAndPinnedAcrossSeeks() {
        val upstream = RecordingSource(206, 206)
        val seed = request.copy(order = listOf(AudioQuality.Sky))
        val replacement = request.copy(quality = AudioQuality.Standard, reportedQuality = AudioQuality.Standard)
        val opened = mutableListOf<StreamRequest>()
        var selections = 0
        val source = RefreshingStreamDataSource(upstream, { 2000L }, selectStream = {
            selections++
            replacement to renewedUri.toString()
        }, onOpened = { opened += it }) { error("unexpected renewal") }
        val first = dataSpec.buildUpon().setKey(seed.toDataSourceKey()).setPosition(0).build()
        source.open(first)
        source.close()
        source.open(first.subrange(100))
        source.close()
        assertEquals(1, selections)
        assertEquals(listOf(replacement, replacement), opened)
        assertEquals(listOf(renewedUri, renewedUri), upstream.opens.map { it.uri })
    }

    @Test
    fun expiredUrlReopensAtTheSameByteRangeAndReusesTheRenewedUrl() {
        val upstream = RecordingSource(403, 206, 206)
        val requests = mutableListOf<StreamRequest>()
        val source = RefreshingStreamDataSource(upstream, { 2_000L }) {
            requests += it
            "http://example.com/renewed.mp3"
        }

        assertEquals(16_000L, source.open(dataSpec))
        assertEquals(renewedUri, source.uri)
        source.close()
        source.open(dataSpec)
        source.close()

        assertEquals(listOf(request), requests)
        assertEquals(listOf(seedUri, renewedUri, renewedUri), upstream.opens.map { it.uri })
        assertEquals(3, upstream.closeCount)
        upstream.opens.forEach {
            assertEquals(dataSpec.position, it.position)
            assertEquals(dataSpec.length, it.length)
            assertEquals(dataSpec.httpRequestHeaders, it.httpRequestHeaders)
            assertEquals(dataSpec.key, it.key)
        }
    }

    @Test
    fun oldQueueEntryRefreshesBeforeOpeningItsFirstConnection() {
        val upstream = RecordingSource(206)
        val source = RefreshingStreamDataSource(upstream, { 121_000L }) { renewedUri.toString() }
        val item = MediaItemMapping.buildMediaItem(
            PlayableSong(request.songId, "Track", "Artist", null, null, 1000L, seedUri.toString(), request),
        )!!
        val interfaceVersion = MediaLibraryInfo.INTERFACE_VERSION
        val queuedItem = MediaItem.fromBundle(item.toBundleIncludeLocalConfiguration(interfaceVersion), interfaceVersion)
        val localConfig = requireNotNull(queuedItem.localConfiguration)

        assertEquals(request, StreamRequest.fromDataSourceKey(localConfig.customCacheKey))
        source.open(dataSpec.buildUpon().setUri(localConfig.uri).setKey(localConfig.customCacheKey).build())
        source.close()
        assertEquals(renewedUri, upstream.opens.single().uri)
    }

    @Test
    fun renewalFailureStillAllowsAnOldUrlThatHasNotExpired() {
        val upstream = RecordingSource(206)
        val source = RefreshingStreamDataSource(upstream, { 121_000L }) { throw IOException() }

        assertEquals(16_000L, source.open(dataSpec))
        source.close()
        assertEquals(seedUri, upstream.opens.single().uri)
    }

    @Test
    fun rejectedRenewedUrlEndsTheAttemptWithoutAnotherRenewal() {
        val upstream = RecordingSource(404, 410)
        var renewalCount = 0
        val source = RefreshingStreamDataSource(upstream, { 2_000L }) {
            renewalCount++
            renewedUri.toString()
        }

        val error = assertThrows(DataSourceException::class.java) { source.open(dataSpec) }
        source.close()
        assertEquals(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, error.reason)
        assertEquals(1, renewalCount)
        assertEquals(listOf(seedUri, renewedUri), upstream.opens.map { it.uri })
    }

    @Test
    fun rangeErrorDoesNotRenew() {
        val upstream = RecordingSource(416)
        val source = RefreshingStreamDataSource(upstream, { 2_000L }) { error("Unexpected renewal") }

        val error = assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { source.open(dataSpec) }
        source.close()
        assertEquals(416, error.responseCode)
        assertEquals(1, upstream.opens.size)
    }

    private class RecordingSource(vararg statuses: Int) : DataSource {
        private val responses = ArrayDeque(statuses.toList())
        val opens = mutableListOf<DataSpec>()
        var closeCount = 0
            private set
        private var openedUri: Uri? = null

        override fun open(dataSpec: DataSpec): Long {
            check(openedUri == null) { "Close the previous connection before opening another" }
            openedUri = dataSpec.uri
            opens += dataSpec
            val status = responses.removeFirst()
            if (status != 206) {
                throw HttpDataSource.InvalidResponseCodeException(status, null, null, emptyMap(), dataSpec, byteArrayOf())
            }
            return dataSpec.length
        }

        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun getUri(): Uri? = openedUri
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = error("Unexpected read")

        override fun close() {
            closeCount++
            openedUri = null
        }
    }
}
