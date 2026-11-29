package dev.nocturn.app.data.model

import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType

enum class ThemeMode { System, Light, Dark }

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
    ColorSchemeKey.M3eDynamic -> "从系统壁纸取色，使用 M3 Expressive 2025 生成调色板"
    ColorSchemeKey.M3Dynamic -> "从系统壁纸取色，使用 Material 3 2021 生成调色板"
    ColorSchemeKey.M3eOfficial -> "Material 3 Expressive 基线配色"
    ColorSchemeKey.M3Baseline -> "Material 3 经典官方基线紫色系"
    ColorSchemeKey.Amber -> "明媚温润的暖阳琥珀金调色板"
    ColorSchemeKey.Ocean -> "清透辽阔的晴空碧海蓝调色板"
    ColorSchemeKey.Mint -> "自然清新的翡翠薄荷绿调色板"
    ColorSchemeKey.Rose -> "浪漫轻柔的樱花玫瑰粉调色板"
    ColorSchemeKey.NocturnClassic -> "Nocturn 原版珊瑚暖光与夜幕高对比度经典配色"
    ColorSchemeKey.Custom -> "自定义种子色彩生成的 Material 3 调色板"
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
    TonalSpot("标准平衡", "保留种子色的色相，使用柔和的强调色"),
    Neutral("柔和中性", "降低彩度，让强调色更接近中性色"),
    Expressive("表现力", "调整强调色的色相，拉开主色与辅色的差异"),
    Vibrant("鲜艳活力", "使用彩度更高的强调色"),
    Monochrome("单色黑白", "使用黑、白和灰度"),
    Content("内容主题", "让主色容器贴近种子色，并搭配相近色相"),
    Fidelity("忠实原色", "让主色容器贴近种子色，并搭配互补色相"),
    Rainbow("彩虹", "使用多种强调色和灰度背景"),
    FruitSalad("缤纷果盘", "偏移部分强调色的色相，保留种子色的其他色调"),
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
