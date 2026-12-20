package dev.nocturn.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.LyricLine
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.player.lyricsshare.ArtworkException
import dev.nocturn.app.ui.screens.player.lyricsshare.ArtworkOptions
import dev.nocturn.app.ui.screens.player.lyricsshare.ArtworkPalette
import dev.nocturn.app.ui.screens.player.lyricsshare.ArtworkRatio
import dev.nocturn.app.ui.screens.player.lyricsshare.ArtworkRequest
import dev.nocturn.app.ui.screens.player.lyricsshare.CoverSize
import dev.nocturn.app.ui.screens.player.lyricsshare.DesignWidth
import dev.nocturn.app.ui.screens.player.lyricsshare.LyricsShareBackground
import dev.nocturn.app.ui.screens.player.lyricsshare.LyricsShareRenderer
import dev.nocturn.app.ui.screens.player.lyricsshare.LyricsShareSnapshot
import dev.nocturn.app.ui.screens.player.lyricsshare.Margin
import dev.nocturn.app.ui.screens.player.lyricsshare.ShareAssets
import dev.nocturn.app.ui.screens.player.lyricsshare.exportWidth
import dev.nocturn.app.ui.screens.player.lyricsshare.measureLyricsShare
import dev.nocturn.app.ui.theme.NocturnDarkColors
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsShareRendererTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val palette = with(NocturnDarkColors) {
        ArtworkPalette(primary.toArgb(), tertiary.toArgb(), surfaceContainerHighest.toArgb())
    }
    private val all = ArtworkOptions(translation = true, romanization = true)

    private fun snapshot(vararg text: LyricLine) = checkNotNull(
        LyricsShareSnapshot.create(PreviewData.songs.first(), Lyrics(text.toList()), 0),
    )

    private suspend fun renderer(
        song: LyricsShareSnapshot, cover: Bitmap? = null, options: ArtworkOptions = all,
    ): LyricsShareRenderer {
        val assets = ShareAssets(cover, LyricsShareBackground.create(cover, palette))
        return ArtworkRequest(song, song.lines, options, assets).renderer(context)
    }

    @Test
    fun oneLineAndAllRatiosKeepEveryGlyphAndAnUncroppedFooter() = runBlocking {
        val song = snapshot(LyricLine(0, "明天见。"))
        for (ratio in ArtworkRatio.entries) {
            val layout = measureLyricsShare(song, song.lines, all.copy(ratio = ratio), false)
            assertEquals(ratio.height ?: 1080, layout.height)
            assertTrue(layout.text.first().top > 150)
            assertEquals(3, layout.text.size)
            assertTrue(layout.brandTop + 36 < layout.height)
            assertTrue(layout.coverTop + CoverSize < layout.height)
        }
        val image = renderer(song).render(preview = false)
        assertEquals(1440, image.width)
        assertEquals(1440, image.height)
        assertEquals(255, Color.alpha(image.getPixel(0, 0)))
        assertEquals(255, Color.alpha(image.getPixel(image.width - 1, image.height - 1)))
        image.recycle()
    }

    @Test
    @Config(sdk = [28, 36])
    fun longWordsPunctuationAndMixedScriptsAreNeverEllipsizedOrSplitFromCaptions() = runBlocking {
        val song = snapshot(
            LyricLine(0, "今天，阳光洒在窗前。让风带走旧日的故事，去往那座海边的小城。"),
            LyricLine(1, "Words stay together as long as they fit", "一句译文\n还有第二行"),
            LyricLine(2, "あの夏の朝", "那个夏天的清晨", romanization = "ano natsu no asa"),
            LyricLine(3, "밤하늘의 별빛 · 光"),
            LyricLine(4, "extraordinary".repeat(14)),
        )
        val layout = measureLyricsShare(song, song.lines, all, false)
        val blocks = layout.text.dropLast(2)
        assertEquals(8, blocks.size)
        assertEquals(2, blocks[2].layout.lineCount)
        assertTrue(blocks.last().layout.lineCount > 3)
        for (block in blocks) {
            val text = block.layout
            assertEquals(text.text.length, text.getLineEnd(text.lineCount - 1))
            for (line in 0 until text.lineCount) {
                assertEquals(0, text.getEllipsisCount(line))
                assertTrue(text.getLineWidth(line) <= text.width + 2)
                assertFalse(text.text[text.getLineStart(line)] in "。，、！")
            }
        }
        for ((first, next) in blocks.zipWithNext()) {
            assertTrue(first.top + first.layout.height < next.top)
        }
        val translated = blocks[1]
        val captionGap = blocks[2].top - translated.top - translated.layout.height
        val stanzaGap = blocks[1].top - blocks[0].top - blocks[0].layout.height
        assertTrue(captionGap in 1 until stanzaGap / 2)
        val plain = measureLyricsShare(song, song.lines, ArtworkOptions(false, false), false)
        assertEquals(song.lines.size + 2, plain.text.size)
        assertTrue(plain.height < layout.height)
    }

    @Test
    fun brightDarkAndSaturatedCoversKeepContrastAndTheClearThumbnail() = runBlocking {
        val song = snapshot(LyricLine(0, "Into the light", "光落在海面"))
        for (color in listOf(Color.WHITE, Color.BLACK, Color.YELLOW, Color.CYAN, Color.GRAY, Color.MAGENTA)) {
            val cover = createBitmap(72, 88).apply { eraseColor(color) }
            val scene = renderer(song, cover)
            val bitmap = scene.render(preview = false)
            val scale = bitmap.width / DesignWidth.toFloat()
            for (block in scene.layout.text) {
                val fg = Color.argb(block.layout.paint.alpha, 255, 255, 255)
                val bg = bitmap.getPixel(5, ((block.top + block.layout.height / 2) * scale).toInt())
                assertTrue("Contrast at ${block.top}", ColorUtils.calculateContrast(fg, bg) >= 4.5)
            }
            assertEquals(
                color,
                bitmap.getPixel(
                    ((DesignWidth - Margin - CoverSize / 2) * scale).toInt(),
                    ((scene.layout.coverTop + CoverSize / 2) * scale).toInt(),
                ),
            )
            bitmap.recycle()
            cover.recycle()
        }
    }

    @Test
    fun fourteenLinesGrowAndUnsafeSizesAreRejectedBeforeAllocation() = runBlocking {
        val lyrics = Lyrics(List(14) { LyricLine(it * 1000L, "A line that wraps naturally, again and again", "上行\n下行") })
        val longSong = PreviewData.songs.first().copy(
            name = "Extraordinarily long song title ".repeat(8),
            artists = listOf(ArtistRef(1, "演奏者和歌手".repeat(17))),
        )
        val song = checkNotNull(LyricsShareSnapshot.create(longSong, lyrics, 0))
        val cover = createBitmap(48, 48).apply { eraseColor(Color.DKGRAY) }
        val scene = renderer(song, cover)
        val layout = scene.layout
        assertTrue(layout.height > 1920)
        assertEquals(30, layout.text.size)
        for (block in layout.text.takeLast(2)) {
            assertTrue(block.layout.width + Margin < DesignWidth - Margin - CoverSize)
        }
        assertTrue(layout.text.last().top + layout.text.last().layout.height < layout.brandTop)
        val png = scene.render(preview = false)
        assertTrue(png.height > png.width * 3)
        png.recycle()
        cover.recycle()
        assertEquals(1080, exportWidth(4000, 20_000_000))
        assertThrows(ArtworkException::class.java) { exportWidth(50_000, Long.MAX_VALUE) }
        for (ratio in ArtworkRatio.entries.drop(1)) {
            val error = runCatching { measureLyricsShare(song, song.lines, all.copy(ratio = ratio), true) }.exceptionOrNull()
            assertTrue(error is ArtworkException && error.suggestAuto)
        }
    }

    @Test
    fun previewAndPngUseIdenticalLineBreaksAndBaselines() = runBlocking {
        val state = PreviewData.bilingualPlayerState
        val song = checkNotNull(LyricsShareSnapshot.create(checkNotNull(state.song), state.lyrics, 1))
        val scene = renderer(song)
        val preview = scene.render(preview = true)
        val full = scene.render(preview = false)
        val output = File("build/screenshots/lyrics-share-fallback.png").apply { parentFile?.mkdirs() }
        output.outputStream().use { assertTrue(full.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val decoded = BitmapFactory.decodeFile(output.absolutePath)
        assertTrue(full.sameAs(decoded))
        for (block in scene.layout.text) {
            for (line in 0 until block.layout.lineCount) {
                val y = block.top + block.layout.getLineBaseline(line)
                for (image in listOf(preview, decoded)) {
                    val scale = image.width / DesignWidth.toFloat()
                    val row = (y * scale).toInt() - 3
                    assertTrue("Missing text at baseline $y", (Margin..(DesignWidth - Margin)).any { x ->
                        val rgb = image.getPixel((x * scale).toInt(), row)
                        ColorUtils.calculateLuminance(rgb) > 0.32
                    })
                }
            }
        }
        listOf(preview, full, decoded).forEach { it.recycle() }
    }
}
