package dev.localdashcam.recording

import android.view.Surface
import androidx.camera.core.Preview
import dev.localdashcam.ai.AiState
import dev.localdashcam.core.thermal.ThermalStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BannerKind { INFO, LOCK, WARNING }

data class Banner(val text: String, val kind: BannerKind, val atMillis: Long = System.currentTimeMillis())

/** Estado visible de la grabación (lo publica el servicio, lo lee la interfaz). */
data class RecorderState(
    val recording: Boolean = false,
    val segmentStartedAt: Long? = null,
    val profileLabel: String = "",
    val codecLabel: String = "",
    val audio: Boolean = false,
    val speedKmh: Float? = null,
    val gpsFix: Boolean = false,
    val thermalStatus: ThermalStatus = ThermalStatus.NONE,
    /** Protección térmica: atenuar la pantalla aunque el ajuste diga "Encendida". */
    val thermalForceDim: Boolean = false,
    val batteryTempC: Float? = null,
    val usedBytes: Long = 0,
    val quotaBytes: Long = 0,
    val lockedBytes: Long = 0,
    val banner: Banner? = null,
)

/**
 * Punto de encuentro entre la actividad y el servicio, dentro del mismo proceso.
 * Más simple que un bound service: el servicio publica estado y la actividad
 * le presta la superficie de vista previa mientras está visible.
 */
class RecorderHub {
    private val _state = MutableStateFlow(RecorderState())
    val state: StateFlow<RecorderState> = _state.asStateFlow()

    /** Superficie de la vista previa (null cuando la actividad no está visible). */
    val previewSurfaceProvider = MutableStateFlow<Preview.SurfaceProvider?>(null)

    /** Rotación de la pantalla al iniciar la grabación; define la orientación del video. */
    val targetRotation = MutableStateFlow(Surface.ROTATION_90)

    /** Estado de la IA (detecciones, FPS, backend); lo publica el hilo de la IA. */
    val ai = MutableStateFlow(AiState())

    fun update(transform: (RecorderState) -> RecorderState) = _state.update(transform)

    fun banner(text: String, kind: BannerKind) = update { it.copy(banner = Banner(text, kind)) }
}
