package dev.localdashcam.core.impact

/**
 * Ante un evento se bloquean el segmento anterior, el actual y el siguiente.
 * El siguiente aún no existe, así que queda pendiente hasta que empiece.
 */
class SegmentLockTracker {
    private var lockNextPending = false

    /**
     * @param currentId segmento en grabación (null si el evento cae en el hueco entre dos).
     * @param previousId último segmento terminado.
     * @return ids a bloquear de inmediato.
     */
    fun onEvent(currentId: Long?, previousId: Long?): List<Long> {
        lockNextPending = true
        return listOfNotNull(previousId, currentId).distinct()
    }

    /** Llamar al empezar cada segmento. Devuelve el id si hay que bloquearlo. */
    fun onSegmentStarted(newId: Long): Long? {
        if (!lockNextPending) return null
        lockNextPending = false
        return newId
    }

    val isNextLockPending: Boolean get() = lockNextPending
}
