package dev.localdashcam.ai

import android.content.Context
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.TensorBuffer
import dev.localdashcam.data.AiBackend

/**
 * YOLO11n (COCO) con LiteRT CompiledModel. Entrada float32 NCHW [1,3,384,640],
 * salida [1,84,5040]. Todo corre en el celular; el modelo va dentro del APK.
 *
 * Debe crearse, usarse y cerrarse siempre desde el mismo hilo (el de la IA):
 * el delegado de GPU queda atado al hilo que lo creó.
 */
class ObjectDetector private constructor(
    private val model: CompiledModel,
    val backend: String,
) : AutoCloseable {

    private val inputs: List<TensorBuffer> = model.createInputBuffers()
    private val outputs: List<TensorBuffer> = model.createOutputBuffers()

    /** Duración de la última inferencia nativa, en ms. */
    val lastInferenceMs: Double get() = model.lastNativeInferenceDurationNanoseconds / 1e6

    /** Corre el modelo; devuelve la salida cruda (84 x 5040). */
    fun run(input: FloatArray): FloatArray {
        inputs[0].writeFloat(input)
        model.run(inputs, outputs)
        return outputs[0].readFloat()
    }

    override fun close() {
        inputs.forEach { runCatching { it.close() } }
        outputs.forEach { runCatching { it.close() } }
        runCatching { model.close() }
    }

    companion object {
        private const val TAG = "ObjectDetector"
        const val MODEL_ASSET = "yolo11n_384x640.tflite"
        const val INPUT_WIDTH = 640
        const val INPUT_HEIGHT = 384
        const val NUM_ANCHORS = 5040

        /**
         * Prueba los aceleradores en orden según la preferencia y se queda con el primero
         * que compila el modelo y corre una inferencia de prueba.
         */
        fun create(context: Context, preference: AiBackend): ObjectDetector {
            val order = when (preference) {
                AiBackend.AUTO, AiBackend.GPU -> listOf(Accelerator.GPU, Accelerator.CPU)
                AiBackend.CPU -> listOf(Accelerator.CPU)
                AiBackend.NPU -> listOf(Accelerator.NPU, Accelerator.GPU, Accelerator.CPU)
            }
            var lastError: Throwable? = null
            for (accelerator in order) {
                var detector: ObjectDetector? = null
                try {
                    val options = CompiledModel.Options(accelerator).apply {
                        if (accelerator == Accelerator.GPU) {
                            gpuOptions = CompiledModel.GpuOptions(precision = CompiledModel.GpuOptions.Precision.FP16)
                        }
                    }
                    val model = CompiledModel.create(context.assets, MODEL_ASSET, options)
                    detector = ObjectDetector(model, accelerator.label())
                    // Una corrida de prueba: algunos delegados fallan recién al ejecutar.
                    detector.run(FloatArray(3 * INPUT_WIDTH * INPUT_HEIGHT))
                    Log.i(TAG, "Modelo listo en ${detector.backend}")
                    return detector
                } catch (t: Throwable) {
                    Log.w(TAG, "No se pudo usar $accelerator", t)
                    detector?.close()
                    lastError = t
                }
            }
            throw IllegalStateException("No se pudo cargar el modelo de IA", lastError)
        }

        private fun Accelerator.label(): String = when (this) {
            Accelerator.GPU -> "GPU"
            Accelerator.NPU -> "NPU"
            else -> "CPU"
        }
    }
}
