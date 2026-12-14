package dev.localdashcam.plates

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Una patente encontrada en un cuadro: dónde y qué dice. */
class PlateRead(val box: Rect, val detectorScore: Float, val text: String, val confidence: Float, val crop: Bitmap)

/**
 * Detector de patentes (YOLOv9-t 640, open-image-models) + OCR (CCT-XS, fast-plate-ocr),
 * ambos MIT, con ONNX Runtime en CPU. Solo se usa sobre clips ya grabados, nunca en vivo.
 * Todo local: los modelos van en el APK.
 */
class PlateReader(context: Context) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val options = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(2) // sin acaparar el celular mientras graba
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    }
    private val detector = env.createSession(context.assets.open(DETECTOR).use { it.readBytes() }, options)
    private val ocr = env.createSession(context.assets.open(OCR).use { it.readBytes() }, options)
    private val detectorInput = detector.inputNames.first()
    private val ocrInput = ocr.inputNames.first()

    private val letterbox = Bitmap.createBitmap(DET_SIZE, DET_SIZE, Bitmap.Config.ARGB_8888)
    private val letterboxCanvas = Canvas(letterbox)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels = IntArray(DET_SIZE * DET_SIZE)
    private val detBuffer = FloatBuffer.allocate(3 * DET_SIZE * DET_SIZE)
    private val ocrPixels = IntArray(OCR_W * OCR_H)
    private val ocrBuffer = ByteBuffer.allocateDirect(OCR_W * OCR_H * 3).order(ByteOrder.nativeOrder())

    /** Busca patentes en el cuadro y lee cada una. */
    fun read(frame: Bitmap, minScore: Float = 0.25f): List<PlateRead> {
        val boxes = detect(frame, minScore)
        return boxes.mapNotNull { (box, score) ->
            val crop = cropPlate(frame, box) ?: return@mapNotNull null
            val (text, conf) = recognize(crop)
            if (text.isEmpty()) null else PlateRead(box, score, text, conf, crop)
        }
    }

    private fun detect(frame: Bitmap, minScore: Float): List<Pair<Rect, Float>> {
        // Letterbox como en open-image-models: proporción intacta, relleno gris 114 centrado.
        val r = min(DET_SIZE.toFloat() / frame.width, DET_SIZE.toFloat() / frame.height)
        val w = (frame.width * r).roundToInt()
        val h = (frame.height * r).roundToInt()
        val dw = (DET_SIZE - w) / 2f
        val dh = (DET_SIZE - h) / 2f
        letterboxCanvas.drawColor(Color.rgb(114, 114, 114))
        letterboxCanvas.drawBitmap(frame, null, RectF(dw, dh, dw + w, dh + h), paint)
        letterbox.getPixels(pixels, 0, DET_SIZE, 0, 0, DET_SIZE, DET_SIZE)
        val plane = DET_SIZE * DET_SIZE
        detBuffer.clear()
        val a = detBuffer.array()
        for (i in 0 until plane) {
            val p = pixels[i]
            a[i] = ((p shr 16) and 0xFF) / 255f
            a[plane + i] = ((p shr 8) and 0xFF) / 255f
            a[2 * plane + i] = (p and 0xFF) / 255f
        }
        val shape = longArrayOf(1, 3, DET_SIZE.toLong(), DET_SIZE.toLong())
        val rows = OnnxTensor.createTensor(env, detBuffer, shape).use { input ->
            // Sin detecciones, la NMS interna puede fallar: se toma como "nada".
            runCatching { detector.run(mapOf(detectorInput to input)).use { out -> copy2d(out[0].value) } }
                .getOrDefault(emptyList())
        }
        return rows.filter { it.size >= 7 && it[6] >= minScore }.map { row ->
            val x1 = ((row[1] - dw) / r).toInt().coerceIn(0, frame.width - 1)
            val y1 = ((row[2] - dh) / r).toInt().coerceIn(0, frame.height - 1)
            val x2 = ((row[3] - dw) / r).toInt().coerceIn(x1 + 1, frame.width)
            val y2 = ((row[4] - dh) / r).toInt().coerceIn(y1 + 1, frame.height)
            Rect(x1, y1, x2, y2) to row[6]
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun copy2d(value: Any): List<FloatArray> = when (value) {
        is Array<*> -> (value as Array<FloatArray>).toList()
        else -> emptyList()
    }

    /** Recorte con un poco de margen; descarta patentes diminutas que nadie podría leer. */
    private fun cropPlate(frame: Bitmap, box: Rect): Bitmap? {
        if (box.width() < MIN_PLATE_W || box.height() < MIN_PLATE_H) return null
        val mx = (box.width() * 0.04f).toInt()
        val my = (box.height() * 0.08f).toInt()
        val x0 = max(0, box.left - mx)
        val y0 = max(0, box.top - my)
        val x1 = min(frame.width, box.right + mx)
        val y1 = min(frame.height, box.bottom + my)
        return Bitmap.createBitmap(frame, x0, y0, x1 - x0, y1 - y0)
    }

    /** OCR: 128x64 RGB uint8 NHWC → 10 posiciones de 37 caracteres ("_" = relleno). */
    private fun recognize(crop: Bitmap): Pair<String, Float> {
        val scaled = Bitmap.createScaledBitmap(crop, OCR_W, OCR_H, true)
        scaled.getPixels(ocrPixels, 0, OCR_W, 0, 0, OCR_W, OCR_H)
        if (scaled !== crop) scaled.recycle()
        ocrBuffer.clear()
        for (p in ocrPixels) {
            ocrBuffer.put(((p shr 16) and 0xFF).toByte())
            ocrBuffer.put(((p shr 8) and 0xFF).toByte())
            ocrBuffer.put((p and 0xFF).toByte())
        }
        ocrBuffer.rewind()
        val shape = longArrayOf(1, OCR_H.toLong(), OCR_W.toLong(), 3)
        return OnnxTensor.createTensor(env, ocrBuffer, shape, OnnxJavaType.UINT8).use { input ->
            ocr.run(mapOf(ocrInput to input)).use { out ->
                @Suppress("UNCHECKED_CAST")
                val slots = (out[0].value as Array<Array<FloatArray>>)[0]
                decode(slots)
            }
        }
    }

    override fun close() {
        runCatching { detector.close() }
        runCatching { ocr.close() }
        runCatching { options.close() }
        letterbox.recycle()
    }

    companion object {
        const val DETECTOR = "plate_detector_640.onnx"
        const val OCR = "plate_ocr_cct_xs.onnx"
        private const val DET_SIZE = 640
        private const val OCR_W = 128
        private const val OCR_H = 64
        private const val MIN_PLATE_W = 28
        private const val MIN_PLATE_H = 10
        const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ_"

        /** Texto sin relleno y confianza = la del carácter más dudoso. */
        fun decode(slots: Array<FloatArray>): Pair<String, Float> {
            val sb = StringBuilder()
            var conf = 1f
            for (probs in slots) {
                var best = 0
                for (i in probs.indices) if (probs[i] > probs[best]) best = i
                val c = ALPHABET[best]
                if (c == '_') continue
                sb.append(c)
                conf = min(conf, probs[best])
            }
            return sb.toString() to (if (sb.isEmpty()) 0f else conf)
        }
    }
}
