package dev.nocturn.app.data

import dev.nocturn.app.data.MusicRepositoryException.Kind
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.DefaultSearchKeyword
import dev.nocturn.app.data.model.FreeListenClaimResult
import dev.nocturn.app.data.model.FreeListenRights
import dev.nocturn.app.data.model.HomeFeed
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.PlaylistEditResult
import dev.nocturn.app.data.model.PlaylistSongsPage
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.QrChallenge
import dev.nocturn.app.data.model.QrLoginState
import dev.nocturn.app.data.model.QrPollResult
import dev.nocturn.app.data.model.SearchAlbumsPage
import dev.nocturn.app.data.model.SearchArtistsPage
import dev.nocturn.app.data.model.SearchPlaylistsPage
import dev.nocturn.app.data.model.SearchSongsPage
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.Toplist
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import dev.nocturn.localapi.client.LocalApiClient
import dev.nocturn.localapi.client.LocalApiEndpoint
import dev.nocturn.localapi.client.LocalApiException
import dev.nocturn.localapi.client.PlaylistTrackOperation
import dev.nocturn.localapi.client.RoamingMode
import dev.nocturn.localapi.client.RoamingScene
import dev.nocturn.localapi.client.personalFm
import dev.nocturn.localapi.client.homeRecommendations
import dev.nocturn.localapi.client.trashPersonalFmSong
import dev.nocturn.localapi.client.vipInfoV2
import dev.nocturn.localapi.client.qqLyricQrc
import dev.nocturn.localapi.client.qqSearch
import dev.nocturn.localapi.client.relayPlayStateSubmit
import dev.nocturn.localapi.client.scrobbleV1
import dev.nocturn.localapi.client.uploadDeviceName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import dev.nocturn.localapi.client.QrcLyricConverter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Normalisation, authentication, library operations and playback requests shared by Android
 * and Windows. The host owns its LocalAPI lifetime and supplies encrypted session storage.
 * Ask the host for a client on each call so desktop can restart a terminated Node process.
 */
internal class SharedMusicRepository(
    private val sessionStore: AccountSessions,
    private val api: suspend () -> LocalApiClient,
    private val qqLyricFallbackEnabled: () -> Boolean = { false },
    private val homeSongLimit: Int = 12,
    private val closeClient: () -> Unit = {},
    private val scrobbleQueue: ScrobbleQueue = ScrobbleQueue(null),
    private val scrobbleClock: () -> Long = System::currentTimeMillis,
) : MusicRepository {
    private val authenticator = AccountAuthenticator(api, sessionStore::save)
    private val scrobbleFlushMutex = Mutex()
    private val liveScrobbleRounds = ConcurrentHashMap.newKeySet<String>()

    /** Raw NetEase lyric body of the latest request, reused (not refetched) when QQ lyrics need translation extras. */
    @Volatile
    private var rawLyrics: Pair<Long, JsonObject>? = null

    /** Guest cookie used only when the QR key call needs a session; never an account credential. */
    @Volatile
    private var qrGuestCookie: String? = null

    override val session: StateFlow<AccountProfile?> = sessionStore.session

    // ---------------------------------------------------------------------------------------
    // Discovery
    // ---------------------------------------------------------------------------------------

    override suspend fun homeFeed(): HomeFeed = withContext(Dispatchers.IO) {
        guarded {
            val accountCookie = sessionStore.accountIdentity()?.first
            val cookie = accountCookie ?: sessionStore.anonymousCookie()
            val loggedIn = accountCookie != null
            coroutineScope {
                val playlistJob = async { attempt { fetchRecommendedPlaylists(cookie, loggedIn) } }
                val chartJob = async { attempt { fetchToplists() } }
                val dailyJob = accountCookie?.let {
                    async { attempt { fetchDailySongs(it) } }
                }
                val homepageJob = async { attempt { api().homeRecommendations(accountCookie) } }
                val playlists = playlistJob.await()
                val charts = chartJob.await()
                val daily = dailyJob?.await()
                val recommendations = homepageJob.await()
                val homepageBlocks = recommendations.getOrNull()?.homepage

                // Resolve radar playlist:
                // 1) From recommended playlists whose name contains "雷达"
                // 2) From homepage block HOMEPAGE_BLOCK_MGC_PLAYLIST
                val recommendedList = playlists.getOrElse { emptyList() }
                val radarFromPlaylists = recommendedList.firstOrNull { it.name.contains("雷达") }
                val rawRadar = radarFromPlaylists
                    ?: homepageBlocks?.let { NeteaseJson.parseHomepageRadarPlaylists(it) }?.firstOrNull()
                // When anonymous, do not attempt to load dynamic/auth-dependent remote covers.
                val radarPlaylist = if (!loggedIn && rawRadar != null) {
                    rawRadar.copy(coverUrl = null)
                } else {
                    rawRadar
                }

                // Degrade block by block, but never show an empty home page as "success".
                val chartList = charts.getOrElse { emptyList() }
                val dailyList = daily?.getOrElse { emptyList() } ?: emptyList()
                val songList = NeteaseJson.parseHomeSongs(recommendations.getOrNull()?.songs.orEmpty(), homeSongLimit)

                val hasAnyContent = recommendedList.isNotEmpty() ||
                    chartList.isNotEmpty() ||
                    dailyList.isNotEmpty() ||
                    songList.isNotEmpty() ||
                    radarPlaylist != null

                if (!hasAnyContent) {
                    val firstFailure = listOfNotNull(
                        playlists.exceptionOrNull(),
                        charts.exceptionOrNull(),
                        recommendations.exceptionOrNull(),
                        daily?.exceptionOrNull(),
                    ).firstOrNull()
                    if (firstFailure != null) {
                        throw firstFailure
                    }
                }

                HomeFeed(
                    playlists = recommendedList,
                    charts = chartList,
                    dailySongs = dailyList,
                    personalizedSongs = songList,
                    radarPlaylist = radarPlaylist,
                    isLoggedIn = loggedIn,
                )
            }
        }
    }

    /**
     * "为你推荐" playlists.
     *
     * `/personalized` is a public shelf: it ignores the account, so a signed-in listener would get
     * the same generic list as an anonymous one. The account-aware `/recommend/resource` ("每日推荐
     * 歌单") is used whenever a session cookie is available, and the public shelf — now also sent the
     * cookie where upstream honours it — stays as the fallback for anonymous users and empty days.
     */
    private suspend fun fetchRecommendedPlaylists(
        cookie: String?,
        loggedIn: Boolean,
    ): List<PlaylistSummary> {
        if (loggedIn && cookie != null) {
            val accountPlaylists = try {
                NeteaseJson.parsePersonalizedPlaylists(
                    requestOk(
                        LocalApiEndpoint.RecommendResource,
                        buildJsonObject { put("cookie", cookie) },
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            if (accountPlaylists.isNotEmpty()) {
                return accountPlaylists.distinctBy { it.id }.take(RECOMMENDED_PLAYLIST_LIMIT)
            }
        }
        return NeteaseJson.parsePersonalizedPlaylists(
            requestOk(
                LocalApiEndpoint.Personalized,
                buildJsonObject {
                    put("limit", RECOMMENDED_PLAYLIST_LIMIT)
                    cookie?.let { put("cookie", it) }
                },
            ),
        )
    }

    private suspend fun fetchToplists(): List<Toplist> =
        NeteaseJson.parseToplists(requestOk(LocalApiEndpoint.Toplist))

    private suspend fun fetchDailySongs(cookie: String): List<Song> =
        NeteaseJson.parseRecommendSongs(
            requestOk(
                LocalApiEndpoint.RecommendSongs,
                buildJsonObject {
                    put("afresh", false)
                    put("cookie", cookie)
                },
            ),
        )

    // ---------------------------------------------------------------------------------------
    // Playlists
    // ---------------------------------------------------------------------------------------

    override suspend fun playlistDetail(id: Long): PlaylistDetail = withContext(Dispatchers.IO) {
        guarded {
            require(id > 0) { "A positive playlist id is required." }
            val cookie = cookieOrNull()
            val body = requestOk(
                LocalApiEndpoint.PlaylistDetail,
                buildJsonObject {
                    put("id", id.toString())
                    cookie?.let { put("cookie", it) }
                },
            )
            NeteaseJson.parsePlaylistDetail(body, session.value?.id)
                ?: throw MusicRepositoryException(Kind.Empty, "没有找到该歌单。")
        }
    }

    /**
     * Pages through the complete `trackIds` list: the detail response's `tracks` preview is
     * truncated, so only the id window is used to request exactly one page of song details.
     */
    override suspend fun playlistSongs(
        id: Long,
        offset: Int,
        limit: Int,
    ): PlaylistSongsPage = withContext(Dispatchers.IO) {
        guarded {
            require(id > 0) { "A positive playlist id is required." }
            val safeOffset = offset.coerceIn(0, MAX_OFFSET)
            val safeLimit = limit.coerceIn(1, MAX_BATCH)
            val cookie = cookieOrNull()
            val detail = requestOk(
                LocalApiEndpoint.PlaylistDetail,
                buildJsonObject {
                    put("id", id.toString())
                    cookie?.let { put("cookie", it) }
                },
            )
            val trackIds = NeteaseJson.parsePlaylistTrackIds(detail)
            val window = trackIds.asSequence().drop(safeOffset).take(safeLimit).toList()
            val songs = if (window.isEmpty()) emptyList() else {
                val songsBody = requestOk(
                    LocalApiEndpoint.SongDetail,
                    buildJsonObject {
                        put("ids", window.joinToString(","))
                        cookie?.let { put("cookie", it) }
                    },
                )
                NeteaseJson.parseSongs(songsBody.array("songs"))
            }
            val page = NeteaseJson.playlistSongsPage(trackIds, songs, safeOffset, safeLimit)
            if (safeOffset == 0) page.copy(detail = NeteaseJson.parsePlaylistDetail(detail, session.value?.id))
            else page
        }
    }

    override suspend fun songDetails(ids: List<Long>): List<Song> = withContext(Dispatchers.IO) {
        val uniqueIds = ids.asSequence().filter { it > 0L }.distinct().toList()
        if (uniqueIds.isEmpty()) return@withContext emptyList()
        guarded {
            val cookie = cookieOrNull()
            val songs = mutableListOf<Song>()
            for (batch in uniqueIds.chunked(MAX_BATCH)) {
                val body = requestOk(
                    LocalApiEndpoint.SongDetail,
                    buildJsonObject {
                        put("ids", batch.joinToString(","))
                        cookie?.let { put("cookie", it) }
                    },
                )
                songs += NeteaseJson.parseSongs(body.array("songs"))
            }
            songs
        }
    }

    // ---------------------------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------------------------

    override suspend fun searchSongs(
        keyword: String,
        offset: Int,
        limit: Int,
    ): SearchSongsPage = withContext(Dispatchers.IO) {
        guarded {
            val body = searchBody(SEARCH_TYPE_SONG, keyword, offset, limit)
            NeteaseJson.parseSearchSongsPage(body, offset.coerceAtLeast(0))
        }
    }

    override suspend fun searchPlaylists(
        keyword: String,
        offset: Int,
        limit: Int,
    ): SearchPlaylistsPage = withContext(Dispatchers.IO) {
        guarded {
            val body = searchBody(SEARCH_TYPE_PLAYLIST, keyword, offset, limit)
            NeteaseJson.parseSearchPlaylistsPage(body, offset.coerceAtLeast(0))
        }
    }

    override suspend fun searchAlbums(
        keyword: String,
        offset: Int,
        limit: Int,
    ): SearchAlbumsPage = withContext(Dispatchers.IO) {
        guarded {
            val body = searchBody(SEARCH_TYPE_ALBUM, keyword, offset, limit)
            NeteaseJson.parseSearchAlbumsPage(body, offset.coerceAtLeast(0))
        }
    }

    override suspend fun searchArtists(
        keyword: String,
        offset: Int,
        limit: Int,
    ): SearchArtistsPage = withContext(Dispatchers.IO) {
        guarded {
            val body = searchBody(SEARCH_TYPE_ARTIST, keyword, offset, limit)
            NeteaseJson.parseSearchArtistsPage(body, offset.coerceAtLeast(0))
        }
    }

    /**
     * Cloud search is preferred for richer results. A transport-level failure falls back to the
     * legacy search route once; the same [NeteaseJson] parsers accept both payload shapes.
     */
    private suspend fun searchBody(
        type: Int,
        keyword: String,
        offset: Int,
        limit: Int,
    ): JsonObject {
        val value = keyword.trim()
        require(value.isNotEmpty() && value.length <= MAX_KEYWORD) {
            "Search keywords must contain 1 to 200 characters."
        }
        val cookie = cookieOrNull()
        val parameters = buildJsonObject {
            put("keywords", value)
            put("type", type)
            put("limit", limit.coerceIn(1, MAX_BATCH))
            put("offset", offset.coerceIn(0, MAX_OFFSET))
            cookie?.let { put("cookie", it) }
        }
        return try {
            requestOk(LocalApiEndpoint.CloudSearch, parameters)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: LocalApiException) {
            requestOk(LocalApiEndpoint.Search, parameters)
        }
    }

    override suspend fun searchSuggestions(keyword: String): List<String> =
        withContext(Dispatchers.IO) {
            guarded {
                val value = keyword.trim().take(MAX_KEYWORD)
                if (value.isEmpty()) {
                    emptyList()
                } else {
                    val cookie = cookieOrNull()
                    NeteaseJson.parseSearchSuggestions(
                        requestOk(
                            LocalApiEndpoint.SearchSuggest,
                            buildJsonObject {
                                put("keywords", value)
                                put("type", "mobile")
                                cookie?.let { put("cookie", it) }
                            },
                        ),
                    )
                }
            }
        }

    override suspend fun hotSearches(): List<String> = withContext(Dispatchers.IO) {
        guarded {
            val cookie = cookieOrNull()
            val parameters = buildJsonObject {
                cookie?.let { put("cookie", it) }
            }
            NeteaseJson.parseHotSearches(requestOk(LocalApiEndpoint.SearchHotDetail, parameters))
        }
    }

    override suspend fun defaultKeyword(): DefaultSearchKeyword? = withContext(Dispatchers.IO) {
        guarded {
            val cookie = cookieOrNull()
            val parameters = buildJsonObject {
                cookie?.let { put("cookie", it) }
            }
            NeteaseJson.parseDefaultKeyword(requestOk(LocalApiEndpoint.SearchDefault, parameters))
        }
    }

    // ---------------------------------------------------------------------------------------
    // Album, artist and lyrics
    // ---------------------------------------------------------------------------------------

    override suspend fun albumDetail(id: Long): AlbumDetail = withContext(Dispatchers.IO) {
        guarded {
            require(id > 0) { "A positive album id is required." }
            val cookie = cookieOrNull()
            val body = requestOk(
                LocalApiEndpoint.Album,
                buildJsonObject {
                    put("id", id.toString())
                    cookie?.let { put("cookie", it) }
                },
            )
            NeteaseJson.parseAlbumDetail(body)
                ?: throw MusicRepositoryException(Kind.Empty, "没有找到该专辑。")
        }
    }

    /**
     * Identity/hot songs come from `/artists`; `/artist/detail` and `/artist/album` only enrich
     * the response, so a failure in either enrichment call leaves a usable detail page.
     */
    override suspend fun artistDetail(id: Long): ArtistDetail = withContext(Dispatchers.IO) {
        guarded {
            require(id > 0) { "A positive artist id is required." }
            val cookie = cookieOrNull()
            val identityParameters = buildJsonObject {
                put("id", id.toString())
                cookie?.let { put("cookie", it) }
            }
            coroutineScope {
                val artistJob = async { attempt { requestOk(LocalApiEndpoint.Artists, identityParameters) } }
                val detailJob = async { attempt { requestOk(LocalApiEndpoint.ArtistDetail, identityParameters) } }
                val albumsJob = async {
                    attempt {
                        requestOk(
                            LocalApiEndpoint.ArtistAlbum,
                            buildJsonObject {
                                put("id", id.toString())
                                put("limit", ARTIST_ALBUM_LIMIT)
                                put("offset", 0)
                                cookie?.let { put("cookie", it) }
                            },
                        )
                    }
                }
                // `/artist/detail` no longer carries a fan counter; the follow/count route supplies it.
                val followCountJob = async {
                    attempt {
                        requestOk(
                            LocalApiEndpoint.ArtistFollowCount,
                            buildJsonObject {
                                put("id", id.toString())
                                cookie?.let { put("cookie", it) }
                            },
                        )
                    }
                }
                val artist = artistJob.await()
                val detail = detailJob.await()
                val albums = albumsJob.await()
                val followCount = followCountJob.await()
                if (artist.isFailure && detail.isFailure) {
                    throw (artist.exceptionOrNull() ?: detail.exceptionOrNull()!!)
                }
                NeteaseJson.parseArtistDetail(
                    artist.getOrNull(),
                    detail.getOrNull(),
                    albums.getOrNull(),
                    followCount.getOrNull(),
                ) ?: throw MusicRepositoryException(Kind.Empty, "没有找到该歌手。")
            }
        }
    }

    /** YRC word lyrics are preferred; a track without word timing keeps its ordinary LRC. */
    override suspend fun lyrics(songId: Long): Lyrics = neteaseLyrics(songId)

    /** Optional QQ upgrade, run after the NetEase lyrics are already shown. Null keeps the NetEase lyrics. */
    override suspend fun wordSyncedLyrics(songId: Long): Lyrics? {
        if (!qqLyricFallbackEnabled()) return null
        val cached = rawLyrics?.takeIf { it.first == songId }?.second
        return attempt { qqLyrics(songId, cached) }.getOrNull()
    }

    /** QQ Music word-synced lyrics for a NetEase song, or null when no confident match / no word timing. */
    private suspend fun qqLyrics(songId: Long, cachedBody: JsonObject?): Lyrics? = withContext(Dispatchers.IO) {
        val cookie = cookieOrNull()
        val detail = requestOk(
            LocalApiEndpoint.SongDetail,
            buildJsonObject {
                put("ids", songId.toString())
                cookie?.let { put("cookie", it) }
            },
        )
        val song = NeteaseJson.parseSongs(detail.array("songs")).firstOrNull() ?: return@withContext null
        val keywords = "${song.name} ${song.artists.firstOrNull()?.name.orEmpty()}".trim().take(MAX_KEYWORD)
        val found = api().qqSearch(keywords)
        fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        fun norm(value: String): String = value.filter { it.isLetterOrDigit() }.lowercase()
        val candidates = (found["songs"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val target = norm(song.name)
        val targetArtists = song.artists.map { norm(it.name) }.filter { it.isNotEmpty() }
        // Title, artist and duration must be known on both sides; otherwise keep the NetEase lyrics.
        if (target.isEmpty() || targetArtists.isEmpty() || song.durationMs <= 0) return@withContext null
        fun seconds(candidate: JsonObject): Double = candidate.text("durationSec").toDoubleOrNull() ?: 0.0
        fun durationDiff(candidate: JsonObject): Long =
            kotlin.math.abs((seconds(candidate) * 1000).toLong() - song.durationMs)
        // Exact normalized title, one exactly matching artist name, and a duration within 3 seconds.
        val match = candidates.filter { candidate ->
            val candidateArtists = (candidate["artists"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.map { norm(it) }.filter { it.isNotEmpty() }
            norm(candidate.text("name")) == target &&
                candidateArtists.any { it in targetArtists } &&
                seconds(candidate) > 0.0 && durationDiff(candidate) <= 3_000L
        }.minByOrNull { durationDiff(it) } ?: return@withContext null
        val mid = match.text("mid").takeIf { it.isNotEmpty() } ?: return@withContext null
        val response = api().qqLyricQrc(mid)
        // Missing QQ translation / romanization is borrowed from the NetEase body fetched for the first display.
        val lyrics = NeteaseJson.parseLyrics(QrcLyricConverter.convert(response, cachedBody))
        lyrics.takeIf { parsed -> parsed.lines.any { it.words.isNotEmpty() } }
    }

    private suspend fun neteaseLyrics(songId: Long): Lyrics = withContext(Dispatchers.IO) {
        guarded {
            require(songId > 0) { "A positive song id is required." }
            val cookie = cookieOrNull()
            val parameters = buildJsonObject {
                put("id", songId.toString())
                cookie?.let { put("cookie", it) }
            }
            val primary = attempt {
                val body = requestOk(LocalApiEndpoint.LyricNew, parameters)
                rawLyrics = songId to body
                NeteaseJson.parseLyrics(body)
            }
            val primaryLyrics = primary.getOrNull()
            if (primaryLyrics != null && !primaryLyrics.isEmpty) {
                primaryLyrics
            } else {
                val fallback = attempt {
                    val body = requestOk(LocalApiEndpoint.Lyric, parameters)
                    rawLyrics = songId to body
                    NeteaseJson.parseLyrics(body)
                }
                val fallbackLyrics = fallback.getOrNull()
                when {
                    fallbackLyrics != null -> fallbackLyrics
                    primaryLyrics != null -> primaryLyrics
                    else -> throw (primary.exceptionOrNull() ?: fallback.exceptionOrNull()!!)
                }
            }
        }
    }

    /** Batch playable URLs; ids are sent in bounded comma-separated groups of 200. */
    override suspend fun streamUrls(
        ids: List<Long>,
        quality: AudioQuality,
        immerseType: ImmerseType?,
        unblock: Boolean,
    ): Map<Long, String?> {
        val streams = streamCandidates(ids, quality, immerseType, unblock)
        return ids.filter { it > 0 }.associateWith { streams[it]?.url }
    }

    override suspend fun streamCandidates(
        ids: List<Long>,
        quality: AudioQuality,
        immerseType: ImmerseType?,
        unblock: Boolean,
    ): Map<Long, AudioStream> = withContext(Dispatchers.IO) {
        guarded {
            val requested = ids.filter { it > 0 }.distinct()
            if (requested.isEmpty()) return@guarded emptyMap()
            var cookie = cookieOrNull()
            if (quality == AudioQuality.Dolby) {
                cookie = if (cookie.isNullOrBlank()) "os=pc" else if (!cookie.contains("os=")) "$cookie; os=pc" else cookie
            }
            val resolved = LinkedHashMap<Long, AudioStream>()
            for (chunk in requested.chunked(MAX_BATCH)) {
                val body = requestOk(
                    LocalApiEndpoint.SongUrl,
                    buildJsonObject {
                        put("id", chunk.joinToString(","))
                        put("level", quality.value)
                        if (quality == AudioQuality.Sky && immerseType != null) {
                            put("immerseType", immerseType.value)
                        }
                        if (unblock) {
                            put("unblock", true)
                        }
                        cookie?.let { put("cookie", it) }
                    },
                )
                resolved.putAll(NeteaseJson.parseStreamCandidates(body, chunk, quality))
            }
            resolved
        }
    }

    // ---------------------------------------------------------------------------------------
    // Account and session
    // ---------------------------------------------------------------------------------------

    override suspend fun createQrChallenge(): QrChallenge = withContext(Dispatchers.IO) {
        guarded {
            val keyBody = requestQrKey()
            val key = NeteaseJson.parseQrKey(keyBody)
                ?: throw MusicRepositoryException(Kind.Service, "获取登录二维码失败，请稍后再试。")
            val createBody = requestOk(
                LocalApiEndpoint.LoginQrCreate,
                buildJsonObject {
                    put("key", key)
                    put("qrimg", true)
                    qrGuestCookie?.let { put("cookie", it) }
                },
            )
            QrChallenge(key = key, imageBase64 = NeteaseJson.parseQrImage(createBody))
        }
    }

    /**
     * The anonymous `unikey` call is refused as "需要验证" on some networks unless a guest session
     * exists. Retry once with a guest cookie, which carries no account identity.
     */
    private suspend fun requestQrKey(): JsonObject = attempt {
        requestOk(LocalApiEndpoint.LoginQrKey)
    }.getOrElse { failure ->
        val cookie = qrGuestCookie ?: guestCookie() ?: throw failure
        qrGuestCookie = cookie
        requestOk(LocalApiEndpoint.LoginQrKey, buildJsonObject { put("cookie", cookie) })
    }

    private suspend fun guestCookie(): String? = attempt {
        requestOk(LocalApiEndpoint.GuestLogin)["cookie"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()?.also { qrGuestCookie = it }

    override suspend fun pollQrLogin(key: String): QrPollResult = withContext(Dispatchers.IO) {
        guarded {
            require(key.isNotBlank()) { "A QR login key is required." }
            // 800/801/802 are normal polling states, not business failures.
            val poll = NeteaseJson.parseQrPoll(
                request(
                    LocalApiEndpoint.LoginQrCheck,
                    buildJsonObject { put("key", key) },
                ),
            )
            if (poll.state != QrLoginState.Authorized) {
                QrPollResult(state = poll.state)
            } else {
                val cookie = poll.cookie
                    ?: throw MusicRepositoryException(Kind.Service, "登录状态异常，请重新扫码。")
                val profile = authenticator.saveValidatedCookie(cookie)
                QrPollResult(state = poll.state, profile = profile)
            }
        }
    }

    override suspend fun sendLoginCode(phone: String, countryCode: String) = withContext(Dispatchers.IO) {
        guarded { authenticator.sendCode(phone, countryCode) }
    }

    override suspend fun loginWithCode(phone: String, captcha: String, countryCode: String): AccountProfile =
        withContext(Dispatchers.IO) {
            guarded { authenticator.loginWithCode(phone, captcha, countryCode) }
        }

    override suspend fun loginWithPassword(phone: String, password: String, countryCode: String): AccountProfile =
        withContext(Dispatchers.IO) {
            guarded { authenticator.loginWithPassword(phone, password, countryCode) }
        }

    override suspend fun restoreSession(): AccountProfile? = withContext(Dispatchers.IO) {
        guarded { sessionStore.restore(api) }
    }

    override suspend fun uploadLoginDeviceName(deviceName: String): String = withContext(Dispatchers.IO) {
        guarded {
            val cleaned = deviceName.trim()
            require(
                cleaned.length in 1..LoginDeviceBranding.MAX_DEVICE_NAME_LENGTH &&
                    cleaned.none { it == '\r' || it == '\n' || it == '\u0000' },
            ) { "Device name must contain 1 to ${LoginDeviceBranding.MAX_DEVICE_NAME_LENGTH} characters." }
            val (cookie, _) = loginIdentity()
            try {
                NeteaseJson.ensureSuccess(api().uploadDeviceName(cleaned, cookie))
            } catch (error: NeteaseBusinessException) {
                // 400 is normally mapped to "没有找到相关内容"; give rename-specific feedback instead.
                when (error.businessCode) {
                    400, 422 -> throw MusicRepositoryException(Kind.Service, "设备名称不符合要求，请缩短或更换文案。", error)
                    509 -> throw MusicRepositoryException(Kind.Service, "操作太频繁，请稍后再试。", error)
                    else -> throw error
                }
            }
            cleaned
        }
    }

    override suspend fun musicMembership(): MusicMembership = withContext(Dispatchers.IO) {
        guarded {
            val (cookie, profile) = loginIdentity()
            NeteaseJson.parseMusicMembership(api().vipInfoV2(cookie), profile.id)
        }
    }

    override suspend fun logout() = withContext(Dispatchers.IO) {
        sessionStore.clear()
    }

    override suspend fun accountStats(): AccountStats = withContext(Dispatchers.IO) {
        guarded {
            val (cookie, profile) = loginIdentity()
            val parameters = buildJsonObject { put("cookie", cookie) }
            val detailParameters = buildJsonObject {
                put("uid", profile.id.toString())
                put("cookie", cookie)
            }
            coroutineScope {
                val detailJob = async { attempt { requestOk(LocalApiEndpoint.UserDetail, detailParameters) } }
                val subcountJob = async { attempt { requestOk(LocalApiEndpoint.UserSubcount, parameters) } }
                val levelJob = async { attempt { requestOk(LocalApiEndpoint.UserLevel, parameters) } }
                val listenTotalJob = async { attempt { requestOk(LocalApiEndpoint.ListenDataTotal, parameters) } }
                val accountJob = async { attempt { requestOk(LocalApiEndpoint.UserAccount, parameters) } }

                val detail = detailJob.await()
                val subcount = subcountJob.await()
                val level = levelJob.await()
                val listenTotal = listenTotalJob.await()
                val account = accountJob.await()

                if (detail.isFailure && subcount.isFailure && account.isFailure) {
                    throw (detail.exceptionOrNull() ?: subcount.exceptionOrNull() ?: account.exceptionOrNull()!!)
                }
                NeteaseJson.parseAccountStats(
                    subcountBody = subcount.getOrNull(),
                    accountBody = account.getOrNull(),
                    detailBody = detail.getOrNull(),
                    levelBody = level.getOrNull(),
                    listenTotalBody = listenTotal.getOrNull(),
                )
            }
        }
    }

    override suspend fun intelligenceList(
        songId: Long,
        playlistId: Long,
        startSongId: Long?,
    ): List<Song> = withContext(Dispatchers.IO) {
        guarded {
            require(songId > 0) { "A positive song id is required." }
            require(playlistId > 0) { "A positive playlist id is required." }
            val cookie = cookieOrNull()
            val parameters = buildJsonObject {
                put("id", songId.toString())
                put("pid", playlistId.toString())
                startSongId?.takeIf { it > 0 }?.let { put("sid", it.toString()) }
                put("count", 20)
                cookie?.let { put("cookie", it) }
            }
            val body = requestOk(LocalApiEndpoint.PlaymodeIntelligence, parameters)
            NeteaseJson.parseIntelligenceList(body)
        }
    }

    override suspend fun userPlaylists(): List<PlaylistSummary> = withContext(Dispatchers.IO) {
        guarded {
            val (cookie, profile) = loginIdentity()
            val playlists = mutableListOf<PlaylistSummary>()
            var offset = 0
            var page = 0
            var hasMore = true
            while (hasMore && page < MAX_PLAYLIST_PAGES) {
                val body = requestOk(
                    LocalApiEndpoint.UserPlaylist,
                    buildJsonObject {
                        put("uid", profile.id.toString())
                        put("limit", PLAYLIST_PAGE_SIZE)
                        put("offset", offset)
                        put("cookie", cookie)
                    },
                )
                val parsed = NeteaseJson.parseUserPlaylists(body)
                playlists += parsed.playlists
                offset += parsed.playlists.size
                hasMore = parsed.hasMore && parsed.playlists.isNotEmpty()
                page++
            }
            playlists.distinctBy { it.id }
        }
    }

    override suspend fun likedSongIds(): Set<Long> = withContext(Dispatchers.IO) {
        guarded {
            val (cookie, profile) = loginIdentity()
            NeteaseJson.parseLikedIds(
                requestOk(
                    LocalApiEndpoint.LikeList,
                    buildJsonObject {
                        put("uid", profile.id.toString())
                        put("cookie", cookie)
                    },
                ),
            )
        }
    }

    override suspend fun setLiked(songId: Long, liked: Boolean, accountId: Long): Boolean =
        withContext(Dispatchers.IO) {
            guarded {
                require(songId > 0) { "A positive song id is required." }
                val (cookie, profile) = loginIdentity()
                if (profile.id != accountId) {
                    throw MusicRepositoryException(Kind.Service, "登录账号已切换，请重试。")
                }
                requestOk(
                    LocalApiEndpoint.Like,
                    buildJsonObject {
                        put("id", songId.toString())
                        put("like", liked)
                        put("cookie", cookie)
                    },
                )
                liked
            }
        }

    override suspend fun likedSongs(): List<Song> = withContext(Dispatchers.IO) {
        guarded {
            val ids = likedSongIds().toList()
            if (ids.isEmpty()) {
                emptyList()
            } else {
                val (cookie, _) = loginIdentity()
                val songs = mutableListOf<Song>()
                for (chunk in ids.chunked(MAX_BATCH)) {
                    val body = requestOk(
                        LocalApiEndpoint.SongDetail,
                        buildJsonObject {
                            put("ids", chunk.joinToString(","))
                            cookie.let { put("cookie", it) }
                        },
                    )
                    songs += NeteaseJson.parseSongs(body.array("songs"))
                }
                val songsById = songs.associateBy { it.id }
                ids.mapNotNull { songsById[it] }
            }
        }
    }

    override suspend fun dailySongs(): List<Song> = withContext(Dispatchers.IO) {
        guarded {
            val (cookie, _) = loginIdentity()
            fetchDailySongs(cookie)
        }
    }

    override suspend fun personalizedSongs(): List<Song> = withContext(Dispatchers.IO) {
        guarded {
            val accountCookie = sessionStore.accountIdentity()?.first
            NeteaseJson.parseHomeSongs(api().homeRecommendations(accountCookie).songs, homeSongLimit)
        }
    }

    override suspend fun personalRoaming(mode: RoamingMode, scene: RoamingScene?): List<Song> =
        withContext(Dispatchers.IO) {
            guarded {
                val (cookie, _) = loginIdentity()
                val body = NeteaseJson.ensureSuccess(api().personalFm(mode, scene, cookie))
                NeteaseJson.parseSongs(body["data"])
            }
        }

    override suspend fun trashPersonalRoamingSong(songId: Long): Boolean =
        withContext(Dispatchers.IO) {
            guarded {
                val (cookie, _) = loginIdentity()
                NeteaseJson.ensureSuccess(api().trashPersonalFmSong(songId, cookie))
                true
            }
        }

    override suspend fun recentSongs(): List<Song> = withContext(Dispatchers.IO) {
        guarded {
            val (cookie, _) = loginIdentity()
            NeteaseJson.parseRecentSongs(
                requestOk(
                    LocalApiEndpoint.RecentSongs,
                    buildJsonObject {
                        put("limit", RECENT_LIMIT)
                        put("cookie", cookie)
                    },
                ),
            )
        }
    }

    override suspend fun setPlaylistSubscribed(
        playlistId: Long,
        subscribed: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        guarded {
            require(playlistId > 0) { "A positive playlist id is required." }
            val (cookie, _) = loginIdentity()
            requestOk(
                LocalApiEndpoint.PlaylistSubscribe,
                buildJsonObject {
                    put("id", playlistId.toString())
                    put("t", if (subscribed) 1 else 2)
                    put("cookie", cookie)
                },
            )
            subscribed
        }
    }

    override suspend fun createPlaylist(name: String, privatePlaylist: Boolean): PlaylistSummary? =
        withContext(Dispatchers.IO) {
            guarded {
                val cleaned = name.trim()
                require(cleaned.length in 1..40) { "Playlist names must contain 1 to 40 characters." }
                val (cookie, profile) = loginIdentity()
                val body = requestOk(
                    LocalApiEndpoint.PlaylistCreate,
                    buildJsonObject {
                        put("name", cleaned)
                        put("privacy", if (privatePlaylist) 10 else 0)
                        put("type", "NORMAL")
                        put("cookie", cookie)
                    },
                )
                val parsed = body.obj("playlist")?.let(NeteaseJson::parsePlaylistSummary)
                val id = parsed?.id
                    ?: body.long("id")?.takeIf { it > 0 }
                    ?: body.long("playlistId")?.takeIf { it > 0 }
                    ?: throw MalformedResponseException("创建歌单响应缺少歌单 ID。")
                parsed ?: PlaylistSummary(
                    id = id,
                    name = cleaned,
                    creatorName = profile.nickname,
                    creatorId = profile.id,
                )
            }
        }

    override suspend fun updatePlaylistName(playlistId: Long, name: String): Boolean =
        withContext(Dispatchers.IO) {
            guarded {
                require(playlistId > 0) { "A positive playlist id is required." }
                val cleaned = name.trim()
                require(cleaned.length in 1..40) { "Playlist names must contain 1 to 40 characters." }
                val (cookie, _) = loginIdentity()
                requestOk(
                    LocalApiEndpoint.PlaylistNameUpdate,
                    buildJsonObject {
                        put("id", playlistId.toString())
                        put("name", cleaned)
                        put("cookie", cookie)
                    },
                )
                true
            }
        }

    override suspend fun updatePlaylistDescription(playlistId: Long, description: String): Boolean =
        withContext(Dispatchers.IO) {
            guarded {
                require(playlistId > 0) { "A positive playlist id is required." }
                require(description.length <= 1000) { "Playlist descriptions must contain at most 1000 characters." }
                val (cookie, _) = loginIdentity()
                requestOk(
                    LocalApiEndpoint.PlaylistDescriptionUpdate,
                    buildJsonObject {
                        put("id", playlistId.toString())
                        put("desc", description)
                        put("cookie", cookie)
                    },
                )
                true
            }
        }

    override suspend fun updatePlaylistTags(playlistId: Long, tags: List<String>): Boolean =
        withContext(Dispatchers.IO) {
            guarded {
                require(playlistId > 0) { "A positive playlist id is required." }
                require(tags.size <= 3) { "Supply at most three playlist tags." }
                tags.forEach {
                    require(it.isNotBlank() && it.length <= 40) { "Playlist tags must contain 1 to 40 characters." }
                    require(';' !in it) { "Playlist tags cannot contain semicolons." }
                }
                val (cookie, _) = loginIdentity()
                requestOk(
                    LocalApiEndpoint.PlaylistTagsUpdate,
                    buildJsonObject {
                        put("id", playlistId.toString())
                        put("tags", tags.joinToString(";"))
                        put("cookie", cookie)
                    },
                )
                true
            }
        }

    override suspend fun deletePlaylist(playlistId: Long): Boolean = withContext(Dispatchers.IO) {
        guarded {
            require(playlistId > 0) { "A positive playlist id is required." }
            val (cookie, _) = loginIdentity()
            requestOk(
                LocalApiEndpoint.PlaylistDelete,
                buildJsonObject {
                    put("id", playlistId.toString())
                    put("cookie", cookie)
                },
            )
            true
        }
    }

    override suspend fun addToPlaylist(
        playlistId: Long,
        songIds: List<Long>,
    ): PlaylistEditResult = mutatePlaylistTracks(playlistId, songIds, PlaylistTrackOperation.Add)

    override suspend fun removeFromPlaylist(
        playlistId: Long,
        songIds: List<Long>,
    ): PlaylistEditResult = mutatePlaylistTracks(playlistId, songIds, PlaylistTrackOperation.Delete)

    private suspend fun mutatePlaylistTracks(
        playlistId: Long,
        songIds: List<Long>,
        operation: PlaylistTrackOperation,
    ): PlaylistEditResult = withContext(Dispatchers.IO) {
        guarded {
            require(playlistId > 0) { "A positive playlist id is required." }
            val ids = songIds.filter { it > 0 }.distinct()
            require(ids.isNotEmpty() && ids.size <= 10_000) {
                "Playlist edits take between 1 and 10000 song ids."
            }
            val (cookie, _) = loginIdentity()
            var last = PlaylistEditResult(success = true, code = 200)
            for (chunk in ids.chunked(MAX_BATCH)) {
                // The Node adapter submits exactly once and keeps the upstream business envelope flat,
                // so code 512 is a business result here instead of an exception.
                val body = request(
                    LocalApiEndpoint.PlaylistTracks,
                    buildJsonObject {
                        put("pid", playlistId.toString())
                        put("tracks", chunk.joinToString(","))
                        put("op", operation.value)
                        put("cookie", cookie)
                    },
                )
                val code = body.int("code") ?: 200
                last = PlaylistEditResult(success = code == 200, code = code)
                if (!last.success) return@guarded last
            }
            last
        }
    }

    override suspend fun reorderPlaylistSongs(
        playlistId: Long,
        orderedSongIds: List<Long>,
    ): PlaylistEditResult = withContext(Dispatchers.IO) {
        guarded {
            require(playlistId > 0) { "A positive playlist id is required." }
            val ids = orderedSongIds.filter { it > 0 }
            require(
                ids.isNotEmpty() && ids.size <= 2000 && ids.distinct().size == ids.size,
            ) { "Playlist ordering takes between 1 and 2000 unique song ids." }
            val (cookie, _) = loginIdentity()
            val body = request(
                LocalApiEndpoint.SongOrderUpdate,
                buildJsonObject {
                    put("pid", playlistId.toString())
                    put("ids", ids.joinToString(","))
                    put("cookie", cookie)
                },
            )
            val code = body.int("code") ?: 200
            PlaylistEditResult(success = code == 200, code = code)
        }
    }

    override suspend fun playlistTrackIds(playlistId: Long): List<Long> = withContext(Dispatchers.IO) {
        guarded {
            require(playlistId > 0) { "A positive playlist id is required." }
            val cookie = cookieOrNull()
            val detail = requestOk(
                LocalApiEndpoint.PlaylistDetail,
                buildJsonObject {
                    put("id", playlistId.toString())
                    cookie?.let { put("cookie", it) }
                },
            )
            NeteaseJson.parsePlaylistTrackIds(detail)
        }
    }

    override suspend fun getFreeListenRights(): FreeListenRights = withContext(Dispatchers.IO) {
        guarded {
            var cookie = cookieOrNull()
            if (cookie.isNullOrBlank() && session.value == null) {
                // If unlogged and no guest cookie registered yet, obtain and persist one
                runCatching {
                    val guest = request(LocalApiEndpoint.GuestLogin)
                    val guestCookie = guest.string("cookie")
                    if (!guestCookie.isNullOrBlank()) {
                        sessionStore.saveAnonymousCookie(guestCookie)
                        cookie = guestCookie
                    }
                }
            }
            val parameters = buildJsonObject {
                cookie?.takeIf { it.isNotBlank() }?.let { put("cookie", it) }
            }
            val response = request(LocalApiEndpoint.AdListeningRights, parameters)
            NeteaseJson.parseFreeListenRights(response)
        }
    }

    override suspend fun claimFreeListen(): FreeListenClaimResult = withContext(Dispatchers.IO) {
        guarded {
            var cookie = cookieOrNull()
            if (cookie.isNullOrBlank()) {
                // Try anonymous/guest registration if no active user session
                val guest = request(LocalApiEndpoint.GuestLogin)
                val guestCookie = guest.string("cookie")
                if (!guestCookie.isNullOrBlank()) {
                    sessionStore.saveAnonymousCookie(guestCookie)
                    cookie = guestCookie
                }
            }

            // Step 1: Pre-fetch anti-cheat token (best-effort)
            runCatching {
                request(
                    LocalApiEndpoint.RegisterCheckToken,
                    buildJsonObject { put("refresh", true) },
                )
            }

            // Step 2 & 3: Claim listening rights (automatically fetches ad and reqId if omitted)
            val parameters = buildJsonObject {
                cookie?.takeIf { it.isNotBlank() }?.let { put("cookie", it) }
            }
            var response = request(LocalApiEndpoint.AdListeningRightsGain, parameters)
            var code = response.int("code") ?: 200

            // If unlogged and existing guest token expired or invalid (301), refresh guest token and retry once
            if (session.value == null && code == 301) {
                val guest = request(LocalApiEndpoint.GuestLogin)
                val newGuestCookie = guest.string("cookie")
                if (!newGuestCookie.isNullOrBlank()) {
                    sessionStore.saveAnonymousCookie(newGuestCookie)
                    cookie = newGuestCookie
                    runCatching {
                        request(
                            LocalApiEndpoint.RegisterCheckToken,
                            buildJsonObject { put("refresh", true) },
                        )
                    }
                    response = request(
                        LocalApiEndpoint.AdListeningRightsGain,
                        buildJsonObject { put("cookie", newGuestCookie) },
                    )
                    code = response.int("code") ?: 200
                }
            }

            if (code == 301 || (code != 200 && cookie == null)) {
                throw MusicRepositoryException(Kind.Service, "登录后才能领取免费听歌时长。")
            }
            val result = NeteaseJson.parseFreeListenClaim(response)
            if (!result.success && cookie == null) {
                throw MusicRepositoryException(Kind.Service, "登录后才能领取免费听歌时长。")
            }
            result
        }
    }

    override suspend fun checkpointScrobble(
        roundId: String,
        draft: ScrobbleDraft,
        playedMs: Long,
    ): Boolean = withContext(Dispatchers.IO) {
        if (roundId.isBlank() || draft.songId <= 0L || playedMs < 0L) return@withContext false
        val (_, profile) = sessionStore.accountIdentity() ?: return@withContext false
        if (profile.id <= 0L) return@withContext false
        liveScrobbleRounds.add(roundId)
        try {
            scrobbleQueue.checkpoint(
                accountId = profile.id,
                roundId = roundId,
                draft = draft,
                playedMs = playedMs,
                nowMs = scrobbleClock(),
            )
        } catch (cancelled: CancellationException) {
            liveScrobbleRounds.remove(roundId)
            throw cancelled
        } catch (_: Exception) {
            liveScrobbleRounds.remove(roundId)
            false
        }.also { stored ->
            // A late checkpoint that raced a completed round must not keep it "live" forever.
            if (!stored) liveScrobbleRounds.remove(roundId)
        }
    }

    override suspend fun finishScrobble(
        roundId: String,
        draft: ScrobbleDraft,
        playedMs: Long,
        end: ScrobbleEnd,
    ): Boolean = withContext(Dispatchers.IO) {
        if (roundId.isBlank() || draft.songId <= 0L || playedMs < 0L) return@withContext false
        liveScrobbleRounds.remove(roundId)
        val (cookie, profile) = sessionStore.accountIdentity() ?: return@withContext false
        if (profile.id <= 0L) return@withContext false
        val nowMs = scrobbleClock()
        val stored = try {
            scrobbleQueue.finish(profile.id, roundId, draft, playedMs, end, nowMs)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (!stored) {
            // The outbox directory is unavailable. Still attempt one direct NCBL send instead of
            // silently dropping a valid listen; the server receipt (not an HTTP 200) confirms it.
            if (playedMs < MIN_REPORTED_PLAYED_MS) return@withContext false
            val ephemeral = PendingScrobble(
                roundId = roundId,
                draft = draft,
                playedMs = playedMs,
                end = end,
                queuedAtMs = nowMs,
            )
            return@withContext uploadScrobble(cookie, profile.vipLevel, ephemeral).accepted
        }
        flushPending(profile.id, cookie, profile.vipLevel, force = false, trackRoundId = roundId).trackedDelivered
    }

    override suspend fun discardScrobble(roundId: String) {
        if (roundId.isBlank()) return
        liveScrobbleRounds.remove(roundId)
        withContext(Dispatchers.IO) {
            val (_, profile) = sessionStore.accountIdentity() ?: return@withContext
            try {
                scrobbleQueue.discardOpen(profile.id, roundId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed discard leaves an unreported checkpoint; it is never deleted twice.
            }
        }
    }

    override suspend fun recoverPendingScrobbles(): Int = withContext(Dispatchers.IO) {
        val (cookie, profile) = sessionStore.accountIdentity() ?: return@withContext 0
        val recovered = try {
            scrobbleQueue.recoverOpen(profile.id, liveScrobbleRounds.toSet(), scrobbleClock())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            0
        }
        if (recovered > 0) {
            flushPending(profile.id, cookie, profile.vipLevel, force = true, trackRoundId = null)
        }
        recovered
    }

    override suspend fun retryPendingScrobbles(force: Boolean): Int = withContext(Dispatchers.IO) {
        val (cookie, profile) = sessionStore.accountIdentity() ?: return@withContext 0
        flushPending(profile.id, cookie, profile.vipLevel, force = force, trackRoundId = null).delivered
    }

    private data class UploadOutcome(
        val accepted: Boolean,
        val permanent: Boolean,
        /** Non-null only when the NCBL adapter explicitly reported the PLV receipt. */
        val plvAccepted: Boolean? = null,
    )

    private data class FlushOutcome(val delivered: Int, val trackedDelivered: Boolean)

    /**
     * Serializes outbox delivery. A failed head entry is put back with exponential backoff and
     * stops the pass so an offline device never burns through its whole queue in one tick.
     */
    private suspend fun flushPending(
        accountId: Long,
        cookie: String,
        vipLevel: Int,
        force: Boolean,
        trackRoundId: String?,
    ): FlushOutcome = scrobbleFlushMutex.withLock {
        val due = try {
            scrobbleQueue.ready(accountId, scrobbleClock(), force)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
        var delivered = 0
        var trackedDelivered = trackRoundId == null
        for (entry in due) {
            if (!entry.closed) continue
            val outcome = uploadScrobble(cookie, vipLevel, entry)
            if (outcome.accepted) {
                delivered++
                runCatching { scrobbleQueue.remove(accountId, entry.roundId) }
                if (entry.roundId == trackRoundId) trackedDelivered = true
                continue
            }
            if (outcome.permanent) {
                // A malformed request will never succeed on retry; drop it instead of head-of-line
                // blocking every newer listen. Authorization/rate/transport errors stay queued.
                runCatching { scrobbleQueue.remove(accountId, entry.roundId) }
                if (entry.roundId == trackRoundId) trackedDelivered = false
                continue
            }
            val attempts = entry.attempts + 1
            val retryAt = scrobbleClock() + scrobbleRetryDelayMs(attempts)
            runCatching {
                scrobbleQueue.markFailed(
                    accountId = accountId,
                    roundId = entry.roundId,
                    attempts = attempts,
                    nextAttemptAtMs = retryAt,
                    plvAccepted = outcome.plvAccepted ?: entry.plvAccepted,
                )
            }
            break
        }
        FlushOutcome(delivered = delivered, trackedDelivered = trackedDelivered)
    }

    private suspend fun uploadScrobble(
        cookie: String,
        vipLevel: Int,
        entry: PendingScrobble,
    ): UploadOutcome {
        val end = entry.end ?: return UploadOutcome(accepted = false, permanent = false)
        val draft = entry.draft
        val playedSeconds = ((entry.playedMs + 500L) / 1000L)
            .coerceAtLeast(1L)
            .coerceAtMost(MAX_REPORTED_SECONDS.toLong())
            .toInt()
        val response = try {
            api().scrobbleV1(
                id = draft.songId,
                time = playedSeconds,
                total = draft.totalSeconds?.takeIf { it > 0 },
                sourceId = draft.sourceId?.takeIf { it > 0 } ?: draft.songId,
                source = draft.source.ifBlank { "song" },
                name = draft.songName,
                artist = draft.artistName,
                bitrate = draft.level?.let { ncblBitrate(it) },
                level = draft.level,
                vip = vipLevel > 0,
                fee = draft.fee,
                end = end.wireValue,
                deviceName = draft.deviceName,
                plvAccepted = entry.plvAccepted.takeIf { it },
                cookie = cookie,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val code = response?.int("code")
        val plvAccepted = when (response?.string("plvAccepted")) {
            "true" -> true
            "false" -> false
            else -> null
        }
        return when (code) {
            200 -> UploadOutcome(accepted = true, permanent = false, plvAccepted = true)
            // Only a rejected request/body is permanent. 401/403 are kept so a later login or
            // cookie refresh can deliver the queued listen instead of discarding it.
            400 -> UploadOutcome(accepted = false, permanent = true, plvAccepted = plvAccepted)
            else -> UploadOutcome(accepted = false, permanent = false, plvAccepted = plvAccepted)
        }
    }

    private fun scrobbleRetryDelayMs(attempts: Int): Long {
        val shift = (attempts - 1).coerceIn(0, 7)
        return (15_000L shl shift).coerceAtMost(30L * 60L * 1000L)
    }

    private fun ncblBitrate(quality: AudioQuality): Int = when (quality) {
        AudioQuality.Standard -> 128
        AudioQuality.Exhigh -> 320
        AudioQuality.Lossless -> 999
        AudioQuality.Hires -> 1999
        AudioQuality.Jyeffect, AudioQuality.Dolby, AudioQuality.Vivid, AudioQuality.Jymaster, AudioQuality.Sky -> 320
    }

    override suspend fun submitPlayState(
        songId: Long,
        sessionId: String?,
        progressSeconds: Int,
        playMode: String,
    ): Boolean = withContext(Dispatchers.IO) {
        guarded {
            require(songId > 0) { "A positive song ID is required." }
            val cookie = cookieOrNull()
            val result = api().relayPlayStateSubmit(
                id = songId,
                sessionId = sessionId,
                progress = progressSeconds.coerceAtLeast(0),
                playMode = playMode,
                cookie = cookie,
            )
            result.int("code") == 200
        }
    }

    override fun close() = closeClient()

    private suspend fun request(
        endpoint: LocalApiEndpoint,
        parameters: JsonObject = JsonObject(emptyMap()),
    ): JsonObject = api().request(endpoint, parameters)

    private suspend fun requestOk(
        endpoint: LocalApiEndpoint,
        parameters: JsonObject = JsonObject(emptyMap()),
    ): JsonObject = NeteaseJson.ensureSuccess(request(endpoint, parameters))

    private suspend fun cookieOrNull(): String? = sessionStore.cookie()

    private suspend fun loginIdentity(): Pair<String, AccountProfile> =
        sessionStore.accountIdentity()
            ?: throw MusicRepositoryException(Kind.Service, "登录后才能使用此功能。")

    private suspend fun <T> guarded(block: suspend () -> T): T = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        throw error.toMusicRepositoryException()
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private companion object {
        const val SEARCH_TYPE_SONG = 1
        const val SEARCH_TYPE_ALBUM = 10
        const val SEARCH_TYPE_ARTIST = 100
        const val SEARCH_TYPE_PLAYLIST = 1000
        const val MAX_BATCH = 200
        const val MAX_OFFSET = 100_000
        const val MAX_KEYWORD = 200
        const val PLAYLIST_PAGE_SIZE = 100
        const val MAX_PLAYLIST_PAGES = 10
        const val ARTIST_ALBUM_LIMIT = 30
        const val RECENT_LIMIT = 100
        const val RECOMMENDED_PLAYLIST_LIMIT = 12
        const val MIN_REPORTED_PLAYED_MS = 500L
        const val MAX_REPORTED_SECONDS = 86_400
    }
}
