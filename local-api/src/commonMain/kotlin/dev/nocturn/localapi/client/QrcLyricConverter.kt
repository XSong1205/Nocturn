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
     */
    fun qrcToYrc(qrc: String): String = qrc.lineSequence().mapNotNull { raw ->
        val line = qrcLine.matchEntire(raw.trim()) ?: return@mapNotNull null
        val start = line.groupValues[1].toLongOrNull() ?: return@mapNotNull null
        val duration = line.groupValues[2].toLongOrNull() ?: return@mapNotNull null
        val words = qrcWord.findAll(line.groupValues[3]).mapNotNull { match ->
            val wordStart = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val wordDuration = match.groupValues[3].toLongOrNull() ?: return@mapNotNull null
            "($wordStart,$wordDuration,0)" + escapeParens(unescape(match.groupValues[1]))
        }.toList()
        if (words.isEmpty()) null else "[$start,$duration]" + words.joinToString("")
    }.joinToString("\n")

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
        return tryDecrypt(cipher, decrypt).removePrefix("\uFEFF").lineSequence()
            .filterNot { timestamps.replace(it, "").trim() == "//" }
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
