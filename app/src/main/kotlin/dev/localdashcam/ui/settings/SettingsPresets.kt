package dev.localdashcam.ui.settings

import dev.localdashcam.core.model.Resolution
import dev.localdashcam.core.model.VideoCodec
import dev.localdashcam.data.Settings

/**
 * Ajustes en palabras simples: cada nivel es una combinación de los valores técnicos.
 * Si los valores no coinciden con ningún nivel (los cambiaste en "Opciones avanzadas"),
 * se muestra "Personalizada" (null).
 */
object SettingsPresets {

    enum class Quality(val label: String) { NORMAL("Normal"), HIGH("Alta"), MAX("Máxima") }
    enum class Level(val label: String) { LOW("Baja"), MEDIUM("Media"), HIGH("Alta") }
    enum class Timing(val label: String) { EARLY("Antes"), NORMAL("Normal"), LATE("Justo a tiempo") }

    private fun codec(hevc: Boolean) = if (hevc) VideoCodec.H265 else VideoCodec.H264

    fun apply(q: Quality, s: Settings, hevc: Boolean): Settings = when (q) {
        Quality.NORMAL -> s.copy(resolution = Resolution.FHD, codec = VideoCodec.H264, bitrateMbps = 0)
        Quality.HIGH -> s.copy(resolution = Resolution.FHD, codec = codec(hevc), bitrateMbps = 24)
        Quality.MAX -> s.copy(resolution = Resolution.UHD, codec = codec(hevc), bitrateMbps = 0)
    }

    fun quality(s: Settings, hevc: Boolean): Quality? = Quality.entries.firstOrNull { apply(it, s, hevc) == s }

    /** Golpes: (umbral de golpe en g, umbral de frenada en g). Más sensible = umbral más bajo. */
    private val impact = mapOf(
        Level.LOW to (3.5f to 0.8f),
        Level.MEDIUM to (2.5f to 0.6f),
        Level.HIGH to (1.8f to 0.45f),
    )

    fun apply(l: Level, s: Settings): Settings = impact.getValue(l).let { (g, b) -> s.copy(impactG = g, brakeG = b) }

    fun sensitivity(s: Settings): Level? = impact.entries.firstOrNull { (_, v) -> v.first == s.impactG && v.second == s.brakeG }?.key

    /** Aviso de choque: segundos antes del choque estimado. */
    private val ttc = mapOf(Timing.EARLY to 2.5f, Timing.NORMAL to 2.0f, Timing.LATE to 1.5f)

    fun apply(t: Timing, s: Settings): Settings = s.copy(ttcThresholdS = ttc.getValue(t))

    fun timing(s: Settings): Timing? = ttc.entries.firstOrNull { it.value == s.ttcThresholdS }?.key
}
