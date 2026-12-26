package dev.nocturn.app.data

import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.app.data.model.StreamingNetwork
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
class StreamQualityProfile(
    private val settings: SettingsStore,
    initialMembership: MusicMembership = MusicMembership.Free,
) {
    @Volatile
    var membership = initialMembership
        private set

    /** Session-only manual quality pick. Null follows the network profile. */
    @Volatile
    var override: AudioQuality? = null
        set(value) {
            field = value?.takeIf { it in membership.qualities }
        }

    fun updateMembership(value: MusicMembership, accountChanged: Boolean = false) {
        membership = value
        if (accountChanged || override !in value.qualities) override = null
    }

    fun networkOrder(network: StreamingNetwork): List<AudioQuality> =
        membership.filterOrder(settings.qualityOrder(network))

    fun order(): List<AudioQuality> {
        val base = networkOrder(settings.activeStreamingNetwork())
        val pinned = override?.takeIf { it in membership.qualities } ?: return base
        return listOf(pinned) + (base - pinned)
    }
}
