package dev.localdashcam.core.power

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BatteryRateTest {
    private val min = 60_000L

    /** Descarga de [perHour] %/h muestreada cada 30 s, con el % truncado a entero. */
    private fun discharge(from: Double, perHour: Double, minutes: Int, startMs: Long = 0, charging: Boolean = false) =
        (0..minutes * 2).map { i ->
            val t = startMs + i * 30_000L
            BatterySample(t, (from - perHour * t.minus(startMs) / 3_600_000.0).toInt(), charging)
        }

    @Test
    fun `estima la descarga a pesar de los saltos de 1 por ciento`() {
        val r = BatteryRate.estimate(discharge(90.0, 12.0, 40))!!
        assertEquals(12.0, r.percentPerHour, 1.0)
        assertFalse(r.charging)
    }

    @Test
    fun `sin suficiente tiempo no hay estimacion`() {
        assertNull(BatteryRate.estimate(discharge(90.0, 12.0, 5)))
        assertNull(BatteryRate.estimate(emptyList()))
    }

    @Test
    fun `usa solo el ultimo tramo con el mismo estado de carga`() {
        val unplugged = discharge(90.0, 30.0, 30)
        val plugged = (1..60).map { i ->
            BatterySample(30 * min + i * 30_000L, 75 + i / 6, true) // sube ~20 %/h
        }
        val r = BatteryRate.estimate(unplugged + plugged)!!
        assertTrue(r.charging)
        assertTrue(r.percentPerHour < -10, "cargando: el consumo neto es negativo (${r.percentPerHour})")
    }

    @Test
    fun `un hueco largo corta el tramo`() {
        val old = discharge(90.0, 50.0, 30)
        val recent = discharge(60.0, 10.0, 20, startMs = 120 * min)
        val r = BatteryRate.estimate(old + recent)!!
        assertEquals(10.0, r.percentPerHour, 1.5)
        assertEquals(20 * min, r.spanMs)
    }
}
