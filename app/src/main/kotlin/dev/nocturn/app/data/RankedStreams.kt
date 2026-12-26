package dev.nocturn.app.data

import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType

data class AudioStream(
    val url: String,
    val reportedQuality: AudioQuality?,
    val requestedQuality: AudioQuality,
    /** Linear sample peak reported for this exact rendition, when the provider supplies it. */
    val peakLinear: Double? = null,
    val trial: Boolean = false,
)

internal suspend fun MusicRepository.rankedStreams(
    ids: List<Long>,
    order: List<AudioQuality>,
    immerseType: ImmerseType?,
    unblock: Boolean,
): Map<Long, AudioStream> {
    val ranks = order.withIndex().associate { it.value to it.index }
    val best = mutableMapOf<Long, AudioStream>()
    val tracks = ids.filter { it > 0 }.distinct()
    for ((rank, quality) in order.withIndex()) {
        // Reuse lower tiers already returned by the provider once their turn arrives.
        val missing = tracks.filter { (ranks[best[it]?.reportedQuality] ?: Int.MAX_VALUE) > rank }
        if (missing.isEmpty()) break
        for ((id, stream) in streamCandidates(missing, quality, immerseType, unblock)) {
            val actualRank = ranks[stream.reportedQuality]
            if (stream.reportedQuality != null && actualRank == null) continue
            val previous = best[id]
            if (previous == null || (actualRank ?: Int.MAX_VALUE) < (ranks[previous.reportedQuality] ?: Int.MAX_VALUE)) {
                best[id] = stream
            }
        }
    }
    return best
}
