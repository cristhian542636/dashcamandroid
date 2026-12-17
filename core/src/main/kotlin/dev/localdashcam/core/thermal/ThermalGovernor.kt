package dev.localdashcam.core.thermal

import dev.localdashcam.core.model.VideoProfile

/** Espejo de PowerManager.THERMAL_STATUS_* (mismo orden y valores). */
enum class ThermalStatus {
    NONE, LIGHT, MODERATE, SEVERE, CRITICAL, EMERGENCY, SHUTDOWN;

    companion object {
        fun fromAndroid(value: Int): ThermalStatus = entries.getOrElse(value) { if (value < 0) NONE else SHUTDOWN }
    }
}

data class ThermalDecision(
    /** Estado que informa Android. */
    val status: ThermalStatus,
    /** Estado con el que se decide: el de Android o el que anticipa el margen térmico. */
    val effective: ThermalStatus,
    val profile: VideoProfile,
    /** Escalones bajados respecto a la calidad elegida por el usuario. */
    val stepsDown: Int,
    /** Etapa 1 (LIGHT): atenuar la pantalla aunque el ajuste diga "Encendida". */
    val forceDim: Boolean,
    /** Etapa 1 (LIGHT): el aviso de carril analiza menos cuadros. */
    val aiThrottled: Boolean,
    /** Etapa 2 (MODERATE): el aviso de carril se pausa. */
    val aiAllowed: Boolean,
    /** Solo SHUTDOWN (el sistema está por apagarse): cerrar el clip de forma ordenada. */
    val stopRecording: Boolean,
    /** El perfil cambió respecto a la decisión anterior: avisar al usuario y aplicarlo. */
    val profileChanged: Boolean,
)

/**
 * Protección térmica por etapas. La meta es no dejar de grabar nunca: se recorta todo lo
 * demás antes que el video, y el video baja de calidad antes que detenerse.
 *
 * - LIGHT: pantalla atenuada a la fuerza y aviso de carril con menos cuadros.
 * - MODERATE: aviso de carril en pausa.
 * - SEVERE: video un escalón abajo (4K30 → 1080p30, 1080p30 → 1080p24).
 * - CRITICAL: dos escalones abajo.
 * - EMERGENCY: la calidad más baja (720p24), pero se sigue grabando.
 * - SHUTDOWN: el sistema se apaga; se cierra el clip para no perderlo.
 *
 * El margen térmico (getThermalHeadroom, 1.0 = el sistema empieza a limitar) adelanta las
 * etapas 1 y 2 antes de que Android avise, pero nunca baja la calidad del video por sí solo.
 *
 * Bajar es inmediato. Subir la calidad es gradual (un escalón cada [recoverAfterMs] con el
 * estado estable) para no alternar calidades: cada cambio reinicia la cámara y deja un hueco.
 */
class ThermalGovernor(
    preferred: VideoProfile,
    private val recoverAfterMs: Long = 120_000,
) {
    var preferred: VideoProfile = preferred
        private set

    private var currentSteps = 0
    private var lastProfile: VideoProfile = preferred
    private var recoverCandidateSinceMs: Long? = null

    /** Perfil vigente según la última actualización. */
    val profile: VideoProfile get() = profileFor(currentSteps)

    fun setPreferred(profile: VideoProfile) {
        preferred = profile
        currentSteps = minOf(currentSteps, maxSteps())
        lastProfile = profileFor(currentSteps)
    }

    fun update(status: ThermalStatus, nowMs: Long, headroom: Float? = null): ThermalDecision {
        val target = minOf(targetSteps(status), maxSteps())
        when {
            target > currentSteps -> {
                currentSteps = target
                recoverCandidateSinceMs = null
            }
            target < currentSteps -> {
                val since = recoverCandidateSinceMs ?: nowMs.also { recoverCandidateSinceMs = it }
                if (nowMs - since >= recoverAfterMs) {
                    currentSteps -= 1
                    recoverCandidateSinceMs = if (target < currentSteps) nowMs else null
                }
            }
            else -> recoverCandidateSinceMs = null
        }

        val effective = maxOf(status, fromHeadroom(headroom))
        val profile = profileFor(currentSteps)
        val changed = profile != lastProfile
        lastProfile = profile
        return ThermalDecision(
            status = status,
            effective = effective,
            profile = profile,
            stepsDown = currentSteps,
            forceDim = effective >= ThermalStatus.LIGHT,
            aiThrottled = effective >= ThermalStatus.LIGHT,
            aiAllowed = effective < ThermalStatus.MODERATE,
            stopRecording = status >= ThermalStatus.SHUTDOWN,
            profileChanged = changed,
        )
    }

    private fun targetSteps(status: ThermalStatus): Int = when (status) {
        ThermalStatus.NONE, ThermalStatus.LIGHT, ThermalStatus.MODERATE -> 0
        ThermalStatus.SEVERE -> 1
        ThermalStatus.CRITICAL -> 2
        else -> Int.MAX_VALUE
    }

    /** Escalones posibles desde la calidad elegida hasta la más baja. */
    private fun maxSteps(): Int {
        val ladder = VideoProfile.THERMAL_LADDER
        val start = ladder.indexOf(preferred)
        return if (start >= 0) ladder.lastIndex - start else 1
    }

    private fun profileFor(steps: Int): VideoProfile {
        val ladder = VideoProfile.THERMAL_LADDER
        val start = ladder.indexOf(preferred).takeIf { it >= 0 } ?: return if (steps == 0) preferred else ladder.last()
        return ladder[minOf(start + steps, ladder.lastIndex)]
    }

    companion object {
        /** Margen a partir del cual se adelanta la etapa 1 (pantalla y carril moderados). */
        const val HEADROOM_LIGHT = 0.75f

        /** Margen a partir del cual se adelanta la etapa 2 (carril en pausa). */
        const val HEADROOM_MODERATE = 0.9f

        fun fromHeadroom(headroom: Float?): ThermalStatus = when {
            headroom == null || headroom.isNaN() -> ThermalStatus.NONE
            headroom >= HEADROOM_MODERATE -> ThermalStatus.MODERATE
            headroom >= HEADROOM_LIGHT -> ThermalStatus.LIGHT
            else -> ThermalStatus.NONE
        }
    }
}
