package dev.localdashcam.ai

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import dev.localdashcam.core.detection.CollisionAlert
import dev.localdashcam.core.detection.CollisionConfig
import dev.localdashcam.core.detection.ForwardCollisionEstimator
import dev.localdashcam.core.detection.FramePreprocessor
import dev.localdashcam.core.detection.TrackAssessment
import dev.localdashcam.core.detection.Tracker
import dev.localdashcam.core.detection.PlanarFrame
import dev.localdashcam.core.lane.LaneDepartureMonitor
import dev.localdashcam.core.lane.LaneDetector
import dev.localdashcam.core.detection.YoloDecoder
import dev.localdashcam.data.AiBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Analizador de cuadros de CameraX. Siempre: preproceso → carril (método liviano, sin red
 * neuronal), y solo si vas a velocidad de carril. Con el aviso de choque frontal activado
 * (Opciones avanzadas, en prueba) además: YOLO11n → seguimiento → riesgo de colisión.
 * Corre en un hilo propio; CameraX entrega solo el cuadro más reciente (KEEP_ONLY_LATEST) y
 * además se limita a [maxFps], así que si la IA va lenta se saltan cuadros y la grabación no
 * se entera.
 */
class DetectionRunner(
    private val context: Context,
    private val state: MutableStateFlow<AiState>,
    private val egoSpeedKmh: () -> Double?,
    private val onAlert: (CollisionAlert, TrackAssessment?) -> Unit,
    private val onDrivingAlert: (DrivingAlert) -> Unit = {},
) : ImageAnalysis.Analyzer, AutoCloseable {

    val executor: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "dashcam-ai") }

    // Lo cambia el servicio desde el hilo principal.
    @Volatile var enabled = false
    @Volatile var thermalPaused = false
    @Volatile var maxFps = DEFAULT_MAX_FPS
    @Volatile var backendPreference = AiBackend.AUTO
    @Volatile var collisionConfig = CollisionConfig()
    @Volatile var drivingConfig = DrivingAlertsConfig()

    // Solo se tocan desde el hilo de la IA.
    private var detector: ObjectDetector? = null
    private var detectorPreference: AiBackend? = null
    private var unavailable = false
    private val preprocessor = FramePreprocessor(ObjectDetector.INPUT_WIDTH, ObjectDetector.INPUT_HEIGHT)
    private val decoder = YoloDecoder(numAnchors = ObjectDetector.NUM_ANCHORS)
    private val tracker = Tracker()
    private val estimator = ForwardCollisionEstimator()
    private val laneDetector = LaneDetector()
    private val laneMonitor = LaneDepartureMonitor()
    private var lastRunMs = 0L
    private var lastFrameTs = 0L
    private var windowStartMs = 0L
    private var windowFrames = 0
    private var sumPre = 0.0
    private var sumInf = 0.0
    private var sumTotal = 0.0
    private var framesAnalyzed = 0L
    private var alerts = 0

    override fun analyze(image: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        if (!enabled || thermalPaused) {
            image.close()
            idle(if (!enabled) AiPhase.OFF else AiPhase.PAUSED_THERMAL)
            return
        }
        val driving = drivingConfig
        val collision = driving.collisionEnabled
        if (!collision) releaseDetector()
        val speed = egoSpeedKmh()
        // Solo carril: no hace falta mirar la calle yendo despacio (ni sin GPS).
        if (!collision && (!driving.laneEnabled || speed == null || speed < driving.lane.minSpeedKmh - LANE_ARM_MARGIN_KMH)) {
            image.close()
            idle(AiPhase.STANDBY)
            return
        }
        // Limitador: no más de maxFps cuadros por segundo (el carril necesita menos).
        val fpsCap = if (collision) maxFps else minOf(maxFps, LANE_MAX_FPS)
        if (now - lastRunMs < 1000f / fpsCap) {
            image.close()
            return
        }
        lastRunMs = now

        val model = if (collision) {
            ensureDetector() ?: run {
                image.close()
                return
            }
        } else null

        val t0 = System.nanoTime()
        val timestampMs = image.imageInfo.timestamp.takeIf { it > 0 }?.div(1_000_000) ?: now
        val letterbox = try {
            val plane = image.planes[0]
            preprocessor.process(
                plane.buffer, image.width, image.height, plane.rowStride,
                image.imageInfo.rotationDegrees, plane.pixelStride,
            )
        } finally {
            image.close() // liberar el búfer cuanto antes
        }
        val t1 = System.nanoTime()

        val raw = try {
            model?.run(preprocessor.output)
        } catch (t: Throwable) {
            Log.e(TAG, "Fallo en la inferencia", t)
            dropDetector("Error de la IA: ${t.message}")
            return
        }
        val t2 = System.nanoTime()

        // Si hubo una pausa larga, las trayectorias viejas no sirven para medir acercamiento.
        if (timestampMs - lastFrameTs > STALE_GAP_MS) tracker.clear()
        lastFrameTs = timestampMs

        val config = collisionConfig
        val tracks = if (raw != null) tracker.update(decoder.decode(raw, letterbox), timestampMs) else emptyList()
        estimator.config = config
        val result = if (raw != null) estimator.evaluate(tracks, speed, timestampMs) else null

        // Carril sobre la misma imagen ya reducida.
        val frame = PlanarFrame(preprocessor.output, preprocessor.modelWidth, preprocessor.modelHeight, letterbox)
        val lane = if (driving.laneEnabled) laneDetector.detect(frame, config.horizonY.toFloat(), config.laneCenterX.toFloat()) else null
        if (lane != null) {
            laneMonitor.config = driving.lane
            laneMonitor.update(lane, speed, timestampMs)?.let { onDrivingAlert(DrivingAlert.Lane(it)) }
        }
        val t3 = System.nanoTime()

        result?.alert?.let { alert ->
            alerts++
            onAlert(alert, result.assessments.firstOrNull { it.trackId == alert.trackId })
        }

        // Estadísticas promediadas por segundo.
        framesAnalyzed++
        windowFrames++
        sumPre += (t1 - t0) / 1e6
        sumInf += (t2 - t1) / 1e6
        sumTotal += (t3 - t0) / 1e6
        val byTrack = result?.assessments.orEmpty().associateBy { it.trackId }
        val objects = tracks.filter { it.missed == 0 }.map { t ->
            val a = byTrack[t.id]
            AiObject(
                trackId = t.id, cls = t.cls, score = t.score, box = t.box,
                inPath = a?.inPath ?: false, distanceM = a?.distanceM, ttcS = a?.ttcS,
                danger = result?.alert?.trackId == t.id,
            )
        }
        val windowMs = now - windowStartMs
        val publishStats = windowMs >= 1_000
        state.update { s ->
            var n = s.copy(
                phase = AiPhase.RUNNING,
                message = null,
                backend = model?.backend ?: "CPU (carril)",
                maxFps = fpsCap,
                framesAnalyzed = framesAnalyzed,
                alerts = alerts,
                frameWidth = letterbox.srcWidth,
                frameHeight = letterbox.srcHeight,
                objects = objects,
                lane = config,
                laneEstimate = lane,
                detectorLoaded = model != null,
                lastAlertAtMs = if (result?.alert != null) System.currentTimeMillis() else s.lastAlertAtMs,
            )
            if (publishStats) {
                n = n.copy(
                    fps = windowFrames * 1000f / windowMs,
                    preprocessMs = (sumPre / windowFrames).toFloat(),
                    inferenceMs = (sumInf / windowFrames).toFloat(),
                    totalMs = (sumTotal / windowFrames).toFloat(),
                )
            }
            n
        }
        if (publishStats) {
            windowStartMs = now
            windowFrames = 0
            sumPre = 0.0; sumInf = 0.0; sumTotal = 0.0
        }
    }

    /** Sin aviso de choque, el modelo YOLO no se usa: liberarlo (memoria y GPU). */
    private fun releaseDetector() {
        if (detector == null) return
        detector?.close()
        detector = null
        detectorPreference = null
        tracker.clear()
    }

    private fun ensureDetector(): ObjectDetector? {
        val preference = backendPreference
        if (detector != null && detectorPreference == preference) return detector
        if (detectorPreference != preference) {
            detector?.close()
            detector = null
            unavailable = false
        }
        if (unavailable) return null
        detectorPreference = preference
        state.update { it.copy(phase = AiPhase.LOADING, message = "Cargando modelo…") }
        return try {
            ObjectDetector.create(context, preference).also {
                detector = it
                tracker.clear()
                windowStartMs = SystemClock.elapsedRealtime()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "IA no disponible", t)
            unavailable = true
            state.update {
                it.copy(phase = AiPhase.UNAVAILABLE, message = "IA no disponible: ${t.cause?.message ?: t.message}")
            }
            null
        }
    }

    private fun dropDetector(message: String) {
        detector?.close()
        detector = null
        unavailable = true
        state.update { it.copy(phase = AiPhase.UNAVAILABLE, message = message, objects = emptyList()) }
    }

    private fun idle(phase: AiPhase) {
        if (state.value.phase == phase) return
        tracker.clear()
        state.update { it.copy(phase = phase, fps = 0f, objects = emptyList(), laneEstimate = null, detectorLoaded = detector != null) }
    }

    /** Libera el modelo en su hilo y apaga el hilo. */
    override fun close() {
        executor.execute {
            detector?.close()
            detector = null
            state.update { AiState() }
        }
        executor.shutdown()
    }

    companion object {
        private const val TAG = "DetectionRunner"
        const val DEFAULT_MAX_FPS = 12f
        const val THROTTLED_MAX_FPS = 5f
        /** Solo carril: 5 cuadros/s alcanzan (el aviso pide 4 cuadros seguidos sobre la línea). */
        const val LANE_MAX_FPS = 5f
        /** Con calor, el carril baja a esto. */
        const val LANE_THROTTLED_FPS = 2f
        /** Empezar a mirar un poco antes de la velocidad del aviso, para tener líneas ya vistas. */
        private const val LANE_ARM_MARGIN_KMH = 5.0
        private const val STALE_GAP_MS = 1_000L
    }
}
