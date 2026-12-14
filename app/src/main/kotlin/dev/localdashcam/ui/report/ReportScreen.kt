package dev.localdashcam.ui.report

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.localdashcam.app
import dev.localdashcam.data.SegmentEntity
import dev.localdashcam.report.IncidentReport
import dev.localdashcam.ui.common.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import dev.localdashcam.plates.PlateScanner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(eventId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<String?>("Preparando…") }
    var error by remember { mutableStateOf<String?>(null) }
    var pdf by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var clips by remember { mutableStateOf(emptyList<SegmentEntity>()) }

    // Informe de todo un video: si sus patentes se están leyendo, esperar a que terminen
    // (se puede saltar y armarlo con lo que haya).
    val skipWait = remember { MutableStateFlow(false) }
    var waiting by remember { mutableStateOf(false) }

    LaunchedEffect(eventId) {
        val report = IncidentReport(context, context.app.database)
        val event = withContext(Dispatchers.IO) { context.app.database.events().get(eventId) }
        if (event?.type == PlateScanner.TYPE_CLIP_SCAN) {
            combine(context.app.plateScanner.state, skipWait) { st, skip -> st to skip }.first { (st, skip) ->
                val busy = eventId in st.pending && !skip
                waiting = busy
                if (busy) {
                    progress = if (st.eventId == eventId) "Leyendo las patentes del video… ${(st.progress * 100).roundToInt()} %"
                    else "Esperando para leer las patentes…"
                }
                !busy
            }
            waiting = false
        }
        runCatching {
            withContext(Dispatchers.IO) {
                val data = report.collect(eventId) { msg -> progress = msg }
                progress = "Armando el PDF…"
                clips = data.clips
                report.write(data).also { preview = renderFirstPage(it) }
            }
        }.onSuccess { pdf = it }.onFailure { error = it.message ?: "No se pudo crear el informe" }
        progress = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Informe") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            )
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().background(Color.DarkGray), contentAlignment = Alignment.Center) {
                val bmp = preview
                when {
                    bmp != null -> Image(bmp.asImageBitmap(), "Vista previa del informe", Modifier.fillMaxSize())
                    error != null -> Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text(progress ?: "", modifier = Modifier.padding(top = 12.dp))
                        if (waiting) {
                            TextButton(onClick = { skipWait.value = true }) { Text("Armarlo ya, sin esperar las patentes") }
                        }
                    }
                }
            }
            Column(
                Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val file = pdf
                Text(
                    "El informe se crea en el celular con los datos guardados. Nada se envía hasta que lo compartas.",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray,
                )
                Button(onClick = { file?.let { share(context, listOf(it), "application/pdf") } }, enabled = file != null) {
                    Text("Compartir PDF")
                }
                val total = clips.sumOf { it.sizeBytes }
                OutlinedButton(
                    onClick = {
                        val f = file ?: return@OutlinedButton
                        scope.launch {
                            progress = "Armando ZIP…"
                            val zip = runCatching { withContext(Dispatchers.IO) { zipWithClips(f, clips) } }
                            progress = null
                            zip.onSuccess { share(context, listOf(it), "application/zip") }
                                .onFailure { error = "No se pudo crear el ZIP: ${it.message}" }
                        }
                    },
                    enabled = file != null && clips.isNotEmpty() && progress == null,
                ) { Text("Compartir PDF + clips (ZIP, ${Format.bytes(total)})") }
                if (progress != null && pdf != null) Text(progress!!)
                if (clips.any { !it.locked }) {
                    Text(
                        "Ojo: hay clips sin proteger en este informe; el bucle los borrará con el tiempo. " +
                            "Protégelos desde el reproductor si los necesitas.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private fun renderFirstPage(file: File): Bitmap? = runCatching {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { r ->
            r.openPage(0).use { page ->
                val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        }
    }
}.getOrNull()

/** ZIP sin comprimir (el video ya está comprimido): solo empaqueta PDF y clips. */
private fun zipWithClips(pdf: File, clips: List<SegmentEntity>): File {
    val zip = File(pdf.parentFile, pdf.nameWithoutExtension + ".zip")
    // Limpiar ZIPs anteriores: pueden pesar cientos de MB.
    pdf.parentFile?.listFiles { f -> f.extension == "zip" && f != zip }?.forEach { it.delete() }
    ZipOutputStream(zip.outputStream().buffered(1 shl 20)).use { out ->
        out.setLevel(0)
        for (f in listOf(pdf) + clips.map { File(it.filePath) }.filter { it.exists() }) {
            out.putNextEntry(ZipEntry(f.name))
            f.inputStream().use { it.copyTo(out, 1 shl 20) }
            out.closeEntry()
        }
    }
    return zip
}

private fun share(context: Context, files: List<File>, mime: String) {
    val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uris.first())
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Compartir informe"))
}
