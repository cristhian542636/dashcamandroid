package dev.localdashcam.storage

import android.util.Log
import dev.localdashcam.core.storage.CleanupPlan
import dev.localdashcam.core.storage.LoopStoragePolicy
import dev.localdashcam.core.storage.StorageConfig
import dev.localdashcam.core.storage.StoredSegment
import dev.localdashcam.data.AppDatabase
import dev.localdashcam.data.SegmentStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Aplica [LoopStoragePolicy] sobre los clips reales: borra archivos y filas. */
class LoopCleaner(private val db: AppDatabase, private val storage: ClipStorage) {

    /**
     * @param reserveBytes espacio a dejar libre para el segmento en curso/próximo.
     */
    suspend fun run(config: StorageConfig, reserveBytes: Long): CleanupPlan = withContext(Dispatchers.IO) {
        val segments = db.segments().all()
        val stored = segments.map { s ->
            val inProgress = s.status == SegmentStatus.RECORDING
            StoredSegment(
                id = s.id,
                startedAtMillis = s.startedAt,
                // El segmento en curso aún tiene tamaño 0 en la base: se mide el archivo.
                sizeBytes = if (inProgress) File(s.filePath).length() else s.sizeBytes,
                locked = s.locked,
                inProgress = inProgress,
            )
        }
        val plan = LoopStoragePolicy.plan(stored, config, storage.freeBytes(), reserveBytes)
        if (plan.toDelete.isNotEmpty()) {
            val byId = segments.associateBy { it.id }
            plan.toDelete.forEach { s -> byId[s.id]?.let { storage.deleteClip(it.filePath) } }
            db.segments().delete(plan.toDelete.map { it.id })
            Log.i(TAG, "Bucle: borrados ${plan.toDelete.size} segmentos antiguos")
        }
        plan
    }

    private companion object {
        const val TAG = "LoopCleaner"
    }
}
