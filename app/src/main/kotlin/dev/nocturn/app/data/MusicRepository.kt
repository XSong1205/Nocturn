package dev.nocturn.app.data

import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.initialMembership
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.DefaultSearchKeyword
import dev.nocturn.app.data.model.FreeListenClaimResult
import dev.nocturn.app.data.model.FreeListenRights
import dev.nocturn.app.data.model.HomeFeed
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.PlaylistEditResult
import dev.nocturn.app.data.model.PlaylistSongsPage
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.QrChallenge
import dev.nocturn.app.data.model.QrPollResult
import dev.nocturn.app.data.model.SearchAlbumsPage
import dev.nocturn.app.data.model.SearchArtistsPage
import dev.nocturn.app.data.model.SearchPlaylistsPage
import dev.nocturn.app.data.model.SearchSongsPage
import dev.nocturn.app.data.model.Song
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import dev.nocturn.localapi.client.RoamingMode
import dev.nocturn.localapi.client.RoamingScene
import kotlinx.coroutines.flow.StateFlow

/** How one listen round ended on the player side. NCBL only accepts these two wire values. */
enum class ScrobbleEnd(val wireValue: String) {
    /** The track reached its natural end (or the player considers it finished). */
    Completed("playend"),

    /** The user switched tracks, stopped/replayed, paused into a new round, or the process died. */
    Interrupted("interrupt"),
}

/**
 * Self-contained metadata for one actual listen round. A round id is issued by the player and
 * reused for every durable checkpoint, so a retry never creates a second cloud listen.
 */
data class ScrobbleDraft(
    val songId: Long,
    val totalSeconds: Int? = null,
    val sourceId: Long? = null,
    val source: String = "song",
    val songName: String? = null,
    val artistName: String? = null,
    val fee: Int? = null,
    val level: AudioQuality? = null,
    val deviceName: String? = null,
)

/**
 * The single data source for the client. Implementations talk to the embedded LocalAPI
 * (API Enhanced) through [dev.nocturn.localapi.client.LocalApiClient], normalise JSON into
 * the [dev.nocturn.app.data.model] domain models and keep the account cookie on device.
 *
 * Every method suspends: callers must not invoke these on the main thread. Errors are
 * raised as [MusicRepositoryException] with a user-presentable Chinese message so the UI can
 * render a retry state without leaking upstream response bodies (they may contain account
 * data).
 */
interface MusicRepository {
    /** Anonymous-friendly discovery feed: account-aware recommended playlists and charts. */
    suspend fun homeFeed(): HomeFeed

    suspend fun playlistDetail(id: Long): PlaylistDetail

    suspend fun playlistSongs(id: Long, offset: Int = 0, limit: Int = 50): PlaylistSongsPage

    suspend fun searchSongs(keyword: String, offset: Int = 0, limit: Int = 30): SearchSongsPage

    suspend fun searchPlaylists(keyword: String, offset: Int = 0, limit: Int = 30): SearchPlaylistsPage

    suspend fun searchAlbums(keyword: String, offset: Int = 0, limit: Int = 30): SearchAlbumsPage

    suspend fun searchArtists(keyword: String, offset: Int = 0, limit: Int = 30): SearchArtistsPage

    /** Keyboard completion candidates for the search field. */
    suspend fun searchSuggestions(keyword: String): List<String>

    /** Trending search keywords for the idle search page. */
    suspend fun hotSearches(): List<String>

    /** The service's rotating default keyword, shown as a chip on the idle search page. */
    suspend fun defaultKeyword(): DefaultSearchKeyword?

    suspend fun albumDetail(id: Long): AlbumDetail

    suspend fun artistDetail(id: Long): ArtistDetail

    /** Fetches full song metadata for a batch of song IDs (e.g. enriching a recovered session queue). */
    suspend fun songDetails(ids: List<Long>): List<Song> = emptyList()

    /** Parsed, time-stamped lyrics (YRC/LRC with translation when available). */
    suspend fun lyrics(songId: Long): Lyrics

    /** Optional word-synced replacement fetched after [lyrics] was shown; null keeps the original lyrics. */
    suspend fun wordSyncedLyrics(songId: Long): Lyrics? = null

    /** Batch playable URLs for a queue. Keys are song IDs; null values mean "no source". */
    suspend fun streamUrls(
        ids: List<Long>,
        quality: AudioQuality,
        immerseType: ImmerseType? = null,
        unblock: Boolean = false,
    ): Map<Long, String?>

    suspend fun streamCandidates(
        ids: List<Long>, quality: AudioQuality, immerseType: ImmerseType?, unblock: Boolean,
    ): Map<Long, AudioStream> = streamUrls(ids, quality, immerseType, unblock).mapNotNull { (id, url) ->
        url?.takeIf { it.isNotBlank() }?.let { id to AudioStream(it, quality, quality) }
    }.toMap()

    // ---------------------------------------------------------------------------------------
    // Account and session
    // ---------------------------------------------------------------------------------------

    val session: StateFlow<AccountProfile?>

    fun isLoggedIn(): Boolean = session.value != null

    suspend fun createQrChallenge(): QrChallenge

    /** Polls the QR key once. On [dev.nocturn.app.data.model.QrLoginState.Authorized] the
     *  implementation persists the returned cookie (encrypted at rest) and updates [session]. */
    suspend fun pollQrLogin(key: String): QrPollResult

    suspend fun sendLoginCode(phone: String, countryCode: String = "86")

    suspend fun loginWithCode(phone: String, captcha: String, countryCode: String = "86"): AccountProfile

    suspend fun loginWithPassword(phone: String, password: String, countryCode: String = "86"): AccountProfile

    /** Restores and validates the stored account session. Null means anonymous. */
    suspend fun restoreSession(): AccountProfile?

    /**
     * Reports a custom display name to NetEase 「登录设备管理」 for the current session's device
     * (upstream `/deviceinfo/center/upload`). Returns the applied name; implementations that do
     * not support device branding may treat it as a no-op.
     */
    suspend fun uploadLoginDeviceName(deviceName: String): String = deviceName.trim()

    /** Current account's streaming rights. Offline repositories can use the login profile. */
    suspend fun musicMembership(): MusicMembership = session.value.initialMembership()

    suspend fun logout()

    suspend fun accountStats(): AccountStats

    suspend fun userPlaylists(): List<PlaylistSummary>

    suspend fun likedSongIds(): Set<Long>

    /** Likes or unlikes a song for the logged-in account; returns the resulting state. */
    suspend fun setLiked(songId: Long, liked: Boolean, accountId: Long): Boolean

    suspend fun likedSongs(): List<Song>

    /** Fetches the smart recommendation queue for heartbeat mode (/playmode/intelligence/list). */
    suspend fun intelligenceList(songId: Long, playlistId: Long, startSongId: Long? = null): List<Song> = emptyList()

    suspend fun dailySongs(): List<Song>

    /** Private FM and homepage style picks, separate from daily picks. */
    suspend fun personalizedSongs(): List<Song>

    /** One private-roaming recommendation batch. An empty list is not a failure. */
    suspend fun personalRoaming(mode: RoamingMode, scene: RoamingScene? = null): List<Song> = emptyList()

    /** Removes [songId] from private FM. True only when the service confirmed the change. */
    suspend fun trashPersonalRoamingSong(songId: Long): Boolean = false

    suspend fun recentSongs(): List<Song>

    suspend fun setPlaylistSubscribed(playlistId: Long, subscribed: Boolean): Boolean

    /** Creates a playlist for the signed-in account and returns its server summary. */
    suspend fun createPlaylist(name: String, privatePlaylist: Boolean = false): PlaylistSummary? = null

    suspend fun updatePlaylistName(playlistId: Long, name: String): Boolean = false

    suspend fun updatePlaylistDescription(playlistId: Long, description: String): Boolean = false

    suspend fun updatePlaylistTags(playlistId: Long, tags: List<String>): Boolean = false

    suspend fun deletePlaylist(playlistId: Long): Boolean = false

    /**
     * Adds [songIds] to an account playlist through the single-submission `playlist/tracks`
     * adapter. Business codes are preserved (512 = tracks already present or unavailable).
     */
    suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>): PlaylistEditResult =
        PlaylistEditResult(success = false, code = -1)

    /** Removes [songIds] from an account playlist; business codes are preserved. */
    suspend fun removeFromPlaylist(playlistId: Long, songIds: List<Long>): PlaylistEditResult =
        PlaylistEditResult(success = false, code = -1)

    /** Reorders a playlist to exactly [orderedSongIds]; business codes are preserved. */
    suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<Long>): PlaylistEditResult =
        PlaylistEditResult(success = false, code = -1)

    /** Complete ordered track-id list for a playlist (including tracks without song details). */
    suspend fun playlistTrackIds(playlistId: Long): List<Long> = emptyList()

    /** Queries remaining free listening time and today's claim status. */
    suspend fun getFreeListenRights(): FreeListenRights = FreeListenRights()

    /** Claims free listening time via incentive ad reward flow. */
    suspend fun claimFreeListen(): FreeListenClaimResult = FreeListenClaimResult(false, "Not implemented")

    /**
     * Persists the currently accumulated real playback time for [roundId]. The entry stays
     * open and is never uploaded yet; it only survives process death and app restarts.
     */
    suspend fun checkpointScrobble(roundId: String, draft: ScrobbleDraft, playedMs: Long): Boolean = false

    /**
     * Closes [roundId] with the actual played time and submits it through NCBL `_plv` + `_pld`.
     * The closed record is persisted before the network call and retried on failure; no legacy
     * weblog/desktop fallback is sent.
     */
    suspend fun finishScrobble(
        roundId: String,
        draft: ScrobbleDraft,
        playedMs: Long,
        end: ScrobbleEnd,
    ): Boolean = false

    /** Drops an uncommitted checkpoint, e.g. when scrobble was disabled during the round. */
    suspend fun discardScrobble(roundId: String) {}

    /** Closes checkpoints left open by a dead process and submits them as interrupted listens. */
    suspend fun recoverPendingScrobbles(): Int = 0

    /** Retries due NCBL uploads for the signed-in account only. Returns how many were accepted. */
    suspend fun retryPendingScrobbles(force: Boolean = false): Int = 0

    /** Submits real-time play state and maintains playback session tracking. */
    suspend fun submitPlayState(
        songId: Long,
        sessionId: String? = null,
        progressSeconds: Int = 0,
        playMode: String = "list_loop",
    ): Boolean = false

    /** Releases the HTTP client. The embedded Node runtime is process-owned and keeps running. */
    fun close()
}

/** A repository failure with a short, user-presentable Chinese message. */
class MusicRepositoryException(
    val kind: Kind,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    enum class Kind { Offline, Service, Unavailable, Empty, Unknown }
}
