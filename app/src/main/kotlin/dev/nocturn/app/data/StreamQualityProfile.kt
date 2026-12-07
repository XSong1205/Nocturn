package dev.nocturn.app.data

import dev.nocturn.localapi.client.AudioQuality

/**
 * Resolves the audio-quality ladder used for new stream requests.
 *
 * Normally the ladder comes from the user's per-network order in [SettingsStore]. A manual pick
 * from the now-playing "音质" menu pins that tier in front for the rest of the session (until the
 * user selects another tier or "跟随网络设置"), while the remaining tiers still act as fallbacks
 * so a song that does not offer the requested level remains playable.
 *
 * Both the view model (initial queue resolution) and the playback service (URL renewal) read the
 * same instance, so a refreshed URL can never silently fall back to a different quality profile.
 */
class StreamQualityProfile(private val settings: SettingsStore) {
    /** Session-only manual quality pick; null means "follow the network profile". */
    @Volatile
    var override: AudioQuality? = null

    fun order(): List<AudioQuality> {
        val base = settings.qualityOrder(settings.activeStreamingNetwork())
        val pinned = override ?: return base
        return (listOf(pinned) + base.filter { it != pinned }).distinct()
    }
}
