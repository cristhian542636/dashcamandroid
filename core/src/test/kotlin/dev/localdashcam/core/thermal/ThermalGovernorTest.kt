package dev.localdashcam.core.thermal

import dev.localdashcam.core.model.VideoProfile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThermalGovernorTest {

    @Test
    fun `sin avisos termicos mantiene la calidad elegida`() {
        val g = ThermalGovernor(VideoProfile.UHD30)
        for (s in listOf(ThermalStatus.NONE, ThermalStatus.LIGHT, ThermalStatus.MODERATE)) {
            val d = g.update(s, 0)
            assertEquals(VideoProfile.UHD30, d.profile)
            assertFalse(d.profileChanged)
        }
    }

    @Test
    fun `severe baja un escalon y critical dos`() {
        val g = ThermalGovernor(VideoProfile.UHD30)
        assertEquals(VideoProfile.UHD30, g.profile)
        val severe = g.update(ThermalStatus.SEVERE, 0)
        assertEquals(VideoProfile.FHD30, severe.profile)
        assertEquals(VideoProfile.FHD30, g.profile)
        assertTrue(severe.profileChanged)
        assertEquals(VideoProfile.FHD24, g.update(ThermalStatus.CRITICAL, 1).profile)
    }

    @Test
    fun `desde 1080p30 baja a 1080p24 y luego a 720p24`() {
        val g = ThermalGovernor(VideoProfile.FHD30)
        assertEquals(VideoProfile.FHD24, g.update(ThermalStatus.SEVERE, 0).profile)
        assertEquals(VideoProfile.HD24, g.update(ThermalStatus.CRITICAL, 0).profile)
    }

    @Test
    fun `emergency detiene la grabacion y la IA`() {
        val g = ThermalGovernor(VideoProfile.FHD30)
        val d = g.update(ThermalStatus.EMERGENCY, 0)
        assertTrue(d.stopRecording)
        assertFalse(d.aiAllowed)
    }

    @Test
    fun `la IA se modera desde moderate y se pausa en critical`() {
        val g = ThermalGovernor(VideoProfile.FHD30)
        g.update(ThermalStatus.LIGHT, 0).let { assertTrue(it.aiAllowed); assertFalse(it.aiThrottled) }
        g.update(ThermalStatus.MODERATE, 0).let { assertTrue(it.aiAllowed); assertTrue(it.aiThrottled) }
        assertFalse(g.update(ThermalStatus.CRITICAL, 0).aiAllowed)
    }

    @Test
    fun `recupera calidad de a un escalon y solo tras estabilidad`() {
        val g = ThermalGovernor(VideoProfile.UHD30, recoverAfterMs = 120_000)
        g.update(ThermalStatus.CRITICAL, 0)
        assertEquals(VideoProfile.FHD24, g.update(ThermalStatus.NONE, 10_000).profile)
        assertEquals(VideoProfile.FHD24, g.update(ThermalStatus.NONE, 129_999).profile)
        val up1 = g.update(ThermalStatus.NONE, 130_000)
        assertEquals(VideoProfile.FHD30, up1.profile)
        assertTrue(up1.profileChanged)
        assertEquals(VideoProfile.FHD30, g.update(ThermalStatus.NONE, 200_000).profile)
        assertEquals(VideoProfile.UHD30, g.update(ThermalStatus.NONE, 250_000).profile)
    }

    @Test
    fun `un nuevo aviso reinicia la espera de recuperacion`() {
        val g = ThermalGovernor(VideoProfile.UHD30, recoverAfterMs = 120_000)
        g.update(ThermalStatus.SEVERE, 0)
        g.update(ThermalStatus.NONE, 60_000)
        g.update(ThermalStatus.SEVERE, 100_000)
        assertEquals(VideoProfile.FHD30, g.update(ThermalStatus.NONE, 200_000).profile)
        assertEquals(VideoProfile.UHD30, g.update(ThermalStatus.NONE, 320_000).profile)
    }

    @Test
    fun `cambiar la preferencia respeta la reduccion vigente`() {
        val g = ThermalGovernor(VideoProfile.UHD30)
        g.update(ThermalStatus.SEVERE, 0)
        g.setPreferred(VideoProfile.FHD30)
        val d = g.update(ThermalStatus.SEVERE, 1)
        assertEquals(VideoProfile.FHD24, d.profile)
        assertFalse(d.profileChanged)
    }

    @Test
    fun `convierte los valores de PowerManager`() {
        assertEquals(ThermalStatus.NONE, ThermalStatus.fromAndroid(0))
        assertEquals(ThermalStatus.SEVERE, ThermalStatus.fromAndroid(3))
        assertEquals(ThermalStatus.SHUTDOWN, ThermalStatus.fromAndroid(6))
        assertEquals(ThermalStatus.SHUTDOWN, ThermalStatus.fromAndroid(99))
        assertEquals(ThermalStatus.NONE, ThermalStatus.fromAndroid(-1))
    }
}
