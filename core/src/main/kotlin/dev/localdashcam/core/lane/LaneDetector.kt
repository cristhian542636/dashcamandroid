package dev.localdashcam.core.lane

import dev.localdashcam.core.detection.PlanarFrame
import kotlin.math.abs
import kotlin.math.max

/** Recta en coordenadas normalizadas del cuadro: x = slope * y + intercept. */
data class LaneLine(val slope: Float, val intercept: Float, val support: Int) {
    fun xAt(y: Float): Float = slope * y + intercept
}

/** Lo que se ve del carril en un cuadro. */
data class LaneEstimate(
    val left: LaneLine?,
    val right: LaneLine?,
    /**
     * Posición del auto dentro del carril: 0 = centrado, ±0,5 = sobre la línea
     * (negativo = hacia la izquierda). null si no se pudo estimar.
     */
    val offset: Float?,
    /** Ancho del carril abajo del cuadro, en fracción del ancho de la imagen. */
    val widthAtBottom: Float?,
)

/**
 * Detección clásica de líneas de carril (sin modelo): busca, fila por fila en la zona baja
 * de la imagen, "crestas" de pintura más clara que el asfalto a ambos lados, toma la más
 * cercana al auto en cada lado y ajusta una recta descartando puntos sueltos.
 * Funciona con pintura blanca o amarilla visible; con líneas gastadas simplemente no estima.
 */
class LaneDetector(
    private val minContrast: Float = 0.10f,
    private val minPaint: Float = 0.40f,
) {
    private var widthEma: Float? = null

    fun detect(frame: PlanarFrame, horizonY: Float, vehicleX: Float): LaneEstimate {
        val topN = horizonY + (1f - horizonY) * ROI_START
        val y0 = frame.py(topN)
        val y1 = frame.py(ROI_END)
        val xStart = frame.px(0f)
        val xEnd = frame.px(1f)
        val vx = frame.px(vehicleX)
        val leftPts = ArrayList<FloatArray>()
        val rightPts = ArrayList<FloatArray>()
        var rows = 0

        var y = y0
        while (y <= y1) {
            rows++
            // La pintura se ve más ancha cerca del auto: la ventana de contraste crece con la fila.
            val t = (y - y0).toFloat() / max(1, y1 - y0)
            val k = (3 + 9 * t).toInt()
            var bestLeft = -1
            var bestRight = -1
            var x = xStart + k
            var runStart = -1
            while (x < xEnd - k) {
                val p = frame.paint(x, y)
                val ridge = p >= minPaint &&
                    p - (frame.paint(x - k, y) + frame.paint(x + k, y)) * 0.5f >= minContrast
                if (ridge && runStart < 0) runStart = x
                if ((!ridge || x == xEnd - k - 1) && runStart >= 0) {
                    val runEnd = x - 1
                    if (runEnd - runStart <= 3 * k) {
                        val c = (runStart + runEnd) / 2
                        if (c < vx) bestLeft = c else if (bestRight < 0) bestRight = c
                    }
                    runStart = -1
                }
                x++
            }
            val ny = (y - frame.letterbox.padY).toFloat() / frame.contentHeight
            if (bestLeft >= 0) leftPts.add(floatArrayOf(ny, (bestLeft - frame.letterbox.padX).toFloat() / frame.contentWidth))
            if (bestRight >= 0) rightPts.add(floatArrayOf(ny, (bestRight - frame.letterbox.padX).toFloat() / frame.contentWidth))
            y += ROW_STEP
        }

        val minSupport = max(MIN_POINTS, (rows * MIN_ROW_SHARE).toInt())
        val left = fit(leftPts, minSupport)?.takeIf { it.slope < -0.05f }
        val right = fit(rightPts, minSupport)?.takeIf { it.slope > 0.05f }

        val xl = left?.xAt(1f)
        val xr = right?.xAt(1f)
        var width: Float? = null
        if (xl != null && xr != null && xr > xl) {
            width = xr - xl
            if (width in 0.25f..2.0f) widthEma = widthEma?.let { it * 0.9f + width!! * 0.1f } ?: width
        }
        val w = widthEma
        val offset = when {
            xl != null && xr != null && width != null && width > 0.25f -> (vehicleX - (xl + xr) / 2) / width
            xl != null && w != null -> (vehicleX - (xl + w / 2)) / w
            xr != null && w != null -> (vehicleX - (xr - w / 2)) / w
            else -> null
        }
        return LaneEstimate(left, right, offset?.coerceIn(-1f, 1f), width ?: w)
    }

    /** Mínimos cuadrados de x sobre y, con dos pasadas descartando puntos lejanos. */
    private fun fit(points: List<FloatArray>, minSupport: Int): LaneLine? {
        var pts = points
        var line: LaneLine? = null
        repeat(3) {
            if (pts.size < minSupport) return null
            var sy = 0.0; var sx = 0.0; var syy = 0.0; var sxy = 0.0
            for (p in pts) { sy += p[0]; sx += p[1]; syy += p[0] * p[0]; sxy += p[0] * p[1] }
            val n = pts.size
            val den = n * syy - sy * sy
            if (abs(den) < 1e-9) return null
            val slope = ((n * sxy - sy * sx) / den).toFloat()
            val intercept = ((sx - slope * sy) / n).toFloat()
            line = LaneLine(slope, intercept, n)
            val l = line!!
            pts = pts.filter { abs(l.xAt(it[0]) - it[1]) <= MAX_RESIDUAL }
        }
        return line?.copy(support = pts.size)?.takeIf { pts.size >= minSupport }
    }

    fun reset() {
        widthEma = null
    }

    companion object {
        /** La zona útil empieza a este porcentaje entre el horizonte y el borde inferior. */
        const val ROI_START = 0.2f
        /** Se evita el último 6% (capó o tablero). */
        const val ROI_END = 0.94f
        const val ROW_STEP = 3
        const val MIN_POINTS = 6
        const val MIN_ROW_SHARE = 0.3f
        const val MAX_RESIDUAL = 0.03f
    }
}
