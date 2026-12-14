package dev.localdashcam.core.lane

import dev.localdashcam.core.detection.PlanarFrame
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class LaneTest {
    private val w = 640
    private val h = 384
    private val horizon = 0.45f

    /**
     * Ruta gris con dos líneas blancas que convergen al punto de fuga (vpx, horizonte).
     * shift mueve la escena (como si el auto se corriera al lado contrario).
     */
    private fun road(shift: Float = 0f, leftBottom: Float = 0.15f, rightBottom: Float = 0.85f, paint: Float = 0.9f): PlanarFrame {
        val f = PlanarFrame.filled(w, h, 0.35f, 0.35f, 0.35f)
        val vpx = 0.5f // el punto de fuga no se mueve al desplazarse de lado
        for (y in (horizon * h).toInt() until h) {
            val t = (y / h.toFloat() - horizon) / (1 - horizon)
            for (bottom in listOf(leftBottom + shift, rightBottom + shift)) {
                val cx = (vpx + (bottom - vpx) * t) * w
                val half = 1 + 3 * t // más ancha cerca
                var x = (cx - half).toInt()
                while (x <= cx + half) {
                    if (x in 0 until w) f.set(x, y, paint, paint, paint * 0.95f)
                    x++
                }
            }
        }
        return f
    }

    @Test
    fun `centrado en el carril da offset cercano a cero`() {
        val est = LaneDetector().detect(road(), horizon, 0.5f)
        assertNotNull(est.left); assertNotNull(est.right)
        assertEquals(0f, est.offset!!, 0.03f)
        assertEquals(0.7f, est.widthAtBottom!!, 0.05f)
    }

    @Test
    fun `corrido hacia la izquierda da offset negativo`() {
        // La escena se ve corrida a la derecha cuando el auto se va a la izquierda.
        val est = LaneDetector().detect(road(shift = 0.2f), horizon, 0.5f)
        assertTrue(est.offset!! < -0.2f, "offset ${est.offset}")
    }

    @Test
    fun `sin lineas no estima`() {
        val est = LaneDetector().detect(PlanarFrame.filled(w, h, 0.35f, 0.35f, 0.35f), horizon, 0.5f)
        assertNull(est.offset)
    }

    @Test
    fun `con una sola linea usa el ancho recordado`() {
        val d = LaneDetector()
        d.detect(road(), horizon, 0.5f)
        // Línea derecha muy tenue: solo se ve la izquierda.
        val f = road(rightBottom = 2.0f) // fuera del cuadro
        val est = d.detect(f, horizon, 0.5f)
        assertNotNull(est.left)
        assertNull(est.right)
        assertEquals(0f, est.offset!!, 0.05f)
    }

    @Test
    fun `avisa al desviarse a velocidad de ruta y no en ciudad`() {
        val detector = LaneDetector()
        val monitor = LaneDepartureMonitor()
        var alert: LaneSide? = null
        var t = 0L
        // Deriva lenta hacia la derecha: la escena se corre a la izquierda.
        for (i in 0..40) {
            val est = detector.detect(road(shift = -0.006f * i), horizon, 0.5f)
            monitor.update(est, 90.0, t)?.let { alert = it }
            t += 83
        }
        assertEquals(LaneSide.RIGHT, alert)

        val city = LaneDepartureMonitor()
        val d2 = LaneDetector()
        var cityAlert: LaneSide? = null
        for (i in 0..40) city.update(d2.detect(road(shift = -0.006f * i), horizon, 0.5f), 40.0, i * 83L)?.let { cityAlert = it }
        assertNull(cityAlert)
    }

    @Test
    fun `quedarse quieto cerca de la linea no repite avisos`() {
        val m = LaneDepartureMonitor()
        val est = LaneEstimate(null, null, 0.35f, 0.7f)
        var n = 0
        for (i in 0..100) if (m.update(est, 100.0, i * 83L) != null) n++
        assertTrue(n <= 1, "avisos: $n")
        assertTrue(abs(0.35f) > m.config.offsetThreshold)
    }
}
