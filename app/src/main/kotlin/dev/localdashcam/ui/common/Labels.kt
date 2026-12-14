package dev.localdashcam.ui.common

import dev.localdashcam.data.LockReason
import java.util.Locale

object Labels {
    fun lockReason(reason: LockReason?): String = when (reason) {
        LockReason.IMPACT -> "Golpe"
        LockReason.HARD_BRAKE -> "Frenada brusca"
        LockReason.MANUAL -> "Manual"
        LockReason.COLLISION_WARNING -> "Aviso de colisión"
        null -> "Protegido"
    }

    fun eventType(type: String): String = when (type) {
        "IMPACT" -> "Golpe"
        "HARD_BRAKE" -> "Frenada brusca"
        "MANUAL_LOCK" -> "Protección manual"
        "FORWARD_COLLISION" -> "Aviso de colisión frontal"
        "LANE_DEPARTURE" -> "Salida de carril"
        "GREEN_LIGHT" -> "Semáforo en verde"
        "LEAD_DEPARTED" -> "El auto de adelante avanzó"
        "OVERSPEED" -> "Exceso de velocidad"
        "PLATE_SCAN" -> "Lectura de patentes"
        "CLIP_SCAN" -> "Patentes del clip completo"
        "THERMAL" -> "Temperatura"
        "THERMAL_STOP" -> "Detenida por temperatura"
        else -> type
    }

    /** Valor medido del evento, listo para agregar a la línea (" · 2.8 g", " · TTC 1.6 s"). */
    fun eventValue(type: String, value: Double?): String {
        if (value == null) return ""
        return when (type) {
            "IMPACT", "HARD_BRAKE" -> String.format(Locale.getDefault(), " · %.1f g", value)
            "FORWARD_COLLISION" -> String.format(Locale.getDefault(), " · TTC %.1f s", value)
            "OVERSPEED" -> String.format(Locale.getDefault(), " · límite %.0f km/h", value)
            else -> ""
        }
    }
}
