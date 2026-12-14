package dev.localdashcam.ui.gallery

import dev.localdashcam.plates.PlateScanner
import androidx.compose.material.icons.filled.Search
import kotlin.math.roundToInt
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.localdashcam.app
import dev.localdashcam.core.metadata.TelemetryFormat
import dev.localdashcam.data.EventEntity
import dev.localdashcam.data.LockReason
import dev.localdashcam.data.SegmentEntity
import dev.localdashcam.data.SegmentStatus
import dev.localdashcam.storage.ClipExporter
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.common.Labels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PlayerScreen(
    segmentId: Long,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit = {},
    onReport: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val db = context.app.database
    val segment by remember(segmentId) { db.segments().observe(segmentId) }.collectAsStateWithLifecycle(null)
    val all by remember { db.segments().observeFinished() }.collectAsStateWithLifecycle(emptyList())
    val events by remember(segmentId) { db.events().observeForSegment(segmentId) }
        .collectAsStateWithLifecycle(emptyList())
    // El reproductor vive aquí para que el botón de patentes sepa en qué momento del clip estás.
    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    val s = segment ?: run {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("El clip ya no existe") }
        return
    }
    // La lista está ordenada del más nuevo al más antiguo.
    val index = all.indexOfFirst { it.id == s.id }
    val newer = all.getOrNull(index - 1)
    val older = all.getOrNull(index + 1)

    Row(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(2f).fillMaxHeight()) {
            VideoPlayer(s, player)
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White)
            }
        }
        ClipDetails(
            s, events,
            onOlder = older?.let { { onOpen(it.id) } },
            onNewer = newer?.let { { onOpen(it.id) } },
            onDeleted = onBack,
            onReport = onReport,
            positionMs = { player.currentPosition },
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayer(segment: SegmentEntity, player: ExoPlayer) {
    val context = LocalContext.current
    LaunchedEffect(segment.filePath) {
        val file = File(segment.filePath)
        val srt = context.app.clipStorage.srtFileFor(file)
        val item = MediaItem.Builder()
            .setUri(Uri.fromFile(file))
            .apply {
                // Si hay .srt, se muestran hora y velocidad como subtítulos.
                if (srt.exists()) {
                    setSubtitleConfigurations(
                        listOf(
                            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(srt))
                                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                .build(),
                        ),
                    )
                }
            }
            .build()
        player.setMediaItem(item)
        player.prepare()
        player.playWhenReady = true
    }
    AndroidView(
        factory = { PlayerView(it).apply { this.player = player } },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun ClipDetails(
    s: SegmentEntity,
    events: List<EventEntity>,
    onOlder: (() -> Unit)?,
    onNewer: (() -> Unit)?,
    onDeleted: () -> Unit,
    onReport: (Long) -> Unit,
    positionMs: () -> Long,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val db = context.app.database
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier.background(MaterialTheme.colorScheme.surface).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onOlder?.invoke() }, enabled = onOlder != null) {
                Icon(Icons.Filled.SkipPrevious, "Clip anterior")
            }
            Text(Format.dateTime(s.startedAt), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { onNewer?.invoke() }, enabled = onNewer != null) {
                Icon(Icons.Filled.SkipNext, "Clip siguiente")
            }
        }
        Text("${Format.duration(s.durationMs ?: 0)} · ${s.resolution}${s.fps} · ${s.codec} · ${Format.bytes(s.sizeBytes)}")
        if (s.status == SegmentStatus.CORRUPT) {
            Text("Este clip se cortó de golpe y puede no reproducirse.", color = MaterialTheme.colorScheme.error)
        }
        if (s.locked) Text("Protegido: ${Labels.lockReason(s.lockReason)}", color = MaterialTheme.colorScheme.secondary)

        if (events.isNotEmpty()) {
            HorizontalDivider()
            Text("Eventos", fontWeight = FontWeight.SemiBold)
            events.forEach { e ->
                Text(
                    "${Format.time(e.timestamp)} ${Labels.eventType(e.type)} · ${TelemetryFormat.speed(e.speedKmh)}" +
                        Labels.eventValue(e.type, e.value),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (e.details != null) {
                    Text(e.details, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
                EventPlates(e)
                TextButton(onClick = { onReport(e.id) }) {
                    Text(if (e.type == PlateScanner.TYPE_CLIP_SCAN) "Informe del clip (PDF)" else "Informe de incidente (PDF)")
                }
                TelemetryFormat.coordinates(e.latitude, e.longitude)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            }
        }
        HorizontalDivider()

        // Patentes de todo el clip, a pedido, sin necesidad de un evento.
        val clipScan = events.lastOrNull { it.type == PlateScanner.TYPE_CLIP_SCAN }
        if (clipScan == null) {
            OutlinedButton(onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val point = db.locations().forSegment(s.id).firstOrNull()
                        val id = db.events().insert(
                            EventEntity(
                                type = PlateScanner.TYPE_CLIP_SCAN,
                                timestamp = s.startedAt,
                                segmentId = s.id,
                                latitude = point?.latitude,
                                longitude = point?.longitude,
                                speedKmh = point?.speedKmh,
                                value = null,
                                details = "Todo el clip (${Format.duration(s.durationMs ?: 0)})",
                            ),
                        )
                        context.app.plateScanner.enqueue(id)
                    }
                    Toast.makeText(context, "Leyendo las patentes de todo el clip…", Toast.LENGTH_SHORT).show()
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = s.endedAt != null) {
                Icon(Icons.Filled.Search, null); Text(" Leer patentes de todo el clip")
            }
            Text(
                "Revisa el video completo (3 cuadros por segundo) y arma un informe PDF de este clip. " +
                    "Un clip de 1 minuto tarda 1 a 2 minutos.",
                style = MaterialTheme.typography.labelSmall, color = Color.Gray,
            )
        }

        OutlinedButton(onClick = {
            scope.launch(Dispatchers.IO) {
                if (s.locked) db.segments().unlock(s.id) else db.segments().lock(listOf(s.id), LockReason.MANUAL)
            }
        }, modifier = Modifier.fillMaxWidth()) {
            Icon(if (s.locked) Icons.Filled.LockOpen else Icons.Filled.Lock, null)
            Text(if (s.locked) " Desproteger" else " Proteger")
        }
        OutlinedButton(
            onClick = { context.startActivity(ClipExporter.shareIntent(context, s.filePath)) },
            modifier = Modifier.fillMaxWidth(),
        ) { Icon(Icons.Filled.Share, null); Text(" Compartir") }
        OutlinedButton(onClick = {
            scope.launch {
                val result = ClipExporter.exportToGallery(context, s.filePath)
                Toast.makeText(
                    context,
                    if (result.isSuccess) "Exportado a ${ClipExporter.EXPORT_FOLDER}" else "No se pudo exportar",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Filled.Download, null); Text(" Exportar a Galería") }
        Text(
            "Al exportar, el clip queda visible en la Galería y podría sincronizarse con la nube si la tienes activada.",
            style = MaterialTheme.typography.labelSmall, color = Color.Gray,
        )
        OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Delete, null); Text(" Eliminar")
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Eliminar este clip?") },
            text = { Text(if (s.locked) "Está protegido. Se borrará de todas formas." else "No se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            context.app.clipStorage.deleteClip(s.filePath)
                            db.segments().delete(listOf(s.id))
                        }
                        onDeleted()
                    }
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

/** Patentes leídas cerca del evento, con su recorte, y el botón para leerlas (de nuevo). */
@Composable
private fun EventPlates(e: EventEntity) {
    val context = LocalContext.current
    val scanner = context.app.plateScanner
    val scan by scanner.state.collectAsStateWithLifecycle()
    val plates by remember(e.id) { context.app.database.plates().observeForEvents(listOf(e.id)) }
        .collectAsStateWithLifecycle(emptyList())
    val busy = e.id in scan.pending
    val whole = e.type == PlateScanner.TYPE_CLIP_SCAN
    // En el clip completo se ordenan por hora; en un evento, las más votadas primero.
    (if (whole) plates.sortedBy { it.timestamp } else plates).forEach { p ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val bmp = remember(p.cropPath) { p.cropPath?.let { BitmapFactory.decodeFile(it)?.asImageBitmap() } }
            if (bmp != null) Image(bmp, null, Modifier.height(28.dp))
            Text(p.text, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Text("${Format.time(p.timestamp)} · ${p.votes} cuadros", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
    }
    when {
        busy && scan.eventId == e.id -> {
            Text("Leyendo patentes… ${(scan.progress * 100).roundToInt()} %", style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(progress = { scan.progress }, modifier = Modifier.fillMaxWidth())
        }
        busy -> Text("Patentes: en cola (se leen cuando se cierra el clip)", style = MaterialTheme.typography.bodySmall)
        else -> {
            if (whole && plates.isEmpty()) {
                Text("No se encontraron patentes legibles en este clip.", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { scanner.enqueue(e.id) }) {
                Text(
                    when {
                        plates.isNotEmpty() || whole -> "Volver a leer patentes"
                        else -> "Leer patentes (±10 s)"
                    },
                )
            }
        }
    }
}
