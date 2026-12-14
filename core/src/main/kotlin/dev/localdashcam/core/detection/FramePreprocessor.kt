package dev.localdashcam.core.detection

import java.nio.ByteBuffer

/**
 * Convierte un cuadro RGBA (como lo entrega CameraX) en la entrada del modelo:
 * float32 NCHW [1, 3, alto, ancho], RGB en 0..1, con letterbox gris 114 y la rotación
 * aplicada para que el cuadro quede "derecho" (igual que lo ve el conductor).
 *
 * Muestreo por vecino más cercano; si el cuadro es el doble o más que el modelo (1280x720 →
 * 640x360) promedia bloques de 2x2 para no perder líneas finas ni crear "escalones".
 * Reutiliza sus tablas entre cuadros; no es seguro usarlo desde varios hilos a la vez.
 */
class FramePreprocessor(val modelWidth: Int = 640, val modelHeight: Int = 384) {

    /** Buffer de salida reutilizado: 3 planos de [modelHeight x modelWidth]. */
    val output = FloatArray(3 * modelWidth * modelHeight)

    private var cachedKey: Long = -1
    private var letterbox: Letterbox? = null
    private var xMap = IntArray(0) // columna del cuadro derecho para cada x del modelo (-1 = relleno)
    private var yMap = IntArray(0)

    /**
     * @param rotationDegrees giro (0/90/180/270, sentido horario) que lleva el búfer a la vista derecha.
     * @return el letterbox usado, para devolver las cajas a coordenadas del cuadro derecho.
     */
    fun process(
        rgba: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDegrees: Int,
        pixelStride: Int = 4,
    ): Letterbox {
        val rotation = ((rotationDegrees % 360) + 360) % 360
        require(rotation % 90 == 0) { "Rotación no soportada: $rotationDegrees" }
        val swap = rotation == 90 || rotation == 270
        val uprightW = if (swap) height else width
        val uprightH = if (swap) width else height
        val lb = prepare(uprightW, uprightH)
        val box2 = lb.scale <= 0.5f

        val plane = modelWidth * modelHeight
        val out = output
        val pad = PAD
        for (dy in 0 until modelHeight) {
            val uy = yMap[dy]
            val rowBase = dy * modelWidth
            if (uy < 0) {
                out.fill(pad, rowBase, rowBase + modelWidth)
                out.fill(pad, plane + rowBase, plane + rowBase + modelWidth)
                out.fill(pad, 2 * plane + rowBase, 2 * plane + rowBase + modelWidth)
                continue
            }
            for (dx in 0 until modelWidth) {
                val ux = xMap[dx]
                val o = rowBase + dx
                if (ux < 0) {
                    out[o] = pad; out[plane + o] = pad; out[2 * plane + o] = pad
                    continue
                }
                // Coordenadas en el búfer original según la rotación.
                val i = srcIndex(ux, uy, rotation, width, height, rowStride, pixelStride)
                if (!box2) {
                    out[o] = NORM[rgba.get(i).toInt() and 0xFF]
                    out[plane + o] = NORM[rgba.get(i + 1).toInt() and 0xFF]
                    out[2 * plane + o] = NORM[rgba.get(i + 2).toInt() and 0xFF]
                    continue
                }
                // Bloque 2x2: el píxel elegido y sus vecinos de arriba/izquierda.
                val ux0 = if (ux > 0) ux - 1 else ux
                val uy0 = if (uy > 0) uy - 1 else uy
                val a = srcIndex(ux0, uy0, rotation, width, height, rowStride, pixelStride)
                val b = srcIndex(ux, uy0, rotation, width, height, rowStride, pixelStride)
                val c = srcIndex(ux0, uy, rotation, width, height, rowStride, pixelStride)
                for (ch in 0 until 3) {
                    val sum = (rgba.get(i + ch).toInt() and 0xFF) + (rgba.get(a + ch).toInt() and 0xFF) +
                        (rgba.get(b + ch).toInt() and 0xFF) + (rgba.get(c + ch).toInt() and 0xFF)
                    out[ch * plane + o] = sum * QUARTER_NORM
                }
            }
        }
        return lb
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun srcIndex(ux: Int, uy: Int, rotation: Int, width: Int, height: Int, rowStride: Int, pixelStride: Int): Int {
        val sx: Int
        val sy: Int
        when (rotation) {
            0 -> { sx = ux; sy = uy }
            90 -> { sx = uy; sy = height - 1 - ux }
            180 -> { sx = width - 1 - ux; sy = height - 1 - uy }
            else -> { sx = width - 1 - uy; sy = ux }
        }
        return sy * rowStride + sx * pixelStride
    }

    private fun prepare(uprightW: Int, uprightH: Int): Letterbox {
        val key = (uprightW.toLong() shl 32) or uprightH.toLong()
        if (key == cachedKey) return letterbox!!
        val lb = Letterbox(uprightW, uprightH, modelWidth, modelHeight)
        xMap = IntArray(modelWidth) { dx -> sourceIndex(dx, lb.padX, lb.scaledWidth, lb.scale, uprightW) }
        yMap = IntArray(modelHeight) { dy -> sourceIndex(dy, lb.padY, lb.scaledHeight, lb.scale, uprightH) }
        letterbox = lb
        cachedKey = key
        return lb
    }

    private fun sourceIndex(d: Int, pad: Int, scaled: Int, scale: Float, size: Int): Int {
        val inside = d - pad
        if (inside < 0 || inside >= scaled) return -1
        return ((inside + 0.5f) / scale).toInt().coerceIn(0, size - 1)
    }

    companion object {
        private const val PAD = 114f / 255f
        private val NORM = FloatArray(256) { it / 255f }
        private const val QUARTER_NORM = 1f / (4 * 255f)
    }
}
