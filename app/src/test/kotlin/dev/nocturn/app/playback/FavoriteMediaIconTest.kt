package dev.nocturn.app.playback

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "440dpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FavoriteMediaIconTest {
    @Test
    fun heartsKeepVectorEdgesAfterHyperOsRasterization() {
        val context = RuntimeEnvironment.getApplication()
        val systemIconSize = (40 * context.resources.displayMetrics.density).roundToInt()
        for (liked in listOf(false, true)) {
            val button = LikeMediaButton.create(isLiked = liked, enabled = true)
            val icon = requireNotNull(Icon.createWithResource(context, button.iconResId).loadDrawable(context))
            val direct = render(icon, systemIconSize, systemIconSize)
            // HyperOS OS2.0.12.0.ULOCNXM rasterizes at the intrinsic size, then scales without filtering.
            val intrinsic = render(icon, icon.intrinsicWidth, icon.intrinsicHeight)
            val system = Bitmap.createScaledBitmap(intrinsic, systemIconSize, systemIconSize, false)
            try {
                assertTrue(
                    "System rasterization must preserve vector edges (liked=$liked)",
                    direct.sameAs(system),
                )
            } finally {
                direct.recycle()
                if (system !== intrinsic) system.recycle()
                intrinsic.recycle()
            }
        }
    }

    private fun render(drawable: Drawable, width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            drawable.setBounds(0, 0, width, height)
            drawable.draw(Canvas(bitmap))
        }
}
