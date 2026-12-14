package dev.localdashcam

import android.app.Application
import dev.localdashcam.data.AppDatabase
import dev.localdashcam.data.SettingsStore
import dev.localdashcam.plates.PlateScanner
import dev.localdashcam.recording.RecorderHub
import dev.localdashcam.storage.ClipStorage

/**
 * Punto de entrada de la app y contenedor de dependencias manual
 * (sin framework de DI: son pocas piezas y así se lee fácil).
 */
class DashcamApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val recorderHub: RecorderHub by lazy { RecorderHub() }
    val clipStorage: ClipStorage by lazy { ClipStorage(this) }
    val plateScanner: PlateScanner by lazy { PlateScanner(this) }

    override fun onCreate() {
        super.onCreate()
        // Si quedaron patentes por leer (la app se cerró antes), se retoman.
        plateScanner.start()
    }
}

val android.content.Context.app: DashcamApp get() = applicationContext as DashcamApp
