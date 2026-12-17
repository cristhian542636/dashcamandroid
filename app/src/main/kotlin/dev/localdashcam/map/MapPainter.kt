package dev.localdashcam.map

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import dev.localdashcam.core.map.MapDetail
import dev.localdashcam.core.map.MapScene
import dev.localdashcam.core.map.MapSceneBuilder
import dev.localdashcam.core.map.RoadClass
import dev.localdashcam.core.map.RoadMap
import dev.localdashcam.core.trips.RouteProjection

/**
 * Colores y grosores del mapa. Las medidas van en las unidades del lienzo final:
 * píxeles en pantalla, puntos en el PDF.
 */
class MapStyle(
    val color: (RoadClass) -> Int,
    val width: (RoadClass) -> Float,
    val labelColor: Int,
    val labelHalo: Int,
    val labelSize: Float,
    val labels: Boolean,
    val detail: MapDetail = MapDetail(),
) {
    companion object {
        /** Fondo oscuro de la app: calles apenas más claras que el fondo, carreteras en ámbar. */
        fun dark(density: Float, labels: Boolean = true) = MapStyle(
            color = {
                when (it) {
                    RoadClass.MOTORWAY, RoadClass.TRUNK -> 0xFF6E5A30.toInt()
                    RoadClass.PRIMARY -> 0xFF4A5363.toInt()
                    RoadClass.SECONDARY -> 0xFF3F4755.toInt()
                    RoadClass.TERTIARY -> 0xFF353C48.toInt()
                    RoadClass.LOCAL -> 0xFF2C333D.toInt()
                }
            },
            width = {
                density * when (it) {
                    RoadClass.MOTORWAY, RoadClass.TRUNK -> 3.5f
                    RoadClass.PRIMARY -> 3f
                    RoadClass.SECONDARY -> 2.5f
                    RoadClass.TERTIARY -> 2f
                    RoadClass.LOCAL -> 1.5f
                }
            },
            labelColor = 0xFF9AA3B0.toInt(),
            labelHalo = 0xFF161A20.toInt(),
            labelSize = 10f * density,
            labels = labels,
        )

        /** PDF (fondo blanco, en puntos): grises suaves para que la ruta resalte al imprimir. */
        fun light(labels: Boolean = true) = MapStyle(
            color = {
                when (it) {
                    RoadClass.MOTORWAY, RoadClass.TRUNK -> 0xFFF0C88A.toInt()
                    RoadClass.PRIMARY -> 0xFFC9C9C9.toInt()
                    RoadClass.SECONDARY -> 0xFFD2D2D2.toInt()
                    RoadClass.TERTIARY -> 0xFFDADADA.toInt()
                    RoadClass.LOCAL -> 0xFFE3E3E3.toInt()
                }
            },
            width = {
                when (it) {
                    RoadClass.MOTORWAY, RoadClass.TRUNK -> 2.2f
                    RoadClass.PRIMARY -> 1.8f
                    RoadClass.SECONDARY -> 1.5f
                    RoadClass.TERTIARY -> 1.2f
                    RoadClass.LOCAL -> 0.9f
                }
            },
            labelColor = 0xFF757575.toInt(),
            labelHalo = 0xFFFFFFFF.toInt(),
            labelSize = 4.5f,
            labels = labels,
            // En papel se ve más detalle: las calles aparecen antes.
            detail = MapDetail(localMaxMpp = 9.0, tertiaryMaxMpp = 20.0, secondaryMaxMpp = 50.0, maxLabels = 40),
        )
    }
}

/** Arma y dibuja el fondo de calles sobre un Canvas de Android (pantalla o PDF). */
object MapPainter {

    // Texto con posiciones sin redondear: a 4-5 pt (PDF) o girado se ve parejo.
    private fun textPaint(style: MapStyle) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        textSize = style.labelSize
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }

    /** Escena para la zona visible (en coordenadas de [proj]) con el zoom actual. */
    fun scene(
        map: RoadMap,
        proj: RouteProjection,
        left: Float, top: Float, right: Float, bottom: Float,
        zoom: Float,
        style: MapStyle,
        pixelScale: Float = 1f,
    ): MapScene {
        val paint = textPaint(style)
        return MapSceneBuilder.build(
            map, proj, left, top, right, bottom,
            zoom = zoom * pixelScale,
            detail = style.detail,
            measure = if (style.labels) { t -> paint.measureText(t) * pixelScale } else null,
            labelHeightPx = style.labelSize * pixelScale,
        )
    }

    /**
     * Dibuja la escena. [zoom] es el aumento que se aplica después (graphicsLayer): los
     * grosores y el texto se dividen por él para verse siempre del mismo tamaño.
     */
    fun draw(canvas: Canvas, scene: MapScene, style: MapStyle, zoom: Float = 1f) {
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            setStyle(Paint.Style.STROKE)
            strokeCap = Paint.Cap.ROUND
        }
        for (cls in RoadClass.entries.reversed()) {
            val segments = scene.lines[cls] ?: continue
            if (segments.isEmpty()) continue
            line.color = style.color(cls)
            line.strokeWidth = style.width(cls) / zoom
            canvas.drawLines(segments, line)
        }
        if (scene.labels.isEmpty()) return
        val text = textPaint(style).apply { textSize = style.labelSize / zoom }
        val halo = textPaint(style).apply {
            textSize = style.labelSize / zoom
            setStyle(Paint.Style.STROKE)
            strokeWidth = style.labelSize / 4f / zoom
            color = style.labelHalo
        }
        text.color = style.labelColor
        val dy = -(text.ascent() + text.descent()) / 2
        for (l in scene.labels) {
            canvas.save()
            canvas.translate(l.x, l.y)
            canvas.rotate(l.angleDeg)
            canvas.drawText(l.text, 0f, dy, halo)
            canvas.drawText(l.text, 0f, dy, text)
            canvas.restore()
        }
    }
}
