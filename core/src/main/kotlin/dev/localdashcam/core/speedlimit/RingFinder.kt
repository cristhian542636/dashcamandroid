package dev.localdashcam.core.speedlimit

import java.nio.ByteBuffer
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Imagen RGB "derecha" (8 bits por canal, filas contiguas). */
class RgbImage(val width: Int, val height: Int, val data: ByteArray = ByteArray(width * height * 3)) {
    fun r(x: Int, y: Int): Int = data[(y * width + x) * 3].toInt() and 0xFF
    fun g(x: Int, y: Int): Int = data[(y * width + x) * 3 + 1].toInt() and 0xFF
    fun b(x: Int, y: Int): Int = data[(y * width + x) * 3 + 2].toInt() and 0xFF
    fun set(x: Int, y: Int, r: Int, g: Int, b: Int) {
        val i = (y * width + x) * 3
        data[i] = r.toByte(); data[i + 1] = g.toByte(); data[i + 2] = b.toByte()
    }

    companion object {
        /**
         * Copia una región (normalizada, del cuadro ya derecho) de un búfer RGBA de cámara,
         * aplicando la rotación. Así lo que sigue no se preocupa por la orientación del sensor.
         */
        fun fromRgba(
            rgba: ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int, rotationDegrees: Int,
            left: Float, top: Float, right: Float, bottom: Float,
            reuse: RgbImage? = null,
        ): RgbImage {
            val rotation = ((rotationDegrees % 360) + 360) % 360
            val swap = rotation == 90 || rotation == 270
            val uw = if (swap) height else width
            val uh = if (swap) width else height
            val x0 = (left * uw).toInt().coerceIn(0, uw - 1)
            val x1 = (right * uw).toInt().coerceIn(x0 + 1, uw)
            val y0 = (top * uh).toInt().coerceIn(0, uh - 1)
            val y1 = (bottom * uh).toInt().coerceIn(y0 + 1, uh)
            val out = reuse?.takeIf { it.width == x1 - x0 && it.height == y1 - y0 } ?: RgbImage(x1 - x0, y1 - y0)
            var o = 0
            for (uy in y0 until y1) for (ux in x0 until x1) {
                val sx: Int
                val sy: Int
                when (rotation) {
                    0 -> { sx = ux; sy = uy }
                    90 -> { sx = uy; sy = height - 1 - ux }
                    180 -> { sx = width - 1 - ux; sy = height - 1 - uy }
                    else -> { sx = width - 1 - uy; sy = ux }
                }
                val i = sy * rowStride + sx * pixelStride
                out.data[o++] = rgba.get(i); out.data[o++] = rgba.get(i + 1); out.data[o++] = rgba.get(i + 2)
            }
            return out
        }
    }
}

/** Caja de un anillo, en píxeles de la imagen analizada. */
data class RingBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Busca anillos rojos (señales de prohibición/velocidad máxima) con visión clásica:
 * píxeles rojos → componentes conexas → forma de anillo con centro claro y sin rojo.
 * Es una copia fiel de tools/speed_signs/ring_finder.py, con el que se entrenó el modelo.
 */
object RingFinder {
    const val SIZE = 32
    private const val MIN_RED = 70
    private const val MIN_RED_MARGIN = 40
    private const val MIN_BOX = 12
    private const val MAX_BOX = 220
    private const val INSET = 0.12f
    private const val MAX_RINGS = 6

    // Búferes reutilizados entre llamadas (solo se usa desde el hilo de la IA).
    private var scratchMask = BooleanArray(0)
    private var scratchVisited = BooleanArray(0)
    private var scratchStack = IntArray(0)
    private var scratchPts = IntArray(0)

    @Synchronized
    fun find(img: RgbImage): List<RingBox> {
        val w = img.width
        val h = img.height
        val n0 = w * h
        if (scratchMask.size < n0) {
            scratchMask = BooleanArray(n0); scratchVisited = BooleanArray(n0)
            scratchStack = IntArray(n0); scratchPts = IntArray(n0)
        } else {
            scratchVisited.fill(false, 0, n0)
        }
        val mask = scratchMask
        for (y in 0 until h) for (x in 0 until w) {
            val r = img.r(x, y)
            mask[y * w + x] = r >= MIN_RED && r - max(img.g(x, y), img.b(x, y)) >= MIN_RED_MARGIN
        }
        val visited = scratchVisited
        val stack = scratchStack
        val pts = scratchPts
        val found = ArrayList<RingBox>()
        for (start in 0 until n0) {
            if (!mask[start] || visited[start]) continue
            var sp = 0
            var n = 0
            stack[sp++] = start
            visited[start] = true
            var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = -1; var y1 = -1
            while (sp > 0) {
                val p = stack[--sp]
                pts[n++] = p
                val cx = p % w
                val cy = p / w
                x0 = min(x0, cx); x1 = max(x1, cx); y0 = min(y0, cy); y1 = max(y1, cy)
                for (dy in -1..1) {
                    val ny = cy + dy
                    if (ny < 0 || ny >= h) continue
                    for (dx in -1..1) {
                        val nx = cx + dx
                        if (nx < 0 || nx >= w) continue
                        val q = ny * w + nx
                        if (mask[q] && !visited[q]) {
                            visited[q] = true
                            stack[sp++] = q
                        }
                    }
                }
            }
            val box = RingBox(x0, y0, x1 + 1, y1 + 1)
            if (isRing(img, mask, box, pts, n)) {
                found.add(box)
                if (found.size >= MAX_RINGS) break
            }
        }
        return found
    }

    private fun isRing(img: RgbImage, mask: BooleanArray, b: RingBox, pts: IntArray, n: Int): Boolean {
        val w = b.width
        val h = b.height
        if (w < MIN_BOX || h < MIN_BOX || w > MAX_BOX || h > MAX_BOX) return false
        val aspect = w.toFloat() / h
        if (aspect < 0.5f || aspect > 1.5f) return false
        val fill = n.toFloat() / (w * h)
        if (fill < 0.08f || fill > 0.55f) return false
        // Píxeles en los cuatro lados: rodea el centro.
        val cx = (b.left + b.right) / 2f
        val cy = (b.top + b.bottom) / 2f
        var left = 0; var right = 0; var top = 0; var bottom = 0
        for (i in 0 until n) {
            val x = pts[i] % img.width
            val y = pts[i] / img.width
            if (x < cx - w * 0.25f) left++
            if (x > cx + w * 0.25f) right++
            if (y < cy - h * 0.25f) top++
            if (y > cy + h * 0.25f) bottom++
        }
        if (minOf(minOf(left, right), minOf(top, bottom)) < n * 0.1f) return false
        // Centro sin rojo y razonablemente claro.
        val ix0 = (b.left + w * 0.3f).toInt(); val ix1 = (b.right - w * 0.3f).toInt()
        val iy0 = (b.top + h * 0.3f).toInt(); val iy1 = (b.bottom - h * 0.3f).toInt()
        if (ix1 <= ix0 || iy1 <= iy0) return false
        var red = 0; var lum = 0.0; var count = 0
        for (y in iy0 until iy1) for (x in ix0 until ix1) {
            if (mask[y * img.width + x]) red++
            lum += (img.r(x, y) + img.g(x, y) + img.b(x, y)) / 3.0
            count++
        }
        if (red.toFloat() / count > 0.15f) return false
        return lum / count >= 60
    }

    /** Interior del anillo → 32x32 gris 0..1 con contraste normalizado (percentiles 2 y 98). */
    fun cropInterior(img: RgbImage, box: RingBox, out: FloatArray = FloatArray(SIZE * SIZE)): FloatArray {
        val bw = box.width.toFloat()
        val bh = box.height.toFloat()
        val x0 = box.left + bw * INSET
        val x1 = box.right - bw * INSET
        val y0 = box.top + bh * INSET
        val y1 = box.bottom - bh * INSET
        val sw = x1 - x0
        val sh = y1 - y0
        val w = img.width
        val h = img.height
        for (j in 0 until SIZE) {
            var ya = floor(y0 + j * sh / SIZE).toInt()
            var yb = max(ya + 1, floor(y0 + (j + 1) * sh / SIZE).toInt())
            ya = ya.coerceIn(0, h - 1); yb = yb.coerceIn(ya + 1, h)
            for (i in 0 until SIZE) {
                var xa = floor(x0 + i * sw / SIZE).toInt()
                var xb = max(xa + 1, floor(x0 + (i + 1) * sw / SIZE).toInt())
                xa = xa.coerceIn(0, w - 1); xb = xb.coerceIn(xa + 1, w)
                var sum = 0.0
                for (y in ya until yb) for (x in xa until xb) {
                    sum += img.r(x, y) * 0.299 + img.g(x, y) * 0.587 + img.b(x, y) * 0.114
                }
                out[j * SIZE + i] = (sum / ((yb - ya) * (xb - xa))).toFloat()
            }
        }
        val sorted = out.copyOf().also { it.sort() }
        val lo = percentile(sorted, 2.0)
        val hi = percentile(sorted, 98.0)
        val range = max(hi - lo, 1f)
        for (k in out.indices) out[k] = ((out[k] - lo) / range).coerceIn(0f, 1f)
        return out
    }

    /** Igual que numpy.percentile (interpolación lineal). */
    internal fun percentile(sorted: FloatArray, p: Double): Float {
        val pos = p / 100.0 * (sorted.size - 1)
        val i = floor(pos).toInt()
        val frac = (pos - i).toFloat()
        return if (i + 1 < sorted.size) sorted[i] + (sorted[i + 1] - sorted[i]) * frac else sorted[i]
    }
}
