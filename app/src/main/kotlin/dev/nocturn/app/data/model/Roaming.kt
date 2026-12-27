package dev.nocturn.app.data.model

import dev.nocturn.localapi.client.RoamingMode
import dev.nocturn.localapi.client.RoamingScene

/** A valid private-roaming choice. Scene mode always carries exactly one supported scene. */
data class RoamingPreset(
    val mode: RoamingMode = RoamingMode.Default,
    val scene: RoamingScene? = null,
) {
    init {
        require((mode == RoamingMode.Scene) == (scene != null)) {
            "A scene is required for scene mode and forbidden for other modes."
        }
    }
}

val RoamingMode.label: String
    get() = when (this) {
        RoamingMode.Default -> "默认模式"
        RoamingMode.Familiar -> "熟悉模式"
        RoamingMode.Explore -> "探索模式"
        RoamingMode.Scene -> "场景模式"
        RoamingMode.Puzzle -> "拼图模式"
    }

/** Short explanations match the modes shown in the NetEase Cloud Music app. */
val RoamingMode.description: String
    get() = when (this) {
        RoamingMode.Default -> "沿着目前喜好继续聆听"
        RoamingMode.Familiar -> "喜欢过的歌曲与相似推荐"
        RoamingMode.Explore -> "偏好曲风与潜力好歌"
        RoamingMode.Scene -> "选择一个此刻想听的场景"
        RoamingMode.Puzzle -> "边听歌边拼歌曲封面"
    }

/** Labels follow the deployed API documentation in the same order. */
val RoamingScene.label: String
    get() = when (this) {
        RoamingScene.Exercise -> "运动"
        RoamingScene.Focus -> "专注"
        RoamingScene.NightEmo -> "伤感"
        RoamingScene.SleepHelp -> "助眠"
        RoamingScene.Relax -> "放松"
        RoamingScene.Cheerful -> "欢快"
        RoamingScene.Lyrical -> "抒情"
        RoamingScene.Cure -> "治愈"
        RoamingScene.Sweet -> "情歌"
        RoamingScene.RhythmBlues -> "R&B"
        RoamingScene.Rainy -> "下雨天"
        RoamingScene.Games -> "打游戏"
        RoamingScene.Rap -> "说唱"
        RoamingScene.KPop -> "K-Pop"
        RoamingScene.OriginalMusical -> "宝藏原创"
        RoamingScene.Electronic -> "电音"
        RoamingScene.Commute -> "出行"
        RoamingScene.TakeShower -> "洗澡"
        RoamingScene.CoffeeShop -> "咖啡馆"
        RoamingScene.Rock -> "摇滚"
        RoamingScene.Inspirational -> "励志"
        RoamingScene.Chinese -> "华语"
        RoamingScene.English -> "欧美"
        RoamingScene.Yueyu -> "粤语"
        RoamingScene.Manyao -> "慢摇DJ"
        RoamingScene.Jingdian -> "经典"
        RoamingScene.Light -> "轻音乐"
        RoamingScene.Guofeng -> "国风"
        RoamingScene.Folk -> "民谣"
        RoamingScene.Acg -> "二次元"
        RoamingScene.Gudian -> "古典"
        RoamingScene.Jazz -> "爵士"
        RoamingScene.Japanese -> "日语"
        RoamingScene.Global -> "全球"
        RoamingScene.Franch -> "法语"
        RoamingScene.Blue -> "蓝调"
        RoamingScene.Dance -> "舞蹈"
        RoamingScene.Latin -> "拉丁"
        RoamingScene.Punk -> "放克"
        RoamingScene.Country -> "乡村乐"
        RoamingScene.Musical -> "音乐剧"
        RoamingScene.Yingshi -> "影视"
    }

val RoamingPreset.label: String
    get() = if (mode == RoamingMode.Scene) "场景模式 · ${scene?.label.orEmpty()}" else mode.label

/** App order: the first four rows are as shown by the reference client; remaining scenes follow the docs. */
val roamingScenePickerOrder: List<RoamingScene> = listOf(
    RoamingScene.NightEmo, RoamingScene.Exercise, RoamingScene.SleepHelp, RoamingScene.Relax,
    RoamingScene.Cheerful, RoamingScene.Lyrical, RoamingScene.Cure, RoamingScene.Focus,
    RoamingScene.Sweet, RoamingScene.RhythmBlues, RoamingScene.Rainy, RoamingScene.Games,
    RoamingScene.Rap, RoamingScene.KPop, RoamingScene.OriginalMusical, RoamingScene.Electronic,
) + RoamingScene.entries.filterNot { it in setOf(
    RoamingScene.NightEmo, RoamingScene.Exercise, RoamingScene.SleepHelp, RoamingScene.Relax,
    RoamingScene.Cheerful, RoamingScene.Lyrical, RoamingScene.Cure, RoamingScene.Focus,
    RoamingScene.Sweet, RoamingScene.RhythmBlues, RoamingScene.Rainy, RoamingScene.Games,
    RoamingScene.Rap, RoamingScene.KPop, RoamingScene.OriginalMusical, RoamingScene.Electronic,
) }

/**
 * Appends a server batch without losing order or immediately re-adding a removed song. The
 * server has no cursor, so identity within the live session is the only reliable deduplication.
 */
fun mergeRoamingSongs(
    current: List<Song>,
    incoming: List<Song>,
    removed: Set<Long>,
): List<Song> {
    val seen = current.mapTo(mutableSetOf()) { it.id }
    return incoming.filter { it.id > 0 && it.id !in removed && seen.add(it.id) }
}
