package dev.localdashcam.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.localdashcam.ui.gallery.Thumbnails
import dev.localdashcam.ui.theme.Accent
import dev.localdashcam.ui.theme.Card2
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.OkGreen
import dev.localdashcam.ui.theme.RecordRed
import kotlin.math.cos
import kotlin.math.max

/** Punto de una ruta (latitud, longitud). */
data class GeoPoint(val lat: Double, val lon: Double)

/** Dibujo simple del recorrido (sin mapa de fondo: todo queda en el teléfono). */
@Composable
fun MiniRoute(points: List<GeoPoint>, modifier: Modifier = Modifier) {
    Box(modifier.background(Card2), contentAlignment = Alignment.Center) {
        if (points.size < 2) {
            Icon(Icons.Filled.Videocam, null, tint = Muted.copy(alpha = 0.4f))
            return@Box
        }
        Canvas(Modifier.matchParentSize()) {
            val k = cos(Math.toRadians(points.map { it.lat }.average()))
            val xs = points.map { it.lon * k }
            val ys = points.map { it.lat }
            val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
            val pad = 12.dp.toPx()
            val span = max(max(maxX - minX, maxY - minY), 1e-6)
            val scale = minOf((size.width - 2 * pad) / span, (size.height - 2 * pad) / span)
            val ox = (size.width - (maxX - minX) * scale) / 2
            val oy = (size.height - (maxY - minY) * scale) / 2
            fun at(i: Int) = Offset(
                (ox + (xs[i] - minX) * scale).toFloat(),
                (size.height - oy - (ys[i] - minY) * scale).toFloat(),
            )
            val path = Path().apply {
                moveTo(at(0).x, at(0).y)
                for (i in 1 until points.size) at(i).let { lineTo(it.x, it.y) }
            }
            drawPath(path, Accent, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(OkGreen, 6.dp.toPx(), at(0))
            drawCircle(RecordRed, 6.dp.toPx(), at(points.lastIndex))
        }
    }
}

/** Miniatura de un video; si no hay archivo (o en las capturas de prueba) muestra un ícono. */
@Composable
fun VideoThumb(path: String?, modifier: Modifier = Modifier) {
    val bmp: Bitmap? by produceState<Bitmap?>(null, path) { value = path?.let { Thumbnails.load(it) } }
    Box(modifier.background(Card2), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Filled.Videocam, null, tint = Muted.copy(alpha = 0.5f), modifier = Modifier.size(32.dp))
        }
    }
}
