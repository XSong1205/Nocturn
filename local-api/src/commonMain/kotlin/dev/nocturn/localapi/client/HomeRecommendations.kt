package dev.nocturn.localapi.client

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Keep the page for other shelves (such as radar) and the full song metadata for each client. */
class HomeRecommendations internal constructor(
    val homepage: JsonObject?,
    val songs: List<JsonObject>,
)

/** Lead with private FM for signed-in listeners and fill the other pages with style picks. */
suspend fun LocalApiClient.homeRecommendations(cookie: String? = null): HomeRecommendations = coroutineScope {
    val account = cookie?.takeIf { it.isNotBlank() }
    val fm = account?.let { session ->
        async {
            homeSection(LocalApiEndpoint.PersonalFm, buildJsonObject { put("cookie", session) })
        }
    }
    val page = homeSection(LocalApiEndpoint.Homepage, buildJsonObject {
        put("refresh", true)
        account?.let { put("cookie", it) }
    })
    val homepage = page.getOrNull()
    val fmSongs = fm?.await()?.getOrNull()?.objects("data").orEmpty()
    val styleSongs = homepage?.let(::homepageStyleSongs).orEmpty()
    val songs = (fmSongs + styleSongs).validSongs()
    if (songs.isEmpty()) page.getOrThrow()
    HomeRecommendations(homepage, songs)
}

/** Only recover from service failures. Cancellation still stops both requests. */
private suspend fun LocalApiClient.homeSection(
    endpoint: LocalApiEndpoint,
    parameters: JsonObject,
): Result<JsonObject> = try {
    Result.success(request(endpoint, parameters).requireSuccess())
} catch (error: LocalApiException) {
    Result.failure(error)
} catch (error: MusicServiceException) {
    Result.failure(error)
}

/** Extract only songs from the style shelf, preserving the order across creatives. */
private fun homepageStyleSongs(homepage: JsonObject): Sequence<JsonObject> {
    val data = homepage["data"] as? JsonObject ?: return emptySequence()
    return data.objects("blocks")
        .filter { it.text("blockCode")?.contains("STYLE_RCMD") == true }
        .flatMap { it.objects("creatives") }
        .flatMap { it.objects("resources") }
        .mapNotNull { resource ->
            val type = resource.text("resourceType")
            if (type != null && !type.equals("song", ignoreCase = true)) return@mapNotNull null
            val info = resource["resourceExtInfo"] as? JsonObject
            val song = info?.get("song") as? JsonObject
                ?: info?.get("songData") as? JsonObject
                ?: resource.takeIf { type != null }
                ?: return@mapNotNull null
            val ui = resource["uiElement"] as? JsonObject
            val cover = (ui?.get("image") as? JsonObject)?.text("imageUrl")?.trim()
            if (cover.isNullOrEmpty() || !song.text("picUrl").isNullOrBlank()) song
            else JsonObject(song + ("picUrl" to JsonPrimitive(cover)))
        }
}

private fun JsonObject.objects(key: String): Sequence<JsonObject> =
    (this[key] as? JsonArray).orEmpty().asSequence().filterIsInstance<JsonObject>()

private fun Sequence<JsonObject>.validSongs(): List<JsonObject> =
    filter { (it.number("id") ?: 0) > 0 && !it.text("name").isNullOrBlank() }
        .distinctBy { it.number("id") }
        .toList()
