package dev.localdashcam.recording

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import kotlin.math.atan
import android.media.MediaFormat
import android.util.Log
import android.util.Range
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.ExperimentalMimeTypeApi
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import dev.localdashcam.core.model.Resolution
import dev.localdashcam.core.model.VideoCodec
import dev.localdashcam.core.model.VideoProfile
import dev.localdashcam.util.await

/** Lo que se le pide a la cámara para los próximos segmentos. */
data class CaptureConfig(
    val profile: VideoProfile,
    val codec: VideoCodec,
    val bitrateMbps: Int,
    val overlay: Boolean,
    val targetRotation: Int,
    /** Añadir el análisis de cuadros para la IA. */
    val analysis: Boolean = false,
)

/** Lo que realmente quedó configurado (puede diferir si el dispositivo no soporta algo). */
data class BoundCapture(
    val videoCapture: VideoCapture<Recorder>,
    val profile: VideoProfile,
    val codec: VideoCodec,
    val analysis: Boolean,
    /** Campo de visión horizontal de la cámara (para estimar distancias). */
    val horizontalFovDeg: Double,
)

/**
 * Enlaza la cámara principal trasera con CameraX: vista previa + grabación de video
 * (+ superposición opcional). Si una combinación no se soporta, prueba alternativas
 * más conservadoras en lugar de fallar.
 */
class CameraPipeline(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val overlay: OverlayRenderer,
) {
    /** Una sola instancia: la actividad le conecta o desconecta su superficie. */
    val preview: Preview = Preview.Builder().build()

    /**
     * Cuadros de 640x360 para la IA: es lo que usan el carril y YOLO (640x384), así la cámara
     * no produce ni copia una imagen más grande de lo necesario (menos calor). Si la
     * combinación con el video no lo permite, CameraX elige el tamaño menor más cercano. Descarta los cuadros viejos si la IA va lenta
     * (KEEP_ONLY_LATEST), así que nunca frena la grabación.
     */
    val analysis: ImageAnalysis = ImageAnalysis.Builder()
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        .setResolutionSelector(
            ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(
                    ResolutionStrategy(Size(640, 360), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                )
                .build(),
        )
        .build()

    private var provider: ProcessCameraProvider? = null
    private val selector = CameraSelector.DEFAULT_BACK_CAMERA

    suspend fun bind(config: CaptureConfig): BoundCapture {
        val p = provider ?: ProcessCameraProvider.getInstance(context)
            .await(ContextCompat.getMainExecutor(context)).also { provider = it }

        // Se prioriza la calidad del video: primero se sacrifica la IA y solo después la resolución.
        val sameQuality = listOf(
            config,
            config.copy(profile = config.profile.copy(fps = 30)),
            config.copy(profile = config.profile.copy(fps = 30), codec = VideoCodec.H264),
        )
        val safe = config.copy(profile = VideoProfile.FHD30, codec = VideoCodec.H264, overlay = false)
        val attempts = (
            sameQuality + sameQuality.map { it.copy(analysis = false) } + safe + safe.copy(analysis = false)
            ).distinct()

        var lastError: Exception? = null
        for (attempt in attempts) {
            try {
                return bindOnce(p, attempt)
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo enlazar $attempt", e)
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("No se pudo abrir la cámara")
    }

    @OptIn(ExperimentalMimeTypeApi::class)
    private fun bindOnce(p: ProcessCameraProvider, config: CaptureConfig): BoundCapture {
        val codec = if (config.codec == VideoCodec.H265 && isHevcSupported(p)) VideoCodec.H265 else VideoCodec.H264
        val quality = config.profile.resolution.toQuality()

        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(quality)))
            .setVideoMimeType(codec.mimeType())
            .apply { if (config.bitrateMbps > 0) setTargetVideoEncodingBitRate(config.bitrateMbps * 1_000_000) }
            .build()

        val fps = config.profile.fps
        val videoCapture = VideoCapture.Builder(recorder)
            .setTargetFrameRate(Range(fps, fps))
            .setTargetRotation(config.targetRotation)
            .build()
        preview.targetRotation = config.targetRotation
        analysis.targetRotation = config.targetRotation

        val group = UseCaseGroup.Builder()
            .addUseCase(preview)
            .addUseCase(videoCapture)
            .apply { if (config.analysis) addUseCase(analysis) }
            .apply { if (config.overlay) addEffect(overlay.effect) }
            .build()

        p.unbindAll()
        val camera = p.bindToLifecycle(owner, selector, group)
        return BoundCapture(videoCapture, config.profile, codec, config.analysis, horizontalFov(camera.cameraInfo))
    }

    /** FOV horizontal a partir de la focal y el ancho físico del sensor (lado largo, horizontal en apaisado). */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun horizontalFov(info: CameraInfo): Double = runCatching {
        val c2 = Camera2CameraInfo.from(info)
        val focal = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)!!.first()
        val size = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)!!
        val width = maxOf(size.width, size.height)
        Math.toDegrees(2 * atan(width / (2.0 * focal))).takeIf { it in 40.0..130.0 }
    }.getOrNull() ?: DEFAULT_HFOV_DEG

    @OptIn(ExperimentalMimeTypeApi::class)
    private fun isHevcSupported(p: ProcessCameraProvider): Boolean {
        if (MediaFormat.MIMETYPE_VIDEO_HEVC !in Recorder.getSupportedVideoMimeTypes()) return false
        return runCatching {
            Recorder.getVideoCapabilities(p.getCameraInfo(selector), MediaFormat.MIMETYPE_VIDEO_HEVC) != null
        }.getOrDefault(false)
    }

    fun unbind() {
        provider?.unbindAll()
    }

    private fun Resolution.toQuality(): Quality = when (this) {
        Resolution.HD -> Quality.HD
        Resolution.FHD -> Quality.FHD
        Resolution.UHD -> Quality.UHD
    }

    private fun VideoCodec.mimeType(): String = when (this) {
        VideoCodec.H264 -> MediaFormat.MIMETYPE_VIDEO_AVC
        VideoCodec.H265 -> MediaFormat.MIMETYPE_VIDEO_HEVC
    }

    companion object {
        private const val TAG = "CameraPipeline"
        const val DEFAULT_HFOV_DEG = 75.0

        /** Para la pantalla de ajustes: ¿el codificador del celular soporta H.265? */
        @OptIn(ExperimentalMimeTypeApi::class)
        fun deviceSupportsHevc(): Boolean =
            MediaFormat.MIMETYPE_VIDEO_HEVC in Recorder.getSupportedVideoMimeTypes()
    }
}
