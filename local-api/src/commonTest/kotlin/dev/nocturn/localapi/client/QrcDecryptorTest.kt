package dev.nocturn.localapi.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Vectors are synthetic (a made-up QRC XML encrypted with the reference implementation), not real Tencent data. */
class QrcDecryptorTest {
    private val cipherHex =
        "6f2ade97f0271021c065a13752e392bfdb8c128de88c36b0e88bdd875ed55b305cc809a9deeecbf6b594a56ca83255cea1f127996d51a6e8d2fd6f1c7424b23479078fdcdee9b27d6dd825807a5ab168631681b21b3e9c49f4da868cee75ad772e6d5866a9a5cbb079649f3481f06611dacae193427e03af3a0eed32298a7c7ade328364500fa1a87fd248eadf90758a4f3418351fd2beedcb85c29758d4e925b6923d038b28973548abeeca85930100b5b768b71fa6ef48e5e85fb2b4c31a44d9d182b6f954e80901c28b3c7f1ffcb1"

    private val lyricContent =
        "[ti:test]\n[ar:nobody]\n[offset:0]\n[0,600]a(0,200) (200,100)b(300,300)\n[600,400]((600,100)c(700,300))(1000,0)\n"

    private val xml = listOf(
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>",
        "<QrcInfos>",
        "<QrcHeadInfo SaveTime=\"1\" Version=\"100\"/>",
        "<LyricInfo LyricCount=\"1\">",
        "<Lyric_1 LyricType=\"1\" LyricContent=\"" + lyricContent + "\"/>",
        "</LyricInfo>",
        "</QrcInfos>",
    ).joinToString("\n")

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun bytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test
    fun decryptsSingleBlocksLikeTheReference() {
        assertEquals("789c3d8f310f8230", hex(QrcDecryptor.decryptBlock(bytes("6f2ade97f0271021"))))
        assertEquals("1085777e45d3a94d", hex(QrcDecryptor.decryptBlock(bytes("c065a13752e392bf"))))
    }

    @Test
    fun rejectsBlocksThatAreNotEightBytes() {
        assertFailsWith<IllegalArgumentException> { QrcDecryptor.decryptBlock(ByteArray(7)) }
        assertFailsWith<IllegalArgumentException> { QrcDecryptor.decryptBlock(ByteArray(16)) }
    }

    @Test
    fun decryptsHexCiphertextToXml() {
        assertEquals(xml, QrcDecryptor.decrypt(cipherHex))
        assertEquals(xml, QrcDecryptor.decrypt(cipherHex.uppercase()))
    }

    @Test
    fun rejectsMalformedHex() {
        for (bad in listOf("", "abc", "zz".repeat(8), "00".repeat(9))) {
            assertFailsWith<IllegalArgumentException>(bad) { QrcDecryptor.decrypt(bad) }
        }
    }

    @Test
    fun rejectsCorruptCiphertext() {
        assertFailsWith<IllegalArgumentException> { QrcDecryptor.decrypt("00".repeat(16)) }
    }
}
