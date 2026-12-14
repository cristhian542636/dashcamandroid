package dev.localdashcam.core.detection

/**
 * Vista de solo lectura sobre la entrada del modelo (RGB planar 0..1 con letterbox), para
 * que los avisos clásicos (carril, color del semáforo) reutilicen la imagen ya preparada.
 * Las coordenadas normalizadas (0..1) son las del cuadro derecho, igual que las cajas.
 */
class PlanarFrame(val data: FloatArray, val width: Int, val height: Int, val letterbox: Letterbox) {
    private val plane = width * height

    init {
        require(data.size >= 3 * plane)
    }

    /** Columna del modelo para una x normalizada del cuadro. */
    fun px(nx: Float): Int = (letterbox.padX + nx * letterbox.scaledWidth).toInt().coerceIn(0, width - 1)

    fun py(ny: Float): Int = (letterbox.padY + ny * letterbox.scaledHeight).toInt().coerceIn(0, height - 1)

    /** Ancho útil (sin relleno) en píxeles del modelo. */
    val contentWidth: Int get() = letterbox.scaledWidth
    val contentHeight: Int get() = letterbox.scaledHeight

    fun r(x: Int, y: Int): Float = data[y * width + x]
    fun g(x: Int, y: Int): Float = data[plane + y * width + x]
    fun b(x: Int, y: Int): Float = data[2 * plane + y * width + x]

    /** Brillo de pintura vial: blanca y amarilla tienen R y G altos (el amarillo, B bajo). */
    fun paint(x: Int, y: Int): Float = (r(x, y) + g(x, y)) * 0.5f

    companion object {
        /** Cuadro uniforme, para pruebas. */
        fun filled(width: Int, height: Int, r: Float, g: Float, b: Float): PlanarFrame {
            val p = width * height
            val d = FloatArray(3 * p)
            d.fill(r, 0, p); d.fill(g, p, 2 * p); d.fill(b, 2 * p, 3 * p)
            return PlanarFrame(d, width, height, Letterbox(width, height, width, height))
        }
    }

    /** Solo para pruebas: pinta un píxel. */
    fun set(x: Int, y: Int, r: Float, g: Float, b: Float) {
        data[y * width + x] = r; data[plane + y * width + x] = g; data[2 * plane + y * width + x] = b
    }
}
