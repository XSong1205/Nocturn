package dev.nocturn.desktop

import dev.nocturn.localapi.client.AccountProfile
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class WindowsSessionTest {
    @get:Rule val temporary = TemporaryFolder()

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
