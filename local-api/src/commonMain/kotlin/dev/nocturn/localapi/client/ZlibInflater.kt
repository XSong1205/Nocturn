package dev.nocturn.localapi.client

/**
 * Minimal pure-Kotlin zlib/DEFLATE decoder (RFC 1950/1951) for common code, where no platform inflater exists.
 * Stops at the final DEFLATE block, so QRC zero padding after the stream is ignored. The Adler-32 trailer is not
 * verified. Every malformed input throws IllegalArgumentException; output is capped to bound memory use.
 */
internal object ZlibInflater {
    private const val MAX_OUTPUT = 8 * 1024 * 1024
    private val LEN_BASE = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
    private val LEN_EXTRA = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
    private val DIST_BASE = intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
    private val DIST_EXTRA = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
    private val CL_ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    private class Huffman(val count: IntArray, val symbol: IntArray)

    private fun build(lengths: IntArray): Huffman {
        val count = IntArray(16)
        for (length in lengths) count[length]++
        val offsets = IntArray(16)
        for (len in 1..14) offsets[len + 1] = offsets[len] + count[len]
        val symbol = IntArray(lengths.size)
        for (i in lengths.indices) if (lengths[i] != 0) symbol[offsets[lengths[i]]++] = i
        return Huffman(count, symbol)
    }

    private class Reader(val data: ByteArray, var pos: Int) {
        var bitBuf = 0
        var bitCount = 0

        fun bits(n: Int): Int {
            while (bitCount < n) {
                require(pos < data.size) { "Truncated deflate stream." }
                bitBuf = bitBuf or ((data[pos++].toInt() and 0xFF) shl bitCount)
                bitCount += 8
            }
            val value = bitBuf and ((1 shl n) - 1)
            bitBuf = bitBuf ushr n
            bitCount -= n
            return value
        }

        fun decode(h: Huffman): Int {
            var code = 0
            var first = 0
            var index = 0
            for (len in 1..15) {
                code = code or bits(1)
                val count = h.count[len]
                if (code - count < first) return h.symbol[index + (code - first)]
                index += count
                first += count
                first = first shl 1
                code = code shl 1
            }
            throw IllegalArgumentException("Invalid Huffman code.")
        }
    }

    private class Output {
        var buf = ByteArray(8192)
        var size = 0

        fun put(b: Int) {
            require(size < MAX_OUTPUT) { "Inflated data exceeds the supported size." }
            if (size == buf.size) buf = buf.copyOf(buf.size * 2)
            buf[size++] = b.toByte()
        }
    }

    private val fixedLiteral: Huffman by lazy {
        build(IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 })
    }
    private val fixedDistance: Huffman by lazy { build(IntArray(30) { 5 }) }

    fun inflate(data: ByteArray): ByteArray {
        require(data.size >= 2) { "Truncated zlib stream." }
        val cmf = data[0].toInt() and 0xFF
        val flg = data[1].toInt() and 0xFF
        require(cmf and 0x0F == 8 && (cmf * 256 + flg) % 31 == 0 && flg and 0x20 == 0) { "Invalid zlib header." }
        val reader = Reader(data, 2)
        val out = Output()
        do {
            val last = reader.bits(1)
            when (reader.bits(2)) {
                0 -> stored(reader, out)
                1 -> codes(reader, out, fixedLiteral, fixedDistance)
                2 -> dynamic(reader, out)
                else -> throw IllegalArgumentException("Invalid deflate block type.")
            }
        } while (last == 0)
        // Drop the unused bits of the current byte, then require and verify the Adler-32 trailer. Anything after it
        // (QRC zero padding) is ignored.
        reader.bitBuf = 0
        reader.bitCount = 0
        require(reader.pos + 4 <= data.size) { "Missing Adler-32 trailer." }
        var a = 1
        var b = 0
        for (i in 0 until out.size) {
            a = (a + (out.buf[i].toInt() and 0xFF)) % 65521
            b = (b + a) % 65521
        }
        var expected = 0
        for (i in 0 until 4) expected = (expected shl 8) or (data[reader.pos + i].toInt() and 0xFF)
        require(expected == ((b shl 16) or a)) { "Adler-32 mismatch." }
        return out.buf.copyOf(out.size)
    }

    private fun stored(reader: Reader, out: Output) {
        reader.bitBuf = 0
        reader.bitCount = 0
        require(reader.pos + 4 <= reader.data.size) { "Truncated stored block." }
        val d = reader.data
        val len = (d[reader.pos].toInt() and 0xFF) or ((d[reader.pos + 1].toInt() and 0xFF) shl 8)
        val nlen = (d[reader.pos + 2].toInt() and 0xFF) or ((d[reader.pos + 3].toInt() and 0xFF) shl 8)
        require(len == nlen.inv() and 0xFFFF) { "Corrupt stored block." }
        reader.pos += 4
        require(reader.pos + len <= d.size) { "Truncated stored block." }
        repeat(len) { out.put(d[reader.pos++].toInt()) }
    }

    private fun dynamic(reader: Reader, out: Output) {
        val nlen = reader.bits(5) + 257
        val ndist = reader.bits(5) + 1
        val ncode = reader.bits(4) + 4
        require(nlen <= 286 && ndist <= 30) { "Invalid dynamic block header." }
        val clLengths = IntArray(19)
        for (i in 0 until ncode) clLengths[CL_ORDER[i]] = reader.bits(3)
        val lenCode = build(clLengths)
        val total = nlen + ndist
        val lens = IntArray(total)
        var index = 0
        while (index < total) {
            val symbol = reader.decode(lenCode)
            if (symbol < 16) {
                lens[index++] = symbol
            } else {
                var previous = 0
                val repeat: Int
                if (symbol == 16) {
                    require(index > 0) { "Invalid repeat code." }
                    previous = lens[index - 1]
                    repeat = 3 + reader.bits(2)
                } else if (symbol == 17) {
                    repeat = 3 + reader.bits(3)
                } else {
                    repeat = 11 + reader.bits(7)
                }
                require(index + repeat <= total) { "Too many code lengths." }
                repeat(repeat) { lens[index++] = previous }
            }
        }
        codes(reader, out, build(lens.copyOfRange(0, nlen)), build(lens.copyOfRange(nlen, total)))
    }

    private fun codes(reader: Reader, out: Output, literal: Huffman, distance: Huffman) {
        while (true) {
            var symbol = reader.decode(literal)
            if (symbol < 256) {
                out.put(symbol)
            } else if (symbol == 256) {
                return
            } else {
                symbol -= 257
                require(symbol < 29) { "Invalid length code." }
                val length = LEN_BASE[symbol] + reader.bits(LEN_EXTRA[symbol])
                val distSymbol = reader.decode(distance)
                require(distSymbol < 30) { "Invalid distance code." }
                val dist = DIST_BASE[distSymbol] + reader.bits(DIST_EXTRA[distSymbol])
                require(dist <= out.size) { "Distance too far back." }
                repeat(length) { out.put(out.buf[out.size - dist].toInt()) }
            }
        }
    }
}
