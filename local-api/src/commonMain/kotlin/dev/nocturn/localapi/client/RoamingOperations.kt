package dev.nocturn.localapi.client

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The five private-FM modes documented by API Enhanced. */
enum class RoamingMode(val value: String) {
    Default("DEFAULT"),
    Familiar("FAMILIAR"),
    Explore("EXPLORE"),
    Scene("SCENE_RCMD"),
    Puzzle("PUZZLE_MODE_RCMD"),
}

/** Scene values accepted only together with [RoamingMode.Scene]. */
enum class RoamingScene(val value: String) {
    Exercise("EXERCISE"),
    Focus("FOCUS"),
    NightEmo("NIGHT_EMO"),
    SleepHelp("SLEEP_HELP"),
    Relax("RELAX"),
    Cheerful("CHEERFUL"),
    Lyrical("LYRICAL"),
    Cure("CURE"),
    Sweet("SWEET"),
    RhythmBlues("RHYTHM_BLUES"),
    Rainy("RAINY"),
    Games("GAMES"),
    Rap("RAP"),
    KPop("K_POP"),
    OriginalMusical("ORIGINAL_MUSICIAL"),
    Electronic("ELECTRONIC"),
    Commute("COMMUTE"),
    TakeShower("TAKE_SHOWER"),
    CoffeeShop("COFFEE_SHOP"),
    Rock("ROCK"),
    Inspirational("INSPIRATIONAL"),
    Chinese("CHINESE"),
    English("ENGLISH"),
    Yueyu("YUEYU"),
    Manyao("MANYAO"),
    Jingdian("JINGDIAN"),
    Light("LIGHT"),
    Guofeng("GUOFENG"),
    Folk("FOLK"),
    Acg("ACG"),
    Gudian("GUDIAN"),
    Jazz("JAZZ"),
    Japanese("JAPANESE"),
    Global("GLOBAL"),
    Franch("FRANCH"),
    Blue("BLUE"),
    Dance("DANCE"),
    Latin("LATIN"),
    Punk("PUNK"),
    Country("COUNTRY"),
    Musical("MUSICAL"),
    Yingshi("YINGSHI"),
}

/**
 * Requests one private-FM recommendation batch. There is no pagination cursor: every call is a
 * new batch. The server chooses the batch size, so no undocumented limit is sent.
 */
suspend fun LocalApiClient.personalFm(
    mode: RoamingMode,
    scene: RoamingScene? = null,
    cookie: String,
): JsonObject {
    require(cookie.isNotBlank()) { "An account cookie is required." }
    require((mode == RoamingMode.Scene) == (scene != null)) {
        "A scene is required for scene mode and forbidden for other modes."
    }
    return request(LocalApiEndpoint.PersonalFmMode, buildJsonObject {
        put("mode", mode.value)
        scene?.let { put("submode", it.value) }
        put("cookie", cookie)
    })
}

/** Removes one song from private FM. Callers must not retry an ambiguous outcome automatically. */
suspend fun LocalApiClient.trashPersonalFmSong(songId: Long, cookie: String): JsonObject {
    require(songId > 0) { "A positive song id is required." }
    require(cookie.isNotBlank()) { "An account cookie is required." }
    return request(LocalApiEndpoint.FmTrash, buildJsonObject {
        put("id", songId.toString())
        put("cookie", cookie)
    })
}
