package dev.localdashcam.core.trips

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Un punto de GPS tal como llega (1 por segundo). */
data class GeoFix(
    val timestampMs: Long,
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Float?,
    val accuracyM: Float?,
)

/** Totales de un viaje. */
data class TripStats(
    val distanceM: Double = 0.0,
    val maxSpeedKmh: Float = 0f,
    /** Tiempo en movimiento (> 3 km/h), para la velocidad promedio. */
    val movingMs: Long = 0,
) {
    val averageMovingKmh: Double get() = if (movingMs <= 0) 0.0 else distanceM / (movingMs / 1000.0) * 3.6
}

object Geo {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

/**
 * Suma distancia y velocidades de un viaje a partir de los puntos GPS, ignorando el ruido:
 * puntos imprecisos, saltos imposibles y el "baile" del GPS estando detenido.
 * Además decide qué puntos se guardan en la ruta resumida (uno cada ~5 s o cada 50 m),
 * que sobrevive aunque el bucle borre los clips.
 */
class TripAccumulator(
    initial: TripStats = TripStats(),
    private val keepEveryMs: Long = 5_000,
    private val keepEveryM: Double = 50.0,
) {
    var stats: TripStats = initial
        private set

    private var last: GeoFix? = null
    private var lastKept: GeoFix? = null

    /** @return true si este punto debe guardarse en la ruta resumida. */
    fun add(fix: GeoFix): Boolean {
        if ((fix.accuracyM ?: 0f) > MAX_ACCURACY_M) return false
        val prev = last
        last = fix
        val speed = fix.speedKmh ?: 0f
        if (prev != null) {
            val dt = fix.timestampMs - prev.timestampMs
            if (dt in 1..MAX_GAP_MS) {
                val d = Geo.distanceM(prev.latitude, prev.longitude, fix.latitude, fix.longitude)
                val implied = d / (dt / 1000.0) * 3.6
                val moving = speed >= MOVING_KMH || (fix.speedKmh == null && d > max(20.0, (fix.accuracyM ?: 10f) * 2.0))
                if (implied <= MAX_PLAUSIBLE_KMH && moving) {
                    stats = stats.copy(distanceM = stats.distanceM + d, movingMs = stats.movingMs + dt)
                }
            }
        }
        if (speed > stats.maxSpeedKmh && speed <= MAX_PLAUSIBLE_KMH) stats = stats.copy(maxSpeedKmh = speed)

        val k = lastKept
        val keep = k == null || fix.timestampMs - k.timestampMs >= keepEveryMs ||
            Geo.distanceM(k.latitude, k.longitude, fix.latitude, fix.longitude) >= keepEveryM
        if (keep) lastKept = fix
        return keep
    }

    companion object {
        const val MAX_ACCURACY_M = 40f
        const val MOVING_KMH = 3f
        const val MAX_PLAUSIBLE_KMH = 250.0
        const val MAX_GAP_MS = 10_000L
        /** Si se vuelve a grabar antes de esto, se continúa el mismo viaje. */
        const val RESUME_WINDOW_MS = 5 * 60 * 1000L
    }
}
