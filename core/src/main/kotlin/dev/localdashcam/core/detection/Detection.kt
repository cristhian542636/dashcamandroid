package dev.localdashcam.core.detection

import kotlin.math.max
import kotlin.math.min

/** Clases COCO que nos interesan, con su ancho real típico (para estimar distancia). */
enum class DetectionClass(val cocoId: Int, val label: String, val typicalWidthM: Double, val isRoadUser: Boolean) {
    PERSON(0, "Peatón", 0.5, true),
    BICYCLE(1, "Bicicleta", 0.6, true),
    CAR(2, "Auto", 1.8, true),
    MOTORCYCLE(3, "Moto", 0.8, true),
    BUS(5, "Bus", 2.5, true),
    TRUCK(7, "Camión", 2.5, true),
    TRAFFIC_LIGHT(9, "Semáforo", 0.35, false);

    /** Autos, buses y camiones se confunden entre sí cuadro a cuadro: misma familia para seguirlos. */
    val family: Int get() = if (this == CAR || this == BUS || this == TRUCK) CAR.cocoId else cocoId

    companion object {
        private val byCoco = entries.associateBy { it.cocoId }
        fun fromCoco(id: Int): DetectionClass? = byCoco[id]
    }
}

/** Caja en coordenadas normalizadas de la imagen original (0..1). */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2
    val area: Float get() = max(0f, width) * max(0f, height)

    fun iou(o: Box): Float {
        val iw = min(right, o.right) - max(left, o.left)
        val ih = min(bottom, o.bottom) - max(top, o.top)
        if (iw <= 0 || ih <= 0) return 0f
        val inter = iw * ih
        return inter / (area + o.area - inter)
    }
}

data class Detection(val cls: DetectionClass, val score: Float, val box: Box)
