package dev.nocturn.app.data.model

import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType

enum class ThemeMode { System, Light, Dark }

enum class PlaybackMode {
    Sequence,
    Heartbeat,
    Shuffle,
    SingleCycle,
}

fun ThemeMode.displayName(): String = when (this) {
    ThemeMode.System -> "跟随系统"
    ThemeMode.Light -> "浅色"
    ThemeMode.Dark -> "深色"
}

enum class ColorSchemeKey {
    M3eDynamic,
    M3Dynamic,
    M3eOfficial,
    M3Baseline,
    Amber,
    Ocean,
    Mint,
    Rose,
    NocturnClassic,
    Custom,
}

val ColorSchemeKey.isDynamic: Boolean
    get() = this == ColorSchemeKey.M3eDynamic || this == ColorSchemeKey.M3Dynamic

fun ColorSchemeKey.displayName(): String = when (this) {
    ColorSchemeKey.M3eDynamic -> "M3E 动态取色"
    ColorSchemeKey.M3Dynamic -> "M3 动态取色"
    ColorSchemeKey.M3eOfficial -> "M3 Expressive"
    ColorSchemeKey.M3Baseline -> "Material 3 标准"
    ColorSchemeKey.Amber -> "暖阳金"
    ColorSchemeKey.Ocean -> "晴空蓝"
    ColorSchemeKey.Mint -> "翡翠绿"
    ColorSchemeKey.Rose -> "樱花粉"
    ColorSchemeKey.NocturnClassic -> "Nocturn 经典"
    ColorSchemeKey.Custom -> "自定义"
}

fun ColorSchemeKey.description(): String = when (this) {
    ColorSchemeKey.M3eDynamic -> "根据系统壁纸生成，使用 M3 Expressive 配色"
    ColorSchemeKey.M3Dynamic -> "根据系统壁纸生成，使用 Material 3 配色"
    ColorSchemeKey.M3eOfficial -> "Material 3 Expressive 默认配色"
    ColorSchemeKey.M3Baseline -> "Material 3 默认紫色配色"
    ColorSchemeKey.Amber -> "琥珀金"
    ColorSchemeKey.Ocean -> "晴空蓝"
    ColorSchemeKey.Mint -> "翡翠绿"
    ColorSchemeKey.Rose -> "樱花粉"
    ColorSchemeKey.NocturnClassic -> "珊瑚色与深色背景"
    ColorSchemeKey.Custom -> "根据自定义颜色生成配色"
}

enum class ColorEngine(val label: String) {
    Expressive2025("M3 Expressive（2025）"),
    Material2021("Material 3（2021）");

    val defaultVariant: DynamicVariant get() = DynamicVariant.TonalSpot
    val variants: List<DynamicVariant>
        get() = when (this) {
            Expressive2025 -> expressiveVariants
            Material2021 -> legacyVariants
        }

    val wallpaperScheme: ColorSchemeKey
        get() = when (this) {
            Expressive2025 -> ColorSchemeKey.M3eDynamic
            Material2021 -> ColorSchemeKey.M3Dynamic
        }

    fun resolve(variant: DynamicVariant?): DynamicVariant =
        if (variant in variants) checkNotNull(variant) else defaultVariant

    companion object {
        internal val Default = Expressive2025

        /** Google MCU's 2025 mobile spec falls back to 2021 for all other established styles. */
        private val expressiveVariants = listOf(
            DynamicVariant.TonalSpot, DynamicVariant.Neutral, DynamicVariant.Expressive, DynamicVariant.Vibrant,
        )
        private val legacyVariants = expressiveVariants + listOf(
            DynamicVariant.Monochrome, DynamicVariant.Content, DynamicVariant.Fidelity,
            DynamicVariant.Rainbow, DynamicVariant.FruitSalad,
        )
    }
}

val ColorSchemeKey.defaultColorEngine: ColorEngine
    get() = when (this) {
        ColorSchemeKey.M3Dynamic, ColorSchemeKey.M3Baseline -> ColorEngine.Material2021
        else -> ColorEngine.Default
    }

enum class DynamicVariant(val label: String, val summary: String) {
    TonalSpot("标准", "色彩均衡，适合日常使用"),
    Neutral("中性", "降低饱和度，颜色更接近灰白"),
    Expressive("生动", "主色和辅助色的区分更明显"),
    Vibrant("鲜艳", "颜色更明亮饱满"),
    Monochrome("黑白", "只使用黑、白和灰色"),
    Content("内容", "按钮和卡片更贴近所选颜色"),
    Fidelity("原色", "保留所选颜色的原貌"),
    Rainbow("彩虹", "加入更多辅助色"),
    FruitSalad("果盘", "在相近色系间变化"),
}

fun DynamicVariant.displayName(): String = label

fun DynamicVariant.description(): String = summary

fun AudioQuality.displayName(): String = when (this) {
    AudioQuality.Standard -> "标准"
    AudioQuality.Higher -> "较高"
    AudioQuality.Exhigh -> "极高"
    AudioQuality.Lossless -> "无损"
    AudioQuality.Hires -> "Hi-Res"
    AudioQuality.Jyeffect -> "高清臻音"
    AudioQuality.Dolby -> "杜比全景声"
    AudioQuality.Vivid -> "臻音全景声"
    AudioQuality.Jymaster -> "超清母带"
    AudioQuality.Sky -> "沉浸环绕声"
}

fun ImmerseType.displayName(): String = when (this) {
    ImmerseType.C512 -> "新版 c51 类型"
    ImmerseType.Ste2 -> "新版环绕立体声"
    ImmerseType.Aac2 -> "新版 aac 类型"
    ImmerseType.C51 -> "c51 类型 (默认)"
    ImmerseType.Ste -> "环绕立体声"
    ImmerseType.Aac -> "aac 类型"
}

/** The quality choices offered in settings, best-effort: availability depends on the account and device. */
val selectableQualities: List<AudioQuality> = listOf(
    AudioQuality.Standard,
    AudioQuality.Higher,
    AudioQuality.Exhigh,
    AudioQuality.Lossless,
    AudioQuality.Hires,
    AudioQuality.Jyeffect,
    AudioQuality.Dolby,
    AudioQuality.Vivid,
    AudioQuality.Jymaster,
    AudioQuality.Sky,
)

val selectableImmerseTypes: List<ImmerseType> = listOf(
    ImmerseType.C51,
    ImmerseType.C512,
    ImmerseType.Ste,
    ImmerseType.Ste2,
    ImmerseType.Aac,
    ImmerseType.Aac2,
)
