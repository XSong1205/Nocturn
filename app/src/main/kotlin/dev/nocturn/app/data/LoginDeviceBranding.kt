package dev.nocturn.app.data

/**
 * 读取机型后拼装带 Nocturn 标志的设备名称（`机型 · Nocturn`）。纯 Kotlin 实现，不依赖
 * Android SDK，也不改动登录 Cookie 的 `os` / `deviceId`，确保改名作用于当前登录会话对应的设备。
 */
object LoginDeviceBranding {
    const val MAX_DEVICE_NAME_LENGTH = 60
    private const val SUFFIX = " · Nocturn"

    private val brandDisplays = mapOf(
        "redmi" to "REDMI",
        "xiaomi" to "Xiaomi",
        "huawei" to "HUAWEI",
        "honor" to "HONOR",
        "oppo" to "OPPO",
        "oneplus" to "OnePlus",
        "vivo" to "vivo",
        "iqoo" to "iQOO",
        "realme" to "realme",
        "samsung" to "SAMSUNG",
        "meizu" to "MEIZU",
        "nubia" to "nubia",
        "asus" to "ASUS",
        "lenovo" to "Lenovo",
        "nothing" to "Nothing",
        "google" to "Google",
        "motorola" to "motorola",
    )

    /**
     * 组合品牌与市场型号，例如 `Redmi` + `Redmi K90` → `REDMI K90`，`redmi` + `24117RK2CC` → `REDMI 24117RK2CC`。
     */
    fun deviceModelLabel(
        brand: String?,
        manufacturer: String?,
        model: String?,
        device: String? = null,
    ): String {
        val rawBrand = clean(brand).takeUnless { it.isPlaceholder() }.orEmpty()
        val rawManufacturer = clean(manufacturer).takeUnless { it.isPlaceholder() }.orEmpty()
        val cleanModel = clean(model).takeUnless { it.isPlaceholder() }.orEmpty()
            .ifEmpty { clean(device).takeUnless { it.isPlaceholder() }.orEmpty() }
        val brandDisplay = resolveBrand(rawBrand, rawManufacturer)
        if (cleanModel.isEmpty()) return brandDisplay.ifEmpty { "Android" }

        val prefixes = listOf(rawBrand, rawManufacturer, brandDisplay)
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

        var remainder = cleanModel
        for (prefix in prefixes) {
            val pattern = Regex("^${Regex.escape(prefix)}(?:[\\s_\\-]+|$)", RegexOption.IGNORE_CASE)
            if (pattern.containsMatchIn(remainder) && remainder.length > prefix.length) {
                remainder = remainder.replace(pattern, "").trim()
                break
            }
        }
        if (brandDisplay.isEmpty()) return remainder.ifEmpty { "Android" }
        if (remainder.isEmpty()) return brandDisplay
        return "$brandDisplay $remainder"
    }

    /** 输出 `机型 · Nocturn`，并保证总长不超过上游长度上限。 */
    fun format(modelLabel: String): String {
        val cleanLabel = clean(modelLabel).ifEmpty { "Android" }
        val budget = (MAX_DEVICE_NAME_LENGTH - SUFFIX.length).coerceAtLeast(1)
        return cleanLabel.take(budget).trimEnd() + SUFFIX
    }

    private fun resolveBrand(rawBrand: String, rawManufacturer: String): String {
        for (candidate in listOf(rawBrand, rawManufacturer).filter { it.isNotEmpty() }) {
            brandDisplays[candidate.lowercase()]?.let { return it }
        }
        val raw = rawBrand.ifEmpty { rawManufacturer }
        if (raw.isEmpty()) return ""
        return if (raw.all { !it.isLetter() || it.isLowerCase() }) raw.replaceFirstChar { it.uppercaseChar() } else raw
    }

    private fun clean(value: String?): String = value.orEmpty()
        .filterNot { it.isISOControl() }
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun String.isPlaceholder(): Boolean =
        equals("unknown", ignoreCase = true) || equals("generic", ignoreCase = true)
}
