package dev.localdashcam.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import dev.localdashcam.core.impact.ImpactDetector
import dev.localdashcam.core.impact.ImpactEvent
import dev.localdashcam.core.impact.ImpactThresholds
import dev.localdashcam.core.impact.Vec3

/**
 * Lee el acelerómetro a ~100 Hz en un hilo propio y alimenta [ImpactDetector].
 * Usa TYPE_LINEAR_ACCELERATION (sin gravedad) + TYPE_GRAVITY; si el celular no los tiene,
 * estima la gravedad con un filtro paso bajo sobre el acelerómetro crudo.
 *
 * Los tiempos del detector usan el reloj monotónico (elapsedRealtime), no la hora del día.
 */
class ImpactMonitor(
    context: Context,
    thresholds: ImpactThresholds,
    private val onEvent: (ImpactEvent) -> Unit,
) : SensorEventListener {

    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val linearSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val rawSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val detector = ImpactDetector(thresholds)
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var gravity: Vec3? = null
    private var lowPass = DoubleArray(3)
    private var lowPassReady = false

    val available: Boolean get() = linearSensor != null || rawSensor != null

    fun start() {
        if (thread != null || !available) return
        val t = HandlerThread("impact-sensors").apply { start() }
        val h = Handler(t.looper)
        thread = t
        handler = h
        if (linearSensor != null) {
            sensorManager.registerListener(this, linearSensor, SAMPLING_US, h)
            gravitySensor?.let { sensorManager.registerListener(this, it, SAMPLING_US, h) }
        } else {
            sensorManager.registerListener(this, rawSensor, SAMPLING_US, h)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        thread?.quitSafely()
        thread = null
        handler = null
        gravity = null
        lowPassReady = false
    }

    fun updateThresholds(thresholds: ImpactThresholds) {
        handler?.post { detector.thresholds = thresholds } ?: run { detector.thresholds = thresholds }
    }

    /** Velocidad GPS para confirmar frenadas. */
    fun onSpeed(speedKmh: Float) {
        val now = SystemClock.elapsedRealtime()
        handler?.post { detector.onSpeed(now, speedKmh.toDouble())?.let(onEvent) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val tMs = event.timestamp / 1_000_000
        val v = event.values
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> gravity = Vec3(v[0].toDouble(), v[1].toDouble(), v[2].toDouble())
            Sensor.TYPE_LINEAR_ACCELERATION ->
                detector.onAcceleration(tMs, Vec3(v[0].toDouble(), v[1].toDouble(), v[2].toDouble()), gravity)
                    .forEach(onEvent)
            Sensor.TYPE_ACCELEROMETER -> {
                if (!lowPassReady) {
                    lowPass = doubleArrayOf(v[0].toDouble(), v[1].toDouble(), v[2].toDouble())
                    lowPassReady = true
                }
                for (i in 0..2) lowPass[i] += LOW_PASS_ALPHA * (v[i] - lowPass[i])
                val g = Vec3(lowPass[0], lowPass[1], lowPass[2])
                val linear = Vec3(v[0] - g.x, v[1] - g.y, v[2] - g.z)
                detector.onAcceleration(tMs, linear, g).forEach(onEvent)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val SAMPLING_US = 10_000 // 100 Hz (no requiere HIGH_SAMPLING_RATE_SENSORS)
        const val LOW_PASS_ALPHA = 0.02
    }
}
