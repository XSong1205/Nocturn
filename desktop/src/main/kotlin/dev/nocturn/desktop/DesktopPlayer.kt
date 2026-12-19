package dev.nocturn.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.toPlayerLyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.nio.file.Files

internal enum class PlayMode(val label: String) {
    Order("顺序播放"), Loop("列表循环"), Single("单曲循环"), Shuffle("随机播放"),
}

internal class DesktopPlayer(
    private val scope: CoroutineScope,
    private val music: Music,
    private val notify: (String) -> Unit,
    private val initialTracks: () -> List<Track>,
) : AutoCloseable {
    var onPlayRequest: () -> Unit = {}
    var onPlayed: (Track) -> Unit = {}
    var mode by mutableStateOf(PlayMode.Order)
    private var pendingNext: Track? = null
    private val audio = DesktopAudio()
    private var playback: Job? = null
    var active by mutableStateOf(false)
        private set
    var queue by mutableStateOf(emptyList<Track>())
        private set
    var current by mutableStateOf<Track?>(null)
        private set
    var lyrics by mutableStateOf<Lyrics?>(null)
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
    private var level by mutableStateOf(0.65f)
    val volume get() = level
    var muted by mutableStateOf(false)
        private set

    var showTranslation by mutableStateOf(true)
    var showRomanization by mutableStateOf(false)
    var speed by mutableStateOf(1f)
        private set
    var stopAtEnd by mutableStateOf(false)
        private set
    var sleepMinutes by mutableStateOf(0)
        private set
    var sleepSeconds by mutableStateOf(0)
        private set
    private var timer: Job? = null

    fun setPlaybackSpeed(value: Float) {
        require(value in 0.5f..2f)
        speed = value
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
        level = value.coerceIn(0f, 1f)
        muted = level == 0f
        audio.setVolume(level)
    }

    fun toggleMute() {
        muted = !muted
        if (!muted && level == 0f) level = 0.65f
        audio.setVolume(if (muted) 0f else level)
    }

    fun toggle() {
        when {
            loading -> return
            current == null -> {
                val tracks = initialTracks()
                if (tracks.isEmpty()) notify("请先选择歌曲或打开音频文件") else play(tracks.first(), tracks)
            }
            !active -> play(requireNotNull(current), queue)
            playing -> audio.pause()
            else -> audio.resume()
        }
    }

    fun seek(ms: Long) {
        if (active) audio.seek(ms.coerceIn(0, durationMs))
    }

    fun previous() = advance(-1)
    fun next() = advance(1)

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
            playback?.cancel()
            audio.stop()
            cancelSleep()
            current = null
            progress = AudioProgress(0, 0, false)
            active = false
            loading = false
            lyrics = null
        }
    }

    fun play(track: Track, tracks: List<Track>) {
        onPlayRequest()
        playback?.cancel()
        audio.stop()
        active = false
        progress = AudioProgress(0, track.durationMs, false)
        loading = true
        trial = false
        pendingNext = null
        current = track
        queue = tracks
        lyrics = null

        fun failed(message: String) {
            loading = false
            active = false
            progress = progress.copy(playing = false)
            notify(message)
        }

        playback = scope.launch {
            launch {
                lyrics = try {
                    music.lyrics(track).toPlayerLyrics().also { ensureActive() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    ensureActive()
                    Lyrics.EMPTY
                }
            }
            val source = try {
                music.source(track)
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
                onUpdate = {
                    if (it.playing && !active) {
                        active = true
                        onPlayed(track)
                    }
                    loading = !active
                    progress = it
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
        playback?.cancel()
        audio.close()
    }
}
