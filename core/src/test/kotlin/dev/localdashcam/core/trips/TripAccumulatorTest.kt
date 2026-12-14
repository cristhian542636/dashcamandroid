package dev.localdashcam.core.trips

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TripAccumulatorTest {
    // ~1 grado de latitud = 111.2 km; 0.0001° ≈ 11.1 m
    private val lat0 = -12.0464
    private val lon0 = -77.0428

    private fun fix(t: Int, northM: Double, speed: Float?, acc: Float = 5f) =
        GeoFix(t * 1000L, lat0 + northM / 111_195.0, lon0, speed, acc)

    @Test
    fun `distancia entre dos puntos conocidos`() {
        val d = Geo.distanceM(lat0, lon0, lat0 + 1.0, lon0)
        assertEquals(111_195.0, d, 200.0)
    }

    @Test
    fun `suma distancia y velocidad maxima a 36 kmh`() {
        val acc = TripAccumulator()
        for (t in 0..60) acc.add(fix(t, t * 10.0, 36f))
        assertEquals(600.0, acc.stats.distanceM, 2.0)
        assertEquals(36f, acc.stats.maxSpeedKmh)
        assertEquals(36.0, acc.stats.averageMovingKmh, 0.5)
    }

    @Test
    fun `detenido el ruido del GPS no suma distancia`() {
        val acc = TripAccumulator()
        for (t in 0..120) acc.add(fix(t, if (t % 2 == 0) 0.0 else 4.0, 0.5f))
        assertEquals(0.0, acc.stats.distanceM, 0.001)
        assertEquals(0L, acc.stats.movingMs)
    }

    @Test
    fun `ignora puntos imprecisos y saltos imposibles`() {
        val acc = TripAccumulator()
        acc.add(fix(0, 0.0, 30f))
        assertFalse(acc.add(fix(1, 5_000.0, 30f, acc = 100f)))
        acc.add(fix(2, 5_000.0, 30f)) // 5 km en 2 s: imposible
        assertEquals(0.0, acc.stats.distanceM, 0.001)
    }

    @Test
    fun `guarda un punto cada 5 s o cada 50 m`() {
        val slow = TripAccumulator()
        val kept = (0..20).count { slow.add(fix(it, it * 1.0, 4f)) }
        assertEquals(5, kept) // t = 0, 5, 10, 15, 20

        val fast = TripAccumulator()
        val keptFast = (0..10).count { fast.add(fix(it, it * 30.0, 108f)) }
        assertTrue(keptFast >= 6, "a 108 km/h guarda cada ~2 s ($keptFast)")
    }

    @Test
    fun `continua desde totales previos`() {
        val acc = TripAccumulator(TripStats(distanceM = 1_000.0, maxSpeedKmh = 80f, movingMs = 60_000))
        acc.add(fix(0, 0.0, 50f)); acc.add(fix(1, 14.0, 50f))
        assertEquals(1_014.0, acc.stats.distanceM, 0.5)
        assertEquals(80f, acc.stats.maxSpeedKmh)
    }
}
