package dev.localdashcam.core.detection

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class YoloDecoderTest {
    private val n = 5040

    private fun output(vararg anchors: Anchor): FloatArray {
        val out = FloatArray(84 * n)
        for (a in anchors) {
            out[a.index] = a.cx; out[n + a.index] = a.cy
            out[2 * n + a.index] = a.w; out[3 * n + a.index] = a.h
            out[(4 + a.coco) * n + a.index] = a.score
        }
        return out
    }

    private data class Anchor(val index: Int, val coco: Int, val score: Float, val cx: Float, val cy: Float, val w: Float, val h: Float)

    @Test
    fun `letterbox de 1080p a 640x384`() {
        val lb = Letterbox(1920, 1080)
        assertEquals(640, lb.scaledWidth)
        assertEquals(360, lb.scaledHeight)
        assertEquals(0, lb.padX)
        assertEquals(12, lb.padY)
        assertEquals(0f, lb.toSourceY(12f / 384), 1e-6f)
        assertEquals(1f, lb.toSourceY(372f / 384), 1e-6f)
    }

    @Test
    fun `decodifica, filtra clases y umbral, y aplica NMS`() {
        val out = output(
            Anchor(10, coco = 2, score = 0.9f, cx = 0.5f, cy = 0.5f, w = 0.25f, h = 0.2f),   // auto
            Anchor(11, coco = 7, score = 0.8f, cx = 0.51f, cy = 0.5f, w = 0.25f, h = 0.2f),  // camión casi igual: NMS
            Anchor(20, coco = 0, score = 0.7f, cx = 0.1f, cy = 0.6f, w = 0.05f, h = 0.2f),   // peatón
            Anchor(30, coco = 16, score = 0.95f, cx = 0.3f, cy = 0.3f, w = 0.1f, h = 0.1f),  // perro: ignorado
            Anchor(40, coco = 2, score = 0.2f, cx = 0.8f, cy = 0.5f, w = 0.1f, h = 0.1f),    // bajo umbral
        )
        val dets = YoloDecoder().decode(out, Letterbox(1920, 1080))
        assertEquals(listOf(DetectionClass.CAR, DetectionClass.PERSON), dets.map { it.cls })
        val car = dets.first().box
        assertEquals(0.375f, car.left, 1e-4f)
        assertEquals(0.625f, car.right, 1e-4f)
        assertEquals((0.4f * 384 - 12) / 360, car.top, 1e-4f)
    }

    @Test
    fun `NMS no mezcla familias distintas`() {
        val out = output(
            Anchor(1, coco = 2, score = 0.9f, cx = 0.5f, cy = 0.5f, w = 0.2f, h = 0.2f),
            Anchor(2, coco = 0, score = 0.8f, cx = 0.5f, cy = 0.5f, w = 0.2f, h = 0.2f),
        )
        assertEquals(2, YoloDecoder().decode(out, Letterbox(640, 384)).size)
    }

    @Test
    fun `IoU`() {
        val a = Box(0f, 0f, 0.5f, 0.5f)
        assertEquals(1f, a.iou(a), 1e-6f)
        assertEquals(0f, a.iou(Box(0.6f, 0.6f, 1f, 1f)), 1e-6f)
        assertEquals(1f / 7f, a.iou(Box(0.25f, 0.25f, 0.75f, 0.75f)), 1e-4f)
        assertTrue(a.iou(Box(0.1f, 0f, 0.6f, 0.5f)) > 0.6f)
    }
}
