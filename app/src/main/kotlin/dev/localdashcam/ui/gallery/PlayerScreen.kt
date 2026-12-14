package dev.localdashcam.ui.gallery

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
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
import dev.localdashcam.plates.PlateScanner
import dev.localdashcam.storage.ClipExporter
import dev.localdashcam.ui.common.ActionTile
import dev.localdashcam.ui.common.EventBadge
import dev.localdashcam.ui.common.EventLook
import dev.localdashcam.ui.common.Expandable
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.common.Friendly
import dev.localdashcam.ui.common.Labels
import dev.localdashcam.ui.theme.Card1
import dev.localdashcam.ui.theme.Card2
import dev.localdashcam.ui.theme.LockAmber
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.RecordRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** Datos del clip abierto, ya en palabras. */
data class PlayerClipUi(
    val title: String,
    val durationMs: Long,
    val finished: Boolean,
    val locked: Boolean,
    val lockText: String?,
    val corrupt: Boolean,
    val technical: List<String>,
)

data class PlateUi(val text: String, val timeText: String, val votes: Int, val crop: ImageBitmap?)

sealed interface ScanUi {
    data object Idle : ScanUi
    data object Queued : ScanUi
    data class Running(val progress: Float) : ScanUi
}

data class PlayerEventUi(
    val id: Long,
    val type: String,
    /** Desde el inicio del clip. */
    val offsetMs: Long,
    val title: String,
    val subtitle: String,
    val details: String?,
    val coordinates: String?,
    val plates: List<PlateUi>,
    val scan: ScanUi,
) {
    val wholeClip: Boolean get() = type == PlateScanner.TYPE_CLIP_SCAN
}

@Composable
fun PlayerScreen(
    segmentId: Long,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit = {},
    onReport: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val db = context.app.database
    val scope = rememberCoroutineScope()
    val segment by remember(segmentId) { db.segments().observe(segmentId) }.collectAsStateWithLifecycle(null)
    val all by remember { db.segments().observeFinished() }.collectAsStateWithLifecycle(emptyList())
    val events by remember(segmentId) { db.events().observeForSegment(segmentId) }.collectAsStateWithLifecycle(emptyList())
    val ids = events.map { it.id }
    val plates by remember(ids) { db.plates().observeForEvents(ids) }.collectAsStateWithLifecycle(emptyList())
    val scan by context.app.plateScanner.state.collectAsStateWithLifecycle()
    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            delay(250)
        }
    }
    var confirmDelete by remember { mutableStateOf(false) }

    val s = segment ?: run {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Este video ya no existe") }
        return
    }
    // La lista está ordenada del más nuevo al más antiguo.
    val index = all.indexOfFirst { it.id == s.id }
    val newer = all.getOrNull(index - 1)
    val older = all.getOrNull(index + 1)

    val crops = remember { mutableMapOf<String, ImageBitmap?>() }
    val platesByEvent = plates.groupBy { it.eventId }
    val eventsUi = events.filter { !it.type.startsWith("THERMAL") }.map { e ->
        val whole = e.type == PlateScanner.TYPE_CLIP_SCAN
        val list = platesByEvent[e.id].orEmpty().let { if (whole) it.sortedBy { p -> p.timestamp } else it }
        PlayerEventUi(
            id = e.id, type = e.type,
            offsetMs = (e.timestamp - s.startedAt).coerceAtLeast(0),
            title = Labels.eventType(e.type),
            subtitle = if (whole) "Todo el video" else
                "${Friendly.clock(e.timestamp)} · ${TelemetryFormat.speed(e.speedKmh)}${Labels.eventValue(e.type, e.value)}",
            details = e.details.takeIf { !whole },
            coordinates = TelemetryFormat.coordinates(e.latitude, e.longitude),
            plates = list.map { p ->
                PlateUi(
                    p.text, Format.time(p.timestamp), p.votes,
                    p.cropPath?.let { path -> crops.getOrPut(path) { BitmapFactory.decodeFile(path)?.asImageBitmap() } },
                )
            },
            scan = when {
                scan.eventId == e.id -> ScanUi.Running(scan.progress)
                e.id in scan.pending -> ScanUi.Queued
                else -> ScanUi.Idle
            },
        )
    }

    fun readWholeClip(thenReport: Boolean) {
        scope.launch {
            val id = withContext(Dispatchers.IO) {
                val point = db.locations().forSegment(s.id).firstOrNull()
                db.events().insert(
                    EventEntity(
                        type = PlateScanner.TYPE_CLIP_SCAN, timestamp = s.startedAt, segmentId = s.id,
                        latitude = point?.latitude, longitude = point?.longitude, speedKmh = point?.speedKmh,
                        value = null, details = "Todo el clip (${Format.duration(s.durationMs ?: 0)})",
                    ),
                ).also { context.app.plateScanner.enqueue(it) }
            }
            Toast.makeText(
                context,
                if (thenReport) "Leyendo patentes. El informe se completa cuando termine (1–2 min por minuto de video)." else "Leyendo las patentes de todo el video…",
                Toast.LENGTH_LONG,
            ).show()
            if (thenReport) onReport(id)
        }
    }

    PlayerContent(
        clip = PlayerClipUi(
            title = "${Friendly.day(s.startedAt)} · ${Friendly.clock(s.startedAt)}",
            durationMs = s.durationMs ?: player.duration.coerceAtLeast(0),
            finished = s.endedAt != null,
            locked = s.locked,
            lockText = if (s.locked) Labels.lockReason(s.lockReason) else null,
            corrupt = s.status == SegmentStatus.CORRUPT,
            technical = technicalLines(s),
        ),
        events = eventsUi,
        positionMs = position,
        hasOlder = older != null, hasNewer = newer != null,
        onBack = onBack,
        onOlder = { older?.let { onOpen(it.id) } },
        onNewer = { newer?.let { onOpen(it.id) } },
        onSeek = { player.seekTo(it); position = it },
        onToggleLock = {
            scope.launch(Dispatchers.IO) {
                if (s.locked) db.segments().unlock(s.id) else db.segments().lock(listOf(s.id), LockReason.MANUAL)
            }
        },
        onShare = { context.startActivity(ClipExporter.shareIntent(context, s.filePath)) },
        onExport = {
            scope.launch {
                val result = ClipExporter.exportToGallery(context, s.filePath)
                Toast.makeText(
                    context,
                    if (result.isSuccess) "Guardado en la Galería (${ClipExporter.EXPORT_FOLDER})" else "No se pudo guardar",
                    Toast.LENGTH_LONG,
                ).show()
            }
        },
        onDelete = { confirmDelete = true },
        onReadPlates = { readWholeClip(thenReport = false) },
        onRescan = { context.app.plateScanner.enqueue(it) },
        onReport = { id -> if (id == null) readWholeClip(thenReport = true) else onReport(id) },
        video = { VideoPlayer(s, player) },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            icon = { Icon(Icons.Filled.Delete, null) },
            title = { Text("¿Eliminar este video?") },
            text = { Text(if (s.locked) "Está protegido. Se borrará igual y no se puede deshacer." else "No se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            context.app.clipStorage.deleteClip(s.filePath)
                            db.segments().delete(listOf(s.id))
                        }
                        onBack()
                    }
                }) { Text("Eliminar", color = RecordRed) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

private fun technicalLines(s: SegmentEntity): List<String> = listOf(
    "Video: ${s.resolution} a ${s.fps} cuadros/s · ${s.codec}${if (s.hasAudio) " · con audio" else " · sin audio"}",
    "Tamaño: ${Format.bytes(s.sizeBytes)} · duración ${Format.duration(s.durationMs ?: 0)}",
    "Inicio: ${Format.dateTime(s.startedAt)}",
    "Archivo: ${File(s.filePath).name}",
)

@Composable
fun PlayerContent(
    clip: PlayerClipUi,
    events: List<PlayerEventUi>,
    positionMs: Long,
    hasOlder: Boolean,
    hasNewer: Boolean,
    onBack: () -> Unit,
    onOlder: () -> Unit,
    onNewer: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLock: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onReadPlates: () -> Unit,
    onRescan: (Long) -> Unit,
    /** null = no hay evento: leer las patentes de todo el video y armar su informe. */
    onReport: (Long?) -> Unit,
    video: @Composable () -> Unit,
) {
    val markers = events.filter { !it.wholeClip && it.type != "PLATE_SCAN" }
    val clipScan = events.lastOrNull { it.wholeClip }
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Izquierda: video y línea de tiempo con los eventos marcados.
        Column(Modifier.weight(1.75f).fillMaxHeight().background(Color.Black)) {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                video()
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White) }
            }
            Timeline(clip.durationMs, positionMs, markers, onSeek)
        }

        // Derecha: qué pasó y qué puedes hacer.
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onOlder, enabled = hasOlder, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.SkipPrevious, "Video anterior") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(clip.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(Friendly.duration(clip.durationMs), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                IconButton(onClick = onNewer, enabled = hasNewer, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.SkipNext, "Video siguiente") }
            }
            if (clip.corrupt) Notice("La grabación se cortó de golpe: puede que este video no se vea completo.", RecordRed)
            if (clip.locked) Notice("Protegido (${clip.lockText}): no se borrará solo.", LockAmber)

            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile(
                    if (clip.locked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                    if (clip.locked) "Desproteger" else "Proteger", onToggleLock, Modifier.weight(1f).fillMaxHeight(), tint = LockAmber,
                )
                ActionTile(Icons.Filled.Share, "Compartir", onShare, Modifier.weight(1f).fillMaxHeight())
                ActionTile(
                    Icons.Filled.Badge, if (clipScan == null) "Leer patentes" else "Releer patentes",
                    { if (clipScan == null) onReadPlates() else onRescan(clipScan.id) }, Modifier.weight(1f).fillMaxHeight(),
                    enabled = clip.finished && (clipScan == null || clipScan.scan == ScanUi.Idle),
                )
            }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val reportTarget = clipScan ?: markers.firstOrNull { it.type in EventLook.IMPORTANT } ?: markers.firstOrNull()
                ActionTile(Icons.Filled.Description, "Informe PDF", { onReport(reportTarget?.id) }, Modifier.weight(1f).fillMaxHeight(), enabled = clip.finished)
                ActionTile(Icons.Filled.Download, "A la Galería", onExport, Modifier.weight(1f).fillMaxHeight())
                ActionTile(Icons.Filled.Delete, "Eliminar", onDelete, Modifier.weight(1f).fillMaxHeight(), tint = RecordRed)
            }

            Text(if (events.isEmpty()) "Nada especial en este video" else "Qué pasó en este video", style = MaterialTheme.typography.titleLarge)
            if (events.isEmpty()) {
                Text(
                    "Sin golpes, frenadas ni avisos. Si quieres saber qué autos pasaron, toca «Leer patentes»: " +
                        "revisa todo el video en el teléfono (1–2 min por minuto de video).",
                    color = Muted, style = MaterialTheme.typography.bodyMedium,
                )
            }
            events.forEach { e -> EventCard(e, onSeek = { onSeek(e.offsetMs) }, onRescan = { onRescan(e.id) }, onReport = { onReport(e.id) }) }

            Expandable("Detalles técnicos", "Formato, tamaño y archivo") {
                clip.technical.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Muted) }
                events.mapNotNull { e -> e.coordinates?.let { "${e.title}: $it" } }.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                Text(
                    "«A la Galería» deja una copia visible en la Galería; si tienes la nube activada, podría subirse.",
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )
            }
        }
    }
}

@Composable
private fun Notice(text: String, color: Color) {
    Text(
        text, color = color, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(color.copy(alpha = 0.12f)).padding(10.dp),
    )
}

/** Barra del video con un punto por evento: tocar un punto (o la barra) lleva a ese momento. */
@Composable
private fun Timeline(durationMs: Long, positionMs: Long, markers: List<PlayerEventUi>, onSeek: (Long) -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(56.dp).background(Card1).padding(horizontal = 18.dp)
            .pointerInput(durationMs) {
                detectTapGestures { o ->
                    if (durationMs > 0) onSeek((o.x / size.width * durationMs).toLong().coerceIn(0, durationMs))
                }
            },
    ) {
        val w = maxWidth
        val frac = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(6.dp).clip(CircleShape).background(Card2))
        Box(Modifier.align(Alignment.CenterStart).width(w * frac).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        markers.forEach { m ->
            val f = if (durationMs > 0) (m.offsetMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            Box(
                Modifier.align(Alignment.CenterStart).offset(x = w * f - 14.dp).size(28.dp).clip(CircleShape)
                    .background(EventLook.color(m.type)).border(2.dp, Color.Black, CircleShape)
                    .clickable { onSeek(m.offsetMs) },
                contentAlignment = Alignment.Center,
            ) { Icon(EventLook.icon(m.type), m.title, tint = Color.Black, modifier = Modifier.size(16.dp)) }
        }
        Box(Modifier.align(Alignment.CenterStart).offset(x = w * frac - 7.dp).size(14.dp).clip(CircleShape).background(Color.White))
        Text(
            "${Format.duration(positionMs)} / ${Format.duration(durationMs)}",
            style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.align(Alignment.BottomEnd),
        )
    }
}

@Composable
private fun EventCard(e: PlayerEventUi, onSeek: () -> Unit, onRescan: () -> Unit, onReport: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Card1).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(enabled = !e.wholeClip, onClick = onSeek),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EventBadge(e.type, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleMedium)
                Text(e.subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            if (!e.wholeClip) Text("Ver ▶", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        e.details?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Muted) }
        if (e.plates.isNotEmpty()) {
            Text("Patentes leídas", style = MaterialTheme.typography.labelLarge)
            e.plates.forEach { p -> PlateRow(p) }
        }
        when (val sc = e.scan) {
            is ScanUi.Running -> {
                Text("Leyendo patentes… ${(sc.progress * 100).roundToInt()} %", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { sc.progress }, modifier = Modifier.fillMaxWidth())
            }
            ScanUi.Queued -> Text("Patentes: en espera (se leen cuando se cierra el video y el teléfono no está caliente)", style = MaterialTheme.typography.bodySmall, color = Muted)
            ScanUi.Idle -> {
                if (e.wholeClip && e.plates.isEmpty()) Text("No se encontraron patentes legibles en este video.", style = MaterialTheme.typography.bodySmall, color = Muted)
                Row {
                    if (e.type != "PLATE_SCAN") {
                        TextButton(onClick = onReport) { Icon(Icons.Filled.Description, null, Modifier.size(18.dp)); Text(" Informe") }
                    }
                    TextButton(onClick = onRescan) {
                        Icon(Icons.Filled.Badge, null, Modifier.size(18.dp))
                        Text(if (e.plates.isNotEmpty() || e.wholeClip) " Volver a leer" else " Leer patentes (±10 s)")
                    }
                }
            }
        }
    }
}

@Composable
private fun PlateRow(p: PlateUi) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(Card2).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (p.crop != null) Image(p.crop, null, Modifier.height(30.dp))
        Text(
            p.text, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color.Black,
            modifier = Modifier.clip(MaterialTheme.shapes.small).background(Color.White).padding(horizontal = 8.dp, vertical = 2.dp),
        )
        Text("${p.timeText} · visto en ${p.votes} cuadros", style = MaterialTheme.typography.bodySmall, color = Muted)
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
