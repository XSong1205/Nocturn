package dev.nocturn.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.inspector.WindowInspector
import androidx.activity.BackEventCompat
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.player.PlayerScreen
import dev.nocturn.app.ui.screens.player.PlayerArtworkKey
import dev.nocturn.app.ui.screens.player.PlayerArtworkPresentation
import dev.nocturn.app.ui.screens.player.lyricsshare.LyricsShareSheet
import dev.nocturn.app.ui.screens.player.lyricsshare.LyricsShareState
import dev.nocturn.app.ui.screens.player.lyricsshare.SelectionMode
import dev.nocturn.app.ui.theme.NocturnTheme
import dev.nocturn.app.ui.theme.NocturnDarkColors
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsShareSheetTest {
    @get:Rule val compose = createComposeRule()
    private val sample = PreviewData.bilingualPlayerState
    private val song = checkNotNull(sample.song)

    private fun mount(
        state: LyricsShareState,
        scale: Float = 1f,
        dark: Boolean = true,
    ) {
        val opened = mutableStateOf(true)
        RuntimeEnvironment.setFontScale(scale)
        compose.setContent {
            NocturnTheme(themeMode = if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Box { if (opened.value) LyricsShareSheet(state) { opened.value = false } }
                }
            }
        }
        compose.onNodeWithTag("lyrics-share-sheet").assertIsDisplayed()
    }

    private fun editor(lyrics: Lyrics = sample.lyrics, anchor: Int = 2): LyricsShareState = checkNotNull(
        LyricsShareState.open(song, lyrics, anchor, translation = true, romanization = false, artwork = null),
    )

    private fun awaitPoster() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("lyrics-share-poster").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("lyrics-share-send") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        val views = WindowInspector.getGlobalWindowViews().filter { it.width > 0 && it.visibility == View.VISIBLE }
        val window = views.last()
        val bitmap = createBitmap(window.width, window.height)
        val canvas = Canvas(bitmap)
        views.forEach { it.draw(canvas) }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "lyrics-share-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test
    fun longClickFromPlayerRetainsSongAndOptionsWhilePlaybackAdvancesAndBackRespectsLayers() {
        val state = mutableStateOf(sample)
        var seeks = 0
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                PlayerScreen(state.value, initialLyricsVisible = true, onSeek = { seeks++ })
            }
        }
        waitForLyricRow(compose, 2)
        compose.onNodeWithTag("lyrics-translation").performClick()
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and hasAnyAncestor(lyricRow(2)),
            useUnmergedTree = true,
        ).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
        compose.onNodeWithTag("lyrics-share-line-2").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithTag("lyrics-share-翻译").assertIsNotSelected()
        compose.runOnIdle { state.value = PreviewData.playerState.copy(song = PreviewData.songs[3], playing = false) }
        compose.onNodeWithText("Bloom").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-share-翻译").performClick()
        compose.onNodeWithTag("lyrics-share-line-3").performClick()
        compose.onNodeWithTag("lyrics-share-open-preview").performClick()
        awaitPoster()
        val dispatcher = compose.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher }
        compose.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 200f, 0f, BackEventCompat.EDGE_LEFT)) }
        compose.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(90f, 200f, .6f, BackEventCompat.EDGE_LEFT)) }
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.onNodeWithTag("lyrics-share-poster").assertIsDisplayed()
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.onNodeWithTag("lyrics-share-line-2").assertIsSelected()
        compose.onNodeWithTag("lyrics-share-line-3").assertIsSelected()
        compose.onNodeWithTag("lyrics-share-翻译").assertIsSelected()
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.onNodeWithTag("lyrics-share-sheet").assertDoesNotExist()
        compose.onNodeWithTag("player-lyrics-list").assertIsDisplayed()
        assertEquals(0, seeks)
    }

    @Test
    fun groupedSelectionShowsChecksHolesModeAndDisabledActionsInBothThemes() {
        val editor = editor()
        val dark = mutableStateOf(true)
        compose.setContent {
            NocturnTheme(themeMode = if (dark.value) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false) {
                LyricsShareSheet(editor) {}
            }
        }
        compose.onNodeWithTag("lyrics-share-音译").assertDoesNotExist()
        compose.onNodeWithTag("lyrics-share-line-0").performClick()
        compose.onNodeWithTag("lyrics-share-line-1").assertIsSelected()
        compose.onNodeWithTag("lyrics-share-line-3").performClick()
        compose.onNodeWithTag("lyrics-share-line-0").performClick()
        compose.onNodeWithText("3 / 14").assertIsDisplayed()
        capture("selection-dark")
        compose.runOnIdle { dark.value = false }
        capture("selection-light")
        compose.onNodeWithTag("lyrics-share-line-2").performClick().assertIsNotSelected()
        compose.onNodeWithTag("lyrics-share-mode").performClick()
        compose.onNodeWithText("逐行选择").performClick()
        compose.runOnIdle { assertEquals(SelectionMode.Single, editor.selection.mode) }
        compose.onNodeWithTag("lyrics-share-line-1").assertIsSelected()
        compose.onNodeWithTag("lyrics-share-line-3").assertIsSelected()
        compose.onNodeWithText("清空").performClick()
        compose.onNodeWithTag("lyrics-share-open-preview").assertIsNotEnabled()
        compose.onNodeWithTag("lyrics-share-send").assertIsNotEnabled()
    }

    @Test
    fun longPosterScrollZoomResetAndRatioRecoveryPreserveSelectionAndListPosition() {
        val document = Lyrics(List(26) { index ->
            LyricLine(index * 5_000L, "A song for the morning, a song for the road $index", "译文 $index")
        })
        val editor = editor(document, 10)
        editor.select(20)
        mount(editor)
        val list = compose.onNodeWithTag("lyrics-share-list")
        val anchor = compose.onNodeWithTag("lyrics-share-line-10").assertIsDisplayed()
        val area = list.fetchSemanticsNode().boundsInRoot
        val anchorY = anchor.fetchSemanticsNode().boundsInRoot.center.y
        assertTrue((anchorY - area.top) / area.height in 0.28f..0.52f)
        list.performScrollToIndex(16)
        val position = compose.onNodeWithTag("lyrics-share-line-16").fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithTag("lyrics-share-open-preview").performClick()
        awaitPoster()
        val poster = compose.onNodeWithTag("lyrics-share-poster")
        poster.performTouchInput { swipeUp() }
        poster.performTouchInput {
            down(0, center - Offset(36f, 0f))
            down(1, center + Offset(36f, 0f))
            for (step in 1..5) {
                updatePointerTo(0, center - Offset(36f + step * 14, 0f))
                updatePointerTo(1, center + Offset(36f + step * 14, 0f))
                move()
            }
            up(1)
            up(0)
        }
        val scale = androidx.compose.ui.semantics.SemanticsProperties.StateDescription
        assertTrue(poster.fetchSemanticsNode().config[scale] != "缩放 100%")
        poster.performTouchInput { doubleClick() }
        assertEquals("缩放 100%", poster.fetchSemanticsNode().config[scale])
        compose.onNodeWithTag("lyrics-ratio-Square").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("lyrics-share-poster").fetchSemanticsNodes().isEmpty()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.Text,
                listOf(androidx.compose.ui.text.AnnotatedString("切换为自适应")),
            )).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("lyrics-share-save").assertIsNotEnabled()
        compose.onNodeWithText("切换为自适应").performClick()
        awaitPoster()
        compose.onNodeWithContentDescription("返回选择歌词").performClick()
        assertEquals(position, compose.onNodeWithTag("lyrics-share-line-16").fetchSemanticsNode().boundsInRoot.top, 1f)
        assertEquals(11, editor.selection.indices.size)
    }

    @Test
    @Config(qualifiers = "w1024dp-h768dp-xhdpi")
    fun wideWindowEditsAndPreviewsSideBySide() {
        val editor = editor()
        editor.select(4)
        mount(editor, dark = false)
        awaitPoster()
        val list = compose.onNodeWithTag("lyrics-share-list").assertIsDisplayed()
        val poster = compose.onNodeWithTag("lyrics-share-poster").assertIsDisplayed()
        assertTrue(list.fetchSemanticsNode().boundsInRoot.right <= poster.fetchSemanticsNode().boundsInRoot.left)
        capture("expanded")
        compose.onNodeWithText("清空").performClick()
        compose.onNodeWithTag("lyrics-share-save").assertIsNotEnabled()
        compose.onNodeWithTag("lyrics-share-send").assertIsNotEnabled()
        compose.onNodeWithText("选择歌词后在这里预览").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w720dp-h500dp-xhdpi")
    fun mediumWidthSheetIsBoundedAndListConsumesDragsBeforeDismissal() {
        mount(editor(PreviewData.lyrics, 12))
        val width = compose.onNodeWithTag("lyrics-share-sheet").fetchSemanticsNode().boundsInRoot.width
        assertTrue(width <= with(compose.density) { 600.dp.toPx() } + 1)
        compose.onNodeWithTag("lyrics-share-list").performTouchInput {
            swipeDown(startY = height * 0.2f, endY = height * 0.45f, durationMillis = 420)
        }
        compose.onNodeWithTag("lyrics-share-sheet").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-share-open-preview").assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "w360dp-h720dp-xhdpi")
    fun largeTextLeavesLyricsAndActionsReachable() {
        mount(editor(), scale = 2f)
        compose.onNodeWithTag("lyrics-share-line-2").assertIsDisplayed()
        compose.onNodeWithText("Bloom").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-share-翻译").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-share-open-preview").assertIsDisplayed().performClick()
        awaitPoster()
        compose.onNodeWithTag("lyrics-share-save").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-share-send").assertIsDisplayed()
        compose.onNodeWithTag("lyrics-share-翻译").assertIsDisplayed()
        capture("large-text-preview")
    }

    @Test
    fun overLimitIsAtomicAndTogglingAGroupDoesNotReflowTheNextRow() {
        val lyrics = Lyrics(List(24) { index ->
            LyricLine(index * 1000L, "A line that nearly fills the row $index")
        })
        val state = editor(lyrics, 0)
        mount(state)
        compose.onNodeWithTag("lyrics-share-翻译").assertDoesNotExist()
        val third = compose.onNodeWithTag("lyrics-share-line-2")
        val before = third.fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithTag("lyrics-share-line-1").performClick()
        assertEquals(before, third.fetchSemanticsNode().boundsInRoot.top, 0.1f)
        compose.onNodeWithTag("lyrics-share-list").performScrollToIndex(14)
        compose.onNodeWithTag("lyrics-share-line-14").performClick()
        compose.onNodeWithText("最多可选择 14 行歌词").assertIsDisplayed()
        compose.onNodeWithText("2 / 14").assertIsDisplayed()
        assertEquals(setOf(0, 1), state.selection.indices)
    }

    @Test
    @Config(qualifiers = "w900dp-h400dp-xhdpi")
    fun shortLandscapeKeepsTheAnchorCaptionsAndTheLivePreviewVisible() {
        val lyrics = Lyrics(List(50) { LyricLine(it * 1000L, "春の空 $it", "春日的天空", romanization = "haru no sora") })
        val state = editor(lyrics, 24)
        mount(state, scale = 2f)
        awaitPoster()
        compose.onNodeWithTag("lyrics-share-line-24").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithTag("lyrics-share-音译").performClick()
        awaitPoster()
        assertTrue(state.options.romanization)
        compose.onNodeWithTag("lyrics-share-save").assertIsEnabled()
        compose.onNodeWithTag("lyrics-share-send").assertIsEnabled()
    }

    @Test
    fun previousArtworkCannotLeakAcrossTracksOrCoverRevisions() {
        val cover = createBitmap(8, 8).asImageBitmap()
        fun open(key: PlayerArtworkKey) = checkNotNull(LyricsShareState.open(
            song, sample.lyrics, 0, translation = true, romanization = true,
            artwork = PlayerArtworkPresentation(key, cover, NocturnDarkColors.primary),
        ))
        assertNull(open(PlayerArtworkKey(song.id + 1, song.cover)).initialCover)
        assertNull(open(PlayerArtworkKey(song.id, "earlier-cover")).initialCover)
        assertSame(cover, open(PlayerArtworkKey(song.id, song.cover)).initialCover)
    }
}
