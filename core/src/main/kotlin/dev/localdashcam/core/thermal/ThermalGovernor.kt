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
    val status: ThermalStatus,
    val profile: VideoProfile,
    /** Escalones bajados respecto a la calidad elegida por el usuario. */
    val stepsDown: Int,
    /** Fase 2: la IA se pausa en CRITICAL o peor. */
    val aiAllowed: Boolean,
    /** Fase 2: la IA reduce su frecuencia desde MODERATE. */
    val aiThrottled: Boolean,
    /** EMERGENCY o SHUTDOWN: detener la grabación de forma ordenada. */
    val stopRecording: Boolean,
    /** El perfil cambió respecto a la decisión anterior: avisar al usuario y aplicarlo. */
    val profileChanged: Boolean,
)

/**
 * Reduce la calidad del video SOLO ante avisos térmicos reales del sistema
 * (PowerManager thermal status), nunca por la temperatura de batería sola.
 *
 * - NONE/LIGHT/MODERATE: calidad elegida por el usuario.
 * - SEVERE: un escalón abajo (4K30 → 1080p30, 1080p30 → 1080p24).
 * - CRITICAL: dos escalones abajo.
 * - EMERGENCY/SHUTDOWN: detener la grabación.
 *
 * Bajar es inmediato. Subir es gradual (un escalón cada [recoverAfterMs] con el estado
 * estable) para no alternar calidades: cada cambio reinicia la cámara y deja un hueco.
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
        lastProfile = profileFor(currentSteps)
    }

    fun update(status: ThermalStatus, nowMs: Long): ThermalDecision {
        val target = targetSteps(status)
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

        val profile = profileFor(currentSteps)
        val changed = profile != lastProfile
        lastProfile = profile
        return ThermalDecision(
            status = status,
            profile = profile,
            stepsDown = currentSteps,
            aiAllowed = status < ThermalStatus.CRITICAL,
            aiThrottled = status >= ThermalStatus.MODERATE,
            stopRecording = status >= ThermalStatus.EMERGENCY,
            profileChanged = changed,
        )
    }

    private fun targetSteps(status: ThermalStatus): Int = when (status) {
        ThermalStatus.NONE, ThermalStatus.LIGHT, ThermalStatus.MODERATE -> 0
        ThermalStatus.SEVERE -> 1
        else -> 2
    }

    private fun profileFor(steps: Int): VideoProfile {
        val ladder = VideoProfile.THERMAL_LADDER
        val start = ladder.indexOf(preferred).takeIf { it >= 0 } ?: return if (steps == 0) preferred else ladder.last()
        return ladder[minOf(start + steps, ladder.lastIndex)]
    }
}
