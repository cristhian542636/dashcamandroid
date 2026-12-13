package dev.localdashcam.storage

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dev.localdashcam.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Exporta el registro térmico a CSV para analizarlo (p. ej. en una hoja de cálculo). */
object ThermalLogExporter {
    suspend fun shareIntent(context: Context, db: AppDatabase): Intent = withContext(Dispatchers.IO) {
        val rows = db.thermalLog().since(0)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "registro_termico.csv")
        file.bufferedWriter().use { w ->
            w.appendLine("timestamp_ms,bateria_c,estado_termico,margen_termico,bateria_pct,cargando,perfil,grabando")
            rows.forEach { r ->
                w.appendLine(
                    listOf(
                        r.timestamp, r.batteryTempC ?: "", r.thermalStatus, r.headroom ?: "",
                        r.batteryPercent ?: "", r.charging ?: "", r.profile ?: "", r.recording,
                    ).joinToString(","),
                )
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/csv")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Exportar registro térmico",
        )
    }
}
