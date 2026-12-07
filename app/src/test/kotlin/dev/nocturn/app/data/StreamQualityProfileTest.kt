package dev.nocturn.app.data

import android.content.Context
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
        val profile = StreamQualityProfile(settings)
        assertNull(profile.override)
        assertEquals(savedOrder, profile.order())
    }

    @Test
    fun manualPickPinsTheTierAheadOfTheSavedOrderWithoutDuplicates() {
        val profile = StreamQualityProfile(settings)
        profile.override = AudioQuality.Hires
        val order = profile.order()
        assertEquals(AudioQuality.Hires, order.first())
        assertEquals(order.distinct(), order)
        assertEquals(savedOrder, order.filter { it in savedOrder })
    }

    @Test
    fun clearingTheOverrideRestoresTheNetworkOrder() {
        val profile = StreamQualityProfile(settings)
        profile.override = AudioQuality.Standard
        assertEquals(AudioQuality.Standard, profile.order().first())
        profile.override = null
        assertEquals(savedOrder, profile.order())
    }
}
