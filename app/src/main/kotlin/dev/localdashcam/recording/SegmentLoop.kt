package dev.localdashcam.recording

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recording
import androidx.camera.video.VideoRecordEvent
import androidx.camera.video.VideoRecordEvent.Finalize
import androidx.core.content.ContextCompat
import dev.localdashcam.data.AppDatabase
import dev.localdashcam.data.SegmentEntity
import dev.localdashcam.data.SegmentStatus
import dev.localdashcam.storage.ClipStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Grabación continua en segmentos de 1 minuto (opción A: CameraX).
 *
 * Cada segmento usa un límite de duración; al cerrarse (evento Finalize) se registra en Room
 * y se arranca el siguiente de inmediato. El hueco entre clips es el tiempo que tarda CameraX
 * en cerrar un archivo y abrir el otro.
 *
 * Todo corre en el hilo principal (los eventos de CameraX llegan ahí); la base de datos, en IO.
 */
class SegmentLoop(
    private val context: Context,
    private val scope: CoroutineScope,
    private val db: AppDatabase,
    private val storage: ClipStorage,
    private val listener: Listener,
) {
    data class Session(val capture: BoundCapture, val audio: Boolean)

    interface Listener {
        /** Cámara lista para el próximo segmento; aquí se aplican cambios de calidad pendientes. */
        suspend fun sessionForNextSegment(): Session
        fun onSegmentStarted(segment: SegmentEntity)
        fun onSegmentFinished(segment: SegmentEntity)
        fun onLoopStopped(reason: String?)
    }

    var currentId: Long? = null
        private set
    var previousId: Long? = null
        private set
    var currentStartedAt: Long? = null
        private set

    val isRunning: Boolean get() = running

    private var running = false
    private var recording: Recording? = null
    private var consecutiveFailures = 0
    private var stopReason: String? = null

    fun start() {
        if (running) return
        running = true
        stopReason = null
        consecutiveFailures = 0
        scope.launch { startNext() }
    }

    /** Detiene al terminar de escribir el segmento actual (que queda completo y reproducible). */
    fun stop(reason: String? = null) {
        if (!running) return
        running = false
        stopReason = reason
        val r = recording
        if (r != null) r.stop() else if (currentId == null) listener.onLoopStopped(reason)
    }

    /** Cierra el segmento actual ya y empieza otro (p. ej. para aplicar una reducción térmica urgente). */
    fun rotateNow() {
        if (running) recording?.stop()
    }

    @SuppressLint("MissingPermission") // el servicio verifica RECORD_AUDIO antes de pedir audio
    private suspend fun startNext() {
        if (!running) {
            listener.onLoopStopped(stopReason)
            return
        }
        val session = try {
            listener.sessionForNextSegment()
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo preparar la cámara", e)
            running = false
            listener.onLoopStopped("No se pudo abrir la cámara: ${e.message}")
            return
        }

        val startedAt = System.currentTimeMillis()
        val file = storage.newClipFile(startedAt)
        val profile = session.capture.profile
        val draft = SegmentEntity(
            filePath = file.absolutePath,
            startedAt = startedAt,
            resolution = profile.resolution.label,
            fps = profile.fps,
            codec = session.capture.codec.label,
            hasAudio = session.audio,
        )
        val segment = draft.copy(id = withContext(Dispatchers.IO) { db.segments().insert(draft) })
        currentId = segment.id
        currentStartedAt = startedAt

        val options = FileOutputOptions.Builder(file).setDurationLimitMillis(SEGMENT_MS).build()
        val pending = session.capture.videoCapture.output.prepareRecording(context, options)
            .let { if (session.audio) it.withAudioEnabled() else it }
        recording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            if (event is Finalize) scope.launch { finish(segment, file, event) }
        }
        listener.onSegmentStarted(segment)
        if (!running) recording?.stop() // se pidió detener mientras arrancaba
    }

    private suspend fun finish(segment: SegmentEntity, file: File, event: Finalize) {
        recording = null
        val error = event.error
        val size = if (file.exists()) file.length() else 0L
        val playable = size > 0 && error in PLAYABLE_ERRORS

        val finished = withContext(Dispatchers.IO) {
            if (size == 0L || error == Finalize.ERROR_NO_VALID_DATA) {
                storage.deleteClip(file.absolutePath)
                db.segments().delete(listOf(segment.id))
                null
            } else {
                // Leer de nuevo: el segmento pudo bloquearse mientras se grababa.
                val latest = db.segments().get(segment.id) ?: segment
                latest.copy(
                    endedAt = System.currentTimeMillis(),
                    sizeBytes = size,
                    status = if (playable) SegmentStatus.COMPLETE else SegmentStatus.CORRUPT,
                ).also { db.segments().update(it) }
            }
        }

        currentId = null
        currentStartedAt = null
        if (finished != null) {
            previousId = finished.id
            listener.onSegmentFinished(finished)
        }

        if (playable) {
            consecutiveFailures = 0
        } else {
            consecutiveFailures++
            Log.w(TAG, "Segmento con error $error (${event.cause?.message})")
            if (consecutiveFailures >= MAX_FAILURES) {
                running = false
                stopReason = "Fallos repetidos al grabar (código $error)"
            } else if (running) {
                delay(RETRY_DELAY_MS)
            }
        }
        startNext()
    }

    companion object {
        private const val TAG = "SegmentLoop"
        const val SEGMENT_MS = 60_000L
        private const val MAX_FAILURES = 5
        private const val RETRY_DELAY_MS = 1_000L

        /** Errores con los que CameraX igual deja un MP4 reproducible. */
        private val PLAYABLE_ERRORS = setOf(
            VideoRecordEvent.Finalize.ERROR_NONE,
            VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED,
            VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED,
            VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE,
            VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE,
        )
    }
}
