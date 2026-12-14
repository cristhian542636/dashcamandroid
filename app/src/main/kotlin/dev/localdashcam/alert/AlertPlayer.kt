package dev.localdashcam.alert

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import dev.localdashcam.core.alert.AlertTone
import dev.localdashcam.core.alert.Beep

/**
 * Reproduce el aviso de colisión por la salida de audio activa: si el celular está conectado
 * al auto por Bluetooth, suena por los parlantes del auto; si no, por el parlante del celular.
 *
 * Se usa el "uso" de audio de indicaciones de navegación (como Google Maps/Waze): Android lo
 * enruta al auto y baja (no pausa) la música mientras suena. El volumen es el de multimedia.
 */
class AlertPlayer(context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { }
        .build()

    private var track: AudioTrack? = null
    private var playingUntil = 0L

    /** Cierto si el volumen multimedia está en 0 (el aviso no se escucharía). */
    val isMuted: Boolean get() = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0

    /** Hay una salida Bluetooth de audio (A2DP) conectada: probablemente el auto. */
    val isBluetoothOutput: Boolean
        get() = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in bluetoothTypes }

    private val bluetoothTypes: Set<Int> = buildSet {
        add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
            add(AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
    }

    private var playingUrgent = false

    /**
     * Suena un aviso. Si ya hay uno sonando no lo superpone, salvo que este sea urgente
     * (colisión), que interrumpe a los demás. Llamar desde el hilo principal.
     */
    fun play(beeps: List<Beep> = AlertTone.COLLISION, urgent: Boolean = beeps === AlertTone.COLLISION) {
        val now = SystemClock.elapsedRealtime()
        if (now < playingUntil && (!urgent || playingUrgent)) return
        val lead = if (isBluetoothOutput) BT_LEAD_SILENCE_MS else 0
        val durationMs = AlertTone.durationMs(beeps, leadSilenceMs = lead)
        try {
            release()
            playingUrgent = urgent
            val pcm = AlertTone.synthesize(SAMPLE_RATE, beeps, leadSilenceMs = lead)
            val t = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            t.write(pcm, 0, pcm.size)
            audioManager.requestAudioFocus(focusRequest)
            t.play()
            track = t
            playingUntil = now + durationMs
            handler.postDelayed({ finish(t) }, durationMs + 150L)
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo reproducir el aviso", e)
            audioManager.abandonAudioFocusRequest(focusRequest)
        }
    }

    private fun finish(t: AudioTrack) {
        if (track !== t) return
        release()
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    fun release() {
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
    }

    companion object {
        private const val TAG = "AlertPlayer"
        private const val SAMPLE_RATE = 48_000
        private const val BT_LEAD_SILENCE_MS = 250
    }
}
