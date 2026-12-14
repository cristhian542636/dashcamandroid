package dev.localdashcam.core.alert

import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Un pitido: frecuencia, duración y silencio después. */
data class Beep(val frequencyHz: Double, val durationMs: Int, val gapAfterMs: Int)

/**
 * Sonido del aviso de colisión: tres pitidos cortos y agudos alternando dos tonos,
 * fácil de distinguir de la música y de los avisos del navegador.
 * Genera PCM 16 bits mono, con rampas cortas para que no "chasquee" en los parlantes.
 */
object AlertTone {

    val COLLISION: List<Beep> = listOf(
        Beep(1_400.0, 110, 50),
        Beep(1_900.0, 110, 50),
        Beep(1_400.0, 110, 50),
        Beep(1_900.0, 160, 0),
    )

    /** Salida de carril: dos tonos graves, distintos del de colisión. */
    val LANE: List<Beep> = listOf(Beep(700.0, 170, 80), Beep(700.0, 170, 0))

    /** Semáforo en verde / el de adelante arrancó: "ding-dong" suave y ascendente. */
    val GO: List<Beep> = listOf(Beep(660.0, 160, 40), Beep(990.0, 220, 0))

    /** Exceso de velocidad: tres pitidos cortos medios. */
    val OVERSPEED: List<Beep> = listOf(Beep(1_100.0, 90, 70), Beep(1_100.0, 90, 70), Beep(1_100.0, 90, 0))

    private const val RAMP_MS = 6
    private const val AMPLITUDE = 0.85

    /**
     * @param leadSilenceMs silencio inicial: en Bluetooth, el auto suele cortar el comienzo
     *        del audio mientras "despierta" el enlace.
     */
    fun synthesize(sampleRate: Int, beeps: List<Beep> = COLLISION, leadSilenceMs: Int = 0): ShortArray {
        val totalMs = leadSilenceMs + beeps.sumOf { it.durationMs + it.gapAfterMs }
        val out = ShortArray(samples(sampleRate, totalMs))
        var pos = samples(sampleRate, leadSilenceMs)
        val ramp = samples(sampleRate, RAMP_MS)
        for (beep in beeps) {
            val n = samples(sampleRate, beep.durationMs)
            for (i in 0 until n) {
                val envelope = min(1.0, min(i, n - 1 - i).toDouble() / ramp)
                val v = sin(2 * PI * beep.frequencyHz * i / sampleRate) * envelope * AMPLITUDE
                out[pos + i] = (v * Short.MAX_VALUE).toInt().toShort()
            }
            pos += n + samples(sampleRate, beep.gapAfterMs)
        }
        return out
    }

    fun durationMs(beeps: List<Beep> = COLLISION, leadSilenceMs: Int = 0): Int =
        leadSilenceMs + beeps.sumOf { it.durationMs + it.gapAfterMs }

    private fun samples(sampleRate: Int, ms: Int) = (sampleRate.toLong() * ms / 1000).toInt()
}
