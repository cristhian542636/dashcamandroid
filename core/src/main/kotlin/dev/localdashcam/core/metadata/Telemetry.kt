package dev.localdashcam.core.metadata

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Un punto de GPS asociado a un instante. */
data class TelemetryPoint(
    val timestampMs: Long,
    val latitude: Double?,
    val longitude: Double?,
    val speedKmh: Float?,
)

/** Textos de la superposición en el video y de los subtítulos .srt. */
object TelemetryFormat {
    private val dateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    fun dateTime(timestampMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        dateTime.format(Instant.ofEpochMilli(timestampMs).atZone(zone))

    fun speed(speedKmh: Float?): String = speedKmh?.let { "${it.roundToInt()} km/h" } ?: "-- km/h"

    fun coordinates(lat: Double?, lon: Double?): String? =
        if (lat == null || lon == null) null else String.format(Locale.ROOT, "%.5f, %.5f", lat, lon)

    /**
     * Línea que se dibuja sobre el video: solo fecha y hora, "2026-12-13 20:31:05".
     * La velocidad queda en el GPS guardado (informe PDF y subtítulos), no en la imagen.
     */
    fun overlayLine(timestampMs: Long, zone: ZoneId = ZoneId.systemDefault()): String = dateTime(timestampMs, zone)

    /** hh:mm:ss,mmm para SRT. */
    fun srtTime(offsetMs: Long): String {
        val ms = offsetMs.coerceAtLeast(0)
        return String.format(
            Locale.ROOT, "%02d:%02d:%02d,%03d",
            ms / 3_600_000, ms / 60_000 % 60, ms / 1_000 % 60, ms % 1_000,
        )
    }
}

/**
 * Genera un archivo .srt (subtítulos) con fecha, hora, velocidad y coordenadas.
 * Muchos reproductores (VLC, MX Player…) lo muestran junto al clip si tiene el mismo nombre.
 */
object SrtWriter {

    /**
     * @param segmentStartMs inicio del clip (hora real).
     * @param segmentEndMs fin del clip; el último subtítulo se extiende hasta aquí.
     * @param points puntos ordenados o no; se ignoran los que caen fuera del clip.
     */
    fun build(
        segmentStartMs: Long,
        segmentEndMs: Long,
        points: List<TelemetryPoint>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val inRange = points
            .filter { it.timestampMs in segmentStartMs..segmentEndMs }
            .sortedBy { it.timestampMs }
        val sb = StringBuilder()
        inRange.forEachIndexed { i, p ->
            val from = p.timestampMs - segmentStartMs
            val to = (inRange.getOrNull(i + 1)?.timestampMs ?: segmentEndMs) - segmentStartMs
            if (to <= from) return@forEachIndexed
            sb.append(i + 1).append('\n')
            sb.append(TelemetryFormat.srtTime(from)).append(" --> ").append(TelemetryFormat.srtTime(to)).append('\n')
            sb.append(TelemetryFormat.dateTime(p.timestampMs, zone)).append(" | ").append(TelemetryFormat.speed(p.speedKmh))
            TelemetryFormat.coordinates(p.latitude, p.longitude)?.let { sb.append(" | ").append(it) }
            sb.append("\n\n")
        }
        return sb.toString()
    }
}
