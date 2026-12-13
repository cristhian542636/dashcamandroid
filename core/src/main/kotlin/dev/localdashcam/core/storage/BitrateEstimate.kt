package dev.localdashcam.core.storage

import dev.localdashcam.core.model.Resolution

/**
 * Bitrate aproximado para reservar espacio antes de cada segmento cuando el usuario deja
 * el bitrate en "automático". Valores algo altos a propósito (mejor sobrar que faltar).
 */
object BitrateEstimate {
    private const val AUDIO_BPS = 256_000L

    fun bitsPerSecond(resolution: Resolution, userBitrateMbps: Int, audio: Boolean): Long {
        val video = if (userBitrateMbps > 0) userBitrateMbps * 1_000_000L else when (resolution) {
            Resolution.HD -> 10_000_000L
            Resolution.FHD -> 20_000_000L
            Resolution.UHD -> 56_000_000L
        }
        return video + if (audio) AUDIO_BPS else 0
    }
}
