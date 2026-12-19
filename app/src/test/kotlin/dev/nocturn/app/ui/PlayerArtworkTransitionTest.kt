package dev.nocturn.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import coil3.ImageLoader
import coil3.asImage
import coil3.intercept.Interceptor
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.app.ui.screens.player.PlayerArtworkState
import dev.nocturn.app.ui.screens.player.rememberPlayerArtworkState
import dev.nocturn.app.ui.theme.NocturnTheme
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Deterministic Coil requests for the Now Playing artwork hand-off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerArtworkTransitionTest {
    @get:Rule
    val compose = createComposeRule()

    private val loaders = mutableListOf<ImageLoader>()

    @After
    fun shutdownImageLoaders() {
        loaders.forEach(ImageLoader::shutdown)
    }

    @Test
    fun nextCoverWaitsForExitAndBothLoadsBeforeCommittingColorAndBitmapTogether() {
        val nextSongGate = CompletableDeferred<Unit>()
        val nextRequests = AtomicInteger()
        val loader = imageLoader { chain ->
            if (chain.request.data.toString().contains("next")) {
                nextRequests.incrementAndGet()
                nextSongGate.await()
                success(chain.request, Blue)
            } else {
                success(chain.request, Red)
            }
        }
        val song = mutableStateOf<Song?>(track(1, "first"))
        val observed = AtomicReference<Observation?>(null)
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                val state = rememberPlayerArtworkState(song.value, loader)
                val presentation = state.presentation
                val alpha = state.alpha.value
                val scale = state.scale.value
                SideEffect { observed.set(Observation(presentation, alpha, scale)) }
            }
        }

        awaitCondition { observed.get()?.presentation?.key?.songId == 1L && observed.get()?.image != null }
        val first = observed.get()!!.presentation!!
        assertTrue("first cover uses its extracted color", isRed(first.seed))

        compose.runOnIdle { song.value = track(2, "next") }
        awaitCondition { nextRequests.get() >= 2 && observed.get()!!.alpha < 0.02f }
        val loading = observed.get()!!
        assertEquals("old artwork stays in composition while loading", 1L, loading.presentation?.key?.songId)
        assertEquals("old bitmap stays attached while loading", first.image, loading.presentation?.image)
        assertTrue("the old cover is fully shrunk and faded before presentation changes (alpha=${loading.alpha}, scale=${loading.scale})", loading.alpha < 0.02f)
        assertTrue("both bitmap and color requests started", nextRequests.get() >= 2)

        nextSongGate.complete(Unit)
        awaitCondition { observed.get()?.presentation?.key?.songId == 2L }
        val committed = observed.get()!!
        assertNotNull("next bitmap is present in the same commit", committed.presentation?.image)
        assertTrue("next backdrop seed comes from the same commit", isBlue(committed.presentation!!.seed))

        awaitCondition { observed.get()!!.alpha > 0.99f }
        assertTrue("next cover fades in after commit", observed.get()!!.alpha > 0.99f)
        assertTrue("next cover settles at its resting scale", observed.get()!!.scale in 0.999f..1.001f)
    }

    @Test
    fun imageSuccessWithoutItsColorDoesNotRevealTheNextCoverEarly() {
        val colorGate = CompletableDeferred<Unit>()
        val nextImageRequests = AtomicInteger()
        val loader = imageLoader { chain ->
            if (chain.request.data.toString().contains("next") && chain.size == Size(128, 128)) {
                colorGate.await()
                success(chain.request, Blue)
            } else if (chain.request.data.toString().contains("next")) {
                nextImageRequests.incrementAndGet()
                success(chain.request, Blue)
            } else {
                success(chain.request, Red)
            }
        }
        val song = mutableStateOf<Song?>(track(1, "first"))
        val observed = AtomicReference<Observation?>(null)
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                val state = rememberPlayerArtworkState(song.value, loader)
                val presentation = state.presentation
                val alpha = state.alpha.value
                val scale = state.scale.value
                SideEffect { observed.set(Observation(presentation, alpha, scale)) }
            }
        }

        awaitCondition { observed.get()?.presentation?.key?.songId == 1L && observed.get()?.image != null }
        compose.runOnIdle { song.value = track(2, "next") }
        awaitCondition { nextImageRequests.get() >= 1 && observed.get()!!.alpha < 0.02f }

        // The 480px bitmap has already resolved, but its 128px color extraction is still pending.
        assertEquals("cover and color commit synchronously", 1L, observed.get()?.presentation?.key?.songId)
        assertTrue("old cover is gone while the background is not yet ready (alpha=${observed.get()!!.alpha}, scale=${observed.get()!!.scale})", observed.get()!!.alpha < 0.02f)

        colorGate.complete(Unit)
        awaitCondition { observed.get()?.presentation?.key?.songId == 2L }
        val committed = observed.get()!!
        assertNotNull("next bitmap revealed only once color is ready", committed.presentation?.image)
        assertTrue("revealed with the extracted next-track color", isBlue(committed.presentation!!.seed))
    }

    @Test
    fun failedNextCoverEventuallyPresentsTheSemanticFallbackRatherThanAStaleBitmap() {
        val loader = imageLoader { chain ->
            if (chain.request.data.toString().contains("missing")) {
                error("Deterministic artwork failure")
            } else {
                success(chain.request, Red)
            }
        }
        val song = mutableStateOf<Song?>(track(1, "first"))
        val observed = AtomicReference<Observation?>(null)
        compose.setContent {
            NocturnTheme(themeMode = ThemeMode.Dark) {
                val state = rememberPlayerArtworkState(song.value, loader)
                val presentation = state.presentation
                val alpha = state.alpha.value
                val scale = state.scale.value
                SideEffect { observed.set(Observation(presentation, alpha, scale)) }
            }
        }

        awaitCondition { observed.get()?.presentation?.key?.songId == 1L && observed.get()?.image != null }
        compose.runOnIdle { song.value = track(2, "missing") }
        awaitCondition { observed.get()?.presentation?.key?.songId == 2L && (observed.get()?.alpha ?: 0f) > 0.99f }
        val fallback = observed.get()!!.presentation!!
        assertEquals("the old bitmap is not reused for a failed next cover", null, fallback.image)
        assertTrue("fallback backdrop is a concrete semantic color", fallback.seed != Color.Unspecified)
    }

    private data class Observation(
        val presentation: dev.nocturn.app.ui.screens.player.PlayerArtworkPresentation?,
        val alpha: Float,
        val scale: Float,
    ) {
        val image get() = presentation?.image
    }

    private fun awaitCondition(condition: () -> Boolean) {
        try {
            compose.waitUntil {
                compose.waitForIdle()
                condition()
            }
        } catch (failure: Throwable) {
            throw AssertionError("Artwork condition failed", failure)
        }
    }

    private fun imageLoader(interceptor: Interceptor): ImageLoader =
        ImageLoader.Builder(RuntimeEnvironment.getApplication())
            .memoryCache(null)
            .diskCache(null)
            .components { add(interceptor) }
            .build()
            .also(loaders::add)

    private fun track(id: Long, cover: String): Song = PreviewData.songs.first().copy(
        id = id,
        album = null,
        coverUrl = "https://artwork.test/$cover",
    )

    private fun success(request: ImageRequest, color: Int): SuccessResult =
        SuccessResult(image = bitmap(color).asImage(), request = request)

    private fun bitmap(color: Int): Bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
        eraseColor(color)
    }

    private fun isRed(color: Color): Boolean = color != Color.Unspecified &&
        color.red > color.green * 1.5f && color.red > color.blue * 1.5f

    private fun isBlue(color: Color): Boolean = color != Color.Unspecified &&
        color.blue > color.red * 1.5f && color.blue > color.green * 1.5f

    private companion object {
        const val Red = 0xFFE23434.toInt()
        const val Blue = 0xFF274CDE.toInt()
    }
}
