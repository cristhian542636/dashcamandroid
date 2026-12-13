package dev.localdashcam.sensors

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dev.localdashcam.core.thermal.ThermalStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class BatterySnapshot(val temperatureC: Float?, val percent: Int?, val charging: Boolean?)

/**
 * Estado térmico del sistema (PowerManager, el mismo aviso que usa One UI para limitar apps)
 * y temperatura de batería. Solo el estado del sistema dispara reducciones de calidad.
 */
class ThermalMonitor(private val context: Context) {
    private val power = context.getSystemService(PowerManager::class.java)

    private val _status = MutableStateFlow(ThermalStatus.fromAndroid(power.currentThermalStatus))
    val status: StateFlow<ThermalStatus> = _status

    private val listener = PowerManager.OnThermalStatusChangedListener {
        _status.value = ThermalStatus.fromAndroid(it)
    }
    private var started = false

    fun start() {
        if (started) return
        _status.value = ThermalStatus.fromAndroid(power.currentThermalStatus)
        power.addThermalStatusListener(ContextCompat.getMainExecutor(context), listener)
        started = true
    }

    fun stop() {
        if (!started) return
        power.removeThermalStatusListener(listener)
        started = false
    }

    /** Margen térmico previsto a 10 s (1.0 = límite de reducción). null si no está disponible. */
    fun headroom(): Float? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            power.getThermalHeadroom(10).takeUnless { it.isNaN() }
        } else null

    fun battery(): BatterySnapshot {
        val intent: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return BatterySnapshot(null, null, null)
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE }?.let { it / 10f }
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else null
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        return BatterySnapshot(temp, percent, if (plugged < 0) null else plugged != 0)
    }
}
