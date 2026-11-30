package dev.nocturn.localapi.client

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class ZlibInflaterTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    // Stored block holding "A"; Adler-32 of "A" is 0x00420042.
    private val valid = bytes(0x78, 0x01, 0x01, 0x01, 0x00, 0xFE, 0xFF, 0x41, 0x00, 0x42, 0x00, 0x42)

    @Test
    fun inflatesAndIgnoresPaddingAfterTheTrailer() {
        assertContentEquals("A".encodeToByteArray(), ZlibInflater.inflate(valid))
        assertContentEquals("A".encodeToByteArray(), ZlibInflater.inflate(valid + bytes(0, 0, 0, 0)))
    }

    @Test
    fun rejectsMissingOrWrongAdlerTrailer() {
        assertFailsWith<IllegalArgumentException> { ZlibInflater.inflate(valid.copyOfRange(0, 8)) }
        assertFailsWith<IllegalArgumentException> {
            ZlibInflater.inflate(valid.copyOfRange(0, 8) + bytes(0, 0, 0, 0))
        }
    }
}
