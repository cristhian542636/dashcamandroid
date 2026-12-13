package dev.localdashcam.core.detection

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.tan
import kotlin.random.Random

class ForwardCollisionTest {
    private val config = CollisionConfig()
    private val k = 2 * tan(Math.toRadians(config.horizontalFovDeg / 2))

    /** Ancho aparente de un auto a [distance] metros. */
    private fun widthAt(distance: Double) = (1.8 / (distance * k)).toFloat()

    private fun carBox(distance: Double, centerX: Float = 0.5f, noise: Float = 1f): Box {
        val w = widthAt(distance) * noise
        val bottom = (0.5 + 2.0 / distance).toFloat().coerceAtMost(1f) // más cerca = más abajo
        return Box(centerX - w / 2, bottom - w * 0.8f, centerX + w / 2, bottom)
    }

    /**
     * Simula un auto adelante a 10 cuadros/s. [distanceAt] da la distancia en cada instante (s).
     * Devuelve todas las alertas.
     */
    private fun simulate(
        seconds: Double,
        egoSpeed: Double? = 50.0,
        centerX: Float = 0.5f,
        noise: (Int) -> Float = { 1f },
        distanceAt: (Double) -> Double,
    ): List<CollisionAlert> {
        val tracker = Tracker()
        val fcw = ForwardCollisionEstimator(config)
        val alerts = mutableListOf<CollisionAlert>()
        var frame = 0
        while (frame * 0.1 <= seconds) {
            val t = frame * 0.1
            val det = Detection(DetectionClass.CAR, 0.9f, carBox(distanceAt(t), centerX, noise(frame)))
            val tracks = tracker.update(listOf(det), (t * 1000).toLong())
            fcw.evaluate(tracks, egoSpeed, (t * 1000).toLong()).alert?.let(alerts::add)
            frame++
        }
        return alerts
    }

    @Test
    fun `estima la distancia por el ancho aparente`() {
        val fcw = ForwardCollisionEstimator(config)
        assertEquals(20.0, fcw.distanceM(DetectionClass.CAR, widthAt(20.0))!!, 1e-3)
        assertEquals(1.8 / (0.1 * k), fcw.distanceM(DetectionClass.CAR, 0.1f)!!, 1e-6)
    }

    @Test
    fun `avisa cuando un auto se acerca rapido en el carril`() {
        // Acercamiento a 10 m/s desde 40 m: TTC = 2 s a 20 m.
        val alerts = simulate(3.0) { t -> 40.0 - 10.0 * t }
        val alert = alerts.firstOrNull()
        assertNotNull(alert)
        assertTrue(alert!!.distanceM in 14.0..21.0, "distancia ${alert.distanceM}")
        // El TTC estimado debe parecerse al real (distancia / velocidad de acercamiento).
        assertEquals(alert.distanceM / 10.0, alert.ttcS, 0.4)
    }

    @Test
    fun `solo un aviso por acercamiento gracias al enfriamiento`() {
        val alerts = simulate(3.0) { t -> 40.0 - 10.0 * t }
        assertEquals(1, alerts.size)
    }

    @Test
    fun `no avisa con distancia constante aunque la caja tiemble`() {
        val rnd = Random(42)
        val alerts = simulate(10.0, noise = { 1f + (rnd.nextFloat() - 0.5f) * 0.06f }) { 12.0 }
        assertTrue(alerts.isEmpty())
    }

    @Test
    fun `no avisa si el auto se aleja`() {
        assertTrue(simulate(5.0) { t -> 10.0 + 5.0 * t }.isEmpty())
    }

    @Test
    fun `no avisa por un auto en otro carril`() {
        assertTrue(simulate(3.0, centerX = 0.05f) { t -> 40.0 - 10.0 * t }.isEmpty())
    }

    @Test
    fun `no avisa a baja velocidad propia`() {
        assertTrue(simulate(3.0, egoSpeed = 8.0) { t -> 40.0 - 10.0 * t }.isEmpty())
    }

    @Test
    fun `sin GPS se permite avisar`() {
        assertFalse(simulate(3.0, egoSpeed = null) { t -> 40.0 - 10.0 * t }.isEmpty())
    }

    @Test
    fun `acercamiento lento a distancia corta no avisa (trafico denso)`() {
        // 0,5 m/s de acercamiento: por debajo de la velocidad mínima de acercamiento.
        assertTrue(simulate(5.0) { t -> 8.0 - 0.5 * t }.isEmpty())
    }

    @Test
    fun `el carril propio es un trapecio`() {
        val fcw = ForwardCollisionEstimator(config)
        assertTrue(fcw.isInPath(Box(0.45f, 0.6f, 0.55f, 0.9f)))
        assertFalse(fcw.isInPath(Box(0.0f, 0.6f, 0.08f, 0.9f)))
        assertFalse(fcw.isInPath(Box(0.45f, 0.1f, 0.55f, 0.3f)), "por encima del horizonte")
        val shifted = ForwardCollisionEstimator(config.copy(laneCenterX = 0.3))
        assertTrue(shifted.isInPath(Box(0.25f, 0.6f, 0.35f, 0.9f)))
    }

    @Test
    fun `sin historial suficiente no hay TTC`() {
        val tracker = Tracker()
        val fcw = ForwardCollisionEstimator(config)
        val tracks = tracker.update(listOf(Detection(DetectionClass.CAR, 0.9f, carBox(10.0))), 0)
        val result = fcw.evaluate(tracks, 50.0, 0)
        assertNull(result.assessments.single().ttcS)
        assertNull(result.alert)
    }
}
