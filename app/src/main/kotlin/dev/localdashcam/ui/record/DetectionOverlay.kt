package dev.localdashcam.ui.record

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import dev.localdashcam.ai.AiObject
import dev.localdashcam.ai.AiState
import dev.localdashcam.core.detection.DetectionClass
import dev.localdashcam.core.detection.LightColor
import dev.localdashcam.core.detection.ForwardCollisionEstimator
import java.util.Locale

/**
 * Modo depuración: dibuja sobre la vista previa las cajas detectadas (clase, distancia
 * estimada y tiempo a colisión) y el trapecio del carril propio que usa el aviso.
 * Las coordenadas de la IA son normalizadas al cuadro derecho; la vista previa usa
 * FIT_CENTER, así que basta con encajar el mismo aspecto en el lienzo.
 */
@Composable
fun DetectionOverlay(ai: AiState, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    Canvas(modifier) {
        if (ai.frameWidth <= 0 || ai.frameHeight <= 0) return@Canvas
        val content = fitCenter(size, ai.frameWidth.toFloat() / ai.frameHeight)
        fun x(v: Float) = content.left + v * content.width
        fun y(v: Float) = content.top + v * content.height

        // Carril propio: del horizonte (casi un punto) al borde inferior.
        val lane = ai.lane
        val top = y(lane.horizonY.toFloat())
        val bottom = y(1f)
        val cx = lane.laneCenterX.toFloat()
        val topHalf = ForwardCollisionEstimator.MIN_HALF_WIDTH.toFloat()
        val bottomHalf = lane.laneHalfWidthBottom.toFloat()
        val path = Path().apply {
            moveTo(x(cx - topHalf), top)
            lineTo(x(cx + topHalf), top)
            lineTo(x(cx + bottomHalf), bottom)
            lineTo(x(cx - bottomHalf), bottom)
            close()
        }
        drawPath(path, LANE.copy(alpha = 0.15f))
        drawPath(path, LANE, style = Stroke(width = 2f))
        drawLine(LANE.copy(alpha = 0.5f), Offset(content.left, top), Offset(content.right, top), strokeWidth = 1f)

        // Líneas de carril detectadas (Fase 3): blancas punteadas.
        ai.laneEstimate?.let { est ->
            val y0 = lane.horizonY.toFloat() + (1f - lane.horizonY.toFloat()) * 0.2f
            for (l in listOfNotNull(est.left, est.right)) {
                drawLine(
                    Color.White, Offset(x(l.xAt(y0)), y(y0)), Offset(x(l.xAt(1f)), y(1f)),
                    strokeWidth = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f)),
                )
            }
            est.offset?.let { off ->
                val t = measurer.measure(String.format(Locale.getDefault(), "carril %+.2f", off), labelStyle.copy(color = Color.White))
                drawText(t, topLeft = Offset(x(lane.laneCenterX.toFloat()) - t.size.width / 2, y(0.97f) - t.size.height))
            }
        }

        // Anillos rojos encontrados y lo que leyó el clasificador.
        for (sgn in ai.signs) {
            val r = Rect(x(sgn.box.left), y(sgn.box.top), x(sgn.box.right), y(sgn.box.bottom))
            drawRect(SIGN, r.topLeft, r.size, style = Stroke(width = 3f))
            val text = (sgn.kmh?.toString() ?: "no") + String.format(Locale.getDefault(), " %.0f%%", sgn.probability * 100)
            val layout = measurer.measure(text, labelStyle)
            val ly = (r.bottom).coerceAtMost(content.bottom - layout.size.height)
            drawRect(SIGN, Offset(r.left, ly), Size(layout.size.width + 8f, layout.size.height.toFloat()))
            drawText(layout, topLeft = Offset(r.left + 4f, ly))
        }

        for (o in ai.objects) {
            val color = colorFor(o)
            val r = Rect(x(o.box.left), y(o.box.top), x(o.box.right), y(o.box.bottom))
            drawRect(color, r.topLeft, r.size, style = Stroke(width = if (o.danger) 6f else 3f))
            val text = label(o)
            val layout = measurer.measure(text, labelStyle)
            val ly = (r.top - layout.size.height).coerceAtLeast(content.top)
            drawRect(color, Offset(r.left, ly), Size(layout.size.width + 8f, layout.size.height.toFloat()))
            drawText(layout, topLeft = Offset(r.left + 4f, ly))
        }
    }
}

private val LANE = Color(0xFF00E676)
private val DANGER = Color(0xFFFF1744)
private val IN_PATH = Color(0xFFFFC400)
private val OTHER = Color(0xFF40C4FF)
private val LIGHT = Color(0xFFE040FB)
private val SIGN = Color(0xFFFFFFFF)

private fun colorFor(o: AiObject): Color = when {
    o.danger -> DANGER
    o.cls == DetectionClass.TRAFFIC_LIGHT -> LIGHT
    o.inPath -> IN_PATH
    else -> OTHER
}

private fun label(o: AiObject): String = buildString {
    append(o.cls.label)
    o.distanceM?.let { append(String.format(Locale.getDefault(), " %.0f m", it)) }
    o.ttcS?.let { if (it < 10) append(String.format(Locale.getDefault(), " · %.1f s", it)) }
    when (o.lightColor) {
        LightColor.RED -> append(" rojo")
        LightColor.YELLOW -> append(" ámbar")
        LightColor.GREEN -> append(" verde")
        else -> {}
    }
}

/** Rectángulo que ocupa un contenido de cierto aspecto encajado (FIT_CENTER) en [container]. */
internal fun fitCenter(container: Size, aspect: Float): Rect {
    val containerAspect = container.width / container.height
    return if (containerAspect > aspect) {
        val w = container.height * aspect
        val left = (container.width - w) / 2
        Rect(left, 0f, left + w, container.height)
    } else {
        val h = container.width / aspect
        val top = (container.height - h) / 2
        Rect(0f, top, container.width, top + h)
    }
}
