package dev.localdashcam.core.events

import dev.localdashcam.core.detection.Box
import dev.localdashcam.core.detection.DetectionClass
import dev.localdashcam.core.detection.LightColor
import dev.localdashcam.core.detection.PlanarFrame
import dev.localdashcam.core.detection.TrafficLightColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class StopAndGoTest {
    private val lightBox = Box(0.5f, 0.1f, 0.52f, 0.16f)
    private fun light(c: LightColor) = LightObservation(1, lightBox, c)
    private fun lead(width: Float) = LeadObservation(7, DetectionClass.CAR, Box(0.5f - width / 2, 0.5f, 0.5f + width / 2, 0.7f), 6.0)

    /** Corre de t=from a t=to cada 100 ms y devuelve el primer aviso. */
    private fun run(m: StopAndGoMonitor, from: Long, to: Long, speed: Double?, light: LightObservation?, lead: LeadObservation?): Pair<Long, StopAndGoAlert>? {
        var t = from
        while (t < to) {
            m.update(speed, light, lead, t)?.let { return t to it }
            t += 100
        }
        return null
    }

    @Test
    fun `rojo y luego verde estando detenido avisa a los 2 s`() {
        val m = StopAndGoMonitor()
        assertNull(run(m, 0, 5_000, 0.5, light(LightColor.RED), null))
        val r = run(m, 5_000, 10_000, 0.5, light(LightColor.GREEN), null)!!
        assertEquals(StopAndGoAlert.GREEN_LIGHT, r.second)
        assertEquals(7_200.0, r.first.toDouble(), 300.0)
    }

    @Test
    fun `verde sin haber visto rojo no avisa`() {
        val m = StopAndGoMonitor()
        assertNull(run(m, 0, 10_000, 0.0, light(LightColor.GREEN), null))
    }

    @Test
    fun `si arrancas antes no avisa y avisa una sola vez por detencion`() {
        val m = StopAndGoMonitor()
        run(m, 0, 4_000, 0.0, light(LightColor.RED), null)
        assertNull(run(m, 4_000, 4_500, 0.0, light(LightColor.GREEN), null))
        assertNull(run(m, 4_500, 8_000, 20.0, light(LightColor.GREEN), null)) // ya avanzaste

        val m2 = StopAndGoMonitor()
        run(m2, 0, 4_000, 0.0, light(LightColor.RED), null)
        run(m2, 4_000, 8_000, 0.0, light(LightColor.GREEN), null)
        assertNull(run(m2, 8_000, 20_000, 0.0, light(LightColor.GREEN), null))
    }

    @Test
    fun `el auto de adelante arranca y sigues detenido`() {
        val m = StopAndGoMonitor()
        assertNull(run(m, 0, 5_000, 1.0, null, lead(0.30f)))
        val r = run(m, 5_000, 9_000, 1.0, null, lead(0.22f))!!
        assertEquals(StopAndGoAlert.LEAD_DEPARTED, r.second)
    }

    @Test
    fun `sin gps no avisa`() {
        val m = StopAndGoMonitor()
        run(m, 0, 5_000, null, light(LightColor.RED), lead(0.3f))
        assertNull(run(m, 5_000, 10_000, null, light(LightColor.GREEN), lead(0.1f)))
    }

    @Test
    fun `color del semaforo por pixeles`() {
        val f = PlanarFrame.filled(100, 100, 0.1f, 0.1f, 0.1f)
        val box = Box(0.4f, 0.1f, 0.5f, 0.4f)
        assertEquals(LightColor.UNKNOWN, TrafficLightColor.classify(f, box))
        for (y in 12..18) for (x in 42..48) f.set(x, y, 1f, 0.15f, 0.1f) // rojo arriba
        assertEquals(LightColor.RED, TrafficLightColor.classify(f, box))

        val g = PlanarFrame.filled(100, 100, 0.1f, 0.1f, 0.1f)
        for (y in 32..38) for (x in 42..48) g.set(x, y, 0.1f, 0.95f, 0.75f) // verde LED (verde-celeste)
        assertEquals(LightColor.GREEN, TrafficLightColor.classify(g, box))
    }
}
