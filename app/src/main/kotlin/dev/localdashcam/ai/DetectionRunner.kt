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
import dev.localdashcam.core.detection.Track
import dev.localdashcam.core.detection.Tracker
import dev.localdashcam.core.detection.DetectionClass
import dev.localdashcam.core.detection.LightColor
import dev.localdashcam.core.detection.PlanarFrame
import dev.localdashcam.core.detection.TrafficLightColor
import dev.localdashcam.core.events.LeadObservation
import dev.localdashcam.core.events.LightObservation
import dev.localdashcam.core.events.StopAndGoMonitor
import dev.localdashcam.core.lane.LaneDepartureMonitor
import dev.localdashcam.core.lane.LaneDetector
import dev.localdashcam.core.detection.YoloDecoder
import dev.localdashcam.core.detection.Box
import dev.localdashcam.core.speedlimit.RgbImage
import dev.localdashcam.core.speedlimit.RingFinder
import dev.localdashcam.core.speedlimit.SpeedLimitEvent
import dev.localdashcam.core.speedlimit.SpeedLimitTracker
import dev.localdashcam.data.AiBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Analizador de cuadros de CameraX: preproceso → YOLO11n → decodificación → seguimiento →
 * riesgo de colisión. Corre en un hilo propio; CameraX entrega solo el cuadro más reciente
 * (KEEP_ONLY_LATEST) y además se limita a [maxFps], así que si la IA va lenta se saltan
 * cuadros y la grabación no se entera.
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
    private val stopAndGo = StopAndGoMonitor()
    private val speedLimit = SpeedLimitTracker()
    private var signClassifier: SpeedSignClassifier? = null
    private var signUnavailable = false
    private var signs: List<AiSign> = emptyList()
    private val crop = FloatArray(RingFinder.SIZE * RingFinder.SIZE)
    private var lastSignRegion: RgbImage? = null
    private var sumSign = 0.0
    private var signFrames = 0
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
        // Limitador: no más de maxFps cuadros por segundo.
        if (now - lastRunMs < 1000f / maxFps) {
            image.close()
            return
        }
        lastRunMs = now

        val model = ensureDetector()
        if (model == null) {
            image.close()
            return
        }

        val t0 = System.nanoTime()
        val timestampMs = image.imageInfo.timestamp.takeIf { it > 0 }?.div(1_000_000) ?: now
        val driving = drivingConfig
        var signRegion: RgbImage? = null
        val letterbox = try {
            val plane = image.planes[0]
            // Señales: se copia solo la zona donde suelen estar (derecha y arriba), cuadro por medio.
            if (driving.speedLimitEnabled && framesAnalyzed % SIGN_EVERY_N_FRAMES == 0L) {
                signRegion = RgbImage.fromRgba(
                    plane.buffer, image.width, image.height, plane.rowStride, plane.pixelStride,
                    image.imageInfo.rotationDegrees, SIGN_LEFT, SIGN_TOP, SIGN_RIGHT, SIGN_BOTTOM,
                    reuse = lastSignRegion,
                ).also { lastSignRegion = it }
            }
            preprocessor.process(
                plane.buffer, image.width, image.height, plane.rowStride,
                image.imageInfo.rotationDegrees, plane.pixelStride,
            )
        } finally {
            image.close() // liberar el búfer cuanto antes
        }
        val t1 = System.nanoTime()

        val raw = try {
            model.run(preprocessor.output)
        } catch (t: Throwable) {
            Log.e(TAG, "Fallo en la inferencia", t)
            dropDetector("Error de la IA: ${t.message}")
            return
        }
        val t2 = System.nanoTime()

        // Si hubo una pausa larga, las trayectorias viejas no sirven para medir acercamiento.
        if (timestampMs - lastFrameTs > STALE_GAP_MS) tracker.clear()
        lastFrameTs = timestampMs

        val detections = decoder.decode(raw, letterbox)
        val tracks = tracker.update(detections, timestampMs)
        val config = collisionConfig
        estimator.config = config
        val speed = egoSpeedKmh()
        val result = estimator.evaluate(tracks, speed, timestampMs)

        // Fase 3: carril, color de semáforos y avisos estando detenido, sobre la misma imagen.
        val frame = PlanarFrame(preprocessor.output, preprocessor.modelWidth, preprocessor.modelHeight, letterbox)
        val lightColors = HashMap<Int, LightColor>()
        for (t in tracks) {
            if (t.missed == 0 && t.cls == DetectionClass.TRAFFIC_LIGHT) lightColors[t.id] = TrafficLightColor.classify(frame, t.box)
        }
        val lane = if (driving.laneEnabled) laneDetector.detect(frame, config.horizonY.toFloat(), config.laneCenterX.toFloat()) else null
        if (lane != null) {
            laneMonitor.config = driving.lane
            laneMonitor.update(lane, speed, timestampMs)?.let { onDrivingAlert(DrivingAlert.Lane(it)) }
        }
        stopAndGo.config = driving.stopAndGo
        val go = stopAndGo.update(speed, relevantLight(tracks, lightColors, config), leadVehicle(result.assessments), timestampMs)
        go?.let { onDrivingAlert(DrivingAlert.Go(it)) }

        // Señales de velocidad máxima y exceso.
        if (driving.speedLimitEnabled) {
            signRegion?.let { readSigns(it, letterbox.srcWidth, letterbox.srcHeight, timestampMs) }
            speedLimit.config = driving.speedLimit
            when (val e = speedLimit.update(speed, timestampMs)) {
                is SpeedLimitEvent.Overspeed -> onDrivingAlert(DrivingAlert.Overspeed(e.limitKmh, e.speedKmh))
                else -> Unit
            }
        } else if (speedLimit.currentLimit != null || signs.isNotEmpty()) {
            speedLimit.reset()
            signs = emptyList()
        }
        val t3 = System.nanoTime()

        result.alert?.let { alert ->
            alerts++
            onAlert(alert, result.assessments.firstOrNull { it.trackId == alert.trackId })
        }

        // Estadísticas promediadas por segundo.
        framesAnalyzed++
        windowFrames++
        sumPre += (t1 - t0) / 1e6
        sumInf += (t2 - t1) / 1e6
        sumTotal += (t3 - t0) / 1e6
        val byTrack = result.assessments.associateBy { it.trackId }
        val objects = tracks.filter { it.missed == 0 }.map { t ->
            val a = byTrack[t.id]
            AiObject(
                trackId = t.id, cls = t.cls, score = t.score, box = t.box,
                inPath = a?.inPath ?: false, distanceM = a?.distanceM, ttcS = a?.ttcS,
                danger = result.alert?.trackId == t.id,
                lightColor = lightColors[t.id],
            )
        }
        val windowMs = now - windowStartMs
        val publishStats = windowMs >= 1_000
        state.update { s ->
            var n = s.copy(
                phase = AiPhase.RUNNING,
                message = null,
                backend = model.backend,
                maxFps = maxFps,
                framesAnalyzed = framesAnalyzed,
                alerts = alerts,
                frameWidth = letterbox.srcWidth,
                frameHeight = letterbox.srcHeight,
                objects = objects,
                lane = config,
                laneEstimate = lane,
                speedLimitKmh = speedLimit.currentLimit,
                signs = signs,
                lastAlertAtMs = if (result.alert != null) System.currentTimeMillis() else s.lastAlertAtMs,
            )
            if (publishStats) {
                n = n.copy(
                    fps = windowFrames * 1000f / windowMs,
                    preprocessMs = (sumPre / windowFrames).toFloat(),
                    inferenceMs = (sumInf / windowFrames).toFloat(),
                    totalMs = (sumTotal / windowFrames).toFloat(),
                    signMs = if (signFrames > 0) (sumSign / signFrames).toFloat() else 0f,
                )
            }
            n
        }
        if (publishStats) {
            windowStartMs = now
            windowFrames = 0
            sumPre = 0.0; sumInf = 0.0; sumTotal = 0.0
            sumSign = 0.0; signFrames = 0
        }
    }

    /** Busca anillos rojos en la zona copiada, los clasifica y vota el límite vigente. */
    private fun readSigns(region: RgbImage, frameW: Int, frameH: Int, timestampMs: Long) {
        val classifier = ensureSignClassifier() ?: return
        val t0 = System.nanoTime()
        val found = ArrayList<AiSign>()
        var best: SignReading? = null
        for (ring in RingFinder.find(region)) {
            val reading = runCatching { classifier.classify(RingFinder.cropInterior(region, ring, crop)) }.getOrNull() ?: continue
            if (reading.kmh != null && (best == null || reading.probability > best.probability)) best = reading
            // Caja en coordenadas normalizadas del cuadro completo.
            val ox = (SIGN_LEFT * frameW).toInt()
            val oy = (SIGN_TOP * frameH).toInt()
            found += AiSign(
                Box(
                    (ox + ring.left).toFloat() / frameW, (oy + ring.top).toFloat() / frameH,
                    (ox + ring.right).toFloat() / frameW, (oy + ring.bottom).toFloat() / frameH,
                ),
                reading.kmh, reading.probability,
            )
        }
        signs = found
        // Con anillos pero ninguno de velocidad, igual cuenta (limpia votos viejos).
        speedLimit.observe(best?.kmh, best?.probability ?: 0f, timestampMs)
        sumSign += (System.nanoTime() - t0) / 1e6
        signFrames++
    }

    private fun ensureSignClassifier(): SpeedSignClassifier? {
        signClassifier?.let { return it }
        if (signUnavailable) return null
        return try {
            SpeedSignClassifier.create(context).also { signClassifier = it }
        } catch (t: Throwable) {
            Log.e(TAG, "Clasificador de señales no disponible", t)
            signUnavailable = true
            null
        }
    }

    /** El semáforo que importa: el más grande, arriba y cerca del centro. */
    private fun relevantLight(tracks: List<Track>, colors: Map<Int, LightColor>, c: CollisionConfig): LightObservation? =
        tracks.filter {
            it.missed == 0 && it.cls == DetectionClass.TRAFFIC_LIGHT &&
                it.box.centerX in (c.laneCenterX - 0.3).toFloat()..(c.laneCenterX + 0.3).toFloat() &&
                it.box.bottom < c.horizonY + 0.1
        }.maxByOrNull { it.box.area }?.let { LightObservation(it.id, it.box, colors[it.id] ?: LightColor.UNKNOWN) }

    /** El vehículo más cercano dentro de tu carril. */
    private fun leadVehicle(assessments: List<TrackAssessment>): LeadObservation? =
        assessments.filter { it.inPath && it.cls != DetectionClass.PERSON }
            .maxByOrNull { it.box.bottom }
            ?.let { LeadObservation(it.trackId, it.cls, it.box, it.distanceM) }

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
        state.update { it.copy(phase = phase, fps = 0f, objects = emptyList()) }
    }

    /** Libera el modelo en su hilo y apaga el hilo. */
    override fun close() {
        executor.execute {
            detector?.close()
            detector = null
            signClassifier?.close()
            signClassifier = null
            state.update { AiState() }
        }
        executor.shutdown()
    }

    companion object {
        private const val TAG = "DetectionRunner"
        const val DEFAULT_MAX_FPS = 12f
        const val THROTTLED_MAX_FPS = 5f
        private const val STALE_GAP_MS = 1_000L
        private const val SIGN_EVERY_N_FRAMES = 2L
        // Zona de búsqueda de señales (cuadro derecho): en Perú van a la derecha o arriba.
        private const val SIGN_LEFT = 0.4f
        private const val SIGN_TOP = 0.04f
        private const val SIGN_RIGHT = 1f
        private const val SIGN_BOTTOM = 0.66f
    }
}
