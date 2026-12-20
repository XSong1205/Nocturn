package dev.nocturn.app.ui.screens.player.lyricsshare

import android.content.Context
import android.graphics.Canvas
import dev.nocturn.app.R

internal const val BrandHeight = 36

/** Both glyphs are vector outlines. The wordmark never depends on the device's font set. */
internal fun Canvas.drawNocturnBrand(context: Context, top: Int, opacity: Int) {
    fun draw(id: Int, x: Int, y: Int, width: Int, height: Int) {
        requireNotNull(context.getDrawable(id)).mutate().apply {
            alpha = opacity
            setBounds(x, y, x + width, y + height)
            draw(this@drawNocturnBrand)
        }
    }
    draw(R.drawable.ic_nocturn_brand_mark, Margin, top, BrandHeight, BrandHeight)
    draw(R.drawable.ic_nocturn_wordmark, Margin + BrandHeight + 10, top + 2, 160, 32)
}
