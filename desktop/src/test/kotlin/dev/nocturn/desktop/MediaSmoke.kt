package dev.nocturn.desktop

import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.*
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.SwingUtilities

/** Opt-in live check with the packaged runtime. Uses a separate library and silent playback. */
fun main() = runBlocking {
    val dir = Files.createDirectories(Path.of("desktop/build/media-smoke").toAbsolutePath())
    val library = Files.createTempFile(dir, "probe-", ".json").toFile()
    library.writeText("{}")
    try {
        DesktopRuntime(dir.resolve("service")).use { runtime ->
            val music = Music(WindowsSessionStore(dir.resolve("session.dpapi")), start = runtime::start)
            val tracks = music.personalizedSongs().map(Track::online)
            val song = tracks.take(6).first { it.cover != null && music.source(it) != null }
            val context = PlatformContext.INSTANCE
            val loader = SingletonImageLoader.get(context)
            try {
                val result = loader.execute(ImageRequest.Builder(context).data(song.cover + "?param=192y192").build())
                check(result is SuccessResult) { "Cover decode failed" }
                println("Cover width ${result.image.width}")
            } finally {
                loader.shutdown()
            }
            LibraryStore(library) { error("Library write failed") }.use { store ->
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
                val errors = CompletableDeferred<String>()
                val player = DesktopPlayer(scope, music, { errors.complete(it) }) { emptyList() }
                try {
                    SwingUtilities.invokeAndWait {
                        player.onPlayed = store::played
                        player.setVolume(0f)
                        player.play(song, listOf(song))
                    }
                    withTimeout(60_000) {
                        while (player.positionMs < 1000) {
                            if (errors.isCompleted) error(errors.await())
                            delay(100)
                        }
                    }
                    println("Playback advanced to ${player.positionMs} ms")
                } finally {
                    SwingUtilities.invokeAndWait { player.close() }
                    scope.cancel()
                }
            }
            LibraryStore(library) { error("Library read failed") }.use { store ->
                check(store.data.recent.single().key == song.key)
                println("Library reopened")
            }
        }
    } finally {
        library.delete()
    }
}
