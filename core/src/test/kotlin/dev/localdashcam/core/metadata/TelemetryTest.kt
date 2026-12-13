package dev.localdashcam.core.metadata

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.ZoneOffset

class TelemetryTest {
    private val utc = ZoneOffset.UTC
    private val t0 = 1_765_600_000_000L // 2025-12-13 04:26:40 UTC

    @Test
    fun `formatea la linea de superposicion`() {
        assertEquals("2025-12-13 04:26:40  46 km/h", TelemetryFormat.overlayLine(t0, 45.6f, utc))
        assertEquals("2025-12-13 04:26:40  -- km/h", TelemetryFormat.overlayLine(t0, null, utc))
    }

    @Test
    fun `formatea tiempos SRT`() {
        assertEquals("00:00:00,000", TelemetryFormat.srtTime(0))
        assertEquals("00:01:01,250", TelemetryFormat.srtTime(61_250))
        assertEquals("01:00:00,000", TelemetryFormat.srtTime(3_600_000))
    }

    @Test
    fun `genera SRT con un subtitulo por punto y extiende el ultimo hasta el fin`() {
        val points = listOf(
            TelemetryPoint(t0 + 2_000, -12.04641, -77.04281, 30f),
            TelemetryPoint(t0 + 1_000, -12.04640, -77.04280, 28f),
            TelemetryPoint(t0 + 90_000, 0.0, 0.0, 1f), // fuera del clip
        )
        val srt = SrtWriter.build(t0, t0 + 60_000, points, utc)
        val expected = """
            1
            00:00:01,000 --> 00:00:02,000
            2025-12-13 04:26:41 | 28 km/h | -12.04640, -77.04280

            2
            00:00:02,000 --> 00:01:00,000
            2025-12-13 04:26:42 | 30 km/h | -12.04641, -77.04281


        """.trimIndent()
        assertEquals(expected, srt)
    }

    @Test
    fun `SRT sin puntos queda vacio`() {
        assertTrue(SrtWriter.build(t0, t0 + 60_000, emptyList(), utc).isEmpty())
    }

    @Test
    fun `omite coordenadas desconocidas`() {
        val srt = SrtWriter.build(t0, t0 + 5_000, listOf(TelemetryPoint(t0, null, null, null)), utc)
        assertTrue(srt.contains("2025-12-13 04:26:40 | -- km/h\n"))
    }
}
