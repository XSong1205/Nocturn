package dev.nocturn.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Album and artist detail normalisation against the shapes returned by the pinned upstream
 * modules: the album tracklist can live at the response root, and the artist fan counter now comes
 * from a dedicated follow/count route instead of the artist detail payload.
 */
class NeteaseJsonArtistTest {

    private val songJson = """
        {
          "id": 3448159511,
          "name": "太阳之子",
          "ar": [{"id": 6452, "name": "周杰伦"}],
          "al": {"id": 403900711, "name": "太阳之子", "picUrl": "https://p3.music.126.net/a.jpg"},
          "dt": 297371,
          "fee": 0
        }
    """.trimIndent()

    private fun albumBody(albumSongs: String, rootSongs: String) = json(
        """
        {
          "code": 200,
          "songs": [$rootSongs],
          "album": {
            "id": 403900711,
            "name": "太阳之子",
            "picUrl": "https://p3.music.126.net/cover.jpg",
            "artists": [{"id": 6452, "name": "周杰伦"}],
            "publishTime": 1774409488576,
            "company": "杰威尔",
            "songs": [$albumSongs]
          }
        }
        """.trimIndent(),
    )

    @Test
    fun albumSongsFallBackToTheResponseRootWhenTheNestedListIsEmpty() {
        val detail = requireNotNull(NeteaseJson.parseAlbumDetail(albumBody(albumSongs = "", rootSongs = songJson)))
        assertEquals(1, detail.songs.size)
        assertEquals(3448159511L, detail.songs.first().id)
        assertEquals("太阳之子", detail.songs.first().name)
        assertEquals(297371L, detail.songs.first().durationMs)
        assertEquals("周杰伦", detail.songs.first().artistText)
        assertEquals("太阳之子", detail.songs.first().album?.name)
        assertEquals("周杰伦", detail.artistText)
        assertEquals("杰威尔", detail.company)
        assertEquals(403900711L, detail.id)
    }

    @Test
    fun albumSongsPreferANonEmptyNestedList() {
        val nested = """{"id": 1, "name": "嵌套曲目", "ar": [{"id": 6452, "name": "周杰伦"}], "dt": 180000}"""
        val detail = requireNotNull(NeteaseJson.parseAlbumDetail(albumBody(albumSongs = nested, rootSongs = songJson)))
        assertEquals(listOf(1L), detail.songs.map { it.id })
        assertEquals("嵌套曲目", detail.songs.first().name)
    }

    @Test
    fun albumWithoutSongsStillParsesMetadata() {
        val detail = requireNotNull(NeteaseJson.parseAlbumDetail(albumBody(albumSongs = "", rootSongs = "")))
        assertEquals("太阳之子", detail.name)
        assertEquals(0, detail.songs.size)
    }

    private val artistBody = json(
        """
        {
          "code": 200,
          "artist": {
            "id": 6452,
            "name": "周杰伦",
            "picUrl": "https://p3.music.126.net/avatar.jpg",
            "albumSize": 49,
            "musicSize": 591,
            "briefDesc": "周杰伦简介"
          },
          "hotSongs": [
            {"id": 347230, "name": "海阔天空", "ar": [{"id": 6452, "name": "周杰伦"}], "dt": 326000}
          ]
        }
        """.trimIndent(),
    )

    private val detailBody = json(
        """
        {
          "code": 200,
          "data": {
            "artist": {
              "id": 6452,
              "name": "周杰伦",
              "cover": "http://p3.music.126.net/cover.jpg",
              "avatar": "http://p4.music.126.net/avatar-detail.jpg",
              "briefDesc": "更完整的周杰伦简介"
            }
          }
        }
        """.trimIndent(),
    )

    private val albumBodySummary = json(
        """
        {
          "code": 200,
          "hotAlbums": [
            {"id": 403900711, "name": "太阳之子", "picUrl": "https://p3.music.126.net/album.jpg", "size": 13,
             "publishTime": 1774409488576, "artists": [{"id": 6452, "name": "周杰伦"}]}
          ]
        }
        """.trimIndent(),
    )

    @Test
    fun artistFansCountComesFromTheFollowCountRoute() {
        val follow = json("""{"code":200,"data":{"isFollow":false,"fansCnt":19344097,"followCnt":0}}""")
        val detail = requireNotNull(
            NeteaseJson.parseArtistDetail(artistBody, detailBody, albumBodySummary, follow),
        )
        assertEquals(19_344_097L, detail.fansCount)
        assertEquals(49, detail.albumCount)
        assertEquals(591, detail.songCount)
        assertEquals(1, detail.hotSongs.size)
        assertEquals(1, detail.albums.size)
        assertEquals("周杰伦", detail.name)
        assertEquals("https://p3.music.126.net/avatar.jpg", detail.avatarUrl)
        assertEquals("更完整的周杰伦简介", detail.briefDescription)
    }

    @Test
    fun artistFansCountFallsBackToInlineFieldsForOlderPayloads() {
        val legacyDetail = json(
            """{"code":200,"data":{"artist":{"id":6452,"name":"周杰伦","fansCount":42}}}""",
        )
        val detail = requireNotNull(
            NeteaseJson.parseArtistDetail(artistBody, legacyDetail, albumBodySummary, null),
        )
        assertEquals(42L, detail.fansCount)
    }

    @Test
    fun artistWithoutFollowCountStillParses() {
        val detail = requireNotNull(NeteaseJson.parseArtistDetail(artistBody, detailBody, albumBodySummary))
        assertEquals(0L, detail.fansCount)
        assertEquals("http://p3.music.126.net/cover.jpg", detail.coverUrl)
    }
}
