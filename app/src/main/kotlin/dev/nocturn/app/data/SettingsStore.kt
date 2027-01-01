package dev.nocturn.app.data

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.edit
import dev.nocturn.app.data.model.DecoderPreference
import dev.nocturn.app.data.model.StreamingNetwork
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.DynamicVariant
import dev.nocturn.app.data.model.PlaybackMode
import dev.nocturn.app.data.model.RoamingPreset
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.app.data.model.defaultColorEngine
import dev.nocturn.app.data.model.isDynamic
import dev.nocturn.localapi.client.AudioQuality
import dev.nocturn.localapi.client.ImmerseType
import dev.nocturn.localapi.client.RoamingMode
import dev.nocturn.localapi.client.RoamingScene

/**
 * Small, unencrypted preferences: appearance, preferred audio quality and local search
 * history. Account credentials never live here (see [SessionStore]).
 */
class SettingsStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)

    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    /** The last successfully applied private-roaming choice; it never identifies a queue. */
    var roamingPreset: RoamingPreset
        get() {
            val mode = RoamingMode.entries.find { it.name == preferences.getString(KEY_ROAMING_MODE, null) }
                ?: RoamingMode.Default
            val scene = RoamingScene.entries.find { it.name == preferences.getString(KEY_ROAMING_SCENE, null) }
            return if (mode == RoamingMode.Scene && scene != null) RoamingPreset(mode, scene)
            else RoamingPreset(if (mode == RoamingMode.Scene) RoamingMode.Default else mode)
        }
        set(value) {
            preferences.edit {
                putString(KEY_ROAMING_MODE, value.mode.name)
                putString(KEY_ROAMING_SCENE, value.scene?.name)
            }
        }

    fun activeStreamingNetwork(): StreamingNetwork {
        val network = connectivity?.activeNetwork ?: return StreamingNetwork.Mobile
        val caps = connectivity.getNetworkCapabilities(network) ?: return StreamingNetwork.Mobile
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> StreamingNetwork.Mobile
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> StreamingNetwork.Wifi
            else -> StreamingNetwork.Mobile
        }
    }

    fun qualityOrder(network: StreamingNetwork): List<AudioQuality> {
        val saved = preferences.getString("quality-order-" + network.name, null)
        if (saved != null) {
            val names = saved.split(',')
            return names.mapNotNull { name -> AudioQuality.entries.find { it.name == name } }
                .distinct().ifEmpty {
                    if (names.any { it.equals("Higher", ignoreCase = true) }) listOf(AudioQuality.Standard)
                    else network.defaultOrder
                }
        }
        val legacy = legacyQuality() ?: return network.defaultOrder
        // Keep an existing listener's bandwidth ceiling on upgrade.
        val tiers = StreamingNetwork.Wifi.defaultOrder
        return if (legacy in tiers) tiers.dropWhile { it != legacy } else listOf(legacy) + StreamingNetwork.Mobile.defaultOrder
    }

    fun setQualityOrder(network: StreamingNetwork, order: List<AudioQuality>) {
        require(order.isNotEmpty() && order.distinct() == order)
        preferences.edit { putString("quality-order-" + network.name, order.joinToString(",") { it.name }) }
    }

    var decoderPreference: DecoderPreference
        get() = readEnum<DecoderPreference>("decoder-preference") ?: DecoderPreference.System
        set(value) { preferences.edit { putString("decoder-preference", value.name) } }

    var decoderFallback: Boolean
        get() = preferences.getBoolean("decoder-fallback", true)
        set(value) { preferences.edit { putBoolean("decoder-fallback", value) } }

    /** Per-song ExoPlayer loudness balancing; on by default so song-to-song volume stays even. */
    var volumeBalanceEnabled: Boolean
        get() = preferences.getBoolean(KEY_VOLUME_BALANCE_ENABLED, true)
        set(value) { preferences.edit { putBoolean(KEY_VOLUME_BALANCE_ENABLED, value) } }

    /** Observes changes to [volumeBalanceEnabled] so a running player can apply them immediately. */
    fun observeVolumeBalanceEnabled(listener: (Boolean) -> Unit): AutoCloseable {
        val preferencesListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_VOLUME_BALANCE_ENABLED) listener(volumeBalanceEnabled)
        }
        preferences.registerOnSharedPreferenceChangeListener(preferencesListener)
        return AutoCloseable { preferences.unregisterOnSharedPreferenceChangeListener(preferencesListener) }
    }

    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(preferences.getString(KEY_THEME, null) ?: "") }
            .getOrDefault(ThemeMode.System)
        set(value) {
            preferences.edit().putString(KEY_THEME, value.name).apply()
        }

    private fun readColorScheme(): ColorSchemeKey =
        readEnum<ColorSchemeKey>(KEY_COLOR_SCHEME) ?: if (preferences.getBoolean(KEY_DYNAMIC_COLOR, true)) {
            ColorEngine.Default.wallpaperScheme
        } else {
            ColorSchemeKey.NocturnClassic
        }

    var colorSchemeKey: ColorSchemeKey
        get() = readColorScheme().let { if (it.isDynamic) colorEngine.wallpaperScheme else it }
        set(value) {
            val editor = preferences.edit()
                .putString(KEY_COLOR_SCHEME, value.name)
                .putBoolean(KEY_DYNAMIC_COLOR, value.isDynamic)
            val engine = if (value.isDynamic) value.defaultColorEngine else colorEngine
            preserveLegacyVariant(editor)
            editor.putString(KEY_COLOR_ENGINE, engine.name)
            editor.apply()
        }

    var colorEngine: ColorEngine
        get() = readEnum<ColorEngine>(KEY_COLOR_ENGINE) ?: readColorScheme().defaultColorEngine
        set(value) {
            val editor = preferences.edit()
            preserveLegacyVariant(editor)
            editor.putString(KEY_COLOR_ENGINE, value.name).apply()
        }

    var dynamicColor: Boolean
        get() = colorSchemeKey.isDynamic
        set(value) {
            if (value != dynamicColor) {
                colorSchemeKey = if (value) colorEngine.wallpaperScheme else ColorSchemeKey.NocturnClassic
            }
        }

    var customSeedColor: Long
        get() = preferences.getLong(KEY_CUSTOM_SEED_COLOR, 0xFF6750A4L)
        set(value) {
            preferences.edit().putLong(KEY_CUSTOM_SEED_COLOR, value).apply()
        }

    var dynamicVariant: DynamicVariant
        get() {
            val engine = colorEngine
            val saved = readEnum<DynamicVariant>(variantKey(engine))
            val legacy = readEnum<DynamicVariant>(KEY_DYNAMIC_VARIANT)
                ?.takeIf { !preferences.contains(KEY_COLOR_ENGINE) }
            return engine.resolve(saved ?: legacy)
        }
        set(value) {
            val engine = colorEngine
            if (value in engine.variants) {
                preferences.edit().putString(variantKey(engine), value.name).apply()
            }
        }

    fun resetColorScheme() {
        val engine = ColorEngine.Default
        preferences.edit()
            .putString(KEY_COLOR_SCHEME, engine.wallpaperScheme.name)
            .putBoolean(KEY_DYNAMIC_COLOR, true)
            .putString(KEY_COLOR_ENGINE, engine.name)
            .remove(KEY_DYNAMIC_VARIANT)
            .remove(variantKey(ColorEngine.Expressive2025))
            .remove(variantKey(ColorEngine.Material2021))
            .apply()
    }

    private fun preserveLegacyVariant(editor: android.content.SharedPreferences.Editor) {
        if (preferences.contains(KEY_COLOR_ENGINE) || !preferences.contains(KEY_DYNAMIC_VARIANT)) return
        val key = variantKey(colorEngine)
        if (!preferences.contains(key)) editor.putString(key, dynamicVariant.name)
    }

    private fun variantKey(engine: ColorEngine): String = "$KEY_DYNAMIC_VARIANT-${engine.name}"

    private inline fun <reified T : Enum<T>> readEnum(key: String): T? =
        preferences.getString(key, null)?.let { runCatching { enumValueOf<T>(it) }.getOrNull() }

    private fun legacyQuality(): AudioQuality? =
        if (preferences.getString(KEY_QUALITY, null).equals("Higher", ignoreCase = true)) AudioQuality.Standard
        else readEnum<AudioQuality>(KEY_QUALITY)

    var quality: AudioQuality
        get() = legacyQuality() ?: AudioQuality.Exhigh
        set(value) {
            preferences.edit().putString(KEY_QUALITY, value.name).apply()
        }

    var immerseType: ImmerseType
        get() = runCatching { ImmerseType.valueOf(preferences.getString(KEY_IMMERSE_TYPE, null) ?: "") }
            .getOrDefault(ImmerseType.C51)
        set(value) {
            preferences.edit().putString(KEY_IMMERSE_TYPE, value.name).apply()
        }

    var unblockEnabled: Boolean
        get() = preferences.getBoolean(KEY_UNBLOCK_ENABLED, false)
        set(value) {
            preferences.edit().putBoolean(KEY_UNBLOCK_ENABLED, value).apply()
        }

    /** Global tactile feedback switch; on by default to match the platform. */
    var hapticsEnabled: Boolean
        get() = preferences.getBoolean(KEY_HAPTICS, true)
        set(value) {
            preferences.edit().putBoolean(KEY_HAPTICS, value).apply()
        }

    /** Playback rate chosen in the player "更多" menu, restored when the media session connects. */
    var playbackSpeed: Float
        get() = preferences.getFloat(KEY_PLAYBACK_SPEED, 1f).coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
        set(value) {
            preferences.edit()
                .putFloat(KEY_PLAYBACK_SPEED, value.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED))
                .apply()
        }

    /**
     * Preferred playlist playback mode (`Sequence`, `Shuffle`, or `SingleCycle`), restored on cold
     * start. `Heartbeat` is a transient queue-replacing session mode and is never persisted.
     */
    var playbackMode: PlaybackMode
        get() = readEnum<PlaybackMode>(KEY_PLAYBACK_MODE)
            ?.takeUnless { it == PlaybackMode.Heartbeat }
            ?: PlaybackMode.Sequence
        set(value) {
            val persisted = if (value == PlaybackMode.Heartbeat) PlaybackMode.Sequence else value
            preferences.edit { putString(KEY_PLAYBACK_MODE, persisted.name) }
        }

    /** Status bar lyric provider integration (Lyricon); on by default. */
    var lyriconEnabled: Boolean
        get() = preferences.getBoolean(KEY_LYRICON_ENABLED, true)
        set(value) {
            preferences.edit().putBoolean(KEY_LYRICON_ENABLED, value).apply()
        }

    /**
     * Auto-submit NCBL `_plv` + `_pld` listen logs at the end of each real listen round. One
     * upload covers recent plays, play counts and listening duration; on by default.
     */
    var scrobbleEnabled: Boolean
        get() = preferences.getBoolean(KEY_SCROBBLE_ENABLED, true)
        set(value) {
            preferences.edit().putBoolean(KEY_SCROBBLE_ENABLED, value).apply()
        }

    /** Relay play state & session tracking for real-time play status; on by default. */
    var relayPlayStateEnabled: Boolean
        get() = preferences.getBoolean(KEY_RELAY_PLAY_STATE_ENABLED, true)
        set(value) {
            preferences.edit().putBoolean(KEY_RELAY_PLAY_STATE_ENABLED, value).apply()
        }

    /** Auto-claim free listen time at launch and when remaining time is low (<15min). */
    var autoClaimFreeListen: Boolean
        get() = preferences.getBoolean(KEY_AUTO_CLAIM_FREE_LISTEN, false)
        set(value) {
            preferences.edit().putBoolean(KEY_AUTO_CLAIM_FREE_LISTEN, value).apply()
        }

    /**
     * Whether the five-tap gesture on the About page has revealed the free-listen entry on Home.
     * Hidden on a fresh install; once unlocked it stays revealed across app restarts.
     */
    var freeListenEntryUnlocked: Boolean
        get() = preferences.getBoolean(KEY_FREE_LISTEN_ENTRY_UNLOCKED, false)
        set(value) {
            preferences.edit { putBoolean(KEY_FREE_LISTEN_ENTRY_UNLOCKED, value) }
        }

    /** When NetEase has no word-synced lyrics, fetch QQ Music QRC lyrics (with translation/romanization). Off by default. */
    var qqLyricFallbackEnabled: Boolean
        get() = preferences.getBoolean(KEY_QQ_LYRIC_FALLBACK, false)
        set(value) {
            preferences.edit().putBoolean(KEY_QQ_LYRIC_FALLBACK, value).apply()
        }

    /** Persisted SAF tree URI for offline downloads; null keeps the app-private directory. */
    var downloadLocationUri: String?
        get() = preferences.getString(KEY_DOWNLOAD_LOCATION_URI, null)?.takeIf { it.isNotBlank() }
        set(value) {
            preferences.edit().apply {
                if (value.isNullOrBlank()) remove(KEY_DOWNLOAD_LOCATION_URI)
                else putString(KEY_DOWNLOAD_LOCATION_URI, value)
            }.apply()
        }

    /** Cached folder name for the persisted download tree so the UI renders before any I/O. */
    var downloadLocationName: String?
        get() = preferences.getString(KEY_DOWNLOAD_LOCATION_NAME, null)?.takeIf { it.isNotBlank() }
        set(value) {
            preferences.edit().apply {
                if (value.isNullOrBlank()) remove(KEY_DOWNLOAD_LOCATION_NAME)
                else putString(KEY_DOWNLOAD_LOCATION_NAME, value)
            }.apply()
        }

    fun searchHistory(limit: Int = 10): List<String> {
        val raw = preferences.getString(KEY_HISTORY, null) ?: return emptyList()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.take(limit)
    }

    fun recordSearch(keyword: String) {
        val value = keyword.trim().take(80)
        if (value.isEmpty()) return
        val next = (listOf(value) + searchHistory().filterNot { it.equals(value, ignoreCase = true) })
            .take(10)
        preferences.edit().putString(KEY_HISTORY, next.joinToString("\n")).apply()
    }

    /** Drops one entry, matched case-insensitively, and keeps the rest in their current order. */
    fun removeSearchHistory(keyword: String) {
        val value = keyword.trim()
        if (value.isEmpty()) return
        val next = searchHistory().filterNot { it.equals(value, ignoreCase = true) }
        preferences.edit().apply {
            if (next.isEmpty()) remove(KEY_HISTORY) else putString(KEY_HISTORY, next.joinToString("\n"))
        }.apply()
    }

    fun clearSearchHistory() {
        preferences.edit().remove(KEY_HISTORY).apply()
    }

    internal companion object {
        const val MIN_PLAYBACK_SPEED = 0.5f
        const val MAX_PLAYBACK_SPEED = 2f
        const val KEY_THEME = "theme-mode"
        const val KEY_DYNAMIC_COLOR = "dynamic-color"
        const val KEY_COLOR_SCHEME = "color-scheme-key"
        const val KEY_CUSTOM_SEED_COLOR = "custom-seed-color"
        const val KEY_COLOR_ENGINE = "color-engine"
        const val KEY_DYNAMIC_VARIANT = "dynamic-variant"
        const val KEY_QUALITY = "audio-quality"
        const val KEY_IMMERSE_TYPE = "audio-immerse-type"
        const val KEY_UNBLOCK_ENABLED = "audio-unblock-enabled"
        const val KEY_VOLUME_BALANCE_ENABLED = "volume-balance-enabled"
        const val KEY_HAPTICS = "haptics-enabled"
        const val KEY_PLAYBACK_SPEED = "playback-speed"
        const val KEY_PLAYBACK_MODE = "playback-mode"
        const val KEY_LYRICON_ENABLED = "lyricon-enabled"
        const val KEY_SCROBBLE_ENABLED = "scrobble-enabled"
        const val KEY_RELAY_PLAY_STATE_ENABLED = "relay-play-state-enabled"
        const val KEY_AUTO_CLAIM_FREE_LISTEN = "auto-claim-free-listen"
        const val KEY_FREE_LISTEN_ENTRY_UNLOCKED = "free-listen-entry-unlocked"
        const val KEY_QQ_LYRIC_FALLBACK = "qq-lyric-fallback"
        const val KEY_HISTORY = "search-history"
        const val KEY_ROAMING_MODE = "roaming-mode"
        const val KEY_ROAMING_SCENE = "roaming-scene"
        const val KEY_DOWNLOAD_LOCATION_URI = "download-location-uri"
        const val KEY_DOWNLOAD_LOCATION_NAME = "download-location-name"
    }
}
