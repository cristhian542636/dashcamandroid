package dev.localdashcam.ai

import dev.localdashcam.core.detection.Box
import dev.localdashcam.core.detection.CollisionConfig
import dev.localdashcam.core.detection.DetectionClass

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
    val lastAlertAtMs: Long? = null,
)
