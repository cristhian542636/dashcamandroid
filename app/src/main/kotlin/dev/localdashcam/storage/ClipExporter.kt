package dev.localdashcam.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Compartir y exportar clips. Solo ocurre cuando el usuario lo pide. */
object ClipExporter {
    const val EXPORT_FOLDER = "Movies/DashcamLocal"

    private fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** Hoja de compartir de Android (WhatsApp, Quick Share, correo…). */
    fun shareIntent(context: Context, path: String): Intent {
        val send = Intent(Intent.ACTION_SEND)
            .setType("video/mp4")
            .putExtra(Intent.EXTRA_STREAM, uriFor(context, File(path)))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Compartir clip")
    }

    /**
     * Copia el clip a Movies/DashcamLocal para verlo en la Galería de Samsung.
     * Ojo: desde ahí la Galería podría sincronizarlo con la nube si el usuario lo tiene activado.
     */
    suspend fun exportToGallery(context: Context, path: String): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            val resolver = context.contentResolver
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, EXPORT_FOLDER)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: error("No se pudo crear el archivo en la Galería")
            try {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    ?: error("No se pudo escribir el archivo")
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        }
    }
}
