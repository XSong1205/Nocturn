package dev.nocturn.app.playback

import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType

/** Renewal parameters captured with the initial URL so a byte-range reopen requests the same quality. */
data class StreamRequest(
    val songId: Long,
    val quality: AudioQuality,
    val immerseType: ImmerseType?,
    val unblock: Boolean,
    val requestedAtMs: Long,
    val order: List<AudioQuality> = emptyList(),
    val reportedQuality: AudioQuality? = quality,
) {
    // Media3 passes the progressive item's custom key through the session into each DataSpec.
    // The key contains no signed URL or session credentials.
    internal fun toDataSourceKey(): String =
        "$KEY_PREFIX:$songId:${quality.value}:${immerseType?.value.orEmpty()}:$unblock:$requestedAtMs:" +
            order.joinToString(",") { it.value } + ":" + reportedQuality?.value.orEmpty()

    internal companion object {
        private const val KEY_PREFIX = "nocturn-stream-v1"

        fun fromDataSourceKey(key: String?): StreamRequest? {
            val parts = key?.split(':') ?: return null
            if (parts.size !in setOf(6, 8) || parts[0] != KEY_PREFIX) return null
            val songId = parts[1].toLongOrNull()?.takeIf { it > 0L } ?: return null
            val quality = AudioQuality.entries.firstOrNull { it.value == parts[2] } ?: return null
            val immerseType = if (parts[3].isEmpty()) null else {
                ImmerseType.entries.firstOrNull { it.value == parts[3] } ?: return null
            }
            val unblock = parts[4].toBooleanStrictOrNull() ?: return null
            val requestedAtMs = parts[5].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            val order = parts.getOrNull(6).orEmpty().split(',').mapNotNull { value ->
                AudioQuality.entries.find { it.value == value }
            }
            val reported = if (parts.size == 6) quality else AudioQuality.entries.find { it.value == parts[7] }
            return StreamRequest(songId, quality, immerseType, unblock, requestedAtMs, order, reported)
        }
    }
}
