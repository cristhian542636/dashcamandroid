package dev.localdashcam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.localdashcam.recording.RecordingService
import dev.localdashcam.ui.AppNav
import dev.localdashcam.ui.theme.DashcamTheme
import dev.localdashcam.util.Permissions

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemBars()
        setContent {
            DashcamTheme {
                AppNav(
                    hasCamera = Permissions.hasCamera(this),
                    onStart = ::startRecording,
                    onStop = { RecordingService.stop(this) },
                    onLock = { RecordingService.lock(this) },
                )
            }
        }
    }

    /**
     * Inicia el servicio de cámara. Solo es válido con la actividad visible
     * (Android 14+ prohíbe iniciar un servicio de cámara desde segundo plano).
     */
    fun startRecording() {
        if (!Permissions.hasCamera(this) || RecordingService.isRunning) return
        // La orientación del video sigue a la de la pantalla al empezar a grabar.
        app.recorderHub.targetRotation.value = ContextCompat.getDisplayOrDefault(this).rotation
        RecordingService.start(this)
    }

    /** Pantalla completa: las barras del sistema aparecen deslizando desde el borde. */
    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
