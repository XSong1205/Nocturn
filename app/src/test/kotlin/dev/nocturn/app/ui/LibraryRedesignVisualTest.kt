package dev.nocturn.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.adaptive.WindowWidthClass
import dev.nocturn.app.ui.components.NocturnBackdrop
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.library.LibraryScreen
import dev.nocturn.app.ui.state.LibraryUiState
import dev.nocturn.app.ui.theme.NocturnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryRedesignVisualTest {

    @get:Rule
    val compose = createComposeRule()

    private var dark by mutableStateOf(false)
    private var seed by mutableStateOf(0xFF6750A4L)
    private var widthClass by mutableStateOf(WindowWidthClass.Compact)
    private var state by mutableStateOf(PreviewData.libraryLoggedIn)

    private var likedClicks = 0
    private var heartbeatClicks = 0
    private var recentClicks = 0
    private var downloadsClicks = 0
    private var settingsClicks = 0
    private var loginClicks = 0
    private var logoutClicks = 0
    private var lastPlaylistId: Long? = null

    private fun installContent() {
        compose.setContent {
            NocturnTheme(
                themeMode = if (dark) ThemeMode.Dark else ThemeMode.Light,
                colorSchemeKey = ColorSchemeKey.Custom,
                customSeedColor = seed,
            ) {
                CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                    NocturnBackdrop {
                        Box(Modifier.fillMaxSize()) {
                            LibraryScreen(
                                state = state,
                                downloadCount = 12,
                                onLoginClick = { loginClicks++ },
                                onLogout = { logoutClicks++ },
                                onLikedSongsClick = { likedClicks++ },
                                onPlaylistClick = { lastPlaylistId = it },
                                onHeartbeatClick = { heartbeatClicks++ },
                                onRecentSongsClick = { recentClicks++ },
                                onDownloadsClick = { downloadsClicks++ },
                                onSettingsClick = { settingsClicks++ },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun updateState(s: LibraryUiState) {
        compose.runOnIdle { state = s }
        compose.waitForIdle()
    }

    @Test
    fun capturesMonetStatesAndVerifiesTierBadges() {
        installContent()
        val seeds = listOf(0xFF6750A4L, 0xFF00696EL)
        seeds.forEachIndexed { i, s ->
            listOf(false, true).forEach { isDark ->
                compose.runOnIdle {
                    seed = s
                    dark = isDark
                    widthClass = WindowWidthClass.Compact
                }
                val suffix = "${i}-${if (isDark) "dark" else "light"}"
                updateState(memberState(MusicMembership.Free))
                compose.onNodeWithTag("library-profile").assertIsDisplayed()
                compose.onNodeWithContentDescription("当前身份：黑胶 VIP").assertDoesNotExist()
                compose.onNodeWithContentDescription("当前身份：黑胶 SVIP").assertDoesNotExist()
                screenshot("library-redesign-free-$suffix")

                updateState(memberState(MusicMembership.Vip))
                compose.onNodeWithContentDescription("当前身份：黑胶 VIP").assertIsDisplayed()
                compose.onNodeWithContentDescription("当前身份：黑胶 SVIP").assertDoesNotExist()
                compose.onNodeWithTag("library-membership-badge").assertIsDisplayed()
                assertBadgeNextToName()
                screenshot("library-redesign-vip-$suffix")

                updateState(memberState(MusicMembership.Svip))
                compose.onNodeWithContentDescription("当前身份：黑胶 SVIP").assertIsDisplayed()
                compose.onNodeWithContentDescription("当前身份：黑胶 VIP").assertDoesNotExist()
                compose.onNodeWithTag("library-membership-badge").assertIsDisplayed()
                assertBadgeNextToName()
                screenshot("library-redesign-svip-$suffix")
            }
        }

        compose.runOnIdle { seed = seeds[0]; dark = false; widthClass = WindowWidthClass.Compact }
        updateState(PreviewData.libraryAnonymous.copy(loading = false))
        compose.onNodeWithText("第三方客户端").assertIsDisplayed()
        compose.onNodeWithTag("library-login-button").assertIsDisplayed().performClick()
        assertEquals(1, loginClicks)
        screenshot("library-redesign-anonymous-light")
    }

    @Test
    fun compactInteractionsPreservedIncludingHeartbeatSeparationAndLogoutGuard() {
        installContent()
        updateState(memberState(MusicMembership.Svip))

        compose.onNodeWithTag("library-settings-button").performClick()
        assertEquals(1, settingsClicks)

        compose.onNodeWithTag("library-liked-entry").performClick()
        assertEquals(1, likedClicks)
        assertEquals(PreviewData.favoritePlaylist.id, lastPlaylistId)

        compose.onNodeWithTag("library-heartbeat-button").performClick()
        assertEquals(1, heartbeatClicks)
        assertEquals("heartbeat must not trigger liked navigation", 1, likedClicks)

        compose.onNodeWithTag("library-recent-entry").performClick()
        compose.onNodeWithTag("library-downloads-entry").performClick()
        assertEquals(1, recentClicks)
        assertEquals(1, downloadsClicks)

        compose.onNodeWithTag("library-screen").performScrollToNode(hasTestTag("library-logout-button"))
        compose.onNodeWithTag("library-logout-button").performClick()
        compose.waitForIdle()
        assertEquals(0, logoutClicks)
        compose.onNodeWithTag("library-logout-confirm").performClick()
        assertEquals(1, logoutClicks)
    }

    @Test
    @Config(qualifiers = "w1024dp-h768dp-xhdpi")
    fun expandedOverviewShowsIdentityMembershipAndEntriesAboveTheFold() {
        compose.runOnIdle { widthClass = WindowWidthClass.Expanded }
        installContent()
        updateState(memberState(MusicMembership.Svip))
        compose.onNodeWithTag("library-profile").assertIsDisplayed()
        compose.onNodeWithContentDescription("当前身份：黑胶 SVIP").assertIsDisplayed()
        compose.onNodeWithTag("library-liked-entry").assertIsDisplayed().performClick()
        compose.onNodeWithTag("library-recent-entry").assertIsDisplayed().performClick()
        compose.onNodeWithTag("library-downloads-entry").assertIsDisplayed().performClick()
        assertTrue(likedClicks == 1 && recentClicks == 1 && downloadsClicks == 1)
        screenshot("library-redesign-expanded-svip")

        updateState(PreviewData.libraryAnonymous.copy(loading = false))
        compose.onNodeWithTag("library-login-button").assertIsDisplayed()
        compose.onNodeWithTag("library-recent-entry").assertIsDisplayed()
        screenshot("library-redesign-expanded-anonymous")
    }

    private fun assertBadgeNextToName() {
        val badge = compose.onNodeWithTag("library-membership-badge").fetchSemanticsNode().boundsInRoot
        val name = compose.onNodeWithText("夜行电台").fetchSemanticsNode().boundsInRoot
        assertTrue("badge should sit to the right of nickname", badge.left >= name.right)
        assertTrue("badge should align vertically with nickname", badge.center.y >= name.top && badge.center.y <= name.bottom)
    }

    private fun memberState(membership: MusicMembership): LibraryUiState {
        val level = when (membership) {
            MusicMembership.Svip -> 9
            MusicMembership.Vip -> 6
            MusicMembership.Free -> 0
        }
        return PreviewData.libraryLoggedIn.copy(
            loading = false,
            membership = membership,
            profile = PreviewData.profile.copy(vipLevel = level),
        )
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
