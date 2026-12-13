package dev.localdashcam

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import dev.localdashcam.recording.RecordingService
import dev.localdashcam.ui.AppNav
import dev.localdashcam.ui.theme.DashcamTheme
import dev.localdashcam.util.Permissions

class MainActivity : ComponentActivity() {

    /** La app acaba de abrirse (a mano o por una Rutina): aplicar "empezar a grabar al abrir". */
    private var launchPending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launchPending = savedInstanceState == null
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // La Rutina de Samsung reabre la app que ya estaba en segundo plano.
        launchPending = true
    }

    /**
     * Arranque y recuperación. Se hace en onResume porque es cuando la actividad está
     * visible, condición de Android 14+ para iniciar un servicio de cámara.
     *  - Si el sistema mató la grabación (wasRecording sigue en true), se reanuda siempre.
     *  - Si la app se acaba de abrir y está activado "empezar a grabar al abrir", se inicia.
     */
    override fun onResume() {
        super.onResume()
        val justLaunched = launchPending
        launchPending = false
        if (!Permissions.hasCamera(this) || RecordingService.isRunning) return
        lifecycleScope.launch {
            val settings = app.settings.current()
            val interrupted = app.settings.wasRecording.first()
            if (interrupted || (justLaunched && settings.autoStartOnOpen)) {
                if (interrupted) app.recorderHub.banner("Grabación reanudada", dev.localdashcam.recording.BannerKind.INFO)
                startRecording()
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
        getSystemService(android.app.NotificationManager::class.java)
            .cancel(dev.localdashcam.recording.Notifications.ID_ALERT)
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
