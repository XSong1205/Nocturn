@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package dev.nocturn.desktop

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.ui.state.LoginMode
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import dev.nocturn.app.data.model.HomeFeed
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.Toplist
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DesktopLayoutTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun compactAndWideBarsKeepTransportSeekingAndToolsOnOneRow() {
        for (width in listOf(480, 1240)) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val tracks = List(3) { Track.stored(it + 1L, "夜航 ${it + 1}", "钢琴", 180000) }
            val player = DesktopPlayer(scope, temporary.music { awaitCancellation() }, {}) { tracks }
            player.restore(QueueSnapshot(tracks, tracks[1].key, 0, 180000))
            var expanded = false
            var lyrics = false
            var queue = false
            val scene = ImageComposeScene(width, 112) {
                DesktopTheme(LibraryData()) {
                    DesktopPlayerBar(player, false, { lyrics = true }, false, {}, { queue = true }) { expanded = true }
                }
            }
            var time = 0L
            fun render() {
                repeat(4) { scene.render(time.also { time += 100_000_000L }).close() }
            }
            fun click(x: Int) {
                val point = Offset(x.toFloat(), 38f)
                scene.sendPointerEvent(PointerEventType.Press, point)
                scene.sendPointerEvent(PointerEventType.Release, point)
                render()
            }
            try {
                render()
                click(32)
                assertTrue(expanded)
                click(if (width == 480) 247 else 560)
                assertTrue(player.positionMs in 30000..60000)
                click(width - 90)
                assertTrue(lyrics)
                click(width - 34)
                assertTrue(queue)
                if (width == 1240) {
                    click(1000)
                    assertTrue(player.muted)
                }
                val play = if (width == 480) 140 else 333
                click(play)
                assertTrue(player.loading)
                click(play + 52)
                assertEquals(tracks[2], player.current)
                click(play - 52)
                assertEquals(tracks[1], player.current)
            } finally {
                scene.close()
                player.close()
                scope.cancel()
            }
        }
    }

    @Test
    fun queueAndPlayerTransitionsReturnToTheLibrary() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val library = LibraryStore(File(temporary.root, "library.json")) { error("library write failed") }
        val ui = DesktopState(scope, temporary.music { awaitCancellation() }, library) {}
        val tracks = List(14) { Track.stored(it + 1L, "夜行 ${it + 1}", "钢琴", 120000) }
        ui.player.play(tracks[8], tracks)
        val scene = ImageComposeScene(1100, 720) { DesktopShell(ui, remember { SnackbarHostState() }) }
        var time = 0L
        fun frames(count: Int) {
            repeat(count) { scene.render(time.also { time += 50_000_000L }).close() }
        }
        try {
            frames(3)
            ui.lyrics = true
            frames(12)
            ui.fullPlayer = true
            frames(15)
            fun click(x: Float, y: Float) {
                val position = Offset(x, y)
                scene.sendPointerEvent(PointerEventType.Press, position)
                scene.sendPointerEvent(PointerEventType.Release, position)
                frames(6)
            }
            click(269f, 608f)
            assertTrue(ui.volumeOpen)
            frames(6)
            scene.render(time).use { image ->
                requireNotNull(image.encodeToData()).use {
                    File("build/screenshots").apply { mkdirs() }.resolve("volume.png").writeBytes(it.bytes)
                }
            }
            click(232f, 674f)
            assertTrue(ui.player.volume in 0.1f..0.45f)
            assertTrue(ui.volumeOpen)
            click(162f, 675f)
            assertTrue(ui.player.muted)
            click(115f, 620f)
            assertFalse(ui.volumeOpen)
            click(269f, 608f)
            assertTrue(ui.volumeOpen)
            assertTrue(ui.back())
            assertTrue(!ui.volumeOpen && ui.fullPlayer)
            ui.queueOpen = true
            frames(15)
            scene.render(time).use { image ->
                requireNotNull(image.encodeToData()).use {
                    File("build/screenshots").apply { mkdirs() }.resolve("queue.png").writeBytes(it.bytes)
                }
            }
            repeat(3) {
                assertTrue(ui.back())
                frames(15)
            }
            assertTrue(!ui.queueOpen && !ui.fullPlayer && !ui.lyrics)
        } finally {
            scene.close()
            ui.player.close()
            scope.cancel()
            library.close()
        }
    }

    @Test
    fun volumePanelStaysBelowTheWholeCapsuleAndWithinTheWindow() {
        val placement = BelowPlayerActions(6)
        val anchor = IntRect(183, 576, 355, 640)
        for (direction in LayoutDirection.entries) {
            val offset = placement.calculatePosition(anchor, IntSize(1100, 720), direction, IntSize(270, 56))
            assertEquals(134, offset.x)
            assertEquals(646, offset.y)
            assertTrue(offset.y + 56 <= 720)
        }
    }

    @Test
    fun accountsSettingsAndCompactPlayerRenderWithNoNetwork() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val library = LibraryStore(File(temporary.root, "library.json")) { error("library write failed") }
        val store = WindowsSessionStore(temporary.root.resolve("session.dpapi").toPath())
        store.rememberLogin = false
        val music = Music(store) { awaitCancellation() }
        val guest = DesktopState(scope, music, library) {}
        store.save("test-session", AccountProfile(TEST_ID, "夜航电台", null, signature = "把夜色交给音乐。", vipLevel = 11))
        val ui = DesktopState(scope, music, library) {}
        fun render(name: String, width: Int, height: Int, scale: Float = 1f, content: @Composable () -> Unit) {
            val scene = ImageComposeScene(width, height, density = Density(1f, scale), content = content)
            try {
                repeat(6) { scene.render(it * 100_000_000L).close() }
                scene.render(600_000_000L).use { image ->
                    requireNotNull(image.encodeToData()).use {
                        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").writeBytes(it.bytes)
                    }
                }
            } finally {
                scene.close()
            }
        }
        try {
            guest.navigate(Destination.Mine)
            render("library-guest", 1100, 800) { DesktopShell(guest, remember { SnackbarHostState() }) }
            guest.account.openLogin()
            guest.account.login.select(LoginMode.Password)
            render("login-desktop", 460, 584) {
                DesktopTheme(library.data) {
                    Surface(Modifier.fillMaxSize()) { DesktopLoginContent(guest.account) }
                }
            }
            guest.account.login.close()
            ui.account.playlists.replace(List(7) { PlaylistSummary(it + 1L, "轻音乐 ${it + 1}", playCount = 34567) })
            ui.navigate(Destination.Mine)
            library.save(library.data.copy(dark = false))
            render("library-desktop", 1280, 880) { DesktopShell(ui, remember { SnackbarHostState() }) }
            render("settings-desktop", 820, 680) { DesktopTheme(library.data) { DesktopSettingsContent(ui) } }
            library.save(library.data.copy(dark = true, palette = ColorSchemeKey.Custom))
            render("settings-compact", 480, 510, 1.5f) { DesktopTheme(library.data) { DesktopSettingsContent(ui) } }
            val album = PlaylistDetail(
                18, "深夜钢琴 · 窗边的雨", null, "适合夜读的安静钢琴曲，收藏在这张歌单里。", "夜航电台",
                playCount = 153024, trackCount = 120,
            )
            ui.open(album.summary().target())
            val songs = List(32) { Track.stored(it + 2L, "雨落在玻璃上 ${it + 1}", "夜航电台", 180000) }
            ui.detail!!.replace(CollectionContent(songs, playlist = album))
            for (width in listOf(480, 840, 1240)) {
                render("playlist-$width", width, 720, if (width == 840) 2f else 1f) {
                    DesktopShell(ui, remember { SnackbarHostState() })
                }
            }
            assertTrue(ui.requestFilter())
            render("playlist-filter-480", 480, 720) { DesktopShell(ui, remember { SnackbarHostState() }) }
            assertEquals(0, ui.filterFocus)
            assertTrue(ui.back())
            val track = Track.stored(1, "夜航", "钢琴", 160000)
            ui.player.restore(QueueSnapshot(listOf(track) + songs, track.key, 72100L, track.durationMs))
            for (width in listOf(480, 580, 680, 760, 839, 840, 1100, 1240, 1600)) {
                val barHeight = if (width == 839) 106 else if (width >= 840) 76 else 72
                render("bar-$width", width, barHeight, if (width == 839) 2f else 1f) {
                    DesktopTheme(library.data) {
                        DesktopPlayerBar(ui.player, false, {}, true, {}, {}, {})
                    }
                }
            }
            ui.fullPlayer = true
            for ((width, height) in listOf(500 to 420, 760 to 580, 1240 to 820)) {
                ui.volumeOpen = true
                render("player-volume-$width", width, height) { DesktopShell(ui, remember { SnackbarHostState() }) }
            }
        } finally {
            ui.player.close()
            guest.player.close()
            scope.cancel()
            library.close()
        }
    }

    @Test
    fun renderCompactMediumAndExpandedShellWithoutNetwork() {
        val root = File("build/screenshots").apply { mkdirs() }
        val tracks = List(16) { Track.stored(it + 1L, "夜行 " + (it + 1), "钢琴 · Nocturn", 201000) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val library = LibraryStore(File(temporary.root, "library.json")) { error("library write failed") }
        val ui = DesktopState(scope, temporary.music { error("unexpected network") }, library) {}
        ui.home.replace(HomeContent(HomeFeed(
            personalizedSongs = tracks.map { it.song },
            playlists = List(7) { PlaylistSummary(it + 50L, "夜航 · 第 ${it + 1} 辑", playCount = 14329) },
            charts = listOf("新歌榜", "飙升榜", "热歌榜", "原创榜").mapIndexed { index, name ->
                Toplist(index + 1L, name, null, "每天更新")
            },
        )))
        try {
            for (width in listOf(480, 760, 839, 840, 1240)) {
                library.save(library.data.copy(dark = width != 760))
                val scene = ImageComposeScene(width, 720, density = Density(1f, if (width == 839) 2f else 1f)) {
                    DesktopShell(ui, remember { SnackbarHostState() })
                }
                try {
                    repeat(4) { scene.render(it * 100_000_000L).close() }
                    scene.render(400_000_000L).use { image ->
                        requireNotNull(image.encodeToData()).use { png ->
                            assertTrue(png.bytes.isNotEmpty())
                            File(root, "desktop-$width.png").writeBytes(png.bytes)
                        }
                    }
                } finally {
                    scene.close()
                }
            }
        } finally {
            ui.player.close()
            scope.cancel()
            library.close()
        }
    }
}
