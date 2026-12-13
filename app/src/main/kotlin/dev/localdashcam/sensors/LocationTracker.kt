package dev.localdashcam.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import dev.localdashcam.util.Permissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * GPS del sistema a 1 Hz. En un auto el proveedor GPS basta; así no dependemos de
 * Google Play Services.
 */
class LocationTracker(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    private val _location = MutableStateFlow<Location?>(null)
    val location: StateFlow<Location?> = _location

    // Se implementan todos los métodos: en Android 10 no tienen implementación por defecto.
    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            _location.value = location
        }

        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Requerido en API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private var started = false

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (started) return true
        if (!Permissions.hasFineLocation(context)) return false
        if (!manager.allProviders.contains(LocationManager.GPS_PROVIDER)) return false
        manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, listener, Looper.getMainLooper())
        started = true
        return true
    }

    fun stop() {
        if (!started) return
        manager.removeUpdates(listener)
        started = false
        _location.value = null
    }

    /** Ubicación reciente (≤ 5 s); si no, null (sin señal, túnel, estacionamiento techado). */
    fun fresh(): Location? = _location.value?.takeIf {
        SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos <= FRESH_NANOS
    }

    companion object {
        private const val FRESH_NANOS = 5_000_000_000L

        fun speedKmh(location: Location?): Float? =
            location?.takeIf { it.hasSpeed() }?.let { it.speed * 3.6f }
    }
}
