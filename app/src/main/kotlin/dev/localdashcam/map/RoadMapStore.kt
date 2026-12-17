package dev.localdashcam.map

import android.content.Context
import android.util.Log
import dev.localdashcam.core.map.RoadMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * El mapa de calles que viene dentro de la app (sin Internet). Se lee una sola vez, la primera
 * vez que se dibuja un recorrido, y queda en memoria (~10 MB).
 */
object RoadMapStore {
    private const val TAG = "RoadMapStore"
    const val ASSET = "map/peru_lima.bin"

    @Volatile
    private var cached: RoadMap? = null
    private val mutex = Mutex()

    /** null si el archivo no se pudo leer: el recorrido se dibuja igual, sin calles. */
    suspend fun get(context: Context): RoadMap? = cached ?: mutex.withLock {
        cached ?: withContext(Dispatchers.IO) {
            runCatching { context.applicationContext.assets.open(ASSET).use { RoadMap.read(it) } }
                .onFailure { Log.e(TAG, "No se pudo leer el mapa", it) }
                .getOrNull()
        }?.also { cached = it }
    }
}
