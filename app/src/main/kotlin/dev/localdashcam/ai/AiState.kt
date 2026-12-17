package dev.localdashcam.ai

import dev.localdashcam.core.detection.Box
import dev.localdashcam.core.detection.CollisionConfig
import dev.localdashcam.core.detection.DetectionClass
import dev.localdashcam.core.lane.LaneDepartureConfig
import dev.localdashcam.core.lane.LaneEstimate
import dev.localdashcam.core.lane.LaneSide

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
)

/**
 * Qué analiza la IA. El carril usa un método liviano (sin red neuronal); el aviso de choque
 * frontal necesita el detector YOLO, que es lo que más calienta: solo se carga si está activo.
 */
data class DrivingAlertsConfig(
    val laneEnabled: Boolean = true,
    val lane: LaneDepartureConfig = LaneDepartureConfig(),
    val collisionEnabled: Boolean = false,
)

/** Avisos además del de colisión. */
sealed interface DrivingAlert {
    data class Lane(val side: LaneSide) : DrivingAlert
}

/**
 * STANDBY: grabando, pero sin analizar porque vas despacio (el carril solo avisa en vías
 * rápidas): no gasta batería ni calienta.
 */
enum class AiPhase { OFF, LOADING, RUNNING, STANDBY, PAUSED_THERMAL, UNAVAILABLE }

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
    /** El detector YOLO está cargado (solo con el aviso de choque frontal). */
    val detectorLoaded: Boolean = false,
)
