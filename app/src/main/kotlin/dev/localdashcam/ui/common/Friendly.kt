package dev.localdashcam.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PinDrop
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.Badge
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dev.localdashcam.core.thermal.ThermalStatus
import dev.localdashcam.ui.theme.Accent
import dev.localdashcam.ui.theme.LockAmber
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.OkGreen
import dev.localdashcam.ui.theme.RecordRed
import dev.localdashcam.ui.theme.WarnYellow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Textos en palabras simples, sin jerga técnica. */
object Friendly {
    private val es = Locale.forLanguageTag("es-PE")

    /** "Hoy", "Ayer" o "lunes 12 de diciembre". */
    fun day(ms: Long, now: Long = System.currentTimeMillis()): String {
        val d = startOfDay(ms)
        val today = startOfDay(now)
        return when ((today - d) / DAY_MS) {
            0L -> "Hoy"
            1L -> "Ayer"
            else -> SimpleDateFormat("EEEE d 'de' MMMM", es).format(Date(ms)).replaceFirstChar { it.uppercase() }
        }
    }

    /** "14:05". */
    fun clock(ms: Long): String = SimpleDateFormat("HH:mm", es).format(Date(ms))

    /** "45 s", "3 min", "1 h 20 min". */
    fun duration(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return when {
            s < 60 -> "$s s"
            s < 3600 -> "${s / 60} min"
            else -> "${s / 3600} h${if ((s % 3600) / 60 > 0) " ${(s % 3600) / 60} min" else ""}"
        }
    }

    fun km(meters: Double): String =
        if (meters < 1000) "${meters.toInt()} m" else String.format(es, "%.1f km", meters / 1000)

    /** Temperatura del celular en palabras y color. */
    fun heat(status: ThermalStatus): Pair<String, Color> = when (status) {
        ThermalStatus.NONE, ThermalStatus.LIGHT -> "Temperatura normal" to OkGreen
        ThermalStatus.MODERATE -> "Algo caliente" to WarnYellow
        ThermalStatus.SEVERE -> "Caliente: baja la calidad" to LockAmber
        else -> "Muy caliente: en pausa" to RecordRed
    }

    /**
     * Cuántas horas de video caben en el espacio elegido, para mostrar "guarda las últimas ~5 h".
     * Usa lo que realmente ocupan los clips grabados; si todavía no hay, una estimación.
     */
    fun hoursKept(quotaBytes: Long, bytesPerHour: Long): String {
        if (quotaBytes <= 0 || bytesPerHour <= 0) return "—"
        val h = quotaBytes.toDouble() / bytesPerHour
        return if (h < 1) "${(h * 60).toInt()} min" else "${h.toInt()} h"
    }

    private fun startOfDay(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private const val DAY_MS = 24 * 3600 * 1000L
}

/** Ícono y color de cada tipo de evento (siempre junto a su nombre). */
object EventLook {
    fun icon(type: String): ImageVector = when (type) {
        "IMPACT" -> Icons.Filled.CarCrash
        "HARD_BRAKE" -> Icons.AutoMirrored.Filled.TrendingDown
        "FORWARD_COLLISION" -> Icons.Filled.Warning
        "MANUAL_LOCK" -> Icons.Filled.Lock
        "OVERSPEED" -> Icons.Filled.Speed
        "LANE_DEPARTURE" -> Icons.Filled.SwapHoriz
        "GREEN_LIGHT" -> Icons.Filled.Traffic
        "LEAD_DEPARTED" -> Icons.Filled.DirectionsCar
        "PLATE_SCAN", "CLIP_SCAN" -> Icons.Filled.Badge
        "THERMAL", "THERMAL_STOP" -> Icons.Filled.Thermostat
        else -> Icons.Filled.PinDrop
    }

    fun color(type: String): Color = when (type) {
        "IMPACT" -> RecordRed
        "HARD_BRAKE" -> Color(0xFFFF9E40)
        "FORWARD_COLLISION" -> Color(0xFFFF5C8D)
        "MANUAL_LOCK" -> Accent
        "OVERSPEED" -> WarnYellow
        "LANE_DEPARTURE" -> Color(0xFFB388FF)
        "GREEN_LIGHT", "LEAD_DEPARTED" -> OkGreen
        "PLATE_SCAN", "CLIP_SCAN" -> Color(0xFFE0E0E0)
        "THERMAL", "THERMAL_STOP" -> LockAmber
        else -> Muted
    }

    /** Eventos que importan para revisar después (los "graves"). */
    val IMPORTANT = setOf("IMPACT", "HARD_BRAKE", "FORWARD_COLLISION", "MANUAL_LOCK")
}
