package dev.nocturn.app.data.model

/**
 * Result of a playlist mutation such as adding a track.
 *
 * NetEase answers these mutations with HTTP 200 even when the business rejects them, so the
 * repository preserves the business [code] instead of collapsing it to a boolean: 512 means the
 * list already contains the track (or the track is unavailable) and 502 means the playlist is full.
 */
data class PlaylistEditResult(
    val success: Boolean,
    val code: Int = 200,
) {
    /** User-facing Chinese explanation, ready for the snackbar. */
    fun userMessage(verb: String = "添加"): String = when {
        success -> "已${verb}到歌单"
        code == 512 -> "这首歌已在歌单中，或暂时无法$verb"
        code == 502 -> "歌单歌曲数量已达上限"
        code == 401 -> "登录状态已过期，请重新登录"
        else -> "${verb}失败（$code）"
    }
}
