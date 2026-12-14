package dev.localdashcam.ai

import dev.localdashcam.core.detection.Box
import dev.localdashcam.core.detection.CollisionConfig
import dev.localdashcam.core.detection.DetectionClass
import dev.localdashcam.core.detection.LightColor
import dev.localdashcam.core.events.StopAndGoAlert
import dev.localdashcam.core.events.StopAndGoConfig
import dev.localdashcam.core.lane.LaneDepartureConfig
import dev.localdashcam.core.lane.LaneEstimate
import dev.localdashcam.core.lane.LaneSide
import dev.localdashcam.core.speedlimit.SpeedLimitConfig

/** Un objeto seguido en el último cuadro analizado (para el modo de depuración). */
data class AiObject(
    val trackId: Int,
    val cls: DetectionClass,
    val score: Float,
    /** Normalizada 0..1 sobre el cuadro derecho (misma orientación que la vista previa). */
    val box: Box,
    val inPath: Boolean,
    val distanceM: Double?,
    val ttcS: Double?,
    val danger: Boolean,
    /** Solo semáforos: color encendido. */
    val lightColor: LightColor? = null,
)

/** Configuración de los avisos de la Fase 3 que dependen de la IA. */
data class DrivingAlertsConfig(
    val laneEnabled: Boolean = true,
    val lane: LaneDepartureConfig = LaneDepartureConfig(),
    val stopAndGo: StopAndGoConfig = StopAndGoConfig(),
    val speedLimitEnabled: Boolean = true,
    val speedLimit: SpeedLimitConfig = SpeedLimitConfig(),
)

/** Un anillo rojo encontrado en el último cuadro con búsqueda de señales (modo depuración). */
data class AiSign(
    /** Normalizada 0..1 sobre el cuadro derecho. */
    val box: Box,
    val kmh: Int?,
    val probability: Float,
)

/** Avisos de la Fase 3 (además del de colisión). */
sealed interface DrivingAlert {
    data class Lane(val side: LaneSide) : DrivingAlert
    data class Go(val kind: StopAndGoAlert) : DrivingAlert
    data class Overspeed(val limitKmh: Int, val speedKmh: Double) : DrivingAlert
}

enum class AiPhase { OFF, LOADING, RUNNING, PAUSED_THERMAL, UNAVAILABLE }

/** Estado de la IA que la interfaz muestra (vista de depuración y pantalla de rendimiento). */
data class AiState(
    val phase: AiPhase = AiPhase.OFF,
    val message: String? = null,
    val backend: String? = null,
    /** Cuadros analizados por segundo (lo que realmente se procesa, tras saltar cuadros). */
    val fps: Float = 0f,
    val maxFps: Float = 0f,
    /** Tiempos medios por cuadro, en ms. */
    val preprocessMs: Float = 0f,
    val inferenceMs: Float = 0f,
    val totalMs: Float = 0f,
    val framesAnalyzed: Long = 0,
    val alerts: Int = 0,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val objects: List<AiObject> = emptyList(),
    val lane: CollisionConfig = CollisionConfig(),
    /** Líneas de carril detectadas en el último cuadro (modo depuración). */
    val laneEstimate: LaneEstimate? = null,
    val lastAlertAtMs: Long? = null,
    /** Límite vigente según la última señal leída (null = desconocido). */
    val speedLimitKmh: Int? = null,
    val signs: List<AiSign> = emptyList(),
    /** Tiempo medio de la búsqueda de señales, en ms. */
    val signMs: Float = 0f,
)
