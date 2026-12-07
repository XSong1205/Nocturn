package dev.nocturn.app

import android.app.Application
import android.content.Context
import android.util.LruCache
import dev.nocturn.app.data.FavoriteStateStore
import dev.nocturn.app.data.LocalMusicRepository
import dev.nocturn.app.data.MusicRepository
import dev.nocturn.app.data.SettingsStore
import dev.nocturn.app.data.StreamQualityProfile
import dev.nocturn.app.data.download.DownloadManager
import dev.nocturn.app.playback.MediaSessionPlaybackEngine
import dev.nocturn.app.playback.MiPlayController
import dev.nocturn.app.playback.PlaybackEngine
import dev.nocturn.app.playback.SleepTimerController
import dev.nocturn.app.playback.StreamRequest
import dev.nocturn.app.playback.lyricon.LyriconManager

/**
 * Application-scoped dependency container. The embedded Node runtime is process-owned, so the
 * repository (and its HTTP client) and the media session connection live for the whole process.
 */
open class AppContainer(context: Context) {
    open val settings: SettingsStore = SettingsStore(context)

    open val repository: MusicRepository by lazy { LocalMusicRepository(context.applicationContext) }

    /** Shared quality ladder: manual picks from the player menu reach URL renewal too. */
    val qualityProfile: StreamQualityProfile by lazy { StreamQualityProfile(settings) }

    internal val openedStreams = LruCache<Long, StreamRequest>(64)

    /** Human-readable quality of every resolved item ("无损", "已下载", ...), shown before the first open. */
    internal val streamLabels = LruCache<Long, String>(64)

    /** Offline downloads: queue, payload files and the persisted index. */
    open val downloads: DownloadManager by lazy {
        DownloadManager(context.applicationContext, repository, settings, qualityProfile)
    }

    /** Process-scoped sleep timer: survives Activity destruction while the media session plays. */
    val sleepTimer: SleepTimerController by lazy { SleepTimerController(playback) }

    /** SDK-free 小米妙播 bridge: cast state + optional vendor picker. */
    open val miPlay: MiPlayController by lazy { MiPlayController(context.applicationContext) }

    open val playback: PlaybackEngine by lazy { MediaSessionPlaybackEngine(context.applicationContext) }

    open val favorites: FavoriteStateStore by lazy {
        FavoriteStateStore(
            isLoggedIn = { repository.isLoggedIn() },
            currentAccountId = { repository.session.value?.id },
            loadLikedSongIds = { repository.likedSongIds() },
            persistLiked = { accountId, songId, liked -> repository.setLiked(songId, liked, accountId) },
        )
    }

    open val lyriconManager: LyriconManager by lazy {
        LyriconManager(
            context = context.applicationContext,
            playback = playback,
            repository = repository,
            settings = settings,
        )
    }
}

open class NocturnApplication : Application() {
    @Volatile
    private var customContainer: AppContainer? = null

    var container: AppContainer
        get() = customContainer ?: synchronized(this) {
            customContainer ?: AppContainer(this).also { customContainer = it }
        }
        set(value) {
            synchronized(this) {
                customContainer = value
            }
        }

    override fun onCreate() {
        super.onCreate()
        container.lyriconManager.start()
    }
}
