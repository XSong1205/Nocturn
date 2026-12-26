package dev.nocturn.desktop

import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.swing.SwingUtilities

/** Manual smoke test. Requires a Windows audio output device, but no network or music files. */
fun main() {
    val wav = Files.createTempFile("nocturn-audio-smoke-", ".wav")
    wav.toFile().deleteOnExit()
    val audio = DesktopAudio()
    val events = LinkedBlockingQueue<Any>()
    val wrongThread = AtomicBoolean()
    val lastPosition = AtomicLong(-1L)
    fun record(event: Any) {
        if (!SwingUtilities.isEventDispatchThread()) wrongThread.set(true)
        if (event is AudioProgress) lastPosition.set(event.positionMs)
        events.add(event)
    }

    fun await(step: String, matches: (Any) -> Boolean): Any {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(18)
        while (true) {
            val event = events.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)
                ?: error("Audio smoke timed out during $step")
            check(!wrongThread.get()) { "Playback callback outside Swing EDT" }
            check(event != "error") { "Media playback failed during $step. Check the Windows audio device." }
            if (matches(event)) return event
            check(event is AudioProgress) { "Unexpected event $event during $step" }
        }
    }

    try {
        val frames = 44_100 * 4
        val format = AudioFormat(44_100f, 16, 1, true, false)
        val silence = ByteArrayInputStream(ByteArray(frames * format.frameSize))
        AudioInputStream(silence, format, frames.toLong()).use {
            AudioSystem.write(it, AudioFileFormat.Type.WAVE, wav.toFile())
        }
        SwingUtilities.invokeAndWait {
            audio.play(wav.toUri(), 0f, { record("stale") }, { record("stale") }, { record("stale") })
            audio.play(wav.toUri(), 0f, ::record, { record("end") }, { record("error") })
        }
        await("start") {
            it is AudioProgress && it.playing && it.positionMs >= 150 && it.durationMs in 3900..4100
        }
        SwingUtilities.invokeAndWait { audio.setSpeed(1.5f) }
        await("speed change") { it is AudioProgress && it.playing && it.speed == 1.5f }
        SwingUtilities.invokeAndWait { audio.pause() }
        val paused = await("pause") { it is AudioProgress && !it.playing } as AudioProgress
        Thread.sleep(350)
        check(lastPosition.get() <= paused.positionMs + 100) { "Playback advanced while paused" }
        val seekStart = System.nanoTime()
        SwingUtilities.invokeAndWait {
            audio.seek(2_500)
            audio.setVolume(0.25f)
            audio.resume()
        }
        await("seek and resume") { it is AudioProgress && it.playing && it.positionMs in 2300..3200 }
        check(System.nanoTime() - seekStart < TimeUnit.MILLISECONDS.toNanos(1500)) {
            "Playback reached target without seeking"
        }
        await("completion") { it == "end" }
        SwingUtilities.invokeAndWait {
            audio.play(wav.toUri(), 0f, ::record, { record("end") }, { record("error") }, startPositionMs = 2_000)
        }
        val resumed = await("resume saved position") { it is AudioProgress && it.playing } as AudioProgress
        check(resumed.positionMs in 1800..2600) { "Resume started at ${resumed.positionMs} ms" }
        await("resumed completion") { it == "end" }
        // JavaFX 21 probes the local file length with a separate URLConnection. Its temporary
        // stream can outlive MediaPlayer.dispose() on Windows until the JDK Cleaner runs.
        if (!wav.toFile().delete()) {
            System.gc()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (System.nanoTime() < deadline && !wav.toFile().delete()) Thread.sleep(50)
            Files.deleteIfExists(wav)
        }
        println("DesktopAudio smoke passed")
    } finally {
        SwingUtilities.invokeAndWait { audio.close() }
    }
}
