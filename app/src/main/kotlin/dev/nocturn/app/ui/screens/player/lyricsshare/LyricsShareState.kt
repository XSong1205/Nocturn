package dev.nocturn.app.ui.screens.player.lyricsshare

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import coil3.imageLoader
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.ui.screens.player.PlayerArtworkKey
import dev.nocturn.app.ui.screens.player.PlayerArtworkPresentation
import dev.nocturn.app.ui.screens.player.fetchPlayerArtworkImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Retained only for the life of this editor. No Activity, playback state or rendered PNG. */
@Stable
internal class LyricsShareState(
    val document: LyricsShareSnapshot,
    val initialCover: ImageBitmap?,
    initialOptions: ArtworkOptions,
) {
    var selection by mutableStateOf(LyricsSelection(setOf(document.anchor)))
        private set
    var options by mutableStateOf(initialOptions)
        private set
    var preview by mutableStateOf(false)

    fun select(index: Int): Boolean {
        selection = selection.toggle(index) ?: return false
        return true
    }

    fun clear() { selection = selection.copy(indices = emptySet()) }
    fun changeMode(mode: SelectionMode) { selection = selection.copy(mode = mode) }
    fun setTranslation(show: Boolean) { options = options.copy(translation = show) }
    fun setRomanization(show: Boolean) { options = options.copy(romanization = show) }
    fun changeRatio(ratio: ArtworkRatio) { options = options.copy(ratio = ratio) }

    companion object {
        fun open(
            song: Song,
            lyrics: Lyrics,
            sourceIndex: Int,
            translation: Boolean,
            romanization: Boolean,
            artwork: PlayerArtworkPresentation?,
        ): LyricsShareState? {
            val document = LyricsShareSnapshot.create(song, lyrics, sourceIndex) ?: return null
            val matching = artwork?.takeIf { it.key == PlayerArtworkKey(song.id, song.cover) }
            return LyricsShareState(
                document, matching?.image,
                ArtworkOptions(translation && document.hasTranslation, romanization && document.hasRomanization),
            )
        }
    }
}

internal class ShareAssets(
    val cover: Bitmap?,
    val background: LyricsShareBackground,
) {
    companion object {
        suspend fun prepare(context: Context, editor: LyricsShareState, palette: ArtworkPalette) =
            withContext(Dispatchers.Default) {
                // During a track transition the visible player may still show the previous sleeve.
                val image = editor.initialCover ?: fetchPlayerArtworkImage(
                    context, context.imageLoader, editor.document.coverUrl, cacheOnly = true,
                )
                val cover = image?.asAndroidBitmap()
                ShareAssets(cover, LyricsShareBackground.create(cover, palette))
            }
    }
}

internal data class ArtworkRequest(
    val document: LyricsShareSnapshot,
    val lines: List<ShareLine>,
    val options: ArtworkOptions,
    val assets: ShareAssets,
) {
    suspend fun renderer(context: Context) = withContext(Dispatchers.Default) {
        val layout = measureLyricsShare(context, document, lines, options, assets.cover != null)
        LyricsShareRenderer(context, assets.cover, assets.background, layout)
    }
}
