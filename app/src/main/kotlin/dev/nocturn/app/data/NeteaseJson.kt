package dev.nocturn.app.data

import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.app.data.model.AccountProfile
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.AccountStats
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.AlbumSummary
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.ArtistSummary
import dev.nocturn.app.data.model.DefaultSearchKeyword
import dev.nocturn.app.data.model.FreeListenClaimResult
import dev.nocturn.app.data.model.FreeListenRights
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.model.PlaylistDetail
import dev.nocturn.app.data.model.PlaylistSongsPage
import dev.nocturn.app.data.model.PlaylistSummary
import dev.nocturn.app.data.model.QrLoginState
import dev.nocturn.app.data.model.SearchAlbumsPage
import dev.nocturn.app.data.model.SearchArtistsPage
import dev.nocturn.app.data.model.SearchPlaylistsPage
import dev.nocturn.app.data.model.SearchSongsPage
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.Toplist
import dev.nocturn.localapi.client.LyricParser
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Pure NetEase JSON to domain-model normalization.
 *
 * The embedded API layer returns upstream provider JSON unchanged: song fields differ between
 * legacy search (`artists`/`album`/`duration`) and cloud search or detail responses
 * (`ar`/`al`/`dt`), playlist pages arrive as either a `trackIds` list or a truncated `tracks`
 * preview, and account payloads are wrapped differently by `login/status`. None of those shapes
 * may leak into the UI, and none of these functions touch the network, Android or disk, so they
 * are covered by plain JVM unit tests.
 *
 * Every parser is defensive: a malformed entry is skipped instead of failing an entire page, but
 * a response that cannot be understood at all throws [MalformedResponseException] so callers can
 * show a retry state instead of inventing empty content.
 */
internal object NeteaseJson {
    /**
     * NetEase signals business results (expired login, removed content, rate limits) through the
     * JSON `code` field while still answering HTTP 200. A non-success code becomes a typed error.
     */
    fun ensureSuccess(body: JsonObject): JsonObject {
        val code = body.int("code") ?: throw MalformedResponseException("响应缺少状态码。")
        if (code != 200) throw NeteaseBusinessException(code)
        return body
    }

    // ---------------------------------------------------------------------------------------
    // Songs
    // ---------------------------------------------------------------------------------------

    /** Accepts both legacy (`artists`/`album`/`duration`) and cloud (`ar`/`al`/`dt`) song shapes. */
    fun parseSong(value: JsonObject): Song? {
        val id = value.long("id")?.takeIf { it > 0 } ?: return null
        val name = value.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val artists = parseArtists(value["ar"] ?: value["artists"])
        val albumJson = value.obj("al") ?: value.obj("album")
        val album = albumJson?.let(::parseAlbum)
        val duration = value.long("dt") ?: value.long("duration") ?: 0L
        return Song(
            id = id,
            name = name,
            artists = artists,
            album = album,
            durationMs = duration.coerceAtLeast(0L),
            fee = value.int("fee"),
            // Recommendations sometimes contain artwork but no album name.
            coverUrl = value.string("picUrl")?.trim()?.takeIf { it.isNotEmpty() }
                ?: if (album == null) albumJson?.albumCover() else null,
            alias = parseAlias(value),
            loudnessGainDb = parseLoudnessGainDb(value),
        )
    }

    fun parseSongs(value: JsonElement?): List<Song> = when (value) {
        is JsonArray -> value.mapNotNull { (it as? JsonObject)?.let(::parseSong) }.distinctBy { it.id }
        is JsonObject -> parseSongs(value.array("songs") ?: value.array("data") ?: value.array("tracks"))
        else -> emptyList()
    }

    /**
     * Batch `song/url/v1` response. Every requested id is present in the result; unavailable
     * tracks map to null so the caller can skip them without a second request.
     */
    fun parseStreamUrls(body: JsonObject, requestedIds: List<Long>): Map<Long, String?> {
        val streams = parseStreamCandidates(body, requestedIds, AudioQuality.Standard)
        return requestedIds.filter { it > 0 }.associateWith { streams[it]?.url }
    }

    fun parseStreamCandidates(body: JsonObject, requestedIds: List<Long>, quality: AudioQuality): Map<Long, AudioStream> {
        val requested = requestedIds.toHashSet()
        val urls = mutableMapOf<Long, AudioStream>()
        for (element in body.array("data").orEmpty()) {
            val entry = element as? JsonObject ?: continue
            val id = entry.long("id")?.takeIf { it > 0 && it in requested } ?: continue
            val url = sanitizeStreamUrl(entry.string("url")) ?: continue
            val level = entry.string("level")
            val peak = entry.double("peak")?.takeIf { it.isFinite() && it > 0.0 }
            urls[id] = AudioStream(
                url, AudioQuality.entries.find { it.value == level }, quality, peak,
                trial = entry.obj("freeTrialInfo") != null,
            )
        }
        return urls
    }

    private fun sanitizeStreamUrl(value: String?): String? {
        val url = value?.trim() ?: return null
        return url.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    // ---------------------------------------------------------------------------------------
    // Home feed blocks
    // ---------------------------------------------------------------------------------------

    /**
     * Playlist shelves: `/personalized` returns `{result:[...]}`, the account-aware
     * `/recommend/resource` returns `{recommend:[...]}`; other home blocks use `{list:[...]}` or
     * `{data:[...]}`.
     */
    fun parsePersonalizedPlaylists(body: JsonObject): List<PlaylistSummary> {
        val entries = body.array("result")
            ?: body.array("recommend")
            ?: body.array("data")
            ?: body.array("playlists")
        return parsePlaylistSummaries(entries)
    }

    /** Charts carry a short `tracks` preview; the complete list is only available via playlist APIs. */
    fun parseToplists(body: JsonObject): List<Toplist> {
        val entries = body.array("list")
            ?: body.obj("result")?.array("list")
            ?: body.obj("data")?.array("list")
            ?: return emptyList()
        return entries.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val id = item.long("id")?.takeIf { it > 0 } ?: return@mapNotNull null
            val name = item.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val tracks = parseSongs(item.array("tracks"))
            Toplist(
                id = id,
                name = name,
                coverUrl = item.string("coverImgUrl")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: item.string("picUrl")?.trim()?.takeIf { it.isNotEmpty() },
                updateFrequency = item.string("updateFrequency")?.trim()?.takeIf { it.isNotEmpty() },
                description = item.string("description")?.trim()?.takeIf { it.isNotEmpty() },
                trackCount = item.int("trackCount") ?: tracks.size,
                tracks = tracks,
            )
        }.distinctBy { it.id }
    }

    // ---------------------------------------------------------------------------------------
    // Playlists
    // ---------------------------------------------------------------------------------------

    fun parsePlaylistSummaries(value: JsonElement?): List<PlaylistSummary> = when (value) {
        is JsonArray -> value.mapNotNull { (it as? JsonObject)?.let(::parsePlaylistSummary) }.distinctBy { it.id }
        is JsonObject -> parsePlaylistSummaries(
            value.array("playlists") ?: value.array("playlist") ?: value.array("result"),
        )
        else -> emptyList()
    }

    fun parsePlaylistSummary(value: JsonObject): PlaylistSummary? {
        val id = value.long("id")?.takeIf { it > 0 } ?: return null
        val name = value.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val creator = value.obj("creator")
        return PlaylistSummary(
            id = id,
            name = name,
            coverUrl = value.string("coverImgUrl")?.trim()?.takeIf { it.isNotEmpty() }
                ?: value.string("picUrl")?.trim()?.takeIf { it.isNotEmpty() },
            playCount = (value.long("playCount") ?: 0L).coerceAtLeast(0L),
            trackCount = (value.int("trackCount") ?: 0).coerceAtLeast(0),
            creatorName = creator?.string("nickname")?.trim()?.takeIf { it.isNotEmpty() }
                ?: value.string("creatorName")?.trim()?.takeIf { it.isNotEmpty() },
            description = value.string("description")?.trim()?.takeIf { it.isNotEmpty() },
            updateFrequency = value.string("updateFrequency")?.trim()?.takeIf { it.isNotEmpty() },
            specialType = value.int("specialType") ?: 0,
            creatorId = value.long("userId") ?: creator?.long("userId"),
            subscribed = value.bool("subscribed") ?: false,
        )
    }

    fun parsePlaylistDetail(body: JsonObject, selfUserId: Long? = null): PlaylistDetail? {
        val playlist = body.obj("playlist")
            ?: body.obj("data")?.obj("playlist")
            ?: return null
        val id = playlist.long("id")?.takeIf { it > 0 } ?: return null
        val name = playlist.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val creator = playlist.obj("creator")
        val creatorId = playlist.long("userId") ?: creator?.long("userId") ?: creator?.long("id")
        val trackIds = playlist.array("trackIds")
        val tags = playlist.array("tags").orEmpty().mapNotNull { element ->
            (element as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
        }
        return PlaylistDetail(
            id = id,
            name = name,
            coverUrl = playlist.string("coverImgUrl")?.trim()?.takeIf { it.isNotEmpty() }
                ?: playlist.string("picUrl")?.trim()?.takeIf { it.isNotEmpty() },
            description = playlist.string("description")?.trim()?.takeIf { it.isNotEmpty() },
            creatorName = creator?.string("nickname")?.trim()?.takeIf { it.isNotEmpty() },
            creatorAvatarUrl = creator?.string("avatarUrl")?.trim()?.takeIf { it.isNotEmpty() },
            playCount = (playlist.long("playCount") ?: 0L).coerceAtLeast(0L),
            trackCount = (playlist.int("trackCount") ?: trackIds?.size ?: 0).coerceAtLeast(0),
            subscribed = playlist.bool("subscribed") ?: false,
            canSubscribe = selfUserId == null || creatorId == null || creatorId != selfUserId,
            tags = tags,
            updateFrequency = playlist.string("updateFrequency")?.trim()?.takeIf { it.isNotEmpty() },
            createTime = (playlist.long("createTime") ?: 0L).coerceAtLeast(0L),
            creatorId = creatorId,
            specialType = playlist.int("specialType") ?: 0,
        )
    }

    /**
     * The complete ordered track-id list from `playlist/detail`. The `tracks` preview in the same
     * response may be truncated and must never be used as the playlist's song list.
     */
    fun parsePlaylistTrackIds(body: JsonObject): List<Long> {
        val playlist = body.obj("playlist")
            ?: body.obj("data")?.obj("playlist")
            ?: throw MalformedResponseException("歌单详情缺少 playlist 字段。")
        val entries = playlist.array("trackIds")
            ?: throw MalformedResponseException("歌单详情缺少 trackIds 字段。")
        return entries.mapNotNull { element ->
            (element as? JsonObject)?.long("id")?.takeIf { it > 0 }
        }
    }

    /**
     * Selects one page from the complete id list and restores the provider's order. Song details
     * that the provider could not return are skipped, but pagination still advances by the selected
     * window so a single missing track cannot cause an infinite "load more" loop.
     */
    fun playlistSongsPage(
        trackIds: List<Long>,
        songs: List<Song>,
        offset: Int,
        limit: Int,
    ): PlaylistSongsPage {
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit.coerceAtLeast(0)
        val selected = trackIds.drop(safeOffset).take(safeLimit)
        val songsById = songs.associateBy { it.id }
        val nextOffset = (safeOffset + selected.size).takeIf { it < trackIds.size }
        return PlaylistSongsPage(
            songs = selected.mapNotNull { songsById[it] },
            total = trackIds.size,
            nextOffset = nextOffset,
            remainingIds = nextOffset?.let { trackIds.subList(it, trackIds.size) }.orEmpty(),
        )
    }

    /** One page of `user/playlist`; `more` signals that another offset should be requested. */
    fun parseUserPlaylists(body: JsonObject): PlaylistPage {
        val entries = body.array("playlist")
            ?: body.obj("data")?.array("playlist")
            ?: body.array("playlists")
            ?: JsonArray(emptyList())
        val hasMore = body.bool("more") ?: body.obj("data")?.bool("more") ?: false
        return PlaylistPage(parsePlaylistSummaries(entries), hasMore)
    }

    // ---------------------------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------------------------

    // Cloud search and legacy search both answer under `result`; the requested type is a separate
    // key (`songs`, `playlists`, `albums`, `artists`) with its own `<type>Count` total.
    fun parseSearchSongsPage(body: JsonObject, offset: Int): SearchSongsPage {
        val result = searchResult(body)
        val songs = parseSongs(result.array("songs"))
        val total = result.int("songCount") ?: songs.size
        return SearchSongsPage(songs, total, inferHasMore(result, offset, songs.size, total))
    }

    fun parseSearchPlaylistsPage(body: JsonObject, offset: Int): SearchPlaylistsPage {
        val result = searchResult(body)
        val playlists = parsePlaylistSummaries(result.array("playlists"))
        val total = result.int("playlistCount") ?: playlists.size
        return SearchPlaylistsPage(playlists, total, inferHasMore(result, offset, playlists.size, total))
    }

    fun parseSearchAlbumsPage(body: JsonObject, offset: Int): SearchAlbumsPage {
        val result = searchResult(body)
        val albums = parseAlbumSummaries(result.array("albums"))
        val total = result.int("albumCount") ?: albums.size
        return SearchAlbumsPage(albums, total, inferHasMore(result, offset, albums.size, total))
    }

    fun parseSearchArtistsPage(body: JsonObject, offset: Int): SearchArtistsPage {
        val result = searchResult(body)
        val artists = parseArtistSummaries(result.array("artists"))
        val total = result.int("artistCount") ?: artists.size
        return SearchArtistsPage(artists, total, inferHasMore(result, offset, artists.size, total))
    }

    fun parseSearchSuggestions(body: JsonObject): List<String> {
        val result = body.obj("result") ?: body.obj("data") ?: body
        val matches = result.array("allMatch") ?: result.array("suggest") ?: result.array("songs")
        val fromMatches = matches.orEmpty().mapNotNull { element ->
            when (element) {
                is JsonObject -> element.string("keyword") ?: element.string("name")
                is JsonPrimitive -> element.takeIf { it.isString }?.contentOrNull
                else -> null
            }
        }
        val fromOrder = result.array("order").orEmpty().mapNotNull { element ->
            (element as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        }
        return (fromMatches + fromOrder)
            .mapNotNull { it.trim().takeIf(String::isNotEmpty) }
            .distinct()
            .take(MAX_SUGGESTIONS)
    }

    fun parseHotSearches(body: JsonObject): List<String> {
        val entries = body.array("data")
            ?: body.obj("result")?.array("hots")
            ?: body.array("hots")
            ?: return emptyList()
        return entries.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            item.string("searchWord") ?: item.string("first") ?: item.string("keyword")
                ?: item.string("name")
        }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_HOT_SEARCHES)
    }

    private val PROMO_PREFIX_REGEX = Regex(
        "^([\\p{So}\\p{Sk}\\p{Sm}\\p{Sc}\\p{Punct}\\s]*" +
            "(?:大家都在搜|大家都在听|热门搜索|全网在搜|全网都在搜|实时热搜|热搜|推荐)[：:\\s-]*)+",
        RegexOption.IGNORE_CASE,
    )

    internal fun cleanShowKeyword(raw: String?): String? {
        if (raw == null) return null
        val stripped = raw.replace(PROMO_PREFIX_REGEX, "")
            .replace(Regex("^[\\p{So}\\p{Sk}\\p{Sm}\\p{Sc}\\p{Punct}\\s]+"), "")
            .trim()
        return stripped.takeIf { it.isNotEmpty() }
    }

    fun parseDefaultKeyword(body: JsonObject): DefaultSearchKeyword? {
        val data = body.obj("data") ?: body
        val real = data.string("realkeyword")?.trim()?.takeIf { it.isNotEmpty() }
        val show = data.string("showKeyword")?.trim()?.takeIf { it.isNotEmpty() }
            ?: body.string("showKeyword")?.trim()?.takeIf { it.isNotEmpty() }
        val legacy = data.string("keyword")?.trim()?.takeIf { it.isNotEmpty() }

        val keyword = real
            ?: cleanShowKeyword(show)
            ?: show
            ?: legacy
            ?: return null

        val display = show ?: real ?: legacy ?: keyword

        return DefaultSearchKeyword(
            keyword = keyword,
            display = display,
        )
    }

    // ---------------------------------------------------------------------------------------
    // Album and artist details
    // ---------------------------------------------------------------------------------------

    fun parseAlbumDetail(body: JsonObject): AlbumDetail? {
        val album = body.obj("album") ?: return null
        val id = album.long("id")?.takeIf { it > 0 } ?: return null
        val name = album.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val artists = parseArtists(album["artists"] ?: album["artist"])
        // The album payload repeats the tracklist at both levels: newer responses keep `songs`
        // empty inside the album object and return the actual list at the body root.
        val albumSongs = album.array("songs")
        val songs = parseSongs(
            albumSongs?.takeIf { it.isNotEmpty() } ?: body.array("songs"),
        )
        return AlbumDetail(
            id = id,
            name = name,
            coverUrl = album.string("picUrl")?.trim()?.takeIf { it.isNotEmpty() },
            artists = artists,
            artistText = artists.joinToString(" / ") { it.name },
            publishTime = (album.long("publishTime") ?: 0L).coerceAtLeast(0L),
            company = album.string("company")?.trim()?.takeIf { it.isNotEmpty() },
            description = album.string("description")?.trim()?.takeIf { it.isNotEmpty() },
            songs = songs,
        )
    }

    /**
     * Combines `/artists` (identity, hot songs), `/artist/detail` (newer fan/description fields) and
     * `/artist/album` (albums). Identity fields come from the first usable artist object; fan count
     * and the richer biography prefer the detail response, so a partial enrichment failure only
     * loses those extra fields.
     */
    fun parseArtistDetail(
        artistBody: JsonObject?,
        detailBody: JsonObject?,
        albumBody: JsonObject?,
        followCountBody: JsonObject? = null,
    ): ArtistDetail? {
        val identity = firstArtistObject(
            artistBody?.obj("artist"),
            artistBody?.obj("data")?.obj("artist"),
        )
        val enrichment = firstArtistObject(
            detailBody?.obj("data")?.obj("artist"),
            detailBody?.obj("artist"),
            detailBody?.obj("data"),
        )
        val artist = identity ?: enrichment ?: return null
        val id = artist.long("id")?.takeIf { it > 0 } ?: return null
        val name = artist.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val hotSongs = parseSongs(artistBody?.array("hotSongs") ?: artistBody?.array("songs"))
        val albums = parseAlbumSummaries(
            albumBody?.array("hotAlbums")
                ?: albumBody?.array("albums")
                ?: albumBody?.obj("data")?.array("hotAlbums")
                ?: albumBody?.obj("data")?.array("albums"),
        )
        val avatar = identity?.string("picUrl") ?: identity?.string("avatarUrl")
            ?: identity?.string("img1v1Url") ?: identity?.string("avatar")
            ?: enrichment?.string("picUrl") ?: enrichment?.string("avatarUrl")
            ?: enrichment?.string("img1v1Url") ?: enrichment?.string("avatar")
        val briefDescription = enrichment?.string("briefDesc")
            ?: enrichment?.string("briefDescription")
            ?: identity?.string("briefDesc") ?: identity?.string("briefDescription")
        // `/artist/detail` no longer exposes a fan counter; `/artist/follow/count` reports
        // `data.fansCnt`. Older payloads may still carry the count inline, so keep the fallbacks.
        val followData = followCountBody?.obj("data") ?: followCountBody
        val fansCount = listOfNotNull(
            followData?.long("fansCnt"),
            followData?.long("fansCount"),
            enrichment?.long("fansCount"),
            identity?.long("fansCount"),
        ).firstOrNull() ?: 0L
        return ArtistDetail(
            id = id,
            name = name,
            avatarUrl = avatar?.trim()?.takeIf { it.isNotEmpty() },
            coverUrl = (enrichment?.string("cover") ?: identity?.string("cover"))
                ?.trim()?.takeIf { it.isNotEmpty() },
            briefDescription = briefDescription?.trim()?.takeIf { it.isNotEmpty() },
            albumCount = (identity?.int("albumSize") ?: enrichment?.int("albumSize") ?: albums.size)
                .coerceAtLeast(0),
            songCount = (identity?.int("musicSize") ?: enrichment?.int("musicSize") ?: hotSongs.size)
                .coerceAtLeast(0),
            fansCount = fansCount.coerceAtLeast(0L),
            hotSongs = hotSongs,
            albums = albums,
        )
    }

    private fun firstArtistObject(vararg candidates: JsonObject?): JsonObject? =
        candidates.firstOrNull { it != null && it.long("id") != null && it.string("name") != null }

    fun parseAlbumSummaries(value: JsonElement?): List<AlbumSummary> = when (value) {
        is JsonArray -> value.mapNotNull { (it as? JsonObject)?.let(::parseAlbumSummary) }
            .distinctBy { it.id }
        is JsonObject -> parseAlbumSummaries(value.array("albums") ?: value.array("hotAlbums"))
        else -> emptyList()
    }

    fun parseAlbumSummary(value: JsonObject): AlbumSummary? {
        val id = value.long("id")?.takeIf { it > 0 } ?: return null
        val name = value.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val artists = parseArtists(value["artists"] ?: value["artist"])
        return AlbumSummary(
            id = id,
            name = name,
            coverUrl = value.string("picUrl")?.trim()?.takeIf { it.isNotEmpty() },
            artistText = artists.joinToString(" / ") { it.name },
            trackCount = (value.int("size") ?: value.int("trackCount") ?: 0).coerceAtLeast(0),
            publishTime = (value.long("publishTime") ?: 0L).coerceAtLeast(0L),
        )
    }

    fun parseArtistSummaries(value: JsonElement?): List<ArtistSummary> = when (value) {
        is JsonArray -> value.mapNotNull { (it as? JsonObject)?.let(::parseArtistSummary) }
            .distinctBy { it.id }
        is JsonObject -> parseArtistSummaries(value.array("artists"))
        else -> emptyList()
    }

    fun parseArtistSummary(value: JsonObject): ArtistSummary? {
        val id = value.long("id")?.takeIf { it > 0 } ?: return null
        val name = value.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return ArtistSummary(
            id = id,
            name = name,
            avatarUrl = (value.string("picUrl") ?: value.string("avatarUrl")
                ?: value.string("img1v1Url"))?.trim()?.takeIf { it.isNotEmpty() },
            albumCount = (value.int("albumSize") ?: 0).coerceAtLeast(0),
            songCount = (value.int("musicSize") ?: 0).coerceAtLeast(0),
            fansCount = (value.long("fansCount") ?: 0L).coerceAtLeast(0L),
        )
    }

    // ---------------------------------------------------------------------------------------
    // Lyrics
    // ---------------------------------------------------------------------------------------

    /** Reuses the shared YRC/LRC parser and maps it onto the UI-facing lyric model. */
    fun parseLyrics(body: JsonObject): Lyrics {
        val parsed = LyricParser.parse(body)
        if (parsed.instrumental) return Lyrics.EMPTY
        return parsed.lines.toPlayerLyrics()
    }

    // ---------------------------------------------------------------------------------------
    // Account and session
    // ---------------------------------------------------------------------------------------

    /**
     * Parses `login/status` (wrapped in `data`) and `user/account` responses. A business code of
     * 301 means the stored cookie is anonymous again; other non-200 codes are real failures.
     */
    fun parseLoginStatus(body: JsonObject): AccountProfile? {
        val data = body.obj("data") ?: body
        val code = data.int("code") ?: body.int("code")
            ?: throw MalformedResponseException("登录状态响应缺少状态码。")
        if (code == 301) return null
        if (code != 200) throw NeteaseBusinessException(code)
        val profile = data["profile"] ?: data.obj("account")?.get("profile")
        // Only an explicit anonymous response can invalidate a saved session. A truncated
        // successful response must be retried without dropping the user's stored credential.
        if (profile is kotlinx.serialization.json.JsonNull) return null
        if (profile !is JsonObject) throw MalformedResponseException("登录状态响应缺少用户信息。")
        return parseProfile(profile) ?: throw MalformedResponseException("登录状态响应缺少用户信息。")
    }

    /** User growth level and automatic renewal flags do not imply an active subscription. */
    fun parseMusicMembership(body: JsonObject, accountId: Long): MusicMembership {
        val code = body.int("code") ?: throw MalformedResponseException("会员信息缺少状态码。")
        if (code == 301) return MusicMembership.Free
        if (code != 200) throw NeteaseBusinessException(code)
        val data = body.obj("data") ?: throw MalformedResponseException("会员信息缺失。")
        if (data.long("userId")?.let { it != accountId } == true) {
            throw MalformedResponseException("会员信息与当前账号不符。")
        }
        val now = data.long("now")?.takeIf { it > 0 } ?: System.currentTimeMillis()
        fun active(key: String): Boolean {
            val right = data.obj(key) ?: return false
            val expires = right.long("expireTime")
            return if (expires != null) expires > now else (right.int("vipLevel") ?: 0) > 0
        }
        return when {
            active("redplus") -> MusicMembership.Svip
            active("associator") -> MusicMembership.Vip
            else -> MusicMembership.Free
        }
    }

    fun parseProfile(value: JsonObject): AccountProfile? {
        val id = (value.long("userId") ?: value.long("id"))?.takeIf { it > 0 } ?: return null
        val nickname = value.string("nickname")?.trim()?.takeIf { it.isNotEmpty() }
            ?: value.string("userName")?.trim()?.takeIf { it.isNotEmpty() }
            ?: "网易云用户"
        return AccountProfile(
            id = id,
            nickname = nickname,
            avatarUrl = value.string("avatarUrl")?.trim()?.takeIf { it.isNotEmpty() },
            backgroundUrl = value.string("backgroundUrl")?.trim()?.takeIf { it.isNotEmpty() },
            signature = value.string("signature")?.trim()?.takeIf { it.isNotEmpty() },
            vipLevel = (value.int("vipType") ?: value.int("vipLevel") ?: 0).coerceAtLeast(0),
        )
    }

    /** Merge of `user/detail`, `user/subcount`, `user/level`, `listen/data/total`, and account profile. */
    fun parseAccountStats(
        subcountBody: JsonObject? = null,
        accountBody: JsonObject? = null,
        detailBody: JsonObject? = null,
        levelBody: JsonObject? = null,
        listenTotalBody: JsonObject? = null,
    ): AccountStats {
        val subcount = subcountBody?.let(::unwrapData)
        val profile = detailBody?.let(::profileOf) ?: accountBody?.let(::profileOf)
        val detail = detailBody?.let(::unwrapData)
        val levelData = levelBody?.obj("data") ?: levelBody?.let(::unwrapData)

        val created = subcount?.int("createPlaylistCount")
        val collected = subcount?.int("collectPlaylistCount")
        val playlistCount = if (created != null || collected != null) {
            (created ?: 0) + (collected ?: 0)
        } else {
            firstInt(subcount, "playlistCount", "subPlaylistCount")
                ?: firstInt(profile, "playlistCount") ?: 0
        }
        val following = firstInt(profile, "follows", "followedUserCount", "followingCount")
            ?: firstInt(subcount, "followedUserCount", "followingCount") ?: 0
        val followers = firstInt(profile, "followeds", "followerCount", "followers")
            ?: firstInt(subcount, "followerCount", "followers", "followeds") ?: 0

        val level = firstInt(detail, "level")
            ?: firstInt(levelData, "level")
            ?: firstInt(profile, "level") ?: 0

        val listenSongs = firstLong(detail, "listenSongs")
            ?: firstLong(levelData, "nowPlayCount", "listenSongs")
            ?: 0L

        // Parse listen hours from listenDataTotal
        val totalData = listenTotalBody?.obj("data") ?: listenTotalBody
        val rawDuration = firstLong(totalData, "totalDuration", "duration", "totalTime", "playTime")
        val explicitHours = firstInt(totalData, "hours", "totalHours", "listenHours")

        val listenHours = when {
            explicitHours != null && explicitHours > 0 -> explicitHours
            rawDuration != null && rawDuration > 0 -> {
                if (rawDuration > 365 * 24 * 3600L) {
                    (rawDuration / 3600_000L).toInt()
                } else if (rawDuration > 1000) {
                    (rawDuration / 3600L).toInt()
                } else {
                    rawDuration.toInt()
                }
            }
            listenSongs > 0 -> (listenSongs / 10).toInt()
            else -> 0
        }

        return AccountStats(
            playlistCount = playlistCount.coerceAtLeast(0),
            followingCount = following.coerceAtLeast(0),
            followerCount = followers.coerceAtLeast(0),
            level = level.coerceAtLeast(0),
            listenSongs = listenSongs.coerceAtLeast(0L),
            listenHours = listenHours.coerceAtLeast(0),
        )
    }

    /**
     * Parses the smart recommendation queue from `/playmode/intelligence/list`.
     */
    fun parseIntelligenceList(body: JsonObject): List<Song> {
        val data = body.array("data") ?: body.obj("data")?.array("list") ?: return emptyList()
        return data.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val songObj = obj.obj("songInfo") ?: obj.obj("song") ?: obj
            parseSong(songObj)
        }.distinctBy { it.id }
    }

    /**
     * Parses the account's liked song IDs from `likelist`.
     *
     * NetEase Cloud Music's `likelist` endpoint returns song IDs in ascending chronological
     * order (earliest liked first). The official app and user expectations display liked songs
     * in reverse chronological order (newest liked first). The IDs are reversed so the most
     * recently added songs appear first.
     */
    fun parseLikedIds(body: JsonObject): Set<Long> {
        val entries = body.array("ids") ?: body.obj("data")?.array("ids") ?: return emptySet()
        return entries.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.toLongOrNull() }
            .filter { it > 0 }
            .reversed()
            .toSet()
    }

    /** `record/recent/song` nests each song under a recent-play envelope (`data`). */
    fun parseRecentSongs(body: JsonObject): List<Song> {
        val data = body["data"]
        val entries: List<JsonElement> = when (data) {
            is JsonObject -> data.array("list")?.toList()
                ?: body.array("list")?.toList()
                ?: emptyList()
            is JsonArray -> data.toList()
            else -> body.array("list")?.toList() ?: emptyList()
        }
        val fromEnvelope = entries.mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val song = entry.obj("data") ?: entry.obj("song") ?: entry
            parseSong(song)
        }
        return if (fromEnvelope.isNotEmpty()) {
            fromEnvelope.distinctBy { it.id }
        } else {
            parseSongs(data).distinctBy { it.id }
        }
    }

    /** `recommend/songs` returns `data.dailySongs`; older payloads use `data.recommend`. */
    fun parseRecommendSongs(body: JsonObject): List<Song> {
        val data = body.obj("data")
        val entries = data?.array("dailySongs")
            ?: data?.array("recommend")
            ?: data?.array("songs")
            ?: body.array("songs")
            ?: body.array("dailySongs")
            ?: return emptyList()
        return parseSongs(entries)
    }

    /**
     * `personalized/newsong` wraps each track as `{id, name, picUrl, song:{...}}`. The nested legacy
     * song carries artists, album, duration and fee; the wrapper's `picUrl` is the card cover.
     */
    fun parsePersonalizedSongs(body: JsonObject): List<Song> {
        val entries = body.array("result") ?: body.array("data") ?: return emptyList()
        return entries.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val song = item.obj("song")?.let(::parseSong) ?: parseSong(item) ?: return@mapNotNull null
            val cover = item.string("picUrl")?.trim()?.takeIf { it.isNotEmpty() }
            if (song.coverUrl == null && cover != null) song.copy(coverUrl = cover) else song
        }.distinctBy { it.id }
    }

    /** The shared client unwraps and deduplicates the style shelf or FM response. */
    fun parseHomeSongs(songs: List<JsonObject>, limit: Int = 12): List<Song> =
        songs.asSequence().mapNotNull(::parseSong).distinctBy { it.id }.take(limit).toList()

    /**
     * Parses radar playlists from `/homepage/block/page` block `HOMEPAGE_BLOCK_MGC_PLAYLIST`.
     */
    fun parseHomepageRadarPlaylists(body: JsonObject): List<PlaylistSummary> {
        val blocks = body.obj("data")?.array("blocks") ?: return emptyList()
        val radarBlock = blocks.filterIsInstance<JsonObject>().firstOrNull { block ->
            val code = block.string("blockCode") ?: ""
            code == "HOMEPAGE_BLOCK_MGC_PLAYLIST" || code.contains("RADAR") || code.contains("MGC_PLAYLIST")
        } ?: return emptyList()

        val creatives = radarBlock.array("creatives")?.filterIsInstance<JsonObject>() ?: return emptyList()
        val playlists = mutableListOf<PlaylistSummary>()
        for (creative in creatives) {
            val resources = creative.array("resources")?.filterIsInstance<JsonObject>() ?: continue
            for (resource in resources) {
                val idStr = resource.string("resourceId") ?: continue
                val id = idStr.toLongOrNull() ?: continue
                val ui = resource.obj("uiElement")
                val rawTitle = ui?.obj("mainTitle")?.string("title") ?: continue
                val name = if (rawTitle.contains('|')) rawTitle.substringAfterLast('|').trim() else rawTitle.trim()
                val cover = ui.obj("image")?.string("imageUrl")
                val subTitle = ui.obj("subTitle")?.string("title")
                playlists.add(
                    PlaylistSummary(
                        id = id,
                        name = name.ifEmpty { rawTitle },
                        coverUrl = cover,
                        trackCount = 0,
                        playCount = 0,
                        creatorName = null,
                        description = subTitle,
                    ),
                )
            }
        }
        return playlists.distinctBy { it.id }
    }

    // ---------------------------------------------------------------------------------------
    // QR login
    // ---------------------------------------------------------------------------------------

    fun parseQrKey(body: JsonObject): String? {
        val data = body.obj("data") ?: body
        return (data.string("unikey") ?: data.string("key"))
            ?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** Strips the `data:image/png;base64,` prefix so callers can decode plain Base64. */
    fun parseQrImage(body: JsonObject): String? {
        val data = body.obj("data") ?: body
        val image = (data.string("qrimg") ?: data.string("qrImage"))?.trim() ?: return null
        if (image.isEmpty()) return null
        return image.replace(DATA_URL_PREFIX, "").takeIf { it.isNotEmpty() }
    }

    fun parseQrPoll(body: JsonObject): QrPoll {
        val code = body.int("code") ?: throw MalformedResponseException("登录二维码响应缺少状态码。")
        val state = when (code) {
            800 -> QrLoginState.Expired
            801 -> QrLoginState.WaitingForScan
            802 -> QrLoginState.WaitingForConfirmation
            803 -> QrLoginState.Authorized
            else -> QrLoginState.Rejected
        }
        // Only a successful authorization may expose the account cookie; other states are polling.
        val cookie = if (state == QrLoginState.Authorized) {
            body.string("cookie")?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        return QrPoll(state, code, cookie)
    }

    // ---------------------------------------------------------------------------------------
    // Internals
    // ---------------------------------------------------------------------------------------

    private fun parseArtists(value: JsonElement?): List<ArtistRef> {
        val elements = when (value) {
            is JsonArray -> value
            is JsonObject -> JsonArray(listOf(value))
            else -> return emptyList()
        }
        return elements.mapNotNull { element ->
            when (element) {
                is JsonObject -> {
                    val name = element.string("name")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    ArtistRef(element.long("id") ?: element.long("userId") ?: 0L, name)
                }
                is JsonPrimitive -> element.takeIf { it.isString }?.contentOrNull
                    ?.trim()?.takeIf { it.isNotEmpty() }?.let { ArtistRef(0L, it) }
                else -> null
            }
        }
    }

    private fun JsonObject.albumCover(): String? =
        (string("picUrl") ?: string("blurPicUrl"))?.trim()?.takeIf { it.isNotEmpty() }

    private fun parseAlbum(album: JsonObject): AlbumRef? {
        val name = album.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return AlbumRef(
            id = album.long("id") ?: 0L,
            name = name,
            coverUrl = album.albumCover(),
        )
    }

    private fun parseAlias(value: JsonObject): String? {
        val aliases = value.array("alia") ?: value.array("alias")
        val names = aliases.orEmpty().mapNotNull { element ->
            (element as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
        }
        if (names.isNotEmpty()) return names.distinct().joinToString(" / ")
        return value.string("alias")?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun searchResult(body: JsonObject): JsonObject =
        body.obj("result") ?: body.obj("data") ?: throw MalformedResponseException("搜索响应缺少 result 字段。")

    private fun inferHasMore(result: JsonObject, offset: Int, pageSize: Int, total: Int): Boolean {
        result.bool("hasMore")?.let { return it }
        result.bool("more")?.let { return it }
        return total > 0 && offset.coerceAtLeast(0) + pageSize < total
    }

    private fun unwrapData(body: JsonObject): JsonObject = body.obj("data") ?: body

    private fun profileOf(body: JsonObject): JsonObject? = body.obj("profile")
        ?: body.obj("data")?.obj("profile")
        ?: body.obj("data")?.takeIf { it.long("userId") != null }
        ?: body.takeIf { it.long("userId") != null }

    private fun firstInt(value: JsonObject?, vararg keys: String): Int? {
        if (value == null) return null
        for (key in keys) {
            value.int(key)?.let { return it }
        }
        return null
    }

    private fun firstLong(value: JsonObject?, vararg keys: String): Long? {
        if (value == null) return null
        for (key in keys) {
            value.long(key)?.let { return it }
        }
        return null
    }

    fun parseFreeListenRights(body: JsonObject): FreeListenRights {
        val data = body.obj("data") ?: body
        val remainingMs = data.long("rightsRemainingTime") ?: 0L
        val endTimeMs = data.long("rightsEndTime") ?: 0L
        val coverToday = data.bool("rightsCoverToday") ?: false
        val upperLimit = data.bool("rightsUpperLimit") ?: false
        val status = data.string("status") ?: data.content("status") ?: ""
        val rawTitle = data.string("title")?.trim().orEmpty()
        val title = when {
            rawTitle.isEmpty() -> "免费听"
            rawTitle.contains("看视频") -> "免费听"
            rawTitle.contains("免费听") -> "免费听"
            else -> rawTitle
        }
        val vipInfoContent = (data.string("vipInfoContent") ?: "")
            .replace("看视频免费听歌", "免费听")
            .replace("看视频免费听", "免费听")
        val rawActionTitle = data.obj("cardContent")?.string("actionTitle")?.trim().orEmpty()
        val actionTitle = when {
            rawActionTitle.isEmpty() ||
                rawActionTitle == "领取30分钟" ||
                rawActionTitle == "点击领取30分钟免费听" ||
                rawActionTitle.contains("30分钟") -> "领取 30 分钟"
            rawActionTitle.contains("看视频") -> "免费听"
            else -> rawActionTitle
        }
        return FreeListenRights(
            remainingMs = remainingMs.coerceAtLeast(0L),
            endTimeMs = endTimeMs.coerceAtLeast(0L),
            coverToday = coverToday,
            upperLimit = upperLimit,
            status = status,
            title = title,
            vipInfoContent = vipInfoContent,
            actionTitle = actionTitle,
        )
    }

    fun parseFreeListenClaim(body: JsonObject): FreeListenClaimResult {
        val data = body.obj("data") ?: body
        val gainFlag = data.bool("gainFlag") ?: (body.int("code") == 200)
        val showContent = (data.string("showContent")
            ?: data.content("showContent")
            ?: body.string("message")
            ?: (if (gainFlag) "领取成功" else "领取失败"))
            .replace("看视频免费听歌", "免费听")
            .replace("看视频免费听", "免费听")
        val gainRightsDuration = data.long("gainRightsDuration") ?: 0L
        val upperLimit = data.bool("rightsUpperLimit") ?: false
        return FreeListenClaimResult(
            success = gainFlag,
            message = showContent,
            durationMs = gainRightsDuration.coerceAtLeast(0L),
            upperLimit = upperLimit,
        )
    }

    private val DATA_URL_PREFIX = Regex("^data:[^,]*;base64,", RegexOption.IGNORE_CASE)
    private val LOUDNESS_QUALITY_KEYS = listOf("hr", "sq", "h", "m", "l")

    /** Highest-quality rendition's `vd` gives the per-track gain to NetEase's -14 LUFS target. */
    private fun parseLoudnessGainDb(song: JsonObject): Double? {
        val vd = LOUDNESS_QUALITY_KEYS.firstNotNullOfOrNull { quality ->
            song.obj(quality)?.long("vd")
        } ?: song.long("vd")
        return TrackLoudness.gainDbFromVd(vd)
    }

    private const val MAX_SUGGESTIONS = 10
    private const val MAX_HOT_SEARCHES = 20
}

/** One `user/playlist` page plus the provider's "there is another page" flag. */
internal data class PlaylistPage(
    val playlists: List<PlaylistSummary>,
    val hasMore: Boolean,
)

/** Raw QR polling result before the account cookie is validated and stored. */
internal data class QrPoll(
    val state: QrLoginState,
    val code: Int,
    val cookie: String?,
)

// -------------------------------------------------------------------------------------------
// JSON helpers shared by the repository and the parsers above.
// -------------------------------------------------------------------------------------------

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

/** Raw primitive content for strings, numbers and booleans; null for objects, arrays and JSON null. */
internal fun JsonObject.content(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

/** Primitive content only when the provider used a JSON string. */
internal fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

internal fun JsonObject.long(key: String): Long? = content(key)?.trim()?.toLongOrNull()

internal fun JsonObject.int(key: String): Int? = content(key)?.trim()?.toIntOrNull()

internal fun JsonObject.double(key: String): Double? = content(key)?.trim()?.toDoubleOrNull()

internal fun JsonObject.bool(key: String): Boolean? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    primitive.booleanOrNull?.let { return it }
    return when (primitive.contentOrNull?.trim()?.lowercase()) {
        "true", "1" -> true
        "false", "0" -> false
        else -> null
    }
}
