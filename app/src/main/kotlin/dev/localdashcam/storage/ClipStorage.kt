package dev.localdashcam.storage

import android.content.Context
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Carpeta privada de la app para los clips (Android/data/dev.localdashcam/files/Movies/clips).
 * No aparece en la Galería de Samsung ni se sincroniza con la nube. Se borra al desinstalar.
 */
class ClipStorage(context: Context) {

    val clipsDir: File = File(
        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(context.filesDir, "movies"),
        "clips",
    ).apply { mkdirs() }

    private val nameFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT)

    fun newClipFile(startedAt: Long): File {
        val base = "DC_${nameFormat.format(Date(startedAt))}"
        var file = File(clipsDir, "$base.mp4")
        var n = 1
        while (file.exists()) file = File(clipsDir, "${base}_${n++}.mp4")
        return file
    }

    fun srtFileFor(clip: File): File = File(clip.parentFile, clip.nameWithoutExtension + ".srt")

    fun freeBytes(): Long = StatFs(clipsDir.path).availableBytes

    /** Borra el clip y su .srt. */
    fun deleteClip(path: String) {
        val clip = File(path)
        clip.delete()
        srtFileFor(clip).delete()
    }
}
