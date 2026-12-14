package dev.localdashcam.core.lane

import kotlin.math.abs

data class LaneDepartureConfig(
    val minSpeedKmh: Double = 60.0,
    /** |offset| a partir del cual la rueda está sobre la línea (auto de ~1,8 m en carril de ~3,5 m). */
    val offsetThreshold: Float = 0.28f,
    /** Cuadros seguidos sobre el umbral y yendo hacia la línea. */
    val consecutiveFrames: Int = 4,
    val cooldownMs: Long = 10_000,
)

enum class LaneSide { LEFT, RIGHT }

/**
 * Avisa cuando el auto se va saliendo del carril de forma sostenida a velocidad de ruta.
 * No sabe si pusiste el intermitente: un cambio de carril intencional también puede sonar,
 * por eso exige velocidad alta, varios cuadros y un tiempo mínimo entre avisos.
 */
class LaneDepartureMonitor(var config: LaneDepartureConfig = LaneDepartureConfig()) {
    private var count = 0
    private var lastOffset: Float? = null
    private var lastAlertMs = Long.MIN_VALUE / 2

    fun update(estimate: LaneEstimate, egoSpeedKmh: Double?, timestampMs: Long): LaneSide? {
        val c = config
        val offset = estimate.offset
        if (egoSpeedKmh == null || egoSpeedKmh < c.minSpeedKmh || offset == null) {
            count = 0
            lastOffset = offset
            return null
        }
        val prev = lastOffset
        lastOffset = offset
        // Un salto grande es un cambio de carril ya hecho (la línea de referencia cambió).
        val jumped = prev != null && abs(offset - prev) > 0.3f
        val drifting = prev != null && !jumped && abs(offset) >= abs(prev) - 0.005f
        count = if (abs(offset) >= c.offsetThreshold && drifting) count + 1 else 0
        if (count >= c.consecutiveFrames && timestampMs - lastAlertMs >= c.cooldownMs) {
            lastAlertMs = timestampMs
            count = 0
            return if (offset < 0) LaneSide.LEFT else LaneSide.RIGHT
        }
        return null
    }
}
