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
    fun leadingTitleArtistAndProductionCreditsAreNotLyrics() {
        val source = """
            [ti:晴天 (《不能说的秘密》电影插曲)]
            [ar:周杰伦]
            [0,2250]晴(0,160)天(160,160) (320,160)-(480,160) (640,160)周(800,160)杰(960,160)伦(1120,160)
            [2250,2250]词(2250,450)：(2700,450)周(3150,450)杰(3600,450)伦(4050,450)
            [4500,2250]编(4500,750)曲(5250,750)：(6000,750)周(6750,750)杰(7500,750)伦(8250,750)
            [6750,2250]制(6750,750)作(7500,750)人(8250,750)：(9000,750)周(9750,750)杰(10500,750)伦(11250,750)
            [11250,2250]Vocal(11250,500) Producer(11750,500)：(13000,500)A(15000,500)
            [13500,2250]OP(13500,750)：(14250,750)某某音乐
            [15750,2250]（(15750,500)未(16250,500)经(16750,500)许(17250,500)可(17750,500)，(18250,500)不(18750,500)得(19250,500)翻(19750,500)唱(20250,500)）(20750,500)
            [29264,3446]故(29264,390)事(29654,392)的(30046,448)小(30494,922)黄(31416,374)花(31790,504)
            [32710,3537]从(32710,452)出(33162,380)生(33542,537)那(34079,482)年(34561,183)就(34744,271)飘(35015,392)着(35407,434)
        """.trimIndent()
        val lines = LyricParser.parseYrc(QrcLyricConverter.qrcToYrc(source))
        assertEquals(listOf("故事的小黄花", "从出生那年就飘着"), lines.map { it.text })
        assertEquals(29264L, lines.first().startTimeMs)
        assertTrue(lines.first().startTimeMs > 5_000L, "The first vocal must leave a long intro for the breathing dots.")
    }

    @Test
    fun englishCreditsAreDroppedButColonLinesAfterTheFirstVocalSurvive() {
        val source = """
            [ti:Love Story]
            [ar:Taylor Swift]
            [0,4050]Love(0,648) (648,162)Story(810,810) (1620,162)-(1782,162) (1944,162)Taylor(2106,972) (3078,162)Swift(3240,810)
            [4050,4050]Lyrics(4050,578) (4628,578)by(5206,578)：(5784,578)Taylor(6362,578) (6940,578)Swift(7518,578)
            [8100,4050]Composed(8100,578) (8678,578)by(9256,578)：(9834,578)Taylor(10412,578) (10990,578)Swift(11568,578)
            [12150,4050]Produced(12150,368) (12518,368)by(12886,368)：(13254,368)Nathan(13622,368) (13990,368)Chapman(14358,368)
            [16206,3733]We(16206,240) (16446,304)were(16750,488) (17238,795)both(18033,267) (18300,244)young(18544,457)
            [20000,1000]她说：(20000,1000)
            [22000,2000]制作人：周杰伦(22000,2000)
        """.trimIndent()
        val lines = LyricParser.parseYrc(QrcLyricConverter.qrcToYrc(source))
        assertEquals(listOf("We were both young", "她说：", "制作人：周杰伦"), lines.map { it.text })
        assertEquals(16206L, lines.first().startTimeMs)
    }

    @Test
    fun laterCreditLookingLinesAreKeptWhenTheFirstLineIsAlreadyASongLyric() {
        val source = """
            [ti:Hello]
            [ar:Adele]
            [0,3000]Hello(0,3000)
            [3000,1000]编曲：某人(3000,1000)
        """.trimIndent()
        val lines = LyricParser.parseYrc(QrcLyricConverter.qrcToYrc(source))
        assertEquals(listOf("Hello", "编曲：某人"), lines.map { it.text })
    }

    @Test
    fun translationCopyrightNoticeIsNotAnIntroLyric() {
        val body = json("""{"code":200,"qrc":true,"lyric":"X","trans":"T"}""")
        val converted = QrcLyricConverter.convert(body) { cipher ->
            if (cipher == "X") {
                "<L LyricContent=\"[100,500]你(100,500)\"/>"
            } else {
                "[00:00.00]QQ音乐享有本翻译作品的著作权\n[00:00.10]//\n[00:00.10]你好"
            }
        }
        assertEquals("你好", LyricParser.parse(converted).lines.single().translation)
        assertFalse((converted["tlyric"] as JsonObject)["lyric"].toString().contains("著作权"))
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
