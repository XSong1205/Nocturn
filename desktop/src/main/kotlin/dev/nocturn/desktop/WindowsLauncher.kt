package dev.nocturn.desktop

import java.nio.file.Path
import java.nio.file.Files
import java.io.IOException

internal fun writableDataDir(primary: Path, fallback: Path): Path {
    for (dir in listOf(primary, fallback)) {
        try {
            Files.createDirectories(dir)
            Files.delete(Files.createTempFile(dir, ".probe-", ".tmp"))
            return dir
        } catch (_: IOException) {
            // Either Windows or the portable drive can deny writes.
        }
    }
    throw IOException("No writable Nocturn data directory")
}

/**
 * Keep the Compose window out of the native jpackage launcher process. On Windows
 * some graphics overlays crash that process as soon as the first frames appear.
 * Use the image's own Java runtime and the exact classpath resolved by jpackage.
 */
fun main(args: Array<String>) {
    val executable = Path.of(requireNotNull(System.getProperty("jpackage.app-path")))
    val home = executable.parent
    val primary = Path.of(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "Nocturn")
    val data = writableDataDir(primary, home.resolveSibling("Nocturn-data"))
    val cache = Files.createDirectories(data.resolve("cache"))
    val player = ProcessBuilder(
        home.resolve("runtime/bin/javaw.exe").toString(),
        "-Dfile.encoding=UTF-8",
        "-Djpackage.app-path=$executable",
        "-Dnocturn.dataDir=$data",
        "-Djava.io.tmpdir=$cache",
        "-Djavafx.cachedir=${cache.resolve("javafx")}",
        "-Dskiko.library.path=${home.resolve("app/skiko")}",
        "-cp", System.getProperty("java.class.path"),
        "dev.nocturn.desktop.MainKt",
        *args,
    ).inheritIO().start()
    // JavaFX can hold an MP3 open past JVM shutdown. Only reap this child's files.
    val status = player.waitFor()
    Files.newDirectoryStream(cache, "nocturn-audio-${player.pid()}-*").use { files ->
        for (file in files) if (Files.isRegularFile(file)) file.toFile().delete()
    }
    kotlin.system.exitProcess(status)
}
