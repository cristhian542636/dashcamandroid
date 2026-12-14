package dev.localdashcam.core.trips

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RouteProjectionTest {

    @Test
    fun `norte arriba, este a la derecha y todo dentro del margen`() {
        val lats = listOf(-12.10, -12.00)
        val lons = listOf(-77.05, -77.00)
        val p = RouteProjection(lats, lons, 400f, 300f, padding = 10f)
        assertTrue(p.y(-12.00) < p.y(-12.10))
        assertTrue(p.x(-77.00) > p.x(-77.05))
        for (la in lats) for (lo in lons) {
            assertTrue(p.x(lo) in 10f..390f && p.y(la) in 10f..290f)
        }
    }

    @Test
    fun `mantiene la proporcion real`() {
        // 0.01° de latitud y 0.01°·cos(lat) de longitud miden lo mismo en metros.
        val lat = -12.0
        val dLon = 0.01 / Math.cos(Math.toRadians(lat))
        val p = RouteProjection(listOf(lat, lat + 0.01), listOf(-77.0, -77.0 + dLon), 500f, 500f, padding = 0f)
        val w = p.x(-77.0 + dLon) - p.x(-77.0)
        val h = p.y(lat) - p.y(lat + 0.01)
        assertEquals(w, h, 1f)
    }

    @Test
    fun `un solo punto queda centrado`() {
        val p = RouteProjection(listOf(-12.0), listOf(-77.0), 200f, 100f)
        assertEquals(100f, p.x(-77.0), 1f)
        assertEquals(50f, p.y(-12.0), 1f)
    }
}
