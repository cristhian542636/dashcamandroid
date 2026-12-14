package dev.localdashcam.ui.trips

import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.localdashcam.data.TripEntity
import dev.localdashcam.ui.common.Format
import java.util.Locale

object TripFormat {
    fun km(meters: Double): String = String.format(Locale.getDefault(), "%.1f km", meters / 1000)

    fun summaryLine(t: TripEntity): String =
        "${Format.duration(t.endedAt - t.startedAt)} · ${km(t.distanceM)} · " +
            "prom. ${t.averageKmh.toInt()} km/h · máx. ${t.maxSpeedKmh.toInt()} km/h"

    /**
     * Abre el punto en Google Maps (u otra app de mapas). Esa otra app sí usa internet;
     * la dashcam solo le pasa las coordenadas cuando tú lo pides.
     */
    fun openInMaps(context: Context, latitude: Double, longitude: Double, label: String) {
        val lat = String.format(Locale.US, "%.6f", latitude)
        val lon = String.format(Locale.US, "%.6f", longitude)
        val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(label)})")
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }

    fun mapsLink(latitude: Double, longitude: Double): String =
        String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", latitude, longitude)
}
