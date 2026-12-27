package dev.nocturn.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginDeviceBrandingTest {
    @Test
    fun redmiModelDoesNotDuplicateBrandAndUsesCanonicalCasing() {
        assertEquals(
            "REDMI K90",
            LoginDeviceBranding.deviceModelLabel(brand = "Redmi", manufacturer = "Xiaomi", model = "Redmi K90"),
        )
        assertEquals(
            "REDMI K90",
            LoginDeviceBranding.deviceModelLabel(brand = "redmi", manufacturer = "Xiaomi", model = "REDMI K90"),
        )
        assertEquals(
            "REDMI K90",
            LoginDeviceBranding.deviceModelLabel(brand = "redmi", manufacturer = "Xiaomi", model = "K90"),
        )
    }

    @Test
    fun modelCodesAndOtherBrandsKeepReadableNames() {
        assertEquals(
            "REDMI 23113RKC6C",
            LoginDeviceBranding.deviceModelLabel("Redmi", "Xiaomi", "23113RKC6C"),
        )
        assertEquals("Xiaomi 15", LoginDeviceBranding.deviceModelLabel("Xiaomi", "Xiaomi", "Xiaomi 15"))
        assertEquals("HUAWEI Mate 60", LoginDeviceBranding.deviceModelLabel("HUAWEI", "Huawei", "HUAWEI Mate 60"))
        assertEquals("vivo X200", LoginDeviceBranding.deviceModelLabel("vivo", "vivo", "vivo X200"))
        assertEquals("iQOO 13", LoginDeviceBranding.deviceModelLabel("iqoo", "vivo", "iQOO 13"))
        assertEquals("OPPO Find X8", LoginDeviceBranding.deviceModelLabel("OPPO", "OPPO", "OPPO Find X8"))
        assertEquals("OnePlus 13", LoginDeviceBranding.deviceModelLabel("OnePlus", "OnePlus", "OnePlus 13"))
        assertEquals("SAMSUNG SM-S9280", LoginDeviceBranding.deviceModelLabel("samsung", "Samsung", "SM-S9280"))
    }

    @Test
    fun missingOrUnknownFieldsFallBackGracefully() {
        assertEquals(
            "Xiaomi 24129PN74C",
            LoginDeviceBranding.deviceModelLabel("unknown", "Xiaomi", "24129PN74C"),
        )
        assertEquals("Custom Pad", LoginDeviceBranding.deviceModelLabel(null, null, "Custom Pad"))
        assertEquals("REDMI", LoginDeviceBranding.deviceModelLabel("Redmi", "Xiaomi", "unknown", null))
        assertEquals("Android", LoginDeviceBranding.deviceModelLabel(null, null, null, null))
    }

    @Test
    fun formatAppendsNocturnSuffixAndStripsLineBreaks() {
        assertEquals("REDMI K90 · Nocturn", LoginDeviceBranding.format("REDMI K90"))

        val cleaned = LoginDeviceBranding.deviceModelLabel("Redmi", "Xiaomi", "K90\n\r\u0000 至尊版")
        assertEquals("REDMI K90 至尊版", cleaned)
        assertEquals("REDMI K90 至尊版 · Nocturn", LoginDeviceBranding.format(cleaned))
    }

    @Test
    fun overlongModelNamesAreCappedWithinLimit() {
        val result = LoginDeviceBranding.format("B".repeat(120))
        assertEquals(LoginDeviceBranding.MAX_DEVICE_NAME_LENGTH, result.length)
        assertTrue(result.endsWith(" · Nocturn"))
        assertEquals("Android · Nocturn", LoginDeviceBranding.format("   "))
    }
}
