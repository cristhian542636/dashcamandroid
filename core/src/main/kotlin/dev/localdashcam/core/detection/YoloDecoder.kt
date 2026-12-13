package dev.localdashcam.core.detection

/**
 * Ajuste "letterbox": la imagen se escala manteniendo proporción y se centra en la entrada
 * del modelo (640x384) con bandas grises.
 */
data class Letterbox(val srcWidth: Int, val srcHeight: Int, val dstWidth: Int = 640, val dstHeight: Int = 384) {
    val scale: Float = minOf(dstWidth.toFloat() / srcWidth, dstHeight.toFloat() / srcHeight)
    val scaledWidth: Int = Math.round(srcWidth * scale)
    val scaledHeight: Int = Math.round(srcHeight * scale)
    val padX: Int = (dstWidth - scaledWidth) / 2
    val padY: Int = (dstHeight - scaledHeight) / 2

    /** Coordenada normalizada del modelo (0..1) → normalizada de la imagen original (0..1). */
    fun toSourceX(modelX: Float): Float = (modelX * dstWidth - padX) / scaledWidth
    fun toSourceY(modelY: Float): Float = (modelY * dstHeight - padY) / scaledHeight
}

/**
 * Decodifica la salida de YOLO11 exportada a LiteRT: [84, N] en orden fila-mayor
 * (filas 0-3: cx, cy, w, h normalizados; filas 4-83: puntaje por clase COCO con sigmoide).
 * Solo considera las clases de [DetectionClass] y aplica NMS por familia.
 */
class YoloDecoder(
    private val numAnchors: Int = 5040,
    var scoreThreshold: Float = 0.35f,
    private val iouThreshold: Float = 0.5f,
    private val maxDetections: Int = 40,
) {
    private val classes = DetectionClass.entries

    fun decode(output: FloatArray, letterbox: Letterbox): List<Detection> {
        require(output.size >= (4 + 80) * numAnchors) { "Salida de tamaño inesperado: ${output.size}" }
        val n = numAnchors
        val candidates = ArrayList<Detection>()
        for (i in 0 until n) {
            var best: DetectionClass? = null
            var bestScore = scoreThreshold
            for (c in classes) {
                val s = output[(4 + c.cocoId) * n + i]
                if (s > bestScore) {
                    bestScore = s
                    best = c
                }
            }
            if (best == null) continue
            val cx = output[i]
            val cy = output[n + i]
            val w = output[2 * n + i]
            val h = output[3 * n + i]
            val box = Box(
                letterbox.toSourceX(cx - w / 2).coerceIn(0f, 1f),
                letterbox.toSourceY(cy - h / 2).coerceIn(0f, 1f),
                letterbox.toSourceX(cx + w / 2).coerceIn(0f, 1f),
                letterbox.toSourceY(cy + h / 2).coerceIn(0f, 1f),
            )
            if (box.width > 0 && box.height > 0) candidates += Detection(best, bestScore, box)
        }
        return nms(candidates)
    }

    private fun nms(candidates: List<Detection>): List<Detection> {
        val sorted = candidates.sortedByDescending { it.score }
        val kept = ArrayList<Detection>()
        for (d in sorted) {
            if (kept.size >= maxDetections) break
            if (kept.none { it.cls.family == d.cls.family && it.box.iou(d.box) > iouThreshold }) kept += d
        }
        return kept
    }
}
