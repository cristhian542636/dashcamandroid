package dev.localdashcam.core.impact

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ImpactDetectorTest {

    /** Gravedad a lo largo de -y: el celular vertical en el soporte. */
    private val gravity = Vec3(0.0, G, 0.0)
    private val stepMs = 10L // 100 Hz

    private fun horizontal(g: Double) = Vec3(0.0, 0.0, g * G) // eje z: hacia adelante/atrás
    private fun vertical(g: Double) = Vec3(0.0, g * G, 0.0)

    /** Alimenta [durationMs] de muestras constantes y devuelve todos los eventos. */
    private fun ImpactDetector.feed(fromMs: Long, durationMs: Long, accel: Vec3): List<ImpactEvent> =
        (fromMs until fromMs + durationMs step stepMs).flatMap { onAcceleration(it, accel, gravity) }

    @Test
    fun `golpe horizontal fuerte se detecta de inmediato`() {
        val d = ImpactDetector()
        d.feed(0, 1_000, horizontal(0.05))
        val events = d.onAcceleration(1_000, horizontal(3.0), gravity)
        assertEquals(ImpactKind.IMPACT, events.single().kind)
        assertEquals(3.0, events.single().peakG, 0.01)
    }

    @Test
    fun `bache vertical no cuenta como golpe`() {
        val d = ImpactDetector()
        val events = d.onAcceleration(0, vertical(3.0), gravity)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `sacudida vertical extrema si cuenta como golpe severo`() {
        val d = ImpactDetector()
        val events = d.onAcceleration(0, vertical(4.5), gravity)
        assertEquals(ImpactKind.IMPACT, events.single().kind)
    }

    @Test
    fun `sin vector de gravedad usa el modulo total`() {
        val d = ImpactDetector()
        val events = d.onAcceleration(0, vertical(3.0), null)
        assertEquals(ImpactKind.IMPACT, events.single().kind)
    }

    @Test
    fun `respeta el tiempo de enfriamiento entre golpes`() {
        val d = ImpactDetector(ImpactThresholds(cooldownMs = 5_000))
        fun impacts(t: Long) = d.onAcceleration(t, horizontal(3.0), gravity).count { it.kind == ImpactKind.IMPACT }
        assertEquals(1, impacts(0))
        assertEquals(0, impacts(1_000))
        assertEquals(1, impacts(5_000))
    }

    @Test
    fun `frenada confirmada por caida de velocidad GPS`() {
        val d = ImpactDetector()
        d.onSpeed(0, 60.0)
        d.onSpeed(1_000, 60.0)
        val accelEvents = d.feed(1_000, 800, horizontal(0.8))
        assertTrue(accelEvents.isEmpty(), "la frenada espera la confirmación del GPS")
        val event = d.onSpeed(2_000, 45.0)
        assertNotNull(event)
        assertEquals(ImpactKind.HARD_BRAKE, event!!.kind)
    }

    @Test
    fun `curva cerrada sin caida de velocidad se descarta`() {
        val d = ImpactDetector()
        d.onSpeed(0, 50.0)
        d.onSpeed(1_000, 50.0)
        d.feed(1_000, 800, horizontal(0.8))
        assertNull(d.onSpeed(2_000, 49.0))
        assertNull(d.onSpeed(3_000, 48.0))
        val late = d.feed(4_000, 100, horizontal(0.0))
        assertTrue(late.isEmpty())
        assertNull(d.onSpeed(5_000, 48.0))
    }

    @Test
    fun `aceleracion breve por debajo del tiempo sostenido no es frenada`() {
        val d = ImpactDetector(ImpactThresholds(acceptBrakeWithoutGps = true))
        val events = d.feed(0, 150, horizontal(0.9)) + d.feed(150, 5_000, horizontal(0.0))
        assertTrue(events.isEmpty())
    }

    @Test
    fun `sin GPS la frenada se acepta solo por acelerometro tras la ventana`() {
        val d = ImpactDetector(ImpactThresholds(acceptBrakeWithoutGps = true, brakeConfirmWindowMs = 2_000))
        val events = d.feed(0, 600, horizontal(0.8)) + d.feed(600, 3_000, horizontal(0.0))
        assertEquals(ImpactKind.HARD_BRAKE, events.single().kind)
    }

    @Test
    fun `sin GPS y con aceptacion desactivada la frenada se descarta`() {
        val d = ImpactDetector(ImpactThresholds(acceptBrakeWithoutGps = false))
        val events = d.feed(0, 600, horizontal(0.8)) + d.feed(600, 3_000, horizontal(0.0))
        assertTrue(events.isEmpty())
    }

    @Test
    fun `frenada seguida de golpe genera ambos eventos`() {
        val d = ImpactDetector()
        d.onSpeed(0, 70.0)
        d.feed(0, 600, horizontal(0.9))
        val brake = d.onSpeed(800, 50.0)
        val impact = d.onAcceleration(900, horizontal(3.5), gravity)
        assertEquals(ImpactKind.HARD_BRAKE, brake?.kind)
        assertEquals(ImpactKind.IMPACT, impact.single().kind)
    }

    @Test
    fun `proyeccion horizontal elimina la componente de gravedad`() {
        val v = Vec3(3.0, 4.0, 0.0)
        assertEquals(3.0, ImpactDetector.horizontalMagnitude(v, Vec3(0.0, G, 0.0)), 1e-9)
        assertEquals(5.0, ImpactDetector.horizontalMagnitude(v, null), 1e-9)
    }
}
