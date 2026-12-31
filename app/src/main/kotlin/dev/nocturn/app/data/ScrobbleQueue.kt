package dev.nocturn.app.data

import dev.nocturn.localapi.client.AudioQuality
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * One durable unit of listening history. `end == null` means the round is still open and is
 * only being checkpointed; a closed entry is a pending NCBL upload. Neither form stores cookies.
 */
internal data class PendingScrobble(
    val roundId: String,
    val draft: ScrobbleDraft,
    val playedMs: Long,
    val end: ScrobbleEnd?,
    val queuedAtMs: Long,
    val attempts: Int = 0,
    val nextAttemptAtMs: Long = 0L,
    /** PLV receipt already confirmed; the next retry only sends the missing PLD file. */
    val plvAccepted: Boolean = false,
) {
    val closed: Boolean get() = end != null
}

/**
 * Account-isolated scrobble outbox and active-round journal. Files live under the host's
 * private data directory (`account-<uid>.json`); the null directory is an in-memory store used
 * by tests and by platforms that never report listening history. All mutations are serialized.
 */
internal class ScrobbleQueue(private val directory: File?) {
    private val mutex = Mutex()
    private val memory = mutableMapOf<Long, MutableList<PendingScrobble>>()

    suspend fun checkpoint(
        accountId: Long,
        roundId: String,
        draft: ScrobbleDraft,
        playedMs: Long,
        nowMs: Long,
    ): Boolean = mutex.withLock {
        if (!validAccount(accountId) || roundId.isBlank() || draft.songId <= 0L) return@withLock false
        val entries = readLocked(accountId)
        val index = entries.indexOfFirst { it.roundId == roundId }
        if (index >= 0) {
            val existing = entries[index]
            // A late checkpoint must never reopen or overwrite an already finished round.
            if (existing.closed) return@withLock false
            entries[index] = existing.copy(
                draft = draft,
                playedMs = playedMs.coerceAtLeast(0L),
            )
        } else {
            entries.add(
                PendingScrobble(
                    roundId = roundId,
                    draft = draft,
                    playedMs = playedMs.coerceAtLeast(0L),
                    end = null,
                    queuedAtMs = nowMs,
                ),
            )
        }
        trim(entries, nowMs)
        writeLocked(accountId, entries)
        true
    }

    /** Idempotently closes a round. Returns true when there is a persisted closed entry. */
    suspend fun finish(
        accountId: Long,
        roundId: String,
        draft: ScrobbleDraft,
        playedMs: Long,
        end: ScrobbleEnd,
        nowMs: Long,
    ): Boolean = mutex.withLock {
        if (!validAccount(accountId) || roundId.isBlank() || draft.songId <= 0L) return@withLock false
        val entries = readLocked(accountId)
        val index = entries.indexOfFirst { it.roundId == roundId }
        if (index >= 0 && entries[index].closed) return@withLock true
        if (playedMs < MIN_REPORTED_PLAYED_MS) {
            if (index >= 0) {
                entries.removeAt(index)
                writeLocked(accountId, entries)
            }
            return@withLock false
        }
        if (index >= 0) {
            val existing = entries[index]
            entries[index] = existing.copy(
                draft = draft,
                playedMs = playedMs,
                end = end,
                attempts = 0,
                nextAttemptAtMs = nowMs,
                plvAccepted = false,
            )
        } else {
            entries.add(
                PendingScrobble(
                    roundId = roundId,
                    draft = draft,
                    playedMs = playedMs,
                    end = end,
                    queuedAtMs = nowMs,
                    attempts = 0,
                    nextAttemptAtMs = nowMs,
                    plvAccepted = false,
                ),
            )
        }
        trim(entries, nowMs)
        writeLocked(accountId, entries)
        true
    }

    suspend fun discardOpen(accountId: Long, roundId: String) = mutex.withLock {
        if (!validAccount(accountId)) return@withLock
        val entries = readLocked(accountId)
        if (entries.removeAll { it.roundId == roundId && !it.closed }) {
            writeLocked(accountId, entries)
        }
    }

    /**
     * Finalizes checkpoints whose owning process is gone. Rounds still live in this process are
     * left untouched so periodic recovery calls can never split an active listen.
     */
    suspend fun recoverOpen(accountId: Long, liveRoundIds: Set<String>, nowMs: Long): Int = mutex.withLock {
        if (!validAccount(accountId)) return@withLock 0
        val entries = readLocked(accountId)
        var recovered = 0
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.closed || entry.roundId in liveRoundIds) continue
            if (entry.playedMs < MIN_REPORTED_PLAYED_MS) {
                iterator.remove()
                continue
            }
            val index = entries.indexOf(entry)
            entries[index] = entry.copy(
                end = ScrobbleEnd.Interrupted,
                nextAttemptAtMs = nowMs,
                attempts = 0,
            )
            recovered++
        }
        trim(entries, nowMs)
        writeLocked(accountId, entries)
        recovered
    }

    suspend fun ready(accountId: Long, nowMs: Long, force: Boolean): List<PendingScrobble> = mutex.withLock {
        if (!validAccount(accountId)) return@withLock emptyList()
        val entries = readLocked(accountId)
        val before = entries.size
        trim(entries, nowMs)
        if (entries.size != before) writeLocked(accountId, entries)
        entries
            .asSequence()
            .filter { it.closed }
            .filter { force || it.nextAttemptAtMs <= nowMs }
            .sortedBy { it.queuedAtMs }
            .take(MAX_UPLOADS_PER_FLUSH)
            .toList()
    }

    suspend fun remove(accountId: Long, roundId: String) = mutex.withLock {
        if (!validAccount(accountId)) return@withLock
        val entries = readLocked(accountId)
        if (entries.removeAll { it.roundId == roundId }) writeLocked(accountId, entries)
    }

    suspend fun markFailed(
        accountId: Long,
        roundId: String,
        attempts: Int,
        nextAttemptAtMs: Long,
        plvAccepted: Boolean? = null,
    ) = mutex.withLock {
        if (!validAccount(accountId)) return@withLock
        val entries = readLocked(accountId)
        val index = entries.indexOfFirst { it.roundId == roundId && it.closed }
        if (index < 0) return@withLock
        entries[index] = entries[index].copy(
            attempts = attempts.coerceAtLeast(1),
            nextAttemptAtMs = nextAttemptAtMs,
            plvAccepted = plvAccepted ?: entries[index].plvAccepted,
        )
        writeLocked(accountId, entries)
    }

    suspend fun contains(accountId: Long, roundId: String): Boolean = mutex.withLock {
        validAccount(accountId) && readLocked(accountId).any { it.roundId == roundId }
    }

    suspend fun pendingCount(accountId: Long): Int = mutex.withLock {
        if (!validAccount(accountId)) 0 else readLocked(accountId).count { it.closed }
    }

    private fun trim(entries: MutableList<PendingScrobble>, nowMs: Long): MutableList<PendingScrobble> {
        entries.removeAll { entry ->
            nowMs >= entry.queuedAtMs && nowMs - entry.queuedAtMs > MAX_AGE_MS
        }
        // Prefer dropping the oldest finished uploads; an open round is the one currently playing.
        while (entries.size > MAX_ENTRIES) {
            val oldestClosed = entries.indexOfFirst { it.closed }
            if (oldestClosed < 0) break
            entries.removeAt(oldestClosed)
        }
        while (entries.size > MAX_ENTRIES) entries.removeAt(0)
        return entries
    }

    private fun readLocked(accountId: Long): MutableList<PendingScrobble> {
        val dir = directory ?: return memory.getOrPut(accountId) { mutableListOf() }
        val file = File(dir, fileName(accountId))
        if (!file.isFile) return mutableListOf()
        val text = runCatching { file.readText() }.getOrNull() ?: return mutableListOf()
        return runCatching { decode(text) }.getOrNull().orEmpty().toMutableList()
    }

    private fun writeLocked(accountId: Long, entries: List<PendingScrobble>) {
        val dir = directory
        if (dir == null) {
            memory[accountId] = entries.toMutableList()
            return
        }
        dir.mkdirs()
        val file = File(dir, fileName(accountId))
        if (entries.isEmpty()) {
            if (file.isFile) file.delete()
            return
        }
        val temp = File(dir, "${file.name}.tmp")
        temp.writeText(encode(entries))
        try {
            moveIntoPlace(temp, file)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun moveIntoPlace(temp: File, target: File) {
        // Shared with desktop JVM, where android.os.Build is unavailable; java.nio.file needs API 26+.
        val supportsNioMove = runCatching {
            Class.forName("android.os.Build\$VERSION").getField("SDK_INT").getInt(null) >= 26
        }.getOrDefault(true)
        if (supportsNioMove) {
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            return
        }
        // API 24–25: rename is atomic within one directory; fall back to a copy if it fails.
        if (!temp.renameTo(target)) {
            target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
            }
        }
    }

    private fun validAccount(accountId: Long) = accountId > 0L

    private fun fileName(accountId: Long) = "account-$accountId.json"

    private fun encode(entries: List<PendingScrobble>): String = buildJsonObject {
        put("version", FORMAT_VERSION)
        put("entries", JsonArray(entries.map(::encodeEntry)))
    }.toString()

    private fun encodeEntry(entry: PendingScrobble): JsonObject = buildJsonObject {
        put("roundId", entry.roundId)
        put("playedMs", entry.playedMs)
        put("end", entry.end?.wireValue?.let { value -> JsonPrimitive(value) } ?: JsonNull)
        put("queuedAtMs", entry.queuedAtMs)
        put("attempts", entry.attempts)
        put("nextAttemptAtMs", entry.nextAttemptAtMs)
        put("plvAccepted", entry.plvAccepted)
        put("draft", buildJsonObject {
            val draft = entry.draft
            put("songId", draft.songId)
            put("totalSeconds", draft.totalSeconds?.let { value -> JsonPrimitive(value) } ?: JsonNull)
            put("sourceId", draft.sourceId?.let { value -> JsonPrimitive(value) } ?: JsonNull)
            put("source", draft.source)
            put("songName", draft.songName?.let { value -> JsonPrimitive(value) } ?: JsonNull)
            put("artistName", draft.artistName?.let { value -> JsonPrimitive(value) } ?: JsonNull)
            put("fee", draft.fee?.let { value -> JsonPrimitive(value) } ?: JsonNull)
            put("level", draft.level?.value?.let { value -> JsonPrimitive(value) } ?: JsonNull)
            put("deviceName", draft.deviceName?.let { value -> JsonPrimitive(value) } ?: JsonNull)
        })
    }

    private fun decode(text: String): List<PendingScrobble> {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val array = root["entries"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element -> (element as? JsonObject)?.let(::decodeEntry) }
    }

    private fun decodeEntry(value: JsonObject): PendingScrobble? {
        val draftObject = value["draft"] as? JsonObject ?: return null
        val roundId = value.text("roundId")?.takeIf { it.isNotBlank() } ?: return null
        val playedMs = value.text("playedMs")?.toLongOrNull()?.takeIf { it >= 0L } ?: return null
        val end = value.text("end")?.let { wire ->
            ScrobbleEnd.entries.firstOrNull { it.wireValue == wire }
        } ?: if (value["end"] != null && value["end"] != JsonNull) return null else null
        val draft = ScrobbleDraft(
            songId = draftObject.text("songId")?.toLongOrNull()?.takeIf { it > 0L } ?: return null,
            totalSeconds = draftObject.text("totalSeconds")?.toIntOrNull()?.takeIf { it > 0 },
            sourceId = draftObject.text("sourceId")?.toLongOrNull()?.takeIf { it > 0L },
            source = draftObject.text("source")?.takeIf { it.isNotBlank() } ?: "song",
            songName = draftObject.text("songName"),
            artistName = draftObject.text("artistName"),
            fee = draftObject.text("fee")?.toIntOrNull(),
            level = draftObject.text("level")?.let { name -> AudioQuality.entries.firstOrNull { it.value == name } },
            deviceName = draftObject.text("deviceName"),
        )
        return PendingScrobble(
            roundId = roundId,
            draft = draft,
            playedMs = playedMs,
            end = end,
            queuedAtMs = value.text("queuedAtMs")?.toLongOrNull() ?: 0L,
            attempts = value.text("attempts")?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            nextAttemptAtMs = value.text("nextAttemptAtMs")?.toLongOrNull() ?: 0L,
            plvAccepted = value.text("plvAccepted") == "true",
        )
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

    private companion object {
        const val FORMAT_VERSION = 1
        const val MAX_ENTRIES = 500
        const val MAX_UPLOADS_PER_FLUSH = 20
        const val MIN_REPORTED_PLAYED_MS = 500L
        const val MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
    }
}
