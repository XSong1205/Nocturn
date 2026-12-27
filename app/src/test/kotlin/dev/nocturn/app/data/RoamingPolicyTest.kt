package dev.nocturn.app.data

import dev.nocturn.app.data.model.RoamingPreset
import dev.nocturn.app.data.model.label
import dev.nocturn.app.data.model.mergeRoamingSongs
import dev.nocturn.app.data.model.roamingScenePickerOrder
import dev.nocturn.app.ui.preview.PreviewData
import dev.nocturn.localapi.client.RoamingMode
import dev.nocturn.localapi.client.RoamingScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RoamingPolicyTest {
    @Test
    fun sceneModeAlwaysCarriesAValidScene() {
        assertThrows(IllegalArgumentException::class.java) { RoamingPreset(RoamingMode.Scene) }
        assertThrows(IllegalArgumentException::class.java) { RoamingPreset(RoamingMode.Explore, RoamingScene.Focus) }
        assertEquals("场景模式 · 下雨天", RoamingPreset(RoamingMode.Scene, RoamingScene.Rainy).label)
        assertEquals(42, roamingScenePickerOrder.size)
        assertEquals(42, roamingScenePickerOrder.distinct().size)
    }

    @Test
    fun batchesKeepOrderAndDropLiveDuplicatesAndRemovedSongs() {
        val first = PreviewData.songs[0]
        val second = PreviewData.songs[1]
        val third = PreviewData.songs[2]
        val merged = mergeRoamingSongs(
            current = listOf(first, second),
            incoming = listOf(second, third, first, third),
            removed = setOf(second.id),
        )
        assertEquals(listOf(third.id), merged.map { it.id })
        assertTrue(mergeRoamingSongs(listOf(first), listOf(first), emptySet()).isEmpty())
    }
}
