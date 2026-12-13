package dev.localdashcam.ui.gallery

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Miniaturas de video con caché en memoria (sin librerías extra). */
object Thumbnails {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    suspend fun load(path: String): Bitmap? {
        cache.get(path)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching { ThumbnailUtils.createVideoThumbnail(File(path), Size(384, 216), null) }
                .getOrNull()
                ?.also { cache.put(path, it) }
        }
    }
}
