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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.localdashcam.core.map.MapScene
import dev.localdashcam.core.trips.RouteProjection
import dev.localdashcam.map.MapPainter
import dev.localdashcam.map.MapStyle
import dev.localdashcam.map.RoadMapStore
import dev.localdashcam.ui.gallery.Thumbnails
import dev.localdashcam.ui.theme.Accent
import dev.localdashcam.ui.theme.Card2
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.OkGreen
import dev.localdashcam.ui.theme.RecordRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Punto de una ruta (latitud, longitud). */
data class GeoPoint(val lat: Double, val lon: Double)

/** Miniatura del recorrido sobre las avenidas del mapa de la app (sin nombres, sin Internet). */
@Composable
fun MiniRoute(points: List<GeoPoint>, modifier: Modifier = Modifier) {
    Box(modifier.background(Card2), contentAlignment = Alignment.Center) {
        if (points.size < 2) {
            Icon(Icons.Filled.Videocam, null, tint = Muted.copy(alpha = 0.4f))
            return@Box
        }
        val context = LocalContext.current
        val density = LocalDensity.current.density
        val style = remember(density) { MapStyle.dark(density, labels = false) }
        var size by remember { mutableStateOf(IntSize.Zero) }
        val pad = 12 * density
        val scene by produceState(MapScene.EMPTY, points, size) {
            if (size.width <= 0) return@produceState
            val map = RoadMapStore.get(context) ?: return@produceState
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            value = withContext(Dispatchers.Default) {
                MapPainter.scene(map, miniProjection(points, w, h, pad), 0f, 0f, w, h, 1f, style)
            }
        }
        Canvas(Modifier.matchParentSize().onSizeChanged { size = it }) {
            drawIntoCanvas { MapPainter.draw(it.nativeCanvas, scene, style) }
            val proj = miniProjection(points, this.size.width, this.size.height, pad)
            fun at(i: Int) = Offset(proj.x(points[i].lon), proj.y(points[i].lat))
            val path = Path().apply {
                moveTo(at(0).x, at(0).y)
                for (i in 1 until points.size) at(i).let { lineTo(it.x, it.y) }
            }
            drawPath(path, Card2, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, Accent, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(OkGreen, 6.dp.toPx(), at(0))
            drawCircle(RecordRed, 6.dp.toPx(), at(points.lastIndex))
        }
    }
}

private fun miniProjection(points: List<GeoPoint>, w: Float, h: Float, pad: Float) =
    RouteProjection(points.map { it.lat }, points.map { it.lon }, w, h, padding = pad)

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
