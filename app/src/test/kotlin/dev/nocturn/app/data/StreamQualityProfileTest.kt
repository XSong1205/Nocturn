package dev.nocturn.app.data

import android.content.Context
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.localapi.client.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StreamQualityProfileTest {

    private lateinit var context: Context
    private lateinit var settings: SettingsStore
    private val savedOrder = listOf(AudioQuality.Lossless, AudioQuality.Exhigh, AudioQuality.Standard)

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        settings = SettingsStore(context)
        settings.setQualityOrder(settings.activeStreamingNetwork(), savedOrder)
    }

    @Test
    fun followsTheSavedNetworkOrderWithoutAnOverride() {
        val profile = StreamQualityProfile(settings, MusicMembership.Vip)
        assertNull(profile.override)
        assertEquals(savedOrder, profile.order())
    }

    @Test
    fun manualPickPinsTheTierAheadOfTheSavedOrderWithoutDuplicates() {
        val profile = StreamQualityProfile(settings, MusicMembership.Vip)
        profile.override = AudioQuality.Hires
        val order = profile.order()
        assertEquals(AudioQuality.Hires, order.first())
        assertEquals(order.distinct(), order)
        assertEquals(savedOrder, order.filter { it in savedOrder })
    }

    @Test
    fun clearingTheOverrideRestoresTheNetworkOrder() {
        val profile = StreamQualityProfile(settings, MusicMembership.Vip)
        profile.override = AudioQuality.Standard
        assertEquals(AudioQuality.Standard, profile.order().first())
        profile.override = null
        assertEquals(savedOrder, profile.order())
    }

    @Test
    fun downgradeClearsTheOverrideAndFallsBackWithoutDestroyingSavedPreferences() {
        val profile = StreamQualityProfile(settings, MusicMembership.Svip)
        profile.override = AudioQuality.Sky
        profile.updateMembership(MusicMembership.Vip)
        assertNull(profile.override)
        assertEquals(savedOrder, profile.order())
        profile.updateMembership(MusicMembership.Free)
        profile.override = AudioQuality.Hires
        assertNull(profile.override)
        assertEquals(listOf(AudioQuality.Exhigh, AudioQuality.Standard), profile.order())
        settings.setQualityOrder(settings.activeStreamingNetwork(), listOf(AudioQuality.Jymaster))
        assertEquals(listOf(AudioQuality.Exhigh, AudioQuality.Standard), profile.order())
        profile.updateMembership(MusicMembership.Svip)
        assertEquals(listOf(AudioQuality.Jymaster), profile.order())
    }
}
