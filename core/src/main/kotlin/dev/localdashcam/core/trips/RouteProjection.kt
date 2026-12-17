package dev.localdashcam.core.trips

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Proyecta latitud/longitud a un rectángulo de dibujo (pantalla o PDF), sin mapa de fondo.
 * Equirectangular con corrección por coseno de la latitud: a escala de ciudad la deformación
 * es despreciable. Mantiene la proporción y centra el recorrido.
 */
class RouteProjection(
    latitudes: List<Double>,
    longitudes: List<Double>,
    private val width: Float,
    private val height: Float,
    private val padding: Float = 16f,
) {
    private val minLat: Double
    private val minLon: Double
    private val kx: Double
    private val scale: Double
    private val offsetX: Double
    private val offsetY: Double

    init {
        require(latitudes.isNotEmpty() && latitudes.size == longitudes.size)
        minLat = latitudes.min()
        val maxLat = latitudes.max()
        minLon = longitudes.min()
        val maxLon = longitudes.max()
        kx = cos(Math.toRadians((minLat + maxLat) / 2))
        // Un mínimo de ~100 m para que un viaje casi quieto no se vea gigante.
        val spanX = max((maxLon - minLon) * kx, MIN_SPAN_DEG)
        val spanY = max(maxLat - minLat, MIN_SPAN_DEG)
        val w = (width - 2 * padding).coerceAtLeast(1f)
        val h = (height - 2 * padding).coerceAtLeast(1f)
        scale = min(w / spanX, h / spanY)
        offsetX = padding + (w - ((maxLon - minLon) * kx) * scale) / 2
        offsetY = padding + (h - (maxLat - minLat) * scale) / 2
    }

    fun x(longitude: Double): Float = (offsetX + (longitude - minLon) * kx * scale).toFloat()

    /** El norte queda arriba. */
    fun y(latitude: Double): Float = (height - offsetY - (latitude - minLat) * scale).toFloat()

    /** Inversa de [x]: longitud que cae en esa coordenada (para saber qué calles se ven). */
    fun longitude(x: Float): Double = minLon + (x - offsetX) / (kx * scale)

    /** Inversa de [y]. */
    fun latitude(y: Float): Double = minLat + (height - offsetY - y) / scale

    /** Metros que mide una unidad de dibujo (sin zoom). */
    val metersPerUnit: Double get() = METERS_PER_DEG_LAT / scale

    companion object {
        private const val MIN_SPAN_DEG = 0.001
        private const val METERS_PER_DEG_LAT = 111_320.0
    }
}
