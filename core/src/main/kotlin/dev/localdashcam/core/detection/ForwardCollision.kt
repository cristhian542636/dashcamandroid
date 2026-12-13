package dev.localdashcam.core.detection

import kotlin.math.abs
import kotlin.math.tan

/**
 * Parámetros del aviso de colisión frontal. Los valores por defecto buscan pocos falsos
 * positivos: se afinan con pruebas reales.
 */
data class CollisionConfig(
    /** Avisar si el tiempo hasta el choque baja de este valor (s). 2,0 s es un valor típico de FCW. */
    val ttcThresholdS: Double = 2.0,
    /** No avisar por debajo de esta velocidad propia (km/h). Si no hay GPS, se permite. */
    val minEgoSpeedKmh: Double = 15.0,
    /** Ignorar objetos estimados más lejos que esto (m). */
    val maxDistanceM: Double = 50.0,
    /** Velocidad de acercamiento mínima (m/s) para descartar ruido. */
    val minClosingSpeedMs: Double = 1.5,
    /** Evaluaciones consecutivas por debajo del umbral antes de avisar. */
    val consecutiveFrames: Int = 3,
    /** Historial mínimo del objeto para estimar su crecimiento (ms). */
    val minHistoryMs: Long = 500,
    /** Silencio tras un aviso (ms). */
    val cooldownMs: Long = 5_000,
    /** Campo de visión horizontal de la cámara (grados). */
    val horizontalFovDeg: Double = 75.0,
    /** Centro del carril propio en el borde inferior (0..1). 0,5 = celular centrado. */
    val laneCenterX: Double = 0.5,
    /** Altura del horizonte (0 = arriba, 1 = abajo). */
    val horizonY: Double = 0.45,
    /** Medio ancho del carril en el borde inferior (fracción del ancho de la imagen). */
    val laneHalfWidthBottom: Double = 0.30,
)

/** Información por objeto para el modo depuración. */
data class TrackAssessment(
    val trackId: Int,
    val cls: DetectionClass,
    val box: Box,
    val inPath: Boolean,
    val distanceM: Double?,
    /** Tiempo hasta el choque (s); null si no se acerca o no hay datos suficientes. */
    val ttcS: Double?,
    val closingSpeedMs: Double?,
)

data class CollisionAlert(val trackId: Int, val cls: DetectionClass, val ttcS: Double, val distanceM: Double, val timestampMs: Long)

data class CollisionResult(val assessments: List<TrackAssessment>, val alert: CollisionAlert?)

/**
 * Aviso de colisión frontal con una sola cámara.
 *
 * - Tiempo hasta el choque (TTC) a partir de cuánto crece la caja: 1/ancho es proporcional
 *   a la distancia, así que una recta ajustada a 1/ancho en el último segundo da la distancia
 *   y la velocidad de acercamiento. Es robusta al ruido de cuadro a cuadro y el TTC no depende
 *   del ancho real supuesto del vehículo.
 * - Distancia aproximada por el ancho típico de cada clase y el campo de visión.
 * - Solo cuenta lo que está en el carril propio (trapecio desde el horizonte hasta abajo).
 */
class ForwardCollisionEstimator(var config: CollisionConfig = CollisionConfig()) {

    private val belowThresholdCount = HashMap<Int, Int>()
    private var lastAlertMs = Long.MIN_VALUE / 2

    fun evaluate(tracks: List<Track>, egoSpeedKmh: Double?, timestampMs: Long): CollisionResult {
        val c = config
        val assessments = tracks.filter { it.cls.isRoadUser && it.missed == 0 }.map { assess(it) }
        belowThresholdCount.keys.retainAll(assessments.map { it.trackId }.toSet())

        val egoOk = egoSpeedKmh == null || egoSpeedKmh >= c.minEgoSpeedKmh
        var alert: CollisionAlert? = null
        for (a in assessments) {
            val dangerous = egoOk && a.inPath &&
                a.ttcS != null && a.ttcS <= c.ttcThresholdS &&
                a.distanceM != null && a.distanceM <= c.maxDistanceM &&
                (a.closingSpeedMs ?: 0.0) >= c.minClosingSpeedMs
            val count = if (dangerous) (belowThresholdCount[a.trackId] ?: 0) + 1 else 0
            belowThresholdCount[a.trackId] = count
            if (count >= c.consecutiveFrames && timestampMs - lastAlertMs >= c.cooldownMs) {
                if (alert == null || a.ttcS!! < alert.ttcS) {
                    alert = CollisionAlert(a.trackId, a.cls, a.ttcS!!, a.distanceM!!, timestampMs)
                }
            }
        }
        if (alert != null) lastAlertMs = timestampMs
        return CollisionResult(assessments, alert)
    }

    fun assess(track: Track): TrackAssessment {
        val distance = distanceM(track.cls, track.box.width)
        val motion = approach(track)
        return TrackAssessment(
            trackId = track.id,
            cls = track.cls,
            box = track.box,
            inPath = isInPath(track.box),
            distanceM = distance,
            ttcS = motion?.first,
            closingSpeedMs = motion?.second,
        )
    }

    /** Distancia por semejanza de triángulos: ancho real / (ancho aparente × 2·tan(FOV/2)). */
    fun distanceM(cls: DetectionClass, boxWidth: Float): Double? {
        if (boxWidth <= 1e-4f) return null
        val halfFov = Math.toRadians(config.horizontalFovDeg / 2)
        return cls.typicalWidthM / (boxWidth * 2 * tan(halfFov))
    }

    /** ¿El punto inferior central de la caja cae dentro del trapecio del carril propio? */
    fun isInPath(box: Box): Boolean {
        val c = config
        val y = box.bottom.toDouble()
        if (y <= c.horizonY) return false
        val t = (y - c.horizonY) / (1.0 - c.horizonY)
        val halfWidth = MIN_HALF_WIDTH + (c.laneHalfWidthBottom - MIN_HALF_WIDTH) * t
        // Se acepta si cualquier parte de la base del objeto entra en el carril.
        val laneLeft = c.laneCenterX - halfWidth
        val laneRight = c.laneCenterX + halfWidth
        return box.right >= laneLeft && box.left <= laneRight &&
            abs(box.centerX - c.laneCenterX) <= halfWidth + box.width / 4
    }

    /**
     * Ajusta una recta a 1/ancho (proporcional a la distancia) en el último segundo.
     * Con velocidad de acercamiento constante la relación es exactamente lineal, así que no
     * hay retraso: TTC = distancia_actual / velocidad_de_acercamiento.
     * @return (TTC en s, velocidad de acercamiento en m/s), o null si no se acerca o faltan datos.
     */
    private fun approach(track: Track): Pair<Double, Double>? {
        val last = track.history.lastOrNull() ?: return null
        val samples = track.history.filter { last.timestampMs - it.timestampMs <= FIT_WINDOW_MS && it.box.width > 0f }
        if (samples.size < 3) return null
        val t0 = samples.first().timestampMs
        if (last.timestampMs - t0 < config.minHistoryMs) return null
        var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
        for (s in samples) {
            val x = (s.timestampMs - t0) / 1000.0
            val y = 1.0 / s.box.width
            sx += x; sy += y; sxx += x * x; sxy += x * y
        }
        val n = samples.size
        val den = n * sxx - sx * sx
        if (abs(den) < 1e-9) return null
        val slope = (n * sxy - sx * sy) / den          // d(1/w)/dt
        if (slope >= 0) return null                      // no se acerca
        val intercept = (sy - slope * sx) / n
        val yNow = intercept + slope * ((last.timestampMs - t0) / 1000.0)
        if (yNow <= 0) return null
        val ttc = yNow / -slope
        val metersPerUnit = track.cls.typicalWidthM / (2 * tan(Math.toRadians(config.horizontalFovDeg / 2)))
        return ttc to (-slope * metersPerUnit)
    }

    private companion object {
        const val MIN_HALF_WIDTH = 0.02
        const val FIT_WINDOW_MS = 1_000L
    }
}
