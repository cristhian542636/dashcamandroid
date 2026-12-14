package dev.localdashcam.core.speedlimit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.hypot

class SpeedLimitTest {

    @Test
    fun `una lectura suelta no cambia el limite, dos coincidentes si`() {
        val t = SpeedLimitTracker()
        assertNull(t.observe(60, 0.95f, 0))
        assertNull(t.currentLimit)
        assertNull(t.observe(80, 0.95f, 300))
        assertNull(t.observe(80, 0.95f, 3_000)) // 80 ya salió de la ventana: cuenta como uno solo
        assertNull(t.currentLimit)
        assertEquals(SpeedLimitEvent.NewLimit(60), t.observe(60, 0.9f, 3_100).let { t.observe(60, 0.9f, 3_200) })
        assertEquals(60, t.currentLimit)
        assertNull(t.observe(60, 0.9f, 3_300)) // misma señal: no se repite el evento
    }

    @Test
    fun `lecturas con poca confianza o viejas no cuentan`() {
        val t = SpeedLimitTracker()
        t.observe(40, 0.5f, 0); t.observe(40, 0.6f, 100); t.observe(40, 0.8f, 200)
        assertNull(t.currentLimit)
        t.observe(40, 0.9f, 0); t.observe(40, 0.9f, 5_000); t.observe(40, 0.9f, 10_000)
        assertNull(t.currentLimit)
    }

    @Test
    fun `avisa exceso sostenido una sola vez hasta volver a bajar`() {
        val t = SpeedLimitTracker()
        repeat(3) { t.observe(50, 0.95f, it * 100L) }
        var alerts = 0
        var ms = 1_000L
        repeat(100) { if (t.update(62.0, ms) is SpeedLimitEvent.Overspeed) alerts++; ms += 100 } // 10 s a 62
        assertEquals(1, alerts)
        repeat(60) { t.update(45.0, ms); ms += 100 } // 6 s por debajo: se rearma
        repeat(40) { if (t.update(62.0, ms) is SpeedLimitEvent.Overspeed) alerts++; ms += 100 }
        assertEquals(2, alerts)
    }

    @Test
    fun `dentro de la tolerancia no avisa`() {
        val t = SpeedLimitTracker(SpeedLimitConfig(toleranceKmh = 5))
        repeat(3) { t.observe(60, 0.95f, it * 100L) }
        var ms = 1_000L
        repeat(200) { assertNull(t.update(64.0, ms)); ms += 100 }
    }

    @Test
    fun `se olvida el limite tras 3 km sin senales`() {
        val t = SpeedLimitTracker()
        repeat(3) { t.observe(80, 0.95f, it * 100L) }
        var ms = 1_000L
        repeat(1_800) { t.update(70.0, ms); ms += 100 } // 70 km/h · 180 s ≈ 3.5 km
        assertNull(t.currentLimit)
    }

    @Test
    fun `encuentra un anillo sintetico y descarta un disco rojo`() {
        val img = RgbImage(200, 120)
        for (y in 0 until 120) for (x in 0 until 200) img.set(x, y, 90, 110, 140)
        // Anillo rojo de radio 30 con centro blanco en (60, 60).
        for (y in 0 until 120) for (x in 0 until 200) {
            val d = hypot(x - 60.0, y - 60.0)
            if (d <= 30) img.set(x, y, 235, 235, 235)
            if (d in 25.0..30.0) img.set(x, y, 210, 30, 40)
            // Disco rojo (luz de freno) en (150, 60).
            if (hypot(x - 150.0, y - 60.0) <= 15) img.set(x, y, 220, 20, 20)
        }
        val rings = RingFinder.find(img)
        assertEquals(1, rings.size)
        val r = rings[0]
        assertTrue(r.left in 28..32 && r.right in 88..92, "$r")
        val crop = RingFinder.cropInterior(img, r)
        assertEquals(32 * 32, crop.size)
        assertTrue(crop.all { it in 0f..1f })
    }

    @Test
    fun `percentil como numpy`() {
        val a = FloatArray(101) { it.toFloat() }
        assertEquals(2f, RingFinder.percentile(a, 2.0), 1e-5f)
        assertEquals(98f, RingFinder.percentile(a, 98.0), 1e-5f)
        assertEquals(2.5f, RingFinder.percentile(floatArrayOf(0f, 5f), 50.0), 1e-5f)
    }
}
