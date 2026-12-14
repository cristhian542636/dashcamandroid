package dev.localdashcam.core.alert

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class AlertToneTest {

    @Test
    fun `largo correcto con silencio inicial`() {
        val pcm = AlertTone.synthesize(48_000, leadSilenceMs = 200)
        assertEquals(48 * AlertTone.durationMs(leadSilenceMs = 200), pcm.size)
        assertTrue(pcm.take(48 * 200).all { it.toInt() == 0 })
    }

    @Test
    fun `arranca y termina en cero sin saturar`() {
        val pcm = AlertTone.synthesize(44_100)
        assertEquals(0, pcm.first().toInt())
        assertTrue(abs(pcm[pcm.size - 1].toInt()) < 200)
        val peak = pcm.maxOf { abs(it.toInt()) }
        assertTrue(peak in 20_000..Short.MAX_VALUE.toInt())
    }

    @Test
    fun `hay silencio entre pitidos`() {
        val beeps = listOf(Beep(1000.0, 100, 50), Beep(1000.0, 100, 0))
        val pcm = AlertTone.synthesize(10_000, beeps)
        // 100 ms de tono = 1000 muestras, luego 500 muestras de silencio.
        assertTrue((1_010 until 1_490).all { pcm[it].toInt() == 0 })
        assertTrue((1_500 until 2_500).any { abs(pcm[it].toInt()) > 10_000 })
    }
}
