package dev.localdashcam.plates

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Process
import android.util.Log
import dev.localdashcam.app
import dev.localdashcam.core.plates.PlateVoter
import dev.localdashcam.core.thermal.ThermalStatus
import dev.localdashcam.data.PlateReadEntity
import dev.localdashcam.data.SegmentEntity
import dev.localdashcam.data.SegmentStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.Executors

/** Estado de la lectura de patentes, para mostrar en la interfaz. */
data class PlateScanState(
    val eventId: Long? = null,
    /** 0..1 */
    val progress: Float = 0f,
    val pending: Set<Long> = emptySet(),
    val lastError: String? = null,
)

/**
 * Lee patentes en los clips de ±10 s alrededor de un evento (golpe, frenada, aviso de
 * colisión, bloqueo manual). Corre después, sobre los clips ya cerrados, en un hilo de
 * baja prioridad y con pausas si el celular está caliente: nunca compite con la grabación.
 *
 * Los eventos pendientes se guardan en un archivo, así sobreviven a un reinicio.
 */
class PlateScanner(private val context: Context) {
    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "dashcam-plates")
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mutex = Mutex()
    private val dir = File(context.filesDir, "plates").apply { mkdirs() }
    private val pendingFile = File(dir, "pending.txt")
    private val _state = MutableStateFlow(PlateScanState(pending = loadPending()))
    val state: StateFlow<PlateScanState> = _state.asStateFlow()
    private var worker: kotlinx.coroutines.Job? = null

    /** Agrega un evento a la cola (no hace nada si ya estaba). */
    fun enqueue(eventId: Long) {
        _state.update { it.copy(pending = it.pending + eventId) }
        savePending()
        start()
    }

    /** Arranca el trabajo pendiente (al abrir la app o el servicio). */
    fun start() {
        if (worker?.isActive == true) return
        worker = scope.launch { drain() }
    }

    private suspend fun drain() {
        var idleRounds = 0
        while (true) {
            val pending = _state.value.pending
            if (pending.isEmpty()) return
            var progressed = false
            for (id in pending.sorted()) {
                when (scanEvent(id)) {
                    Outcome.DONE, Outcome.GONE -> {
                        _state.update { it.copy(pending = it.pending - id, eventId = null, progress = 0f) }
                        savePending()
                        progressed = true
                    }
                    Outcome.NOT_READY -> Unit
                }
            }
            if (!progressed && ++idleRounds > MAX_WAIT_ROUNDS) {
                // Clips que nunca se cerraron (p. ej. la app se cerró a la fuerza): se reintenta otro día.
                return
            }
            if (!progressed) delay(RETRY_MS) else idleRounds = 0
        }
    }

    private enum class Outcome { DONE, NOT_READY, GONE }

    private suspend fun scanEvent(eventId: Long): Outcome = mutex.withLock {
        val db = context.app.database
        val event = db.events().get(eventId) ?: return Outcome.GONE
        // Clip completo: de principio a fin de ese clip. Si no, ±10 s alrededor del evento.
        val whole = event.type == TYPE_CLIP_SCAN
        val clip = if (whole) event.segmentId?.let { db.segments().get(it) } ?: return Outcome.GONE else null
        val from = clip?.startedAt ?: (event.timestamp - WINDOW_MS)
        val to = clip?.let { it.endedAt ?: return Outcome.NOT_READY } ?: (event.timestamp + WINDOW_MS)
        val step = if (whole) WHOLE_CLIP_STEP_MS else STEP_MS
        val segments = if (clip != null) listOf(clip) else db.segments().overlapping(from, to)
        if (segments.isEmpty()) return Outcome.GONE
        // El clip que se está grabando todavía no se puede abrir: hay que esperar a que se cierre.
        if (segments.any { it.status == SegmentStatus.RECORDING }) return Outcome.NOT_READY

        _state.update { it.copy(eventId = eventId, progress = 0f, lastError = null) }
        val voter = PlateVoter()
        val reader = try {
            PlateReader(context)
        } catch (t: Throwable) {
            Log.e(TAG, "Lector de patentes no disponible", t)
            _state.update { it.copy(lastError = "No se pudo cargar el lector: ${t.message}") }
            return Outcome.GONE
        }
        try {
            val retrievers = HashMap<Long, MediaMetadataRetriever>()
            try {
                val steps = ((to - from) / step).toInt()
                for (i in 0..steps) {
                    waitIfHot()
                    val t = from + i * step
                    val seg = segments.firstOrNull { covers(it, t) } ?: continue
                    val mmr = retrievers.getOrPut(seg.id) {
                        MediaMetadataRetriever().apply { runCatching { setDataSource(seg.filePath) } }
                    }
                    val frame = runCatching {
                        // En 4K se baja a 1080p: alcanza para leer y no dispara la memoria.
                        mmr.getScaledFrameAtTime((t - seg.startedAt) * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 1920, 1080)
                    }.getOrNull() ?: continue
                    try {
                        for (read in reader.read(frame)) {
                            voter.add(read.text, read.confidence, t, read.crop)
                        }
                    } finally {
                        frame.recycle()
                    }
                    _state.update { it.copy(progress = (i + 1f) / (steps + 1)) }
                }
            } finally {
                retrievers.values.forEach { runCatching { it.release() } }
            }
        } finally {
            reader.close()
        }

        val results = voter.results(max = if (whole) 30 else 6)
        db.plates().forEvent(eventId).forEach { old -> old.cropPath?.let { File(it).delete() } }
        db.plates().deleteForEvent(eventId)
        for (r in results) {
            val bmp = r.best.tag as? Bitmap
            val file = File(dir, "event_${eventId}_${r.text}.jpg")
            val path = bmp?.let { b ->
                runCatching { file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }; file.path }.getOrNull()
            }
            db.plates().insert(
                PlateReadEntity(
                    eventId = eventId, text = r.text, confidence = r.confidence, votes = r.votes,
                    timestamp = r.best.timestampMs, cropPath = path,
                ),
            )
        }
        Log.i(TAG, "Evento $eventId: ${results.joinToString { "${it.text}×${it.votes}" }}")
        return Outcome.DONE
    }

    private fun covers(s: SegmentEntity, t: Long): Boolean = t >= s.startedAt && t < (s.endedAt ?: Long.MAX_VALUE)

    /** Con el celular caliente, se espera: la grabación tiene prioridad. */
    private suspend fun waitIfHot() {
        while (context.app.recorderHub.state.value.thermalStatus >= ThermalStatus.MODERATE) delay(15_000)
    }

    private fun loadPending(): Set<Long> =
        runCatching { pendingFile.readLines().mapNotNull { it.trim().toLongOrNull() }.toSet() }.getOrDefault(emptySet())

    @Synchronized
    private fun savePending() {
        runCatching { pendingFile.writeText(_state.value.pending.joinToString("\n")) }
    }

    companion object {
        private const val TAG = "PlateScanner"
        const val WINDOW_MS = 10_000L
        /** 4 cuadros por segundo: 80 cuadros por evento. */
        private const val STEP_MS = 250L
        /** Clip completo: 3 cuadros por segundo (un clip de 1 min tarda ~1-2 min en leerse). */
        private const val WHOLE_CLIP_STEP_MS = 333L
        const val TYPE_CLIP_SCAN = "CLIP_SCAN"
        private const val RETRY_MS = 30_000L
        private const val MAX_WAIT_ROUNDS = 60
        val EVENT_TYPES = setOf("IMPACT", "HARD_BRAKE", "FORWARD_COLLISION", "MANUAL_LOCK")
    }
}
