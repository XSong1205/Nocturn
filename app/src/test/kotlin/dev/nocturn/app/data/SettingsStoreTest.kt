package dev.nocturn.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import dev.nocturn.app.data.model.StreamingNetwork
import dev.nocturn.app.data.model.DecoderPreference
import dev.nocturn.app.data.model.PlaybackMode
import dev.nocturn.app.data.model.ThemeMode
import dev.nocturn.localapi.client.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Robolectric unit test suite for [SettingsStore] persistence, verifying default values,
 * cross-instance persistence, preference mutations, and isolation for all user preferences
 * including status bar Lyricon provider synchronization.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsStoreTest {

    private lateinit var context: Context

    @Test
    fun networkProfilesMigrateIndependentlyAndSurviveRestart() {
        val store = SettingsStore(context)
        assertEquals(StreamingNetwork.Wifi.defaultOrder, store.qualityOrder(StreamingNetwork.Wifi))
        assertEquals(StreamingNetwork.Mobile.defaultOrder, store.qualityOrder(StreamingNetwork.Mobile))
        context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
            .edit().putString("audio-quality", "Higher").apply()
        assertEquals(AudioQuality.Standard, store.quality)
        val legacy = listOf(AudioQuality.Standard)
        assertEquals(legacy, store.qualityOrder(StreamingNetwork.Wifi))
        store.setQualityOrder(StreamingNetwork.Wifi, listOf(AudioQuality.Sky, AudioQuality.Hires))
        store.decoderPreference = DecoderPreference.Software
        store.decoderFallback = false
        val restored = SettingsStore(context)
        assertEquals(legacy, restored.qualityOrder(StreamingNetwork.Mobile))
        assertEquals(listOf(AudioQuality.Sky, AudioQuality.Hires), restored.qualityOrder(StreamingNetwork.Wifi))
        assertEquals(DecoderPreference.Software, restored.decoderPreference)
        assertFalse(restored.decoderFallback)
    }

    @Test
    fun removedQualityIsDroppedFromExistingOrdersWithoutRaisingTheCeiling() {
        context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE).edit()
            .putString("quality-order-Wifi", "Hires,Higher,Standard")
            .putString("quality-order-Mobile", "Higher")
            .apply()
        val store = SettingsStore(context)
        assertEquals(listOf(AudioQuality.Hires, AudioQuality.Standard), store.qualityOrder(StreamingNetwork.Wifi))
        assertEquals(listOf(AudioQuality.Standard), store.qualityOrder(StreamingNetwork.Mobile))
    }

    @Test
    fun activeNetworkSelectsWifiOrMobileEvenWhenTheVpnTransportIsPresent() {
        val store = SettingsStore(context)
        val manager = context.getSystemService(ConnectivityManager::class.java)!!
        val network = requireNotNull(manager.activeNetwork)
        val caps = ShadowNetworkCapabilities.newInstance()
        val shadow = shadowOf(caps)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_VPN)
        shadowOf(manager).setNetworkCapabilities(network, caps)
        assertEquals(StreamingNetwork.Wifi, store.activeStreamingNetwork())
        shadow.removeTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        assertEquals(StreamingNetwork.Mobile, store.activeStreamingNetwork())
        shadow.removeTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        assertEquals(StreamingNetwork.Mobile, store.activeStreamingNetwork())
    }

    @Test
    fun volumeBalanceDefaultsOnPersistsAndNotifiesARunningPlayer() {
        val store = SettingsStore(context)
        assertTrue("Volume balance should be on for a fresh install", store.volumeBalanceEnabled)

        var observed: Boolean? = null
        val registration = store.observeVolumeBalanceEnabled { observed = it }
        store.volumeBalanceEnabled = false

        assertFalse("The choice must survive a new SettingsStore instance", SettingsStore(context).volumeBalanceEnabled)
        assertEquals(false, observed)

        registration.close()
        store.volumeBalanceEnabled = true
        assertEquals("A closed registration must stop receiving updates", false, observed)
        assertTrue(SettingsStore(context).volumeBalanceEnabled)
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    // -----------------------------------------------------------------------------------
    // Lyricon Provider Toggle Verification (Requirement R4)
    // -----------------------------------------------------------------------------------

    @Test
    fun lyriconEnabledDefaultsToTrue() {
        val store = SettingsStore(context)
        assertTrue("lyriconEnabled must default to true when unconfigured", store.lyriconEnabled)
    }

    @Test
    fun lyriconEnabledPersistsFalseAcrossInstances() {
        val store1 = SettingsStore(context)
        store1.lyriconEnabled = false

        // Verify across independent SettingsStore instances backed by the same context
        val store2 = SettingsStore(context)
        assertFalse("lyriconEnabled=false must persist across separate SettingsStore instances", store2.lyriconEnabled)

        // Verify directly in the underlying SharedPreferences
        val rawPrefs = context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
        assertFalse(
            "Underlying SharedPreferences must hold false for key 'lyricon-enabled'",
            rawPrefs.getBoolean(SettingsStore.KEY_LYRICON_ENABLED, true)
        )
    }

    @Test
    fun lyriconEnabledRevertsToTrueCorrectly() {
        val store = SettingsStore(context)
        store.lyriconEnabled = false
        assertFalse(SettingsStore(context).lyriconEnabled)

        // Revert back to true
        store.lyriconEnabled = true

        val freshStore = SettingsStore(context)
        assertTrue("lyriconEnabled must revert to true across separate SettingsStore instances", freshStore.lyriconEnabled)

        val rawPrefs = context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
        assertTrue(
            "Underlying SharedPreferences must hold true for key 'lyricon-enabled'",
            rawPrefs.getBoolean(SettingsStore.KEY_LYRICON_ENABLED, false)
        )
    }

    @Test
    fun clearingPreferencesRestoresLyriconEnabledDefault() {
        val store = SettingsStore(context)
        store.lyriconEnabled = false
        assertFalse(store.lyriconEnabled)

        context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val freshStore = SettingsStore(context)
        assertTrue("After clearing preferences, lyriconEnabled should fall back to default true", freshStore.lyriconEnabled)
    }

    @Test
    fun mutatingLyriconEnabledPreservesOtherPreferences() {
        val store = SettingsStore(context)
        store.dynamicColor = false
        store.hapticsEnabled = false
        store.themeMode = ThemeMode.Dark

        // Mutate lyriconEnabled
        store.lyriconEnabled = false

        val freshStore = SettingsStore(context)
        assertFalse(freshStore.lyriconEnabled)
        assertFalse(freshStore.dynamicColor)
        assertFalse(freshStore.hapticsEnabled)
        assertEquals(ThemeMode.Dark, freshStore.themeMode)

        freshStore.lyriconEnabled = true
        val freshStore2 = SettingsStore(context)
        assertTrue(freshStore2.lyriconEnabled)
        assertFalse(freshStore2.dynamicColor)
        assertFalse(freshStore2.hapticsEnabled)
        assertEquals(ThemeMode.Dark, freshStore2.themeMode)
    }

    // -----------------------------------------------------------------------------------
    // General SettingsStore Contract Sanity
    // -----------------------------------------------------------------------------------

    @Test
    fun defaultValuesForOtherSettingsMatchSpecifications() {
        val store = SettingsStore(context)
        assertEquals(ThemeMode.System, store.themeMode)
        assertTrue(store.dynamicColor)
        assertEquals(AudioQuality.Exhigh, store.quality)
        assertEquals(dev.nocturn.localapi.client.ImmerseType.C51, store.immerseType)
        assertFalse(store.unblockEnabled)
        assertTrue(store.hapticsEnabled)
        assertFalse(store.autoClaimFreeListen)
        assertFalse(store.freeListenEntryUnlocked)
        assertEquals(PlaybackMode.Sequence, store.playbackMode)
        assertTrue(store.searchHistory().isEmpty())
    }

    @Test
    fun immerseTypeAndUnblockPersistAcrossInstances() {
        val store1 = SettingsStore(context)
        store1.immerseType = dev.nocturn.localapi.client.ImmerseType.Ste
        store1.unblockEnabled = true

        val store2 = SettingsStore(context)
        assertEquals(dev.nocturn.localapi.client.ImmerseType.Ste, store2.immerseType)
        assertTrue(store2.unblockEnabled)
    }

    @Test
    fun autoClaimFreeListenPersistsAcrossInstances() {
        val store1 = SettingsStore(context)
        assertFalse(store1.autoClaimFreeListen)
        store1.autoClaimFreeListen = true

        val store2 = SettingsStore(context)
        assertTrue("autoClaimFreeListen must persist true across instances", store2.autoClaimFreeListen)

        val rawPrefs = context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
        assertTrue(rawPrefs.getBoolean(SettingsStore.KEY_AUTO_CLAIM_FREE_LISTEN, false))
    }

    @Test
    fun freeListenEntryIsHiddenUntilUnlockedAndThenPersists() {
        val store1 = SettingsStore(context)
        assertFalse("The free-listen entry must be hidden on a fresh install", store1.freeListenEntryUnlocked)

        store1.freeListenEntryUnlocked = true

        val store2 = SettingsStore(context)
        assertTrue("The reveal must survive app restarts", store2.freeListenEntryUnlocked)
        val rawPrefs = context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
        assertTrue(rawPrefs.getBoolean(SettingsStore.KEY_FREE_LISTEN_ENTRY_UNLOCKED, false))
        assertFalse("Unlocking the entry must not switch on auto-claim", store2.autoClaimFreeListen)
    }

    @Test
    fun searchHistoryRecordsAndClearsCorrectly() {
        val store = SettingsStore(context)
        store.recordSearch("First")
        store.recordSearch("Second")
assertEquals(listOf("Second", "First"), store.searchHistory())

        store.clearSearchHistory()
        assertTrue(store.searchHistory().isEmpty())
    }

    @Test
    fun searchHistoryRemovesASingleEntryCaseInsensitively() {
        val store = SettingsStore(context)
        store.clearSearchHistory()
        store.recordSearch("First")
        store.recordSearch("Second")
        store.recordSearch("Third")

        store.removeSearchHistory("second")
        assertEquals(listOf("Third", "First"), store.searchHistory())

        store.removeSearchHistory("  Third  ")
        assertEquals(listOf("First"), store.searchHistory())

        store.removeSearchHistory("missing")
        assertEquals(listOf("First"), store.searchHistory())

        store.removeSearchHistory("first")
        assertTrue(store.searchHistory().isEmpty())
        store.clearSearchHistory()
    }

    @Test
    fun playbackModePersistsDurableModesAndNormalizesTransientOrCorruptValues() {
        val store = SettingsStore(context)
        assertEquals(PlaybackMode.Sequence, store.playbackMode)

        store.playbackMode = PlaybackMode.Shuffle
        assertEquals(PlaybackMode.Shuffle, SettingsStore(context).playbackMode)

        store.playbackMode = PlaybackMode.SingleCycle
        assertEquals(PlaybackMode.SingleCycle, SettingsStore(context).playbackMode)

        // Heartbeat is transient and must not be persisted.
        store.playbackMode = PlaybackMode.Heartbeat
        assertEquals(PlaybackMode.Sequence, SettingsStore(context).playbackMode)

        // Corrupted or legacy unknown values fall back safely to Sequence.
        context.getSharedPreferences("nocturn-settings", Context.MODE_PRIVATE)
            .edit()
            .putString(SettingsStore.KEY_PLAYBACK_MODE, "UNKNOWN_MODE")
            .commit()
        assertEquals(PlaybackMode.Sequence, SettingsStore(context).playbackMode)
    }
}
