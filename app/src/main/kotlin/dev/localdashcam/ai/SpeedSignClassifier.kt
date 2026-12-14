package dev.localdashcam.ai

import android.content.Context
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.TensorBuffer
import dev.localdashcam.core.speedlimit.RingFinder
import kotlin.math.exp

/** Lectura de una señal: [kmh] null = el anillo no es una señal de velocidad máxima. */
data class SignReading(val kmh: Int?, val probability: Float)

/**
 * Clasificador pequeño (≈100 KB) del interior de un anillo rojo: 32x32 gris → número de la
 * señal R-30 de Perú o "no es señal de velocidad". Entrenado con imágenes sintéticas
 * (tools/speed_signs). Corre en CPU: tarda menos de 1 ms y no compite con YOLO en la GPU.
 * Mismo hilo siempre (el de la IA).
 */
class SpeedSignClassifier private constructor(private val model: CompiledModel) : AutoCloseable {
    private val inputs: List<TensorBuffer> = model.createInputBuffers()
    private val outputs: List<TensorBuffer> = model.createOutputBuffers()

    fun classify(crop: FloatArray): SignReading {
        inputs[0].writeFloat(crop)
        model.run(inputs, outputs)
        val logits = outputs[0].readFloat()
        val max = logits.max()
        var sum = 0.0
        val p = DoubleArray(logits.size) { exp((logits[it] - max).toDouble()).also { e -> sum += e } }
        var best = 0
        for (i in p.indices) if (p[i] > p[best]) best = i
        val label = CLASSES[best]
        return SignReading(label.toIntOrNull(), (p[best] / sum).toFloat())
    }

    override fun close() {
        inputs.forEach { runCatching { it.close() } }
        outputs.forEach { runCatching { it.close() } }
        runCatching { model.close() }
    }

    companion object {
        const val MODEL_ASSET = "speed_sign_32.tflite"

        /** Mismo orden que CLASSES en tools/speed_signs/train_speed_signs.py. */
        val CLASSES = listOf(
            "15", "20", "25", "30", "35", "40", "45", "50", "55", "60",
            "65", "70", "75", "80", "90", "100", "110", "120", "NONE",
        )

        fun create(context: Context): SpeedSignClassifier {
            val model = CompiledModel.create(context.assets, MODEL_ASSET, CompiledModel.Options(Accelerator.CPU))
            return SpeedSignClassifier(model).also { it.classify(FloatArray(RingFinder.SIZE * RingFinder.SIZE)) }
        }
    }
}
