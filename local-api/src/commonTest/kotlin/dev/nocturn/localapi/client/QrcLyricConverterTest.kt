package dev.nocturn.localapi.client

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Synthetic data only. Decryption is injected as identity so these tests cover the conversion layer alone. */
class QrcLyricConverterTest {
    private val content = "[ti:x]\n[0,600]a(0,200) (200,100)b(300,300)\n[1000,500]&amp;(1000,500)\n"
    private val xml = "<Lyric_1 LyricType=\"1\" LyricContent=\"" + content + "\"/>"

    @Test
    fun qrcTextBecomesYrcWithAbsoluteWordTimes() {
        val lines = LyricParser.parseYrc(QrcLyricConverter.qrcToYrc(QrcLyricConverter.extractLyricContent(xml)))
        assertEquals(2, lines.size)
        assertEquals("a b", lines[0].text)
        assertEquals(listOf(0L, 200L, 300L), lines[0].words.map { it.startTimeMs })
        assertEquals("&", lines[1].text)
        assertEquals(1000L, lines[1].startTimeMs)
    }

    @Test
    fun convertedResponseSharesTheNeteasePairingPath() {
        val body = json("""{"code":200,"qrc":true,"lyric":"X","trans":"[00:01.10]Hi\n[00:03.00]//","roma":"[00:01.00]ni"}""")
        val converted = QrcLyricConverter.convert(body) { cipher -> if (cipher == "X") "<L LyricContent=\"[1000,500]你(1000,500)\"/>" else cipher }
        val lyrics = LyricParser.parse(converted)
        assertTrue(lyrics.wordSynced)
        assertEquals("你", lyrics.lines.single().text)
        assertEquals("Hi", lyrics.lines.single().translation)
        assertEquals("ni", lyrics.lines.single().romanization)
    }

    @Test
    fun failedFieldsAreDroppedIndependently() {
        val body = json("""{"code":200,"qrc":true,"lyric":"BAD","trans":"[00:01.00]Hi","roma":""}""")
        val converted = QrcLyricConverter.convert(body) { cipher -> if (cipher == "BAD") throw IllegalArgumentException("bad") else cipher }
        assertFalse(converted.containsKey("yrc"))
        assertTrue(converted.containsKey("tlyric"))
        assertFalse(converted.containsKey("romalrc"))
    }

    @Test
    fun nonSuccessCodeMeansUncollected() {
        val lyrics = LyricParser.parse(QrcLyricConverter.convert(json("""{"code":404}""")) { it })
        assertTrue(lyrics.lines.isEmpty())
        assertNull(lyrics.lines.firstOrNull())
    }

    @Test
    fun wordTextThatLooksLikeTimingStaysIntact() {
        val body = json("""{"code":200,"qrc":true,"lyric":"X"}""")
        val converted = QrcLyricConverter.convert(body) { "<L LyricContent=\"[0,1000]a(100,200,0)b(0,1000)\"/>" }
        val line = LyricParser.parse(converted).lines.single()
        assertEquals("a(100,200,0)b", line.text)
        assertEquals(1, line.words.size)
    }

    @Test
    fun onlyWholeLinePlaceholdersAreRemovedFromTranslations() {
        val body = json("""{"code":200,"qrc":true,"lyric":"X","trans":"T"}""")
        val converted = QrcLyricConverter.convert(body) { cipher ->
            if (cipher == "X") "<L LyricContent=\"[1000,500]你(1000,500)\"/>" else "[00:01.00]访问https://example.com\n[00:03.00]//"
        }
        assertEquals("访问https://example.com", LyricParser.parse(converted).lines.single().translation)
    }

    @Test
    fun missingQqTranslationAndRomanizationAreBorrowedFromNetease() {
        val body = json("""{"code":200,"qrc":true,"lyric":"X","trans":"","roma":""}""")
        val netease = json("""{"code":200,"tlyric":{"lyric":"[00:01.00]译文"},"romalrc":{"lyric":"[00:01.00]roma"}}""")
        val converted = QrcLyricConverter.convert(body, netease) { "<L LyricContent=\"[1000,500]你(1000,500)\"/>" }
        val line = LyricParser.parse(converted).lines.single()
        assertEquals("译文", line.translation)
        assertEquals("roma", line.romanization)
    }

    @Test
    fun cancellationIsNotSwallowed() {
        val body = json("""{"code":200,"qrc":true,"lyric":"X"}""")
        kotlin.test.assertFailsWith<kotlin.coroutines.cancellation.CancellationException> {
            QrcLyricConverter.convert(body) { throw kotlin.coroutines.cancellation.CancellationException("stop") }
        }
    }

    private fun json(source: String) = Json.parseToJsonElement(source) as JsonObject
}
