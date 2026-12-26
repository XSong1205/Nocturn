package dev.nocturn.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.loadXmlImageVector
import dev.nocturn.app.ui.theme.NocturnDarkColors
import org.xml.sax.InputSource

@Composable
internal fun nocturnMarkPainter(): Painter {
    val density = LocalDensity.current
    val vector = remember(density) {
        requireNotNull(WindowIcon::class.java.getResourceAsStream("/ic_nocturn_mark.xml")).use {
            loadXmlImageVector(InputSource(it), density)
        }
    }
    return rememberVectorPainter(vector)
}

/** AWT uses the window painter for the title bar, taskbar and Alt+Tab. */
internal class WindowIcon(private val mark: Painter) : Painter() {
    override val intrinsicSize = Size(256f, 256f)

    override fun DrawScope.onDraw() {
        drawRoundRect(NocturnDarkColors.surface, cornerRadius = CornerRadius(size.minDimension / 4))
        inset(size.minDimension * 0.055f) {
            with(mark) { draw(size, colorFilter = ColorFilter.tint(NocturnDarkColors.primary)) }
        }
    }
}
