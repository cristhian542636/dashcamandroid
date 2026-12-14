package dev.localdashcam.core.events

import dev.localdashcam.core.detection.Box
import dev.localdashcam.core.detection.DetectionClass
import dev.localdashcam.core.detection.LightColor

/** Un semáforo visto en el cuadro, con su color. */
data class LightObservation(val trackId: Int, val box: Box, val color: LightColor)

/** Un vehículo seguido que está en tu carril. */
data class LeadObservation(val trackId: Int, val cls: DetectionClass, val box: Box, val distanceM: Double?)

enum class StopAndGoAlert { GREEN_LIGHT, LEAD_DEPARTED }

data class StopAndGoConfig(
    val greenLightEnabled: Boolean = true,
    val leadDepartureEnabled: Boolean = true,
    /** Por debajo de esto cuenta como detenido (el GPS rara vez marca 0 exacto). */
    val stoppedBelowKmh: Double = 3.0,
    /** Hay que llevar este tiempo detenido para que valga (no en un "pare y siga"). */
    val minStoppedMs: Long = 3_000,
    /** Tras ponerse verde o arrancar el de adelante, se espera esto antes de avisar. */
    val graceMs: Long = 2_000,
    /** Cuadros seguidos para aceptar un color. */
    val colorFrames: Int = 3,
    /** El de adelante "arrancó" si su caja se achica a esta fracción del ancho detenido. */
    val leadShrink: Float = 0.8f,
    /** Solo el auto inmediatamente adelante. */
    val leadMaxDistanceM: Double = 15.0,
)

/**
 * Avisos para cuando estás detenido: "el semáforo cambió a verde" (si viste rojo antes) y
 * "el auto de adelante ya arrancó". Suenan una sola vez por detención y solo si sigues
 * detenido un momento después. Sin GPS no avisa: no puede saber si estás detenido.
 */
class StopAndGoMonitor(var config: StopAndGoConfig = StopAndGoConfig()) {
    private var stoppedSince: Long? = null
    private var alertedThisStop = false

    // Semáforo
    private var sawRed = false
    private var lastColor = LightColor.UNKNOWN
    private var colorCount = 0
    private var greenSince: Long? = null

    // Auto de adelante
    private var leadId: Int? = null
    private var leadRefWidth: Float? = null
    private var leadGoneSince: Long? = null

    fun update(
        egoSpeedKmh: Double?,
        light: LightObservation?,
        lead: LeadObservation?,
        timestampMs: Long,
    ): StopAndGoAlert? {
        val c = config
        if (egoSpeedKmh == null || egoSpeedKmh >= c.stoppedBelowKmh) {
            reset()
            return null
        }
        val since = stoppedSince ?: timestampMs.also { stoppedSince = it }
        val stoppedLongEnough = timestampMs - since >= c.minStoppedMs
        if (alertedThisStop) return null

        // ---- semáforo
        val color = light?.color ?: LightColor.UNKNOWN
        if (color != LightColor.UNKNOWN) {
            colorCount = if (color == lastColor) colorCount + 1 else 1
            lastColor = color
            if (color == LightColor.RED && colorCount >= c.colorFrames) sawRed = true
            if (color == LightColor.GREEN && colorCount >= c.colorFrames && sawRed && greenSince == null) {
                greenSince = timestampMs
            }
        }
        val g = greenSince
        if (c.greenLightEnabled && g != null && stoppedLongEnough && timestampMs - g >= c.graceMs) {
            alertedThisStop = true
            return StopAndGoAlert.GREEN_LIGHT
        }

        // ---- auto de adelante
        if (c.leadDepartureEnabled) {
            val near = lead?.takeIf { (it.distanceM ?: Double.MAX_VALUE) <= c.leadMaxDistanceM || leadId == it.trackId }
            if (near != null) {
                if (leadId != near.trackId) {
                    leadId = near.trackId
                    leadRefWidth = null
                    leadGoneSince = null
                }
                // El ancho de referencia se toma ya detenidos un rato (auto quieto adelante).
                if (stoppedLongEnough && leadRefWidth == null) leadRefWidth = near.box.width
                val ref = leadRefWidth
                if (ref != null && near.box.width <= ref * c.leadShrink) {
                    leadGoneSince = leadGoneSince ?: timestampMs
                }
            }
            val gone = leadGoneSince
            if (gone != null && timestampMs - gone >= c.graceMs) {
                alertedThisStop = true
                return StopAndGoAlert.LEAD_DEPARTED
            }
        }
        return null
    }

    private fun reset() {
        stoppedSince = null
        alertedThisStop = false
        sawRed = false
        lastColor = LightColor.UNKNOWN
        colorCount = 0
        greenSince = null
        leadId = null
        leadRefWidth = null
        leadGoneSince = null
    }
}
