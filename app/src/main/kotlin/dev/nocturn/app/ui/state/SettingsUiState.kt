package dev.nocturn.app.ui.state

import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.StreamingNetwork
import dev.nocturn.app.data.model.DecoderPreference
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType

/**
 * State representing settings across both the root settings menu and all secondary sub-menus.
 */
data class SettingsUiState(
    val membership: MusicMembership = MusicMembership.Free,
    val wifiOrder: List<AudioQuality> = StreamingNetwork.Wifi.defaultOrder,
    val mobileOrder: List<AudioQuality> = StreamingNetwork.Mobile.defaultOrder,
    val decoderPreference: DecoderPreference = DecoderPreference.System,
    val decoderFallback: Boolean = true,
    val volumeBalanceEnabled: Boolean = true,
    val immerseType: ImmerseType = ImmerseType.C51,
    val unblockEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.System,
    val colorSchemeKey: ColorSchemeKey = ColorEngine.Default.wallpaperScheme,
    val customSeedColor: Long = 0xFF6750A4L,
    val colorEngine: ColorEngine = ColorEngine.Default,
    val dynamicVariant: DynamicVariant = colorEngine.defaultVariant,
    val dynamicColor: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val lyriconEnabled: Boolean = true,
    val qqLyricFallbackEnabled: Boolean = false,
    val scrobbleEnabled: Boolean = true,
    val playInfoUploadEnabled: Boolean = true,
    val relayPlayStateEnabled: Boolean = true,
    val searchHistoryCount: Int = 0,
    val cacheSizeBytes: Long = 0L,
    val isClearing: Boolean = false,
    val version: String = "0.1.28",
)
