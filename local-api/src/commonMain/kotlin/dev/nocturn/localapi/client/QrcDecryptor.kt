package dev.nocturn.localapi.client

/**
 * Decrypts QQ Music QRC lyric ciphertext: hex -> triple customised DES (ECB, per 8-byte block) -> zlib -> UTF-8 XML.
 * Ported from the listen1 qq_qrc.js reference. Differences from standard DES: the PC-2 D-half index offset is 27
 * (out-of-range bits are 0), some S-box entries differ, and each 32-bit half is read little-endian, hence BYTE_ORDER.
 * Only decryption lives here. Extracting LyricContent and parsing QRC lines is a separate step.
 * Malformed input throws IllegalArgumentException so callers can fall back to plain LRC.
 */
object QrcDecryptor {
    private const val KEY_TEXT = "!@#)(*\$%123ZXC!@!@#)(NHL"
    private const val MAX_HEX_LENGTH = 4_000_000
    private val IP = intArrayOf(58, 50, 42, 34, 26, 18, 10, 2, 60, 52, 44, 36, 28, 20, 12, 4, 62, 54, 46, 38, 30, 22, 14, 6, 64, 56, 48, 40, 32, 24, 16, 8, 57, 49, 41, 33, 25, 17, 9, 1, 59, 51, 43, 35, 27, 19, 11, 3, 61, 53, 45, 37, 29, 21, 13, 5, 63, 55, 47, 39, 31, 23, 15, 7)
    private val FP = intArrayOf(40, 8, 48, 16, 56, 24, 64, 32, 39, 7, 47, 15, 55, 23, 63, 31, 38, 6, 46, 14, 54, 22, 62, 30, 37, 5, 45, 13, 53, 21, 61, 29, 36, 4, 44, 12, 52, 20, 60, 28, 35, 3, 43, 11, 51, 19, 59, 27, 34, 2, 42, 10, 50, 18, 58, 26, 33, 1, 41, 9, 49, 17, 57, 25)
    private val E = intArrayOf(32, 1, 2, 3, 4, 5, 4, 5, 6, 7, 8, 9, 8, 9, 10, 11, 12, 13, 12, 13, 14, 15, 16, 17, 16, 17, 18, 19, 20, 21, 20, 21, 22, 23, 24, 25, 24, 25, 26, 27, 28, 29, 28, 29, 30, 31, 32, 1)
    private val P = intArrayOf(16, 7, 20, 21, 29, 12, 28, 17, 1, 15, 23, 26, 5, 18, 31, 10, 2, 8, 24, 14, 32, 27, 3, 9, 19, 13, 30, 6, 22, 11, 4, 25)
    private val PC1_C = intArrayOf(57, 49, 41, 33, 25, 17, 9, 1, 58, 50, 42, 34, 26, 18, 10, 2, 59, 51, 43, 35, 27, 19, 11, 3, 60, 52, 44, 36)
    private val PC1_D = intArrayOf(63, 55, 47, 39, 31, 23, 15, 7, 62, 54, 46, 38, 30, 22, 14, 6, 61, 53, 45, 37, 29, 21, 13, 5, 28, 20, 12, 4)
    private val PC2 = intArrayOf(14, 17, 11, 24, 1, 5, 3, 28, 15, 6, 21, 10, 23, 19, 12, 4, 26, 8, 16, 7, 27, 20, 13, 2, 41, 52, 31, 37, 47, 55, 30, 40, 51, 45, 33, 48, 44, 49, 39, 56, 34, 53, 46, 42, 50, 36, 29, 32)
    private val SHIFTS = intArrayOf(1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1)
    private val BYTE_ORDER = intArrayOf(3, 2, 1, 0, 7, 6, 5, 4)

    // Each table has 64 entries: index = outer two bits (b0, b5) * 16 + middle four bits (b1..b4).
    private val SBOX = arrayOf(
        intArrayOf(14, 4, 13, 1, 2, 15, 11, 8, 3, 10, 6, 12, 5, 9, 0, 7, 0, 15, 7, 4, 14, 2, 13, 1, 10, 6, 12, 11, 9, 5, 3, 8, 4, 1, 14, 8, 13, 6, 2, 11, 15, 12, 9, 7, 3, 10, 5, 0, 15, 12, 8, 2, 4, 9, 1, 7, 5, 11, 3, 14, 10, 0, 6, 13),
        intArrayOf(15, 1, 8, 14, 6, 11, 3, 4, 9, 7, 2, 13, 12, 0, 5, 10, 3, 13, 4, 7, 15, 2, 8, 15, 12, 0, 1, 10, 6, 9, 11, 5, 0, 14, 7, 11, 10, 4, 13, 1, 5, 8, 12, 6, 9, 3, 2, 15, 13, 8, 10, 1, 3, 15, 4, 2, 11, 6, 7, 12, 0, 5, 14, 9),
        intArrayOf(10, 0, 9, 14, 6, 3, 15, 5, 1, 13, 12, 7, 11, 4, 2, 8, 13, 7, 0, 9, 3, 4, 6, 10, 2, 8, 5, 14, 12, 11, 15, 1, 13, 6, 4, 9, 8, 15, 3, 0, 11, 1, 2, 12, 5, 10, 14, 7, 1, 10, 13, 0, 6, 9, 8, 7, 4, 15, 14, 3, 11, 5, 2, 12),
        intArrayOf(7, 13, 14, 3, 0, 6, 9, 10, 1, 2, 8, 5, 11, 12, 4, 15, 13, 8, 11, 5, 6, 15, 0, 3, 4, 7, 2, 12, 1, 10, 14, 9, 10, 6, 9, 0, 12, 11, 7, 13, 15, 1, 3, 14, 5, 2, 8, 4, 3, 15, 0, 6, 10, 10, 13, 8, 9, 4, 5, 11, 12, 7, 2, 14),
        intArrayOf(2, 12, 4, 1, 7, 10, 11, 6, 8, 5, 3, 15, 13, 0, 14, 9, 14, 11, 2, 12, 4, 7, 13, 1, 5, 0, 15, 10, 3, 9, 8, 6, 4, 2, 1, 11, 10, 13, 7, 8, 15, 9, 12, 5, 6, 3, 0, 14, 11, 8, 12, 7, 1, 14, 2, 13, 6, 15, 0, 9, 10, 4, 5, 3),
        intArrayOf(12, 1, 10, 15, 9, 2, 6, 8, 0, 13, 3, 4, 14, 7, 5, 11, 10, 15, 4, 2, 7, 12, 9, 5, 6, 1, 13, 14, 0, 11, 3, 8, 9, 14, 15, 5, 2, 8, 12, 3, 7, 0, 4, 10, 1, 13, 11, 6, 4, 3, 2, 12, 9, 5, 15, 10, 11, 14, 1, 7, 6, 0, 8, 13),
        intArrayOf(4, 11, 2, 14, 15, 0, 8, 13, 3, 12, 9, 7, 5, 10, 6, 1, 13, 0, 11, 7, 4, 9, 1, 10, 14, 3, 5, 12, 2, 15, 8, 6, 1, 4, 11, 13, 12, 3, 7, 14, 10, 15, 6, 8, 0, 5, 9, 2, 6, 11, 13, 8, 1, 4, 10, 7, 9, 5, 0, 15, 14, 2, 3, 12),
        intArrayOf(13, 2, 8, 4, 6, 15, 11, 1, 10, 9, 3, 14, 5, 0, 12, 7, 1, 15, 13, 8, 10, 3, 7, 4, 12, 5, 6, 11, 0, 14, 9, 2, 7, 11, 4, 1, 9, 12, 14, 2, 0, 6, 10, 13, 15, 3, 5, 8, 2, 1, 14, 7, 4, 10, 8, 13, 15, 12, 9, 0, 3, 5, 6, 11),
    )

    /** Decryption order: D(key3), E(key2), D(key1), each a 16-round key schedule of 48-bit subkeys. */
    private val schedules: List<Array<IntArray>> by lazy {
        val key = KEY_TEXT.map { it.code.toByte() }.toByteArray()
        listOf(
            keySchedule(key.copyOfRange(16, 24), true),
            keySchedule(key.copyOfRange(8, 16), false),
            keySchedule(key.copyOfRange(0, 8), true),
        )
    }

    /** Hex ciphertext -> XML plaintext (BOM removed). */
    fun decrypt(hex: String): String {
        val cipher = hexToBytes(hex)
        val plain = ByteArray(cipher.size)
        var offset = 0
        while (offset < cipher.size) {
            decryptBlock(cipher.copyOfRange(offset, offset + 8)).copyInto(plain, offset)
            offset += 8
        }
        // The zlib stream is zero padded to a whole block; the inflater stops at the final block and ignores the tail.
        return ZlibInflater.inflate(plain).decodeToString().removePrefix("\uFEFF")
    }

    /** Decrypts one 8-byte block with the triple customised DES. */
    fun decryptBlock(block: ByteArray): ByteArray {
        require(block.size == 8) { "QRC block must be 8 bytes." }
        var bits = toBits(reorder(block))
        for (schedule in schedules) bits = desBlock(bits, schedule)
        val out = ByteArray(8)
        for (i in 0 until 8) {
            var value = 0
            for (j in 0 until 8) value = (value shl 1) or bits[i * 8 + j]
            out[i] = value.toByte()
        }
        return reorder(out)
    }

    private fun hexToBytes(hex: String): ByteArray {
        require(hex.isNotEmpty() && hex.length % 16 == 0 && hex.length <= MAX_HEX_LENGTH) { "Invalid QRC hex length." }
        require(hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) { "Invalid QRC hex." }
        return ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun reorder(bytes: ByteArray): ByteArray = ByteArray(8) { bytes[BYTE_ORDER[it]] }

    private fun toBits(bytes: ByteArray): IntArray {
        val bits = IntArray(bytes.size * 8)
        for (i in bytes.indices) for (j in 0 until 8) bits[i * 8 + j] = (bytes[i].toInt() shr (7 - j)) and 1
        return bits
    }

    private fun permute(bits: IntArray, table: IntArray): IntArray = IntArray(table.size) { bits[table[it] - 1] }

    private fun rotate(bits: IntArray, shift: Int): IntArray = IntArray(bits.size) { bits[(it + shift) % bits.size] }

    private fun keySchedule(keyBytes: ByteArray, decrypt: Boolean): Array<IntArray> {
        val keyBits = toBits(reorder(keyBytes))
        var c = permute(keyBits, PC1_C)
        var d = permute(keyBits, PC1_D)
        val keys = ArrayList<IntArray>(16)
        for (round in 0 until 16) {
            c = rotate(c, SHIFTS[round])
            d = rotate(d, SHIFTS[round])
            keys.add(IntArray(48) { j ->
                val k = PC2[j] - 1
                if (j < 24) {
                    c[k]
                } else {
                    // The D half is indexed with offset 27 (not 28); bits outside 0..27 count as 0.
                    val index = k - 27
                    if (index in 0..27) d[index] else 0
                }
            })
        }
        if (decrypt) keys.reverse()
        return keys.toTypedArray()
    }

    private fun roundFunction(right: IntArray, key: IntArray): IntArray {
        val expanded = permute(right, E)
        val out = IntArray(32)
        for (i in 0 until 8) {
            val o = i * 6
            val t = IntArray(6) { expanded[o + it] xor key[o + it] }
            val index = (t[0] shl 5) or (t[5] shl 4) or (t[1] shl 3) or (t[2] shl 2) or (t[3] shl 1) or t[4]
            val value = SBOX[i][index]
            out[i * 4] = (value shr 3) and 1
            out[i * 4 + 1] = (value shr 2) and 1
            out[i * 4 + 2] = (value shr 1) and 1
            out[i * 4 + 3] = value and 1
        }
        return permute(out, P)
    }

    private fun desBlock(bits: IntArray, keys: Array<IntArray>): IntArray {
        val ip = permute(bits, IP)
        var left = ip.copyOfRange(0, 32)
        var right = ip.copyOfRange(32, 64)
        for (i in 0 until 16) {
            val f = roundFunction(right, keys[i])
            val next = IntArray(32) { left[it] xor f[it] }
            left = right
            right = next
        }
        return permute(right + left, FP)
    }
}
