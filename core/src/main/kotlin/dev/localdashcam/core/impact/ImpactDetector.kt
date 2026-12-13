package dev.localdashcam.core.impact

import kotlin.math.sqrt

/** Vector 3D simple (m/s²) para no depender de clases de Android. */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    val norm: Double get() = sqrt(x * x + y * y + z * z)
    infix fun dot(o: Vec3): Double = x * o.x + y * o.y + z * o.z
}

const val G: Double = 9.80665

/**
 * Umbrales ajustables desde Ajustes. Los valores por defecto son un punto de partida
 * conservador: se afinan con los registros de prueba en el auto.
 */
data class ImpactThresholds(
    /** Pico horizontal (plano perpendicular a la gravedad) que se considera golpe. */
    val impactG: Double = 2.5,
    /** Pico total en cualquier eje que se considera golpe aunque sea vertical (p. ej. vuelco). */
    val severeTotalG: Double = 4.0,
    /** Desaceleración horizontal (suavizada) que se considera frenada brusca. */
    val brakeG: Double = 0.6,
    /** Tiempo continuo por encima de [brakeG] para considerarla frenada. */
    val brakeSustainMs: Long = 300,
    /** Caída de velocidad GPS que confirma la frenada (filtra curvas cerradas y baches). */
    val brakeMinSpeedDropKmh: Double = 10.0,
    /** Tiempo máximo para que el GPS confirme la frenada antes de descartarla. */
    val brakeConfirmWindowMs: Long = 2_500,
    /** Sin dato de GPS reciente, se acepta la frenada solo por acelerómetro. */
    val acceptBrakeWithoutGps: Boolean = true,
    /** Tiempo mínimo entre dos eventos del mismo tipo. */
    val cooldownMs: Long = 5_000,
    /** Suavizado exponencial para la frenada (0..1, más alto = menos suavizado). */
    val smoothingAlpha: Double = 0.25,
) {
    init {
        require(impactG > 0 && severeTotalG > 0 && brakeG > 0) { "Los umbrales deben ser > 0" }
        require(smoothingAlpha in 0.0..1.0 && smoothingAlpha > 0) { "smoothingAlpha debe estar en (0, 1]" }
        require(brakeSustainMs >= 0 && cooldownMs >= 0 && brakeConfirmWindowMs >= 0)
    }
}

enum class ImpactKind { IMPACT, HARD_BRAKE }

data class ImpactEvent(val kind: ImpactKind, val timestampMs: Long, val peakG: Double)

/**
 * Detecta golpes y frenadas bruscas a partir del acelerómetro lineal (sin gravedad)
 * y, si existe, el vector de gravedad para separar lo horizontal de lo vertical.
 *
 * - Golpe: un solo pico horizontal ≥ [ImpactThresholds.impactG], o total ≥ severeTotalG.
 *   Los baches son mayormente verticales, por eso se usa la componente horizontal.
 * - Frenada: aceleración horizontal suavizada ≥ brakeG durante brakeSustainMs, confirmada
 *   por una caída de velocidad del GPS. La orientación del soporte es desconocida, así que
 *   el acelerómetro no distingue frenada de curva: el GPS es quien la confirma.
 *
 * No es thread-safe: se alimenta desde un único hilo de sensores.
 */
class ImpactDetector(thresholds: ImpactThresholds = ImpactThresholds()) {

    var thresholds: ImpactThresholds = thresholds
        set(value) {
            field = value
            resetBrakeState()
        }

    private val speedHistory = ArrayDeque<Pair<Long, Double>>()
    private var smoothed = 0.0
    private var aboveSinceMs: Long? = null
    private var brakePeakG = 0.0
    private var pendingBrake: PendingBrake? = null
    private val lastEmitted = mutableMapOf<ImpactKind, Long>()

    private data class PendingBrake(val detectedAtMs: Long, val peakG: Double)

    /**
     * @param linear aceleración sin gravedad (Sensor.TYPE_LINEAR_ACCELERATION), m/s².
     * @param gravity vector de gravedad (Sensor.TYPE_GRAVITY) o null si no se conoce.
     * @return eventos detectados con esta muestra (0, 1 o 2).
     */
    fun onAcceleration(timestampMs: Long, linear: Vec3, gravity: Vec3?): List<ImpactEvent> {
        val events = mutableListOf<ImpactEvent>()
        val t = thresholds

        val totalG = linear.norm / G
        val horizontalG = horizontalMagnitude(linear, gravity) / G

        if (horizontalG >= t.impactG || totalG >= t.severeTotalG) {
            emit(ImpactKind.IMPACT, timestampMs, maxOf(horizontalG, totalG))?.let(events::add)
        }

        smoothed += t.smoothingAlpha * (horizontalG - smoothed)
        if (smoothed >= t.brakeG) {
            val since = aboveSinceMs ?: timestampMs.also { aboveSinceMs = it; brakePeakG = 0.0 }
            brakePeakG = maxOf(brakePeakG, smoothed)
            if (timestampMs - since >= t.brakeSustainMs && pendingBrake == null && !inCooldown(ImpactKind.HARD_BRAKE, timestampMs)) {
                pendingBrake = PendingBrake(since, brakePeakG)
            }
        } else {
            aboveSinceMs = null
        }

        evaluatePendingBrake(timestampMs)?.let(events::add)
        return events
    }

    /** Velocidad del GPS en km/h. Puede confirmar una frenada pendiente. */
    fun onSpeed(timestampMs: Long, speedKmh: Double): ImpactEvent? {
        speedHistory.addLast(timestampMs to speedKmh)
        while (speedHistory.isNotEmpty() && timestampMs - speedHistory.first().first > SPEED_HISTORY_MS) {
            speedHistory.removeFirst()
        }
        return evaluatePendingBrake(timestampMs)
    }

    private fun evaluatePendingBrake(nowMs: Long): ImpactEvent? {
        val pending = pendingBrake ?: return null
        val t = thresholds

        // Sin GPS reciente alrededor de la frenada: decidir solo con el acelerómetro.
        val hasRecentGps = speedHistory.any { pending.detectedAtMs - it.first <= GPS_STALE_MS }
        if (!hasRecentGps) {
            if (nowMs - pending.detectedAtMs >= t.brakeConfirmWindowMs) {
                pendingBrake = null
                return if (t.acceptBrakeWithoutGps) emit(ImpactKind.HARD_BRAKE, pending.detectedAtMs, pending.peakG) else null
            }
            return null
        }

        val before = speedHistory
            .filter { it.first in (pending.detectedAtMs - SPEED_LOOKBACK_MS)..pending.detectedAtMs }
            .maxOfOrNull { it.second }
        val latest = speedHistory.lastOrNull { it.first >= pending.detectedAtMs }?.second
        if (before != null && latest != null && before - latest >= t.brakeMinSpeedDropKmh) {
            pendingBrake = null
            return emit(ImpactKind.HARD_BRAKE, pending.detectedAtMs, pending.peakG)
        }
        if (nowMs - pending.detectedAtMs >= t.brakeConfirmWindowMs) {
            pendingBrake = null // Curva o bache: el GPS no vio caída de velocidad.
        }
        return null
    }

    private fun emit(kind: ImpactKind, timestampMs: Long, peakG: Double): ImpactEvent? {
        if (inCooldown(kind, timestampMs)) return null
        lastEmitted[kind] = timestampMs
        return ImpactEvent(kind, timestampMs, peakG)
    }

    private fun inCooldown(kind: ImpactKind, timestampMs: Long): Boolean {
        val last = lastEmitted[kind] ?: return false
        return timestampMs - last < thresholds.cooldownMs
    }

    private fun resetBrakeState() {
        smoothed = 0.0
        aboveSinceMs = null
        pendingBrake = null
    }

    companion object {
        private const val SPEED_HISTORY_MS = 10_000L
        private const val SPEED_LOOKBACK_MS = 4_000L
        private const val GPS_STALE_MS = 5_000L

        /** Módulo de la proyección de [v] sobre el plano perpendicular a [gravity]. */
        fun horizontalMagnitude(v: Vec3, gravity: Vec3?): Double {
            val gNorm = gravity?.norm ?: 0.0
            if (gravity == null || gNorm < 1e-3) return v.norm
            val vertical = (v dot gravity) / gNorm
            val h2 = v.norm * v.norm - vertical * vertical
            return if (h2 > 0) sqrt(h2) else 0.0
        }
    }
}
