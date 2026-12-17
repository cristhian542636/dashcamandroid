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
    fun `emergency no detiene - graba en la calidad mas baja`() {
        val g = ThermalGovernor(VideoProfile.UHD30)
        val d = g.update(ThermalStatus.EMERGENCY, 0)
        assertFalse(d.stopRecording)
        assertFalse(d.aiAllowed)
        assertEquals(VideoProfile.HD24, d.profile)
        assertEquals(3, d.stepsDown)
    }

    @Test
    fun `solo shutdown cierra la grabacion`() {
        val g = ThermalGovernor(VideoProfile.FHD30)
        assertTrue(g.update(ThermalStatus.SHUTDOWN, 0).stopRecording)
    }

    @Test
    fun `etapas - light atenua y modera, moderate pausa el carril`() {
        val g = ThermalGovernor(VideoProfile.FHD30)
        g.update(ThermalStatus.NONE, 0).let {
            assertFalse(it.forceDim); assertFalse(it.aiThrottled); assertTrue(it.aiAllowed)
        }
        g.update(ThermalStatus.LIGHT, 0).let {
            assertTrue(it.forceDim); assertTrue(it.aiThrottled); assertTrue(it.aiAllowed)
            assertEquals(VideoProfile.FHD30, it.profile)
        }
        g.update(ThermalStatus.MODERATE, 0).let {
            assertTrue(it.forceDim); assertFalse(it.aiAllowed)
            assertEquals(VideoProfile.FHD30, it.profile)
        }
    }

    @Test
    fun `el margen termico adelanta las etapas 1 y 2 pero no baja el video`() {
        val g = ThermalGovernor(VideoProfile.FHD30)
        g.update(ThermalStatus.NONE, 0, headroom = 0.5f).let { assertFalse(it.forceDim) }
        g.update(ThermalStatus.NONE, 0, headroom = 0.8f).let {
            assertEquals(ThermalStatus.LIGHT, it.effective); assertTrue(it.forceDim); assertTrue(it.aiAllowed)
        }
        g.update(ThermalStatus.NONE, 0, headroom = 1.4f).let {
            assertEquals(ThermalStatus.MODERATE, it.effective); assertFalse(it.aiAllowed)
            assertEquals(VideoProfile.FHD30, it.profile)
        }
        g.update(ThermalStatus.NONE, 0, headroom = Float.NaN).let { assertEquals(ThermalStatus.NONE, it.effective) }
    }

    @Test
    fun `recupera desde la calidad mas baja de a un escalon`() {
        val g = ThermalGovernor(VideoProfile.FHD30, recoverAfterMs = 100)
        assertEquals(VideoProfile.HD24, g.update(ThermalStatus.EMERGENCY, 0).profile)
        g.update(ThermalStatus.NONE, 10)
        assertEquals(VideoProfile.FHD24, g.update(ThermalStatus.NONE, 110).profile)
        assertEquals(VideoProfile.FHD30, g.update(ThermalStatus.NONE, 210).profile)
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
