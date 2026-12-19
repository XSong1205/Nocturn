@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package dev.nocturn.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import dev.nocturn.app.data.toPlayerLyrics
import dev.nocturn.app.ui.screens.player.LyricsView
import dev.nocturn.app.ui.theme.NocturnDarkColors
import dev.nocturn.app.ui.theme.NocturnTypography
import dev.nocturn.localapi.client.LyricLine
import dev.nocturn.localapi.client.LyricWord
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DesktopLyricsTest {
    @Test
    fun karaokeRendersAndSeeksAtPanelAndPlayerWidths() {
        val lyrics = List(12) { index ->
            val start = index * 4000L
            LyricLine(
                start, 4000, "风吹过第${index + 1}座桥",
                words = listOf(LyricWord(start, 2000, "风吹过"), LyricWord(start + 2000, 2000, "第${index + 1}座桥")),
                translation = "Across bridge ${index + 1}",
                romanization = "Fēng chuī guò",
            )
        }.toPlayerLyrics()
        for (width in listOf(296, 640)) {
            val position = mutableLongStateOf(8500)
            var clicked: Long? = null
            val scene = ImageComposeScene(width, 580) {
                MaterialTheme(colorScheme = NocturnDarkColors, typography = NocturnTypography) {
                    Surface {
                        LyricsView(
                            lyrics, position.longValue, loading = false, durationMs = 48000,
                            showRomanization = true, onLineClick = { clicked = it.startMs },
                        )
                    }
                }
            }
            try {
                var time = 0L
                fun render(): ByteArray {
                    repeat(20) { scene.render(time.also { time += 32_000_000 }).close() }
                    return scene.render(time).use { image -> requireNotNull(image.encodeToData()).use { it.bytes } }
                }
                // Text measurement and resource preparation both run on Dispatchers.Default.
                val blank = scene.render(0L).use { image -> requireNotNull(image.encodeToData()).use { it.bytes } }
                val deadline = System.nanoTime() + 5_000_000_000L
                while (render().contentEquals(blank) && System.nanoTime() < deadline) Thread.sleep(10)
                val early = render()
                position.longValue = 10800
                val late = render()
                File("build/screenshots").apply { mkdirs() }.resolve("lyrics-$width.png").writeBytes(late)
                assertFalse(early.contentEquals(late), "Highlight should advance within the same line")
                val point = Offset(80f, if (width < 300) 145f else 105f)
                scene.sendPointerEvent(PointerEventType.Press, point)
                scene.sendPointerEvent(PointerEventType.Release, point)
                render()
                assertEquals(8000L, clicked)
                position.longValue = 500
                val rewound = render()
                assertFalse(rewound.contentEquals(late))
                scene.sendPointerEvent(PointerEventType.Scroll, point, scrollDelta = Offset(0f, 3f))
                assertFalse(render().contentEquals(rewound), "Mouse wheel should browse the lyrics")
            } finally {
                scene.close()
            }
        }
    }
}
