package dev.localdashcam.recording

import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.camera.core.CameraEffect
import androidx.camera.effects.Frame
import androidx.camera.effects.OverlayEffect
import java.util.concurrent.atomic.AtomicReference

/**
 * Dibuja fecha, hora y velocidad dentro del video grabado (no en la vista previa,
 * donde la interfaz ya muestra esos datos). Usa OverlayEffect de CameraX: el texto
 * queda "quemado" en el MP4 y se ve en cualquier reproductor.
 */
class OverlayRenderer {
    private val thread = HandlerThread("overlay").apply { start() }
    private val handler = Handler(thread.looper)

    /** Texto actual; lo actualiza el servicio una vez por segundo. */
    val text = AtomicReference("")

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.MONOSPACE
        setShadowLayer(4f, 2f, 2f, Color.BLACK)
    }
    private val bgPaint = Paint().apply { color = Color.argb(110, 0, 0, 0) }

    val effect: OverlayEffect = OverlayEffect(
        CameraEffect.VIDEO_CAPTURE, 0, handler,
    ) { error -> Log.e(TAG, "Error en la superposición", error) }.apply {
        setOnDrawListener { frame -> draw(frame); true }
    }

    private fun draw(frame: Frame) {
        val canvas = frame.overlayCanvas
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val line = text.get()
        if (line.isEmpty()) return

        // Trabajamos en coordenadas de la imagen final (ya recortada y rotada).
        val crop = frame.cropRect
        val rotation = frame.rotationDegrees
        val outW = if (rotation % 180 == 0) crop.width() else crop.height()
        val outH = if (rotation % 180 == 0) crop.height() else crop.width()

        canvas.save()
        canvas.translate(crop.exactCenterX(), crop.exactCenterY())
        canvas.rotate(-rotation.toFloat())
        canvas.translate(-outW / 2f, -outH / 2f)

        textPaint.textSize = outH / 30f
        val margin = outH / 40f
        val textWidth = textPaint.measureText(line)
        val baseline = outH - margin
        canvas.drawRect(
            margin / 2, baseline - textPaint.textSize - margin / 3,
            margin * 1.5f + textWidth, baseline + margin / 2, bgPaint,
        )
        canvas.drawText(line, margin, baseline, textPaint)
        canvas.restore()
    }

    fun close() {
        effect.close()
        thread.quitSafely()
    }

    private companion object {
        const val TAG = "OverlayRenderer"
    }
}
