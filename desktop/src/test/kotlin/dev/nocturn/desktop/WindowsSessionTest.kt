package dev.nocturn.desktop

import dev.nocturn.localapi.client.AccountProfile
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class WindowsSessionTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun failedRefreshKeepsTracksOnlyForTheSameAccount() = runBlocking {
        val store = WindowsSessionStore(temporary.root.toPath().resolve("session.dpapi"))
        store.save("synthetic-session-for-offline-test")
        val music = Music(store) { throw java.io.IOException("offline") }
        val library = LibraryStore(temporary.root.resolve("library.json")) { error("library write failed") }
        val ui = DesktopState(this, music, library) {}
        try {
            ui.discovery.load(this) { listOf(Track("访客歌曲", "歌手", id = 1L)) }
            yield()
            assertTrue(music.restore { AccountProfile(42, "测试", null) })
            ui.reload()
            yield()
            assertNotNull(ui.discovery.error)
            assertTrue(ui.discovery.tracks.isEmpty())

            val personal = listOf(Track("个人推荐", "歌手", id = 2L))
            ui.discovery.load(this) { personal }
            yield()
            ui.reload()
            yield()
            assertEquals(personal, ui.discovery.tracks)
            ui.signOut()
            yield()
            assertTrue(ui.discovery.tracks.isEmpty())
        } finally {
            ui.player.close()
            library.close()
        }
    }

    @Test
    fun protectedSessionSurvivesRestartAndLogoutRemovesIt() = runBlocking {
        val path = temporary.root.toPath().resolve("session.dpapi")
        val example = "synthetic-session-for-offline-test"
        WindowsSessionStore(path).save(example)
        assertFalse(path.toFile().readBytes().decodeToString().contains(example))
        val store = WindowsSessionStore(path)
        val music = Music(store) { error("unexpected network") }
        assertFailsWith<java.io.IOException> { music.restore { throw java.io.IOException() } }
        assertEquals(example, store.read())
        assertTrue(music.restore { assertEquals(example, it); AccountProfile(42, "测试", null) })
        assertEquals(42L, music.profile?.id)
        assertTrue(music.logout())
        assertNull(store.read())
        store.save(example)
        assertFalse(music.restore { null })
        assertNull(store.read())
    }
}
