package dev.nocturn.desktop

import dev.nocturn.localapi.client.LocalApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import java.net.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal class ServiceStorageException : IllegalStateException("LocalAPI data directory is not writable.")

/** Owns the loopback client and its Node child. A subsequent start can recover from a child exit. */
internal class DesktopRuntime(
    private val dataDir: Path = Path.of(
        System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "Nocturn", "local-api",
    ),
    private val nodeDir: Path = System.getProperty("nocturn.nodeDir")?.let { Path.of(it) }
        ?: System.getProperty("jpackage.app-path")?.let { Path.of(it).resolveSibling("app").resolve("node") }
        ?: Path.of("local-api-node", "dist"),
    private val timeoutMs: Long = 15_000,
    private val fallbackDir: Path? = System.getProperty("jpackage.app-path")?.let {
        Path.of(it).parent.resolveSibling("Nocturn-data").resolve("local-api")
    },
) : AutoCloseable {
    private val startup = Mutex()
    private var process: Process? = null
    private var client: LocalApiClient? = null
    private var generation = 0L

    suspend fun start(): LocalApiClient {
        val expected = synchronized(this) { generation }
        return startup.withLock {
            synchronized(this) {
                check(generation == expected) { "LocalAPI startup interrupted." }
                if (process?.isAlive == true) client?.let { return it }
                client?.close()
                client = null
            }
            try {
                withTimeoutOrNull(timeoutMs) {
                    withContext(Dispatchers.IO) {
                        val token = Base64.getUrlEncoder().withoutPadding()
                            .encodeToString(SecureRandom().generateSeed(48))
                        val child = launch(expected, token)
                        val port = readPort(child)
                        val api = connect(child, port, token)
                        api.health()
                        api
                    }
                } ?: error("LocalAPI startup timed out.")
            } catch (failure: Throwable) {
                close()
                throw failure
            }
        }
    }

    @Synchronized
    private fun launch(expected: Long, token: String): Process {
        check(generation == expected) { "LocalAPI startup interrupted." }
        val entry = nodeDir.resolve("main.cjs").toAbsolutePath()
        check(Files.isRegularFile(entry)) { "LocalAPI assets are missing." }
        val node = if (System.getProperty("jpackage.app-path") != null) {
            nodeDir.resolve("node.exe").toAbsolutePath().toString()
        } else {
            "node"
        }
        // The parent owns the only writer. EOF also terminates Node when the JVM is killed abruptly.
        // unref keeps the input watcher from masking startup failures that only set process.exitCode.
        // Windows can grant the launcher and its Node child different write access.
        // Probe from the child before the provider reads any state or starts listening.
        val bootstrap = """
            process.stdin.on('end', () => process.exit(0)).resume().unref();
            const fs = require('node:fs');
            const path = require('node:path');
            function writable(dir) {
              if (!dir) return false;
              try {
                fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
                fs.rmdirSync(fs.mkdtempSync(path.join(dir, '.probe-')));
                return true;
              } catch {
                return false;
              }
            }
            const dir = [process.env.NOCTURN_DATA_DIR, process.argv[2]].find(writable);
            if (dir) {
              process.env.NOCTURN_DATA_DIR = dir;
              require(process.argv[1]);
            } else {
              process.stdout.write('NOCTURN_STORAGE_UNAVAILABLE\n');
              process.exitCode = 1;
            }
        """.trimIndent()
        val builder = ProcessBuilder(node, "-e", bootstrap, "--", entry.toString(), fallbackDir?.toAbsolutePath()?.toString().orEmpty())
            .redirectError(ProcessBuilder.Redirect.DISCARD)
        builder.environment().apply {
            put("NOCTURN_DATA_DIR", dataDir.toAbsolutePath().toString())
            put("NOCTURN_API_PORT", "0")
            put("NOCTURN_API_TOKEN", token)
        }
        return builder.start().also { process = it }
    }

    private suspend fun readPort(child: Process): Int {
        // Read the child's pipe, never a stale runtime-ready.json from another launch.
        val ready = CompletableDeferred<Int>()
        thread(isDaemon = true, name = "nocturn-local-api") {
            val prefix = "NOCTURN_LOCAL_API_READY "
            try {
                child.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line == "NOCTURN_STORAGE_UNAVAILABLE") {
                            ready.completeExceptionally(ServiceStorageException())
                            break
                        }
                        if (!ready.isCompleted && line.startsWith(prefix)) {
                            val message = Json.parseToJsonElement(line.removePrefix(prefix)).jsonObject
                            val port = message.getValue("port").jsonPrimitive.int
                            require(port in 1..65535)
                            ready.complete(port)
                        }
                    }
                }
            } catch (_: Exception) {
                // Never copy process output or parse failures to diagnostics.
            } finally {
                ready.completeExceptionally(IllegalStateException("LocalAPI did not report readiness."))
            }
        }
        return ready.await()
    }

    @Synchronized
    private fun connect(child: Process, port: Int, token: String): LocalApiClient {
        check(process === child && child.isAlive) { "LocalAPI stopped during startup." }
        val http = HttpClient(OkHttp) {
            engine {
                config {
                    proxy(Proxy.NO_PROXY)
                    retryOnConnectionFailure(false)
                }
            }
            install(HttpTimeout) {
                connectTimeoutMillis = 5_000
                requestTimeoutMillis = 35_000
                socketTimeoutMillis = 35_000
            }
        }
        return LocalApiClient(http, "http://127.0.0.1:$port", token).also { client = it }
    }

    @Synchronized
    override fun close() {
        generation++
        process?.let { child ->
            child.destroyForcibly()
            child.waitFor(2, TimeUnit.SECONDS)
        }
        process = null
        client?.close()
        client = null
    }
}
