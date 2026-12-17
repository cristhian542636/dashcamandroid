package dev.localdashcam.recording

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dev.localdashcam.ai.DetectionRunner
import dev.localdashcam.ai.DrivingAlert
import dev.localdashcam.ai.DrivingAlertsConfig
import dev.localdashcam.core.alert.AlertTone
import dev.localdashcam.core.lane.LaneDepartureConfig
import dev.localdashcam.core.lane.LaneSide
import dev.localdashcam.alert.AlertPlayer
import dev.localdashcam.app
import dev.localdashcam.trips.TripRecorder
import dev.localdashcam.core.detection.CollisionAlert
import dev.localdashcam.core.detection.TrackAssessment
import dev.localdashcam.core.thermal.ThermalDecision
import dev.localdashcam.core.model.VideoProfile
import dev.localdashcam.data.EventEntity
import dev.localdashcam.data.LocationPointEntity
import dev.localdashcam.data.LockReason
import dev.localdashcam.data.SegmentEntity
import dev.localdashcam.data.SegmentStatus
import dev.localdashcam.data.ThermalLogEntity
import dev.localdashcam.data.Settings
import android.media.AudioManager
import android.media.ToneGenerator
import dev.localdashcam.core.impact.ImpactEvent
import dev.localdashcam.core.impact.ImpactKind
import dev.localdashcam.core.impact.SegmentLockTracker
import android.os.SystemClock
import dev.localdashcam.core.metadata.SrtWriter
import dev.localdashcam.core.thermal.ThermalGovernor
import dev.localdashcam.core.thermal.ThermalStatus
import dev.localdashcam.core.metadata.TelemetryFormat
import dev.localdashcam.core.metadata.TelemetryPoint
import dev.localdashcam.core.storage.BitrateEstimate
import dev.localdashcam.core.storage.LoopStoragePolicy
import dev.localdashcam.storage.ClipStorage
import dev.localdashcam.sensors.BatterySnapshot
import dev.localdashcam.sensors.ImpactMonitor
import dev.localdashcam.sensors.LocationTracker
import dev.localdashcam.sensors.ThermalMonitor
import dev.localdashcam.storage.LoopCleaner
import dev.localdashcam.util.Permissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Servicio en primer plano que graba con la cámara.
 *
 * Android 14+: un servicio de tipo "camera" NO puede iniciarse desde segundo plano.
 * Por eso solo lo arranca [MainActivity] estando visible (abierta a mano o por una Rutina).
 * Si el sistema lo mata y lo reinicia (START_STICKY), no puede reabrir la cámara: avisa con
 * una notificación y la grabación se reanuda al abrir la app.
 */
class RecordingService : LifecycleService() {

    private val hub get() = app.recorderHub
    private val db get() = app.database
    private lateinit var storage: ClipStorage
    private lateinit var overlay: OverlayRenderer
    private lateinit var pipeline: CameraPipeline
    private lateinit var loop: SegmentLoop
    private lateinit var cleaner: LoopCleaner
    private lateinit var locationTracker: LocationTracker
    private lateinit var impactMonitor: ImpactMonitor
    private val lockTracker = SegmentLockTracker()
    private var pendingLockReason = LockReason.MANUAL
    private lateinit var thermalMonitor: ThermalMonitor
    private lateinit var detection: DetectionRunner
    private lateinit var alertPlayer: AlertPlayer
    private lateinit var trips: TripRecorder
    /** El viaje se actualiza siempre en el mismo hilo (no es seguro entre hilos). */
    private val tripDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var horizontalFovDeg = CameraPipeline.DEFAULT_HFOV_DEG
    private val governor = ThermalGovernor(Settings().videoProfile)

    private var settings = Settings()
    private var bound: BoundCapture? = null
    private var reconfigurePending = true
    private var wakeLock: PowerManager.WakeLock? = null
    private var tickerJob: Job? = null
    private var lockedOverCapWarned = false
    private var lowSpaceWarned = false

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        storage = app.clipStorage
        overlay = OverlayRenderer()
        pipeline = CameraPipeline(this, this, overlay)
        loop = SegmentLoop(this, lifecycleScope, db, storage, loopListener)
        cleaner = LoopCleaner(db, storage)
        locationTracker = LocationTracker(this)
        thermalMonitor = ThermalMonitor(this)
        alertPlayer = AlertPlayer(this)
        trips = TripRecorder(db)
        detection = DetectionRunner(
            context = this,
            state = hub.ai,
            egoSpeedKmh = { hub.state.value.speedKmh?.toDouble() },
            onAlert = { alert, assessment -> lifecycleScope.launch { onCollisionAlert(alert, assessment) } },
            onDrivingAlert = { alert -> lifecycleScope.launch { onDrivingAlert(alert) } },
        )
        pipeline.analysis.setAnalyzer(detection.executor, detection)
        lifecycleScope.launch {
            thermalMonitor.status.collect { status -> if (loop.isRunning) applyThermal(status) }
        }
        impactMonitor = ImpactMonitor(this, settings.impactThresholds) { event ->
            lifecycleScope.launch { onImpact(event) }
        }

        // Un punto por segundo asociado al segmento en curso.
        lifecycleScope.launch {
            locationTracker.location.collect { location -> if (location != null) onLocation(location) }
        }

        // La actividad conecta/desconecta su vista previa.
        lifecycleScope.launch {
            hub.previewSurfaceProvider.collect { pipeline.preview.surfaceProvider = it }
        }
        // Los cambios de ajustes que afectan a la cámara se aplican en el próximo segmento.
        lifecycleScope.launch {
            app.settings.settings.collect { new ->
                if (affectsCapture(settings, new)) reconfigurePending = true
                if (settings.impactThresholds != new.impactThresholds) impactMonitor.updateThresholds(new.impactThresholds)
                governor.setPreferred(new.videoProfile)
                settings = new
                applyAiSettings()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            null -> {
                // Reinicio automático tras ser matado: no se puede abrir la cámara desde aquí.
                onRestartedBySystem()
                return START_NOT_STICKY
            }
            ACTION_START -> startRecording()
            ACTION_STOP -> stopRecording("Grabación detenida")
            ACTION_LOCK -> lockFromUser()
        }
        return START_STICKY
    }

    // ---------------------------------------------------------------- inicio / fin

    private fun startRecording() {
        // isRunning se marca de inmediato: evita un doble arranque mientras el primero se prepara.
        if (isRunning || loop.isRunning) {
            // Cada startForegroundService() exige su startForeground(), aunque ya esté en marcha.
            promoteToForeground()
            return
        }
        if (!Permissions.hasCamera(this)) {
            Log.w(TAG, "Sin permiso de cámara")
            stopSelf()
            return
        }
        if (!promoteToForeground()) {
            stopSelf()
            return
        }
        isRunning = true
        acquireWakeLock()
        lifecycleScope.launch {
            settings = app.settings.current()
            governor.setPreferred(settings.videoProfile)
            thermalMonitor.start()
            chargeHeatWarned = false
            lastHeadroom = thermalMonitor.headroom()
            val first = governor.update(thermalMonitor.status.value, SystemClock.elapsedRealtime(), lastHeadroom)
            lastEffective = first.effective
            hub.update { it.copy(thermalForceDim = first.forceDim) }
            applyAiThermal(first)
            applyAiSettings()
            if (settings.analysisNeeded && alertPlayer.isMuted) {
                hub.banner("El volumen multimedia está en 0: los avisos no se escucharán", BannerKind.WARNING)
            }
            app.settings.setWasRecording(true)
            markInterruptedSegments()
            pruneThermalLog()
            runCatching { withContext(tripDispatcher) { trips.start() } }
                .onFailure { Log.e(TAG, "No se pudo abrir el viaje", it) }
            reconfigurePending = true
            loop.start()
            locationTracker.start()
            impactMonitor.updateThresholds(settings.impactThresholds)
            impactMonitor.start()
            startTicker()
        }
    }

    /** Detención ordenada: el segmento en curso se cierra bien antes de parar. */
    private fun stopRecording(reason: String?) {
        if (!loop.isRunning) {
            finishService(reason)
            return
        }
        loop.stop(reason)
    }

    private fun finishService(reason: String?) {
        tickerJob?.cancel()
        lifecycleScope.launch(tripDispatcher) { runCatching { trips.stop() } }
        detection.enabled = false
        locationTracker.stop()
        impactMonitor.stop()
        thermalMonitor.stop()
        pipeline.unbind()
        bound = null
        releaseWakeLock()
        isRunning = false
        hub.update { it.copy(recording = false, segmentStartedAt = null) }
        reason?.let { hub.banner(it, BannerKind.INFO) }
        lifecycleScope.launch {
            app.settings.setWasRecording(false)
            ServiceCompat.stopForeground(this@RecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun promoteToForeground(): Boolean {
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        if (Permissions.hasAudio(this)) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (Permissions.hasFineLocation(this)) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        return try {
            ServiceCompat.startForeground(
                this, Notifications.ID_RECORDING, Notifications.recording(this, "Iniciando…"), types,
            )
            true
        } catch (e: Exception) {
            // Por ejemplo, ForegroundServiceStartNotAllowedException si la app no está visible.
            Log.e(TAG, "No se pudo iniciar en primer plano", e)
            Notifications.alert(this, "No se pudo iniciar la grabación", "Abre la app para grabar.")
            false
        }
    }

    private fun onRestartedBySystem() {
        lifecycleScope.launch {
            markInterruptedSegments()
            if (app.settings.wasRecording.first()) {
                Notifications.alert(
                    this@RecordingService,
                    "Grabación interrumpida",
                    "Android detuvo la dashcam. Toca para abrir la app y reanudar.",
                )
            }
            stopSelf()
        }
    }

    /** Segmentos que quedaron "grabando" tras un cierre forzado: el MP4 no tiene índice. */
    private suspend fun markInterruptedSegments() = withContext(Dispatchers.IO) {
        if (loop.isRunning) return@withContext
        for (s in db.segments().recording()) {
            val file = java.io.File(s.filePath)
            if (!file.exists() || file.length() == 0L) {
                db.segments().delete(listOf(s.id))
            } else {
                db.segments().update(s.copy(status = SegmentStatus.CORRUPT, sizeBytes = file.length()))
            }
        }
    }

    private suspend fun pruneThermalLog() = withContext(Dispatchers.IO) {
        db.thermalLog().deleteBefore(System.currentTimeMillis() - THERMAL_LOG_RETENTION_MS)
    }

    // ---------------------------------------------------------------- segmentos

    private val loopListener = object : SegmentLoop.Listener {
        override suspend fun sessionForNextSegment(): SegmentLoop.Session {
            val current = bound
            val capture = if (current == null || reconfigurePending) {
                reconfigurePending = false
                pipeline.bind(captureConfig()).also {
                    bound = it
                    horizontalFovDeg = it.horizontalFovDeg
                    applyAiSettings()
                    if (settings.analysisNeeded && !it.analysis) {
                        hub.banner("La cámara no admite el aviso de carril junto con esta calidad de video: aviso desactivado", BannerKind.WARNING)
                    }
                }
            } else current
            val audio = settings.recordAudio && Permissions.hasAudio(this@RecordingService)
            hub.update {
                it.copy(
                    recording = true,
                    profileLabel = capture.profile.label,
                    codecLabel = capture.codec.label,
                    audio = audio,
                )
            }
            return SegmentLoop.Session(capture, audio)
        }

        override fun onSegmentStarted(segment: SegmentEntity) {
            hub.update { it.copy(recording = true, segmentStartedAt = segment.startedAt) }
            lockTracker.onSegmentStarted(segment.id)?.let { id ->
                lifecycleScope.launch(Dispatchers.IO) { db.segments().lock(listOf(id), pendingLockReason) }
            }
            lifecycleScope.launch { runCleanup() }
        }

        override fun onSegmentFinished(segment: SegmentEntity) {
            lifecycleScope.launch { writeSrt(segment) }
            if (segment.status == SegmentStatus.CORRUPT) {
                hub.banner("Un segmento no se guardó bien", BannerKind.WARNING)
            }
        }

        override fun onLoopStopped(reason: String?) {
            if (reason != null && reason != "Grabación detenida") {
                Notifications.alert(this@RecordingService, "Dashcam detenida", reason)
            }
            finishService(reason)
        }
    }

    private fun captureConfig(): CaptureConfig = CaptureConfig(
        profile = effectiveProfile(),
        codec = settings.codec,
        bitrateMbps = settings.bitrateMbps,
        overlay = settings.overlayEnabled,
        targetRotation = hub.targetRotation.value,
        analysis = settings.analysisNeeded,
    )

    /** Calidad elegida por el usuario, reducida si hay un aviso térmico vigente. */
    private fun effectiveProfile(): VideoProfile = governor.profile

    private fun affectsCapture(old: Settings, new: Settings): Boolean =
        old.resolution != new.resolution || old.codec != new.codec ||
            old.bitrateMbps != new.bitrateMbps || old.overlayEnabled != new.overlayEnabled ||
            old.analysisNeeded != new.analysisNeeded

    // ---------------------------------------------------------------- IA

    /** Ajustes de la IA que se aplican al instante (sin esperar al próximo segmento). */
    private fun applyAiSettings() {
        detection.enabled = settings.analysisNeeded && loop.isRunning && bound?.analysis != false
        detection.backendPreference = settings.aiBackend
        detection.collisionConfig = settings.collisionConfig(horizontalFovDeg)
        detection.drivingConfig = DrivingAlertsConfig(
            laneEnabled = settings.laneDepartureEnabled,
            lane = LaneDepartureConfig(minSpeedKmh = settings.laneMinSpeedKmh.toDouble()),
            collisionEnabled = settings.collisionAlertEnabled,
        )
        lastThermal?.let { applyAiThermal(it) }
    }

    /** Aviso de carril: suena, queda como evento (sin proteger clips) y se muestra. */
    private suspend fun onDrivingAlert(alert: DrivingAlert) {
        if (!loop.isRunning) return
        when (alert) {
            is DrivingAlert.Lane -> {
                if (!settings.laneDepartureEnabled) return
                alertPlayer.play(AlertTone.LANE)
                val side = if (alert.side == LaneSide.LEFT) "izquierda" else "derecha"
                logEvent(EVENT_LANE_DEPARTURE, null, "Saliendo del carril hacia la $side")
                hub.banner("Te estás saliendo del carril (hacia la $side)", BannerKind.WARNING)
            }
        }
    }

    /** Registra un evento con hora, lugar y velocidad, asociado al clip en curso. */
    private suspend fun logEvent(type: String, value: Double?, details: String?): Long {
        val location = locationTracker.fresh()
        val segmentId = loop.currentId ?: loop.previousId
        return withContext(Dispatchers.IO) {
            db.events().insert(
                EventEntity(
                    type = type,
                    timestamp = System.currentTimeMillis(),
                    segmentId = segmentId,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    speedKmh = LocationTracker.speedKmh(location),
                    value = value,
                    details = details,
                ),
            )
        }
    }

    /** Aviso térmico: la IA es lo primero que se recorta, antes que el video. */
    private fun applyAiThermal(decision: ThermalDecision) {
        lastThermal = decision
        detection.thermalPaused = !decision.aiAllowed
        detection.maxFps = when {
            !decision.aiThrottled -> DetectionRunner.DEFAULT_MAX_FPS
            settings.collisionAlertEnabled -> DetectionRunner.THROTTLED_MAX_FPS
            else -> DetectionRunner.LANE_THROTTLED_FPS
        }
    }

    /** Última decisión térmica, para reaplicarla si cambian los ajustes de la IA. */
    private var lastThermal: ThermalDecision? = null

    /**
     * Aviso de colisión frontal: suena por el auto (o el celular), queda registrado con hora,
     * lugar y velocidad, y se protege el clip en curso. Solo ese clip: un aviso es más frecuente
     * que un golpe y bloquear 3 minutos por cada uno llenaría rápido la cuota de protegidos.
     */
    private suspend fun onCollisionAlert(alert: CollisionAlert, assessment: TrackAssessment?) {
        if (!loop.isRunning || !settings.collisionAlertEnabled) return
        alertPlayer.play()
        val details = buildString {
            append(alert.cls.label)
            append(" a ${"%.0f".format(alert.distanceM)} m, TTC ${"%.1f".format(alert.ttcS)} s")
            assessment?.closingSpeedMs?.let { append(", acercándose a ${"%.0f".format(it * 3.6)} km/h") }
        }
        Log.i(TAG, "Aviso de colisión: $details")
        val segmentId = loop.currentId
        val location = locationTracker.fresh()
        val eventId = withContext(Dispatchers.IO) {
            if (segmentId != null) db.segments().lock(listOf(segmentId), LockReason.COLLISION_WARNING)
            db.events().insert(
                EventEntity(
                    type = EVENT_FORWARD_COLLISION,
                    timestamp = System.currentTimeMillis(),
                    segmentId = segmentId ?: loop.previousId,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    speedKmh = LocationTracker.speedKmh(location),
                    value = alert.ttcS,
                    details = details,
                ),
            )
        }
        queuePlates(eventId)
        hub.banner("¡Atención adelante! $details", BannerKind.WARNING)
    }

    // ---------------------------------------------------------------- GPS y metadatos

    private fun onLocation(location: android.location.Location) {
        val speed = LocationTracker.speedKmh(location)
        hub.update { it.copy(speedKmh = speed, gpsFix = true) }
        speed?.let(impactMonitor::onSpeed)
        if (loop.isRunning) {
            lifecycleScope.launch(tripDispatcher) { runCatching { trips.onLocation(location) } }
        }
        val segmentId = loop.currentId ?: return
        val point = LocationPointEntity(
            segmentId = segmentId,
            timestamp = System.currentTimeMillis(), // mismo reloj que el inicio del segmento
            latitude = location.latitude,
            longitude = location.longitude,
            speedKmh = speed,
            accuracyM = if (location.hasAccuracy()) location.accuracy else null,
            bearingDeg = if (location.hasBearing()) location.bearing else null,
        )
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { db.locations().insert(point) } // el segmento pudo borrarse justo ahora
        }
    }

    /** Subtítulos .srt junto al clip, con hora, velocidad y coordenadas. */
    private suspend fun writeSrt(segment: SegmentEntity) = withContext(Dispatchers.IO) {
        val end = segment.endedAt ?: return@withContext
        val points = db.locations().forSegment(segment.id).map {
            TelemetryPoint(it.timestamp, it.latitude, it.longitude, it.speedKmh)
        }
        val srt = SrtWriter.build(segment.startedAt, end, points)
        if (srt.isNotEmpty()) {
            runCatching { storage.srtFileFor(java.io.File(segment.filePath)).writeText(srt) }
        }
    }

    // ---------------------------------------------------------------- protección térmica

    /** Margen térmico más reciente (se lee cada 10 s: Android no admite lecturas más seguidas). */
    private var lastHeadroom: Float? = null
    private var lastEffective = ThermalStatus.NONE
    private var chargeHeatWarned = false

    private suspend fun applyThermal(status: ThermalStatus) {
        val decision = governor.update(status, SystemClock.elapsedRealtime(), lastHeadroom)
        hub.update { it.copy(thermalStatus = status, thermalForceDim = decision.forceDim) }
        applyAiThermal(decision)
        onStageChanged(decision)

        if (decision.stopRecording) {
            val msg = "El celular se está apagando por temperatura: se guardó el último clip. " +
                "Sácalo del sol directo y acércalo a la salida del aire acondicionado."
            logThermalEvent("THERMAL_STOP", status, msg)
            Notifications.alert(this, "Dashcam detenida por temperatura", msg)
            stopRecording(msg)
            return
        }
        if (!decision.profileChanged) return

        reconfigurePending = true
        val msg = if (decision.stepsDown > 0) {
            "Temperatura alta: grabando en ${decision.profile.label} para enfriar el celular"
        } else {
            "Temperatura normal: se vuelve a ${decision.profile.label}"
        }
        logThermalEvent("THERMAL", status, msg)
        hub.banner(msg, BannerKind.WARNING)
        if (decision.stepsDown > 0) Notifications.alert(this, "Temperatura alta", msg)
        // CRITICAL se aplica ya; el resto en el próximo segmento (sin cortar el clip actual).
        if (status >= ThermalStatus.CRITICAL) loop.rotateNow()
    }

    private suspend fun logThermalEvent(type: String, status: ThermalStatus, details: String) =
        withContext(Dispatchers.IO) {
            val location = locationTracker.fresh()
            db.events().insert(
                EventEntity(
                    type = type,
                    timestamp = System.currentTimeMillis(),
                    segmentId = loop.currentId ?: loop.previousId,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    speedKmh = LocationTracker.speedKmh(location),
                    value = status.ordinal.toDouble(),
                    details = details,
                ),
            )
        }

    /** Cada 30 s: temperatura, estado térmico y batería, para ajustar la política después. */
    /** Avisa una sola vez cuando el carril se pausa por calor (las demás etapas son silenciosas). */
    private suspend fun onStageChanged(decision: ThermalDecision) {
        val before = lastEffective
        lastEffective = decision.effective
        if (!settings.analysisNeeded) return
        if (before < ThermalStatus.MODERATE && decision.effective >= ThermalStatus.MODERATE) {
            val msg = "Celular caliente: aviso de carril en pausa para enfriarlo. La grabación sigue."
            logThermalEvent("THERMAL", decision.status, msg)
            hub.banner(msg, BannerKind.WARNING)
        } else if (before >= ThermalStatus.MODERATE && decision.effective < ThermalStatus.MODERATE) {
            hub.banner("Temperatura mejor: el aviso de carril vuelve a funcionar", BannerKind.INFO)
        }
    }

    /**
     * Cargar calienta la batería, y la carga rápida mucho más. Si el celular está caliente
     * y cargando, se avisa una vez por viaje.
     */
    private fun checkChargingHeat(battery: BatterySnapshot) {
        if (chargeHeatWarned || battery.charging != true) return
        val hot = (battery.temperatureC ?: 0f) >= CHARGE_HOT_BATTERY_C || lastEffective >= ThermalStatus.MODERATE
        if (!hot) return
        chargeHeatWarned = true
        hub.banner("Celular caliente y cargando: mejor un cargador normal, sin carga rápida", BannerKind.WARNING)
        Notifications.alert(
            this, "Celular caliente mientras carga",
            "Cargar calienta la batería. Usa un cargador de auto normal (no de carga rápida) o " +
                "desconéctalo un rato. En Samsung: Ajustes > Batería > Más ajustes de batería > " +
                "apaga «Carga rápida».",
        )
    }

    private fun logThermalSample() {
        val battery = thermalMonitor.battery()
        val status = thermalMonitor.status.value
        hub.update { it.copy(batteryTempC = battery.temperatureC, thermalStatus = status) }
        if (loop.isRunning) checkChargingHeat(battery)
        val entry = ThermalLogEntity(
            timestamp = System.currentTimeMillis(),
            batteryTempC = battery.temperatureC,
            thermalStatus = status.ordinal,
            headroom = lastHeadroom,
            batteryPercent = battery.percent,
            charging = battery.charging,
            profile = bound?.profile?.label,
            recording = loop.isRunning,
        )
        lifecycleScope.launch(Dispatchers.IO) { db.thermalLog().insert(entry) }
    }

    // ---------------------------------------------------------------- bucle de almacenamiento

    /** Tras empezar cada segmento: libera espacio para él borrando lo más antiguo no bloqueado. */
    private suspend fun runCleanup() {
        val config = settings.storageConfig
        val bps = BitrateEstimate.bitsPerSecond(effectiveProfile().resolution, settings.bitrateMbps, settings.recordAudio)
        val reserve = LoopStoragePolicy.estimateSegmentBytes(bps, (SegmentLoop.SEGMENT_MS / 1000).toInt())
        val plan = runCatching { cleaner.run(config, reserve) }
            .onFailure { Log.e(TAG, "Error en la limpieza del bucle", it) }
            .getOrNull() ?: return

        hub.update {
            it.copy(usedBytes = plan.totalBytesAfter, quotaBytes = config.quotaBytes, lockedBytes = plan.lockedBytes)
        }
        if (plan.lockedOverCap && !lockedOverCapWarned) {
            lockedOverCapWarned = true
            val msg = "Los clips protegidos superan el ${(config.lockedShareMax * 100).toInt()}% del espacio. " +
                "Revisa la galería y desbloquea o exporta los que no necesites."
            hub.banner(msg, BannerKind.WARNING)
            Notifications.alert(this, "Muchos clips protegidos", msg)
        }
        if (plan.insufficientSpace && !lowSpaceWarned) {
            lowSpaceWarned = true
            val msg = "No queda espacio para seguir grabando en bucle: casi todo está protegido o el celular está lleno."
            hub.banner(msg, BannerKind.WARNING)
            Notifications.alert(this, "Almacenamiento lleno", msg)
        } else if (!plan.insufficientSpace) {
            lowSpaceWarned = false
        }
    }

    // ---------------------------------------------------------------- bloqueo manual

    private fun lockFromUser() {
        if (!loop.isRunning) {
            if (!isRunning) stopSelf()
            return
        }
        lifecycleScope.launch { protect(LockReason.MANUAL, EVENT_MANUAL_LOCK, value = null) }
    }

    private suspend fun onImpact(event: ImpactEvent) {
        if (!loop.isRunning) return
        val (reason, type) = when (event.kind) {
            ImpactKind.IMPACT -> LockReason.IMPACT to "IMPACT"
            ImpactKind.HARD_BRAKE -> LockReason.HARD_BRAKE to "HARD_BRAKE"
        }
        protect(reason, type, event.peakG)
    }

    /**
     * Bloquea el segmento anterior, el actual y el siguiente, y registra el evento con
     * hora, ubicación y velocidad.
     */
    private suspend fun protect(reason: LockReason, type: String, value: Double?) {
        val ids = lockTracker.onEvent(loop.currentId, loop.previousId)
        pendingLockReason = reason
        val location = locationTracker.fresh()
        val eventId = withContext(Dispatchers.IO) {
            if (ids.isNotEmpty()) db.segments().lock(ids, reason)
            db.events().insert(
                EventEntity(
                    type = type,
                    timestamp = System.currentTimeMillis(),
                    segmentId = loop.currentId ?: loop.previousId,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    speedKmh = LocationTracker.speedKmh(location),
                    value = value,
                ),
            )
        }
        val text = when (reason) {
            LockReason.IMPACT -> "Golpe detectado (${"%.1f".format(value ?: 0.0)} g): clips protegidos"
            LockReason.HARD_BRAKE -> "Frenada brusca: clips protegidos"
            LockReason.MANUAL -> "Clips protegidos"
            LockReason.COLLISION_WARNING -> "Aviso de colisión: clips protegidos"
        }
        hub.banner(text, BannerKind.LOCK)
        beep()
        queuePlates(eventId)
    }

    /** La lectura de patentes corre después, cuando los clips del evento ya se cerraron. */
    private fun queuePlates(eventId: Long) {
        if (settings.platesEnabled) app.plateScanner.enqueue(eventId)
    }

    private fun beep() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
            lifecycleScope.launch { delay(500); tone.release() }
        }
    }

    // ---------------------------------------------------------------- estado periódico

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = lifecycleScope.launch {
            var n = 0
            while (isActive) {
                onTick(n++)
                delay(1_000)
            }
        }
    }

    private fun onTick(n: Int) {
        val fresh = locationTracker.fresh()
        val speed = LocationTracker.speedKmh(fresh)
        if (fresh == null) hub.update { it.copy(gpsFix = false, speedKmh = null) }
        overlay.text.set(TelemetryFormat.overlayLine(System.currentTimeMillis()))
        if (n % 10 == 0) {
            lastHeadroom = thermalMonitor.headroom()
            // La recuperación gradual y el margen térmico necesitan "ticks" aunque el estado no cambie.
            if (loop.isRunning) lifecycleScope.launch { applyThermal(thermalMonitor.status.value) }
        }
        if (n % 30 == 0) logThermalSample()
        if (n % 60 == 30 && loop.isRunning) lifecycleScope.launch(tripDispatcher) { runCatching { trips.save() } }

        if (n % 5 == 0 && loop.isRunning) {
            val s = hub.state.value
            val gps = s.speedKmh?.let { TelemetryFormat.speed(it) } ?: "sin GPS"
            Notifications.updateRecording(
                this, "${s.profileLabel} · ${s.codecLabel}${if (s.audio) " · audio" else ""} · $gps",
            )
        }
    }

    // ---------------------------------------------------------------- wake lock

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dashcam:recording")
            .apply { acquire(WAKE_LOCK_MAX_MS) }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        if (loop.isRunning) loop.stop()
        impactMonitor.stop()
        locationTracker.stop()
        thermalMonitor.stop()
        tickerJob?.cancel()
        releaseWakeLock()
        pipeline.analysis.clearAnalyzer()
        pipeline.unbind() // liberar la cámara antes de cerrar el efecto de superposición
        detection.close()
        alertPlayer.release()
        overlay.close()
        isRunning = false
        hub.update { it.copy(recording = false, segmentStartedAt = null) }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RecordingService"
        const val ACTION_START = "dev.localdashcam.START"
        const val ACTION_STOP = "dev.localdashcam.STOP"
        const val ACTION_LOCK = "dev.localdashcam.LOCK"
        const val EVENT_MANUAL_LOCK = "MANUAL_LOCK"
        const val EVENT_FORWARD_COLLISION = "FORWARD_COLLISION"
        /** Temperatura de batería desde la que se avisa si además está cargando. */
        const val CHARGE_HOT_BATTERY_C = 40f
        const val EVENT_LANE_DEPARTURE = "LANE_DEPARTURE"
        private const val THERMAL_LOG_RETENTION_MS = 30L * 24 * 60 * 60 * 1000
        private const val WAKE_LOCK_MAX_MS = 12 * 60 * 60 * 1000L

        @Volatile
        var isRunning: Boolean = false
            private set

        /** Solo desde una actividad visible (restricción de Android 14+ para la cámara). */
        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, RecordingService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            if (!isRunning) return
            context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
        }

        fun lock(context: Context) {
            if (!isRunning) return
            context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_LOCK))
        }
    }
}
