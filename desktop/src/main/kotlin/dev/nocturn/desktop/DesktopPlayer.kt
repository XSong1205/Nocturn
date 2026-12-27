package dev.nocturn.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.localapi.client.AudioQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.file.Files

internal enum class PlayMode(val label: String) {
    Order("顺序播放"), Loop("列表循环"), Single("单曲循环"), Shuffle("随机播放"),
}

internal class DesktopPlayer(
    private val scope: CoroutineScope,
    private val music: Music,
    private val notify: (String) -> Unit,
    initialPreferences: PlayerPreferences = PlayerPreferences(),
    private val initialTracks: () -> List<Track>,
) : AutoCloseable {
    var onPlayRequest: () -> Unit = {}
    var onPlayed: (Track) -> Unit = {}
    var onPreferencesChanged: (PlayerPreferences) -> Unit = {}
    /** Lets private roaming wait for its next batch instead of wrapping into old songs. */
    var onNextGuard: (() -> Boolean)? = null
    private var preferences by mutableStateOf(initialPreferences)

    private fun update(value: PlayerPreferences) {
        if (preferences == value) return
        preferences = value
        onPreferencesChanged(value)
    }

    var mode: PlayMode
        get() = preferences.mode
        set(value) = update(preferences.copy(mode = value))
    var quality: AudioQuality
        get() = preferences.quality
        set(value) = update(preferences.copy(quality = value))

    private var pendingNext: Track? = null
    private val audio = DesktopAudio()
    private var playback: Job? = null
    private var queueRequest: Job? = null
    var loadingQueue by mutableStateOf(false)
        private set
    var active by mutableStateOf(false)
        private set
    var queue by mutableStateOf(emptyList<Track>())
        private set
    var current by mutableStateOf<Track?>(null)
        private set
    private var lyricRequest: Job? = null
    var lyrics by mutableStateOf<Lyrics?>(null)
        private set
    var lyricsFailed by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var trial by mutableStateOf(false)
        private set
    var progress by mutableStateOf(AudioProgress(0, 0, false))
        private set
    val playing by androidx.compose.runtime.derivedStateOf { progress.playing }
    val positionMs get() = progress.positionMs
    val durationMs get() = progress.durationMs
    val volume get() = preferences.volume
    val muted get() = preferences.muted
    val speed get() = preferences.speed
    var showTranslation: Boolean
        get() = preferences.translation
        set(value) = update(preferences.copy(translation = value))
    var showRomanization: Boolean
        get() = preferences.romanization
        set(value) = update(preferences.copy(romanization = value))
    var stopAtEnd by mutableStateOf(false)
        private set
    var sleepMinutes by mutableStateOf(0)
        private set
    var sleepSeconds by mutableStateOf(0)
        private set
    private var timer: Job? = null

    fun setPlaybackSpeed(value: Float) {
        require(value in 0.5f..2f)
        update(preferences.copy(speed = value))
        audio.setSpeed(value)
    }

    fun cancelSleep() {
        timer?.cancel()
        timer = null
        stopAtEnd = false
        sleepMinutes = 0
        sleepSeconds = 0
    }

    fun sleepAfterSong() {
        cancelSleep()
        stopAtEnd = true
    }

    fun sleepIn(minutes: Int) {
        require(minutes in 1..90)
        cancelSleep()
        sleepMinutes = minutes
        sleepSeconds = minutes * 60
        val deadline = System.nanoTime() + sleepSeconds * 1_000_000_000L
        timer = scope.launch {
            while (sleepSeconds > 0) {
                delay(1000)
                sleepSeconds = ((deadline - System.nanoTime() + 999_999_999L) / 1_000_000_000L)
                    .coerceAtLeast(0L).toInt()
            }
            sleepMinutes = 0
            if (loading) {
                playback?.cancel()
                audio.stop()
                active = false
                loading = false
            } else if (active) audio.pause()
            notify("定时结束，已停止播放")
        }
    }

    fun setVolume(value: Float) {
        val level = value.coerceIn(0f, 1f)
        update(preferences.copy(volume = level, muted = level == 0f))
        audio.setVolume(level)
    }

    fun toggleMute() {
        update(preferences.copy(muted = !muted, volume = if (muted && volume == 0f) 0.65f else volume))
        audio.setVolume(if (muted) 0f else volume)
    }

    fun snapshot(includeOnline: Boolean = true): QueueSnapshot? {
        val tracks = if (includeOnline) queue else queue.filter { it.file != null }
        val now = current?.takeIf { it in tracks } ?: tracks.firstOrNull() ?: return null
        val duration = if (now == current) durationMs else now.durationMs
        val position = if (now == current && positionMs in 0 until duration) positionMs else 0L
        return QueueSnapshot(tracks, now.key, position, duration)
    }

    /** Init only. Do not start JavaFX, resolve stream URLs or play sound on application launch. */
    fun restore(snapshot: QueueSnapshot) {
        if (current != null) return
        val selected = snapshot.tracks.firstOrNull { it.key == snapshot.currentKey } ?: return
        queue = snapshot.tracks
        current = selected
        val duration = snapshot.durationMs.coerceAtLeast(0)
        val position = snapshot.positionMs.takeIf { it in 0 until duration } ?: 0L
        progress = AudioProgress(position, duration, false)
    }

    private fun resetLyrics() {
        lyricRequest?.cancel()
        lyricRequest = null
        lyrics = null
        lyricsFailed = false
    }

    /** Opening lyrics for a paused, restored song must not request its audio. */
    fun loadLyrics() {
        val track = current ?: return
        if (lyricRequest?.isActive == true || (lyrics != null && !lyricsFailed)) return
        lyricsFailed = false
        lyrics = null
        lyricRequest = scope.launch {
            try {
                val first = music.lyrics(track)
                ensureActive()
                lyrics = first
                val id = track.id
                if (id != null && first.lines.none { it.words.isNotEmpty() }) {
                    music.wordSyncedLyrics(id)?.let {
                        ensureActive()
                        lyrics = it
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ensureActive()
                if (lyrics == null) {
                    lyrics = Lyrics.EMPTY
                    lyricsFailed = true
                }
            }
        }
    }

    fun toggle() {
        when {
            loading -> return
            current == null -> {
                val tracks = initialTracks()
                if (tracks.isEmpty()) notify("请先选择歌曲或打开音频文件") else play(tracks.first(), tracks)
            }
            !active -> play(requireNotNull(current), queue, positionMs.takeIf { it < durationMs } ?: 0L)
            playing -> audio.pause()
            else -> audio.resume()
        }
    }

    fun seek(ms: Long) {
        val target = ms.coerceIn(0, durationMs)
        if (active) audio.seek(target)
        else if (!loading && current != null) progress = progress.copy(positionMs = target)
    }

    fun previous() = advance(-1)
    fun next() {
        if (onNextGuard?.invoke() == true) return
        advance(1)
    }

    /** Appends already resolved radio tracks without replacing the playing item. */
    fun appendToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val seen = queue.mapTo(hashSetOf()) { it.key }
        queue = queue + tracks.filter { seen.add(it.key) }
    }

    /** Advances inside the radio batch after its producer appended a replacement. */
    fun nextInQueue() = advance(1)

    private fun advance(step: Int, ended: Boolean = false) {
        if (queue.isEmpty()) return
        val index = queue.indexOf(current)
        val next = when {
            step > 0 && pendingNext != null -> requireNotNull(pendingNext)
            ended && mode == PlayMode.Single -> queue[index]
            mode == PlayMode.Shuffle && queue.size > 1 -> queue.filterNot { it == current }.random()
            ended && mode == PlayMode.Order && index == queue.lastIndex -> return
            else -> queue[(index + step).mod(queue.size)]
        }
        play(next, queue)
    }

    fun enqueue(track: Track, next: Boolean = false) {
        if (track.key == current?.key) {
            notify("正在播放这首歌")
            return
        }
        if (current == null) {
            play(track, listOf(track))
            return
        }
        val updated = queue.filterNot { it.key == track.key }.toMutableList()
        updated.add(if (next) updated.indexOf(current) + 1 else updated.size, track)
        queue = updated
        if (next) pendingNext = track else if (pendingNext == track) pendingNext = null
        notify(if (next) "已设为下一首" else "已加入队列末尾")
    }

    fun remove(track: Track) {
        val index = queue.indexOf(track)
        if (index == -1) return
        if (track == pendingNext) pendingNext = null
        queue = queue - track
        if (track != current) return
        if (queue.isNotEmpty()) {
            play(queue[index.mod(queue.size)], queue)
        } else {
            cancelQueueRequest()
            playback?.cancel()
            audio.stop()
            cancelSleep()
            current = null
            progress = AudioProgress(0, 0, false)
            active = false
            loading = false
            resetLyrics()
        }
    }

    fun clearOnlineQueue() {
        cancelQueueRequest()
        if (queue.none { it.id != null }) return
        queue = queue.filter { it.file != null }
        if (pendingNext?.id != null) pendingNext = null
        if (current?.id == null) return
        playback?.cancel()
        audio.stop()
        cancelSleep()
        current = queue.firstOrNull()
        progress = AudioProgress(0, 0, false)
        active = false
        loading = false
        trial = false
        resetLyrics()
    }

    private fun cancelQueueRequest() {
        queueRequest?.cancel()
        queueRequest = null
        loadingQueue = false
    }

    // Keep the first song responsive. Loading later pages must survive skipping within this
    // queue, but never replace the current selection or reinsert a track the user removed.
    private fun appendPages(ids: List<Long>) {
        loadingQueue = true
        queueRequest = scope.launch {
            try {
                val seen = queue.mapTo(hashSetOf()) { it.key }
                for (batch in ids.chunked(200)) {
                    val tracks = music.tracksInOrder(batch)
                    ensureActive()
                    queue.mapTo(seen) { it.key }
                    val available = tracks.filter { seen.add(it.key) }
                    if (available.isNotEmpty()) queue = queue + available
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                notify("后续歌曲加载失败，已保留当前队列")
            } finally {
                if (isActive) loadingQueue = false
            }
        }
    }

    fun play(
        track: Track,
        tracks: List<Track>,
        startPositionMs: Long = 0,
        remainingIds: List<Long> = emptyList(),
    ) {
        if (tracks !== queue || remainingIds.isNotEmpty()) cancelQueueRequest()
        onPlayRequest()
        playback?.cancel()
        audio.stop()
        active = false
        val duration = if (startPositionMs > 0 && current == track) durationMs else track.durationMs
        progress = AudioProgress(startPositionMs, duration, false)
        loading = true
        trial = false
        pendingNext = null
        if (current?.key != track.key) resetLyrics()
        current = track
        queue = tracks
        if (remainingIds.isNotEmpty()) appendPages(remainingIds)
        loadLyrics()

        fun failed(message: String) {
            loading = false
            active = false
            progress = progress.copy(playing = false)
            notify(message)
        }

        playback = scope.launch {
            val source = try {
                music.source(track, quality)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ensureActive()
                failed("无法获取音频，请检查网络并重试")
                return@launch
            }
            ensureActive()
            if (source == null) {
                failed("这首歌暂时无法播放，请试试其他歌曲")
                return@launch
            }
            trial = source.trial
            val temporary = if (source.uri.scheme == "https") {
                val suffix = if (source.uri.path.endsWith(".m4a", ignoreCase = true)) ".m4a" else ".mp3"
                val file = try {
                    Files.createTempFile("nocturn-audio-${ProcessHandle.current().pid()}-", suffix)
                } catch (_: java.io.IOException) {
                    failed("无法写入音频缓存，请检查目录权限和可用空间")
                    return@launch
                }
                try {
                    preparePlaybackFile(source.uri, file)
                    ensureActive()
                    file
                } catch (failure: Exception) {
                    if (!file.toFile().delete()) file.toFile().deleteOnExit()
                    if (failure is CancellationException) throw failure
                    ensureActive()
                    failed("无法加载音频，请检查网络和可用空间后重试")
                    return@launch
                }
            } else null
            audio.play(
                temporary?.toUri() ?: source.uri, if (muted) 0f else volume,
                temporaryFile = temporary,
                speed = speed,
                startPositionMs = startPositionMs,
                onUpdate = {
                    progress = it
                    if (it.playing && !active) {
                        active = true
                        onPlayed(track)
                    }
                    loading = !active
                },
                onEnd = {
                    active = false
                    loading = false
                    progress = progress.copy(positionMs = durationMs, playing = false)
                    if (stopAtEnd) {
                        cancelSleep()
                        notify("本首已播完，已停止播放")
                    } else advance(1, ended = true)
                },
                onError = { failed("播放失败，请检查音源和音频设备后重试") },
            )
        }
    }

    override fun close() {
        cancelSleep()
        cancelQueueRequest()
        lyricRequest?.cancel()
        playback?.cancel()
        audio.close()
    }
}
