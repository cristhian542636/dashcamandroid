package dev.localdashcam.core.detection

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

class FramePreprocessorTest {

    /** Búfer RGBA donde el canal R guarda x y el canal G guarda y (para rastrear el mapeo). */
    private fun coordinateFrame(w: Int, h: Int, rowStride: Int = w * 4): ByteBuffer {
        val buf = ByteBuffer.allocate(rowStride * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * rowStride + x * 4
            buf.put(i, x.toByte()); buf.put(i + 1, y.toByte()); buf.put(i + 2, 7); buf.put(i + 3, -1)
        }
        return buf
    }

    private fun r(p: FramePreprocessor, x: Int, y: Int) = Math.round(p.output[y * p.modelWidth + x] * 255)
    private fun g(p: FramePreprocessor, x: Int, y: Int) =
        Math.round(p.output[p.modelWidth * p.modelHeight + y * p.modelWidth + x] * 255)

    @Test
    fun `sin rotacion copia 1 a 1 con relleno gris arriba y abajo`() {
        val p = FramePreprocessor(8, 6)
        val lb = p.process(coordinateFrame(8, 4), 8, 4, 32, 0)
        assertEquals(1, lb.padY)
        assertEquals(114, r(p, 3, 0)) // fila de relleno
        assertEquals(3, r(p, 3, 1)); assertEquals(0, g(p, 3, 1))
        assertEquals(7, r(p, 7, 4)); assertEquals(3, g(p, 7, 4))
        assertEquals(114, r(p, 0, 5))
        // canal B constante
        assertEquals(7, Math.round(p.output[2 * 48 + 1 * 8 + 2] * 255))
    }

    @Test
    fun `respeta el rowStride con relleno al final de cada fila`() {
        val p = FramePreprocessor(8, 4)
        p.process(coordinateFrame(8, 4, rowStride = 40), 8, 4, 40, 0)
        assertEquals(5, r(p, 5, 2)); assertEquals(2, g(p, 5, 2))
    }

    @Test
    fun `rotacion 90 deja el cuadro derecho`() {
        // Búfer 4x8 (vertical) que debe verse 8x4 tras girar 90° horario.
        val p = FramePreprocessor(8, 4)
        p.process(coordinateFrame(4, 8), 4, 8, 16, 90)
        // Esquina superior izquierda derecha = esquina inferior izquierda del búfer.
        assertEquals(0, r(p, 0, 0)); assertEquals(7, g(p, 0, 0))
        // Esquina superior derecha = esquina superior izquierda del búfer.
        assertEquals(0, r(p, 7, 0)); assertEquals(0, g(p, 7, 0))
        // Esquina inferior derecha = esquina superior derecha del búfer.
        assertEquals(3, r(p, 7, 3)); assertEquals(0, g(p, 7, 3))
    }

    @Test
    fun `rotacion 180 y 270`() {
        val p = FramePreprocessor(8, 4)
        p.process(coordinateFrame(8, 4), 8, 4, 32, 180)
        assertEquals(7, r(p, 0, 0)); assertEquals(3, g(p, 0, 0))

        p.process(coordinateFrame(4, 8), 4, 8, 16, 270)
        // 270° horario: arriba-izquierda derecha = arriba-derecha del búfer.
        assertEquals(3, r(p, 0, 0)); assertEquals(0, g(p, 0, 0))
        assertEquals(0, r(p, 0, 3)); assertEquals(0, g(p, 0, 3))
        assertEquals(0, r(p, 7, 3)); assertEquals(7, g(p, 7, 3))
    }

    @Test
    fun `escala hacia abajo y las cajas vuelven a coordenadas del cuadro`() {
        val p = FramePreprocessor(640, 384)
        val lb = p.process(ByteBuffer.allocate(1280 * 720 * 4), 1280, 720, 1280 * 4, 0)
        assertEquals(0.5f, lb.scale)
        assertEquals(12, lb.padY)
        assertEquals(0.5f, lb.toSourceX(0.5f), 1e-4f)
        assertEquals(0f, lb.toSourceY(12f / 384f), 1e-4f)
    }

    @Test
    fun `al reducir a la mitad promedia 2x2 en vez de saltar pixeles`() {
        // Columnas alternadas negro/blanco: con vecino más cercano saldría todo negro o todo blanco.
        val w = 1280; val h = 720
        val buf = ByteBuffer.allocate(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            val v = if (x % 2 == 0) 0 else 255
            val i = (y * w + x) * 4
            buf.put(i, v.toByte()); buf.put(i + 1, v.toByte()); buf.put(i + 2, v.toByte()); buf.put(i + 3, -1)
        }
        val p = FramePreprocessor(640, 384)
        p.process(buf, w, h, w * 4, 0)
        assertEquals(128.0, r(p, 320, 200).toDouble(), 1.0)
        // Con rotación también.
        p.process(buf, w, h, w * 4, 180)
        assertEquals(128.0, r(p, 100, 100).toDouble(), 1.0)
    }
}
