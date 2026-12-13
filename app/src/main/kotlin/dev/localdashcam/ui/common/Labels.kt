package dev.localdashcam.ui.common

import dev.localdashcam.data.LockReason

object Labels {
    fun lockReason(reason: LockReason?): String = when (reason) {
        LockReason.IMPACT -> "Golpe"
        LockReason.HARD_BRAKE -> "Frenada brusca"
        LockReason.MANUAL -> "Manual"
        null -> "Protegido"
    }

    fun eventType(type: String): String = when (type) {
        "IMPACT" -> "Golpe"
        "HARD_BRAKE" -> "Frenada brusca"
        "MANUAL_LOCK" -> "Protección manual"
        "THERMAL" -> "Temperatura"
        "THERMAL_STOP" -> "Detenida por temperatura"
        else -> type
    }
}
