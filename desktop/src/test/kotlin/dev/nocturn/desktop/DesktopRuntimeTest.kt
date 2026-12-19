package dev.nocturn.desktop

import dev.nocturn.localapi.client.LocalApiEndpoint
import dev.nocturn.localapi.client.LocalApiException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class DesktopRuntimeTest {
    @get:Rule val files = TemporaryFolder()

    @Test
    fun servicePrefersDefaultStorageAndFallsBackOnlyIfUnavailable() = runBlocking {
        val primary = files.newFolder("正常目录").toPath()
        val unavailable = files.newFile("not-a-directory").toPath()
        val backup = files.root.toPath().resolve("备用 目录")
        DesktopRuntime(primary, fallbackDir = backup).use {
            assertEquals("ready", it.start().health().status)
            assertFalse(Files.exists(backup))
        }
        DesktopRuntime(unavailable, fallbackDir = backup).use {
            assertEquals("ready", it.start().health().status)
            check(Files.exists(backup.resolve("runtime-ready.json")))
        }
        DesktopRuntime(unavailable, fallbackDir = unavailable).use {
            assertFailsWith<ServiceStorageException> { it.start() }
        }
        Unit
    }

    @Test
    fun concurrentStartsShareOneAuthenticatedServiceAndCanRestartAfterClose() = runBlocking {
        val data = files.newFolder("本地 服务").toPath()
        DesktopRuntime(data).use { runtime ->
            val first = async { runtime.start() }
            val second = async { runtime.start() }
            val api = first.await()
            assertSame(api, second.await())
            assertEquals("ready", api.health().status)
            // Missing keywords are rejected after authentication but before the provider executes.
            val failure = assertFailsWith<LocalApiException> { api.request(LocalApiEndpoint.Search) }
            assertEquals("INVALID_PARAMETERS", failure.code)
            val status = Json.parseToJsonElement(Files.readString(data.resolve("runtime-ready.json")))
            val port = status.jsonObject.getValue("port").jsonPrimitive.int
            runtime.close()
            runtime.close()
            // Windows may accept an already queued handshake briefly while the socket is closing.
            withTimeout(5_000) {
                while (java.net.Socket().use { socket ->
                    runCatching { socket.connect(java.net.InetSocketAddress("127.0.0.1", port), 500) }.isSuccess
                }) delay(50)
            }
            val restarted = runtime.start()
            assertNotSame(api, restarted)
            assertEquals("ready", restarted.health().status)
        }
    }

    @Test
    fun cancellationWhileWaitingForReadinessReapsChild() = runBlocking {
        val dir = stalledBundle()
        DesktopRuntime(dir, dir).use { runtime ->
            val startup = async { runtime.start() }
            val pid = withTimeout(5_000) {
                while (!Files.exists(dir.resolve("pid"))) delay(20)
                Files.readString(dir.resolve("pid")).toLong()
            }
            startup.cancelAndJoin()
            assertFalse(ProcessHandle.of(pid).map { it.isAlive }.orElse(false))
        }
    }

    @Test
    fun startupTimeoutReapsChildAndAllowsRetry() = runBlocking {
        val dir = stalledBundle()
        DesktopRuntime(dir, dir, timeoutMs = 2_000).use { runtime ->
            val error = assertFailsWith<IllegalStateException> { runtime.start() }
            assertEquals("LocalAPI startup timed out.", error.message)
            val pid = Files.readString(dir.resolve("pid")).toLong()
            assertFalse(ProcessHandle.of(pid).map { it.isAlive }.orElse(false))
            Files.writeString(dir.resolve("main.cjs"), "process.exit(1);")
            val failure = assertFailsWith<IllegalStateException> { runtime.start() }
            assertEquals("LocalAPI did not report readiness.", failure.message)
        }
    }

    private fun stalledBundle(): Path {
        val dir = files.newFolder("stalled").toPath()
        Files.writeString(
            dir.resolve("main.cjs"),
            """
            const fs = require('node:fs');
            const file = require('node:path').join(__dirname, 'pid');
            fs.writeFileSync(file + '.tmp', String(process.pid));
            fs.renameSync(file + '.tmp', file);
            setInterval(() => {}, 1000);
            """.trimIndent(),
        )
        return dir
    }
}
