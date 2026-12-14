package dev.localdashcam.trips

import android.location.Location
import dev.localdashcam.core.trips.GeoFix
import dev.localdashcam.core.trips.TripAccumulator
import dev.localdashcam.core.trips.TripStats
import dev.localdashcam.data.AppDatabase
import dev.localdashcam.data.TripEntity
import dev.localdashcam.data.TripPointEntity
import dev.localdashcam.sensors.LocationTracker

/**
 * Lleva el viaje en curso: lo abre al empezar a grabar (o continúa el anterior si la pausa
 * fue corta), guarda la ruta resumida y actualiza distancia y velocidades.
 * Se usa siempre desde el mismo hilo (el principal) a través de corrutinas.
 */
class TripRecorder(private val db: AppDatabase) {

    private var trip: TripEntity? = null
    private var accumulator = TripAccumulator()
    private var lastSavedMs = 0L

    val currentTripId: Long? get() = trip?.id

    suspend fun start(now: Long = System.currentTimeMillis()) {
        val dao = db.trips()
        dao.deleteEmpty(before = now - TripAccumulator.RESUME_WINDOW_MS)
        val last = dao.latest()
        trip = if (last != null && now - last.endedAt <= TripAccumulator.RESUME_WINDOW_MS) {
            last
        } else {
            val t = TripEntity(startedAt = now, endedAt = now)
            t.copy(id = dao.insert(t))
        }
        val t = trip!!
        accumulator = TripAccumulator(TripStats(t.distanceM, t.maxSpeedKmh, t.movingMs))
        lastSavedMs = now
    }

    suspend fun onLocation(location: Location) {
        val t = trip ?: return
        val fix = GeoFix(
            timestampMs = System.currentTimeMillis(),
            latitude = location.latitude,
            longitude = location.longitude,
            speedKmh = LocationTracker.speedKmh(location),
            accuracyM = if (location.hasAccuracy()) location.accuracy else null,
        )
        if (accumulator.add(fix)) {
            db.trips().insertPoint(
                TripPointEntity(
                    tripId = t.id, timestamp = fix.timestampMs,
                    latitude = fix.latitude, longitude = fix.longitude, speedKmh = fix.speedKmh,
                ),
            )
        }
        if (fix.timestampMs - lastSavedMs >= SAVE_EVERY_MS) save(fix.timestampMs)
    }

    /** También se llama sin GPS (cada tanto) para que la hora de fin del viaje avance. */
    suspend fun save(now: Long = System.currentTimeMillis()) {
        val t = trip ?: return
        val s = accumulator.stats
        val updated = t.copy(endedAt = now, distanceM = s.distanceM, maxSpeedKmh = s.maxSpeedKmh, movingMs = s.movingMs)
        db.trips().update(updated)
        trip = updated
        lastSavedMs = now
    }

    suspend fun stop() {
        save()
        trip = null
    }

    companion object {
        private const val SAVE_EVERY_MS = 30_000L
    }
}
