package dev.nocturn.localapi.client

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.coroutines.cancellation.CancellationException

/**
 * Format conversion layer for QQ Music. It turns the raw /api/qq/lyric/qrc response (hex ciphertext in
 * lyric / trans / roma) into the NetEase-shaped body that [LyricParser.parse] already understands
 * (yrc / tlyric / romalrc), so both sources share one pairing path.
 * Every field is converted independently: a field that is missing or fails to decrypt is omitted, and a missing
 * translation / romanization is borrowed from [fallback] (the raw NetEase lyric body) when one is supplied.
 * The roma payload format has not been verified against real data; it is assumed to be plain LRC like trans.
 */
object QrcLyricConverter {
    private val qrcLine = Regex("^\\[(\\d+),(\\d+)](.*)$")
    private val qrcWord = Regex("(.*?)\\((\\d+),(\\d+)\\)")
    private val entity = Regex("&(?:amp|lt|gt|quot|#39|apos);")
    private val timestamps = Regex("\\[[^\\]]*]")
    private val titleArtistSeparator = Regex("\\s[-–—－]\\s")
    private val creditLabel = Regex("^([^:：]{1,48})[:：]")
    private val latinWord = Regex("[a-z]+")

    /** Labels used by QQ credit rows in the intro, for example `词：`, `编曲：`, `Recording Engineer：`. */
    private val creditRoles = setOf(
        "lyric", "lyrics", "lyricist", "composer", "composed", "composition", "written", "writer", "writers",
        "producer", "producers", "produced", "production", "arranger", "arranged", "arrangement", "arrange",
        "programming", "programmed", "programmer", "program", "programs",
        "mix", "mixer", "mixing", "mixed", "master", "mastering", "mastered",
        "engineer", "engineers", "engineered", "recording", "recorded", "record", "technician", "assistant",
        "vocal", "vocals", "voice", "voices", "background", "harmony", "harmonies", "choir", "chorus",
        "drum", "drums", "percussion", "bass", "guitar", "guitars", "piano", "keyboard", "keyboards", "keys",
        "synth", "synths", "synthesizer", "synthesizers", "string", "strings", "horn", "horns", "brass",
        "pad", "pads", "flute", "violin", "viola", "cello", "orchestra", "orchestral", "conductor", "band",
        "art", "artwork", "design", "designer", "illustration", "illustrator", "photography", "photographer",
        "stylist", "styling", "makeup", "hair", "wardrobe", "choreography", "choreographer", "director",
        "management", "manager", "publisher", "publishing", "copyright", "label", "studio", "studios",
        "marketing", "promotion", "distribution", "legal", "agency", "booking", "publicity", "press",
        "thanks", "acknowledgement", "acknowledgments", "executive", "associate", "additional",
        "supervisor", "supervised", "coordinator", "coordinated", "op", "sp",
    )

    private val creditRoleText = listOf(
        "作词", "作詞", "作曲", "词曲", "詞曲", "编曲", "編曲", "填词", "填詞", "词", "詞", "曲", "词版权", "曲版权",
        "制作", "製作", "监制", "監製", "总监", "總監", "统筹", "統籌", "企划", "企劃", "策划", "策劃",
        "出品", "发行", "發行", "版权", "版權", "录音", "錄音", "混音", "母带", "母帶", "后期", "後期",
        "和声", "和聲", "合声", "合聲", "伴唱", "合唱", "童声", "童聲", "人声", "人聲", "配唱", "声乐", "聲樂", "演唱",
        "吉他", "贝斯", "貝斯", "鼓", "键盘", "鍵盤", "钢琴", "鋼琴", "弦乐", "弦樂", "合成器", "编程", "編程",
        "编写", "編寫", "音序", "助理", "工程师", "工程師", "音乐", "音樂", "乐队", "樂隊", "演奏",
        "制作人", "製作人", "编曲人", "監製人", "监制人", "出品人", "发行人", "發行人",
        "混音师", "混音師", "录音师", "錄音師", "录音棚", "錄音棚", "工作室", "厂牌", "廠牌",
        "版权管理", "版权方", "版权管理方", "录音作品", "联合出品", "聯合出品", "特别鸣谢", "特別鳴謝", "鸣谢", "鳴謝", "感谢", "感謝",
    )

    private val legalNotice = Regex(
        "未经.{0,12}(许可|授权|允許|允许|同意)|未經.{0,12}(許可|授權|允許|同意)|" +
            "不得.{0,4}(翻唱|翻录|錄|使用|传播|傳播|转载|轉載|复制|複製|下载|下載)|" +
            "禁止.{0,4}(翻唱|翻录|使用|传播|转载)|违者必究|違者必究|版权所有|版權所有|著作权|著作權|" +
            "版权归|版權歸|请支持正版|請支持正版|all rights reserved|unauthorized|" +
            "do not (reproduce|copy|distribute)|©",
        RegexOption.IGNORE_CASE,
    )

    fun convert(
        response: JsonObject,
        fallback: JsonObject? = null,
        decrypt: (String) -> String = QrcDecryptor::decrypt,
    ): JsonObject {
        val code = (response["code"] as? JsonPrimitive)?.intOrNull
        if (code != 200) {
            return buildJsonObject {
                put("code", JsonPrimitive(200))
                put("uncollected", JsonPrimitive(true))
            }
        }
        val wordSynced = (response["qrc"] as? JsonPrimitive)?.booleanOrNull == true
        val yrc = if (wordSynced) {
            qrcToYrc(extractLyricContent(tryDecrypt(field(response, "lyric"), decrypt)))
        } else {
            ""
        }
        val trans = plain(response, "trans", decrypt).ifBlank { borrowed(fallback, "ytlrc", "tlyric") }
        val roma = plain(response, "roma", decrypt).ifBlank { borrowed(fallback, "yromalrc", "romalrc") }
        return buildJsonObject {
            put("code", JsonPrimitive(200))
            if (yrc.isNotEmpty()) put("yrc", lyricObject(yrc))
            if (trans.isNotBlank()) put("tlyric", lyricObject(trans))
            if (roma.isNotBlank()) put("romalrc", lyricObject(roma))
        }
    }

    /** Cuts the LyricContent value out of the decrypted XML without an XML parser (values may hold raw quotes). */
    fun extractLyricContent(xml: String): String {
        val marker = "LyricContent=\""
        val begin = xml.indexOf(marker)
        if (begin < 0) return ""
        val start = begin + marker.length
        val end = xml.lastIndexOf("\"/>")
        return if (end < start) "" else xml.substring(start, end)
    }

    /**
     * QRC lines look like `[lineStart,lineDur]word(wordStart,wordDur)...` (time after the word). They are rewritten as
     * NetEase YRC `[lineStart,lineDur](wordStart,wordDur,0)word...` with absolute milliseconds. Parentheses inside word
     * text are replaced by private-use characters so they can never be mistaken for timing markers; LyricParser.parseYrc
     * restores them. Header tags and lines without words are dropped.
     *
     * QQ also puts the song title / artist and the production credits into the timed intro as ordinary lines. They are
     * not sung, so a leading metadata block is dropped before the first vocal line. Otherwise the first vocal starts
     * too early for the lyrics view to recognise a long intro and show its breathing dots. The block stops at the first
     * real lyric; a colon or a credit word later in the song is never filtered.
     */
    fun qrcToYrc(qrc: String): String {
        val title = header(qrc, "ti")
        val artist = header(qrc, "ar")
        var inIntroMetadata = true
        val converted = mutableListOf<String>()
        for (raw in qrc.lineSequence()) {
            val line = qrcLine.matchEntire(raw.trim()) ?: continue
            val start = line.groupValues[1].toLongOrNull() ?: continue
            val duration = line.groupValues[2].toLongOrNull() ?: continue
            val words = qrcWord.findAll(line.groupValues[3]).mapNotNull { match ->
                val wordStart = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
                val wordDuration = match.groupValues[3].toLongOrNull() ?: return@mapNotNull null
                QrcTimedWord(wordStart, wordDuration, unescape(match.groupValues[1]))
            }.toList()
            if (words.isEmpty()) continue
            if (inIntroMetadata) {
                val text = words.joinToString("") { it.text }
                if (isIntroMetadata(text, title, artist)) continue
                inIntroMetadata = false
            }
            converted += "[$start,$duration]" + words.joinToString("") { word ->
                "(${word.start},${word.duration},0)" + escapeParens(word.text)
            }
        }
        return converted.joinToString("\n")
    }

    private data class QrcTimedWord(val start: Long, val duration: Long, val text: String)

    private fun header(qrc: String, name: String): String {
        val prefix = "[$name:"
        return qrc.lineSequence().map { it.trim() }.firstNotNullOfOrNull { line ->
            if (line.startsWith(prefix) && line.endsWith(']') && line.length > prefix.length) {
                unescape(line.substring(prefix.length, line.length - 1))
            } else {
                null
            }
        }.orEmpty()
    }

    private fun isIntroMetadata(text: String, title: String, artist: String): Boolean =
        isTitleArtistLine(text, title, artist) || isCreditLine(text) || legalNotice.containsMatchIn(text)

    /** Matches QQ's `song title - artist (alias)` banner, using the QRC `[ti:]` and `[ar:]` headers as the witnesses. */
    private fun isTitleArtistLine(text: String, title: String, artist: String): Boolean {
        if (title.isBlank() || artist.isBlank() || !titleArtistSeparator.containsMatchIn(text)) return false
        val normalizedText = normalize(text)
        val normalizedArtist = normalize(artist)
        if (normalizedArtist.isEmpty() || !normalizedText.contains(normalizedArtist)) return false
        val baseTitle = normalize(title.substringBefore('(').substringBefore('（'))
        val fullTitle = normalize(title)
        return (baseTitle.isNotEmpty() && normalizedText.startsWith(baseTitle)) ||
            (fullTitle.isNotEmpty() && normalizedText.startsWith(fullTitle))
    }

    /** A credit row is `role：value`; role vocabulary keeps sung lines such as `她说：...` out of the filter. */
    private fun isCreditLine(text: String): Boolean {
        val label = creditLabel.find(text.trim())?.groupValues?.get(1)?.trim().orEmpty()
        if (label.isEmpty()) return false
        if (creditRoleText.any { it in label }) return true
        return latinWord.findAll(label.lowercase()).any { it.value in creditRoles }
    }

    private fun normalize(value: String): String = value.filter { it.isLetterOrDigit() }.lowercase()

    private fun tryDecrypt(cipher: String, decrypt: (String) -> String): String = try {
        decrypt(cipher)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        ""
    }

    private fun plain(response: JsonObject, name: String, decrypt: (String) -> String): String {
        val cipher = field(response, name)
        if (cipher.isEmpty()) return ""
        // QQ uses a row whose whole body is "//" as the placeholder for lines without a translation.
        // Translation credits also carry a separate copyright notice, which is not a lyric either.
        return tryDecrypt(cipher, decrypt).removePrefix("\uFEFF").lineSequence()
            .filterNot {
                val text = timestamps.replace(it, "").trim()
                text == "//" || legalNotice.containsMatchIn(text)
            }
            .joinToString("\n")
    }

    private fun borrowed(fallback: JsonObject?, vararg names: String): String = names.firstNotNullOfOrNull { name ->
        ((fallback?.get(name) as? JsonObject)?.get("lyric") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }.orEmpty()

    private fun field(response: JsonObject, name: String): String =
        (response[name] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    private fun lyricObject(text: String) = buildJsonObject { put("lyric", JsonPrimitive(text)) }

    private fun escapeParens(text: String): String = text.replace('(', '\uE000').replace(')', '\uE001')

    private fun unescape(text: String): String = entity.replace(text) {
        when (it.value) {
            "&amp;" -> "&"
            "&lt;" -> "<"
            "&gt;" -> ">"
            "&quot;" -> '"'.toString()
            else -> "'"
        }
    }
}
