package dev.localdashcam.core.storage

/** Segmento guardado, visto solo con lo que necesita la política de borrado. */
data class StoredSegment(
    val id: Long,
    val startedAtMillis: Long,
    val sizeBytes: Long,
    val locked: Boolean,
    /** El segmento que se está grabando ahora: nunca se borra. */
    val inProgress: Boolean = false,
)

data class StorageConfig(
    /** Espacio máximo que pueden ocupar los clips (por defecto 32 GB). */
    val quotaBytes: Long = 32L * GB,
    /** Fracción máxima de la cuota que pueden ocupar los clips bloqueados antes de avisar. */
    val lockedShareMax: Double = 0.25,
    /** Espacio libre mínimo que debe quedar en el celular, aunque no se haya llegado a la cuota. */
    val minDeviceFreeBytes: Long = 2L * GB,
) {
    init {
        require(quotaBytes > 0) { "quotaBytes debe ser > 0" }
        require(lockedShareMax in 0.0..1.0) { "lockedShareMax debe estar entre 0 y 1" }
        require(minDeviceFreeBytes >= 0) { "minDeviceFreeBytes no puede ser negativo" }
    }

    val lockedCapBytes: Long get() = (quotaBytes * lockedShareMax).toLong()

    companion object {
        const val GB: Long = 1024L * 1024L * 1024L
    }
}

data class CleanupPlan(
    /** Segmentos a borrar, del más antiguo al más nuevo. */
    val toDelete: List<StoredSegment>,
    /** Los bloqueados superan su tope: hay que avisar al usuario (nunca se borran solos). */
    val lockedOverCap: Boolean,
    /** Aun borrando todo lo permitido no alcanza el espacio: hay que avisar (y posiblemente detener). */
    val insufficientSpace: Boolean,
    val totalBytesAfter: Long,
    val lockedBytes: Long,
)

/**
 * Grabación en bucle: decide qué segmentos borrar para que
 *  1) el total de clips + el próximo segmento quepa en la cuota, y
 *  2) el celular conserve al menos [StorageConfig.minDeviceFreeBytes] libres.
 *
 * Nunca borra segmentos bloqueados ni el que está en curso. Borra primero los más antiguos.
 */
object LoopStoragePolicy {

    /**
     * @param segments todos los segmentos conocidos (en cualquier orden).
     * @param deviceFreeBytes espacio libre actual del almacenamiento del celular.
     * @param nextSegmentBytes tamaño estimado del próximo segmento (bitrate × duración),
     *        para dejar sitio antes de empezarlo.
     */
    fun plan(
        segments: List<StoredSegment>,
        config: StorageConfig,
        deviceFreeBytes: Long,
        nextSegmentBytes: Long = 0,
    ): CleanupPlan {
        require(nextSegmentBytes >= 0) { "nextSegmentBytes no puede ser negativo" }
        var total = segments.sumOf { it.sizeBytes }
        var free = deviceFreeBytes
        val lockedBytes = segments.filter { it.locked }.sumOf { it.sizeBytes }

        fun needsSpace() =
            total + nextSegmentBytes > config.quotaBytes ||
                free - nextSegmentBytes < config.minDeviceFreeBytes

        val candidates = segments
            .filter { !it.locked && !it.inProgress }
            .sortedWith(compareBy<StoredSegment> { it.startedAtMillis }.thenBy { it.id })

        val toDelete = mutableListOf<StoredSegment>()
        for (segment in candidates) {
            if (!needsSpace()) break
            toDelete += segment
            total -= segment.sizeBytes
            free += segment.sizeBytes
        }

        return CleanupPlan(
            toDelete = toDelete,
            lockedOverCap = lockedBytes > config.lockedCapBytes,
            insufficientSpace = needsSpace(),
            totalBytesAfter = total,
            lockedBytes = lockedBytes,
        )
    }

    /** Tamaño estimado de un segmento a partir del bitrate de video+audio. */
    fun estimateSegmentBytes(bitrateBitsPerSecond: Long, durationSeconds: Int): Long =
        bitrateBitsPerSecond / 8 * durationSeconds
}
