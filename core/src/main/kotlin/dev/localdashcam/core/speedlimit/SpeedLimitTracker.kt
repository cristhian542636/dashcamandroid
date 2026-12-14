package dev.localdashcam.core.speedlimit

data class SpeedLimitConfig(
    /** Probabilidad mínima del clasificador para que una lectura cuente. */
    val minProbability: Float = 0.85f,
    /** Lecturas iguales necesarias dentro de la ventana para aceptar una señal. */
    val votesNeeded: Int = 2,
    val voteWindowMs: Long = 2_500,
    /** El límite se olvida tras recorrer esto sin ver otra señal. */
    val forgetAfterM: Double = 3_000.0,
    /** Margen sobre el límite antes de avisar. */
    val toleranceKmh: Int = 5,
    /** Tiempo seguido por encima antes de avisar. */
    val sustainMs: Long = 3_000,
    /** Para volver a avisar hay que bajar del límite durante esto. */
    val rearmBelowMs: Long = 5_000,
)

sealed interface SpeedLimitEvent {
    data class NewLimit(val kmh: Int) : SpeedLimitEvent
    data class Overspeed(val limitKmh: Int, val speedKmh: Double) : SpeedLimitEvent
}

/**
 * Límite de velocidad vigente a partir de las señales leídas, y aviso de exceso.
 * Una señal se acepta solo si varias lecturas seguidas coinciden (una lectura suelta
 * puede ser un error). El límite dura hasta la próxima señal o hasta recorrer 3 km.
 */
class SpeedLimitTracker(var config: SpeedLimitConfig = SpeedLimitConfig()) {
    var currentLimit: Int? = null
        private set

    private val votes = ArrayDeque<Pair<Long, Int>>()
    private var distanceSinceSignM = 0.0
    private var lastUpdateMs: Long? = null
    private var overSinceMs: Long? = null
    private var belowSinceMs: Long? = null
    private var armed = true

    /** Una lectura del clasificador (null = no es señal de velocidad). */
    fun observe(kmh: Int?, probability: Float, timestampMs: Long): SpeedLimitEvent? {
        while (votes.isNotEmpty() && timestampMs - votes.first().first > config.voteWindowMs) votes.removeFirst()
        if (kmh == null || probability < config.minProbability) return null
        votes.addLast(timestampMs to kmh)
        val count = votes.count { it.second == kmh }
        if (count >= config.votesNeeded && votes.count { it.second != kmh } < count) {
            votes.clear()
            distanceSinceSignM = 0.0
            if (kmh != currentLimit) {
                currentLimit = kmh
                overSinceMs = null
                armed = true
                return SpeedLimitEvent.NewLimit(kmh)
            }
        }
        return null
    }

    /** Llamar con cada cuadro: integra la distancia y vigila el exceso. */
    fun update(speedKmh: Double?, timestampMs: Long): SpeedLimitEvent? {
        val last = lastUpdateMs
        lastUpdateMs = timestampMs
        if (speedKmh != null && last != null) {
            val dt = (timestampMs - last).coerceIn(0, 2_000)
            distanceSinceSignM += speedKmh / 3.6 * dt / 1000.0
        }
        if (distanceSinceSignM > config.forgetAfterM) {
            currentLimit = null
            distanceSinceSignM = 0.0
        }
        val limit = currentLimit ?: return null
        if (speedKmh == null) return null
        if (speedKmh < limit) {
            overSinceMs = null
            val b = belowSinceMs ?: timestampMs.also { belowSinceMs = it }
            if (timestampMs - b >= config.rearmBelowMs) armed = true
            return null
        }
        belowSinceMs = null
        if (speedKmh <= limit + config.toleranceKmh) {
            overSinceMs = null
            return null
        }
        val since = overSinceMs ?: timestampMs.also { overSinceMs = it }
        if (armed && timestampMs - since >= config.sustainMs) {
            armed = false
            return SpeedLimitEvent.Overspeed(limit, speedKmh)
        }
        return null
    }

    fun reset() {
        currentLimit = null
        votes.clear()
        distanceSinceSignM = 0.0
        overSinceMs = null
        belowSinceMs = null
        armed = true
    }
}
