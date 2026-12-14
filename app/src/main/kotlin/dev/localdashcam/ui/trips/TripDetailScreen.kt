package dev.localdashcam.ui.trips

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.app
import dev.localdashcam.core.metadata.TelemetryFormat
import dev.localdashcam.core.trips.RouteProjection
import dev.localdashcam.data.EventEntity
import dev.localdashcam.data.TripPointEntity
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.common.Labels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot

/** Velocidad a la que la línea alcanza el tono más claro. */
private const val SPEED_FULL_KMH = 100f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripDetailScreen(
    tripId: Long,
    onBack: () -> Unit,
    onOpenClip: (Long) -> Unit,
    onReport: (Long) -> Unit,
) {
    val context = LocalContext.current
    val db = context.app.database
    val trip by remember(tripId) { db.trips().observe(tripId) }.collectAsStateWithLifecycle(null)
    var points by remember { mutableStateOf(emptyList<TripPointEntity>()) }
    LaunchedEffect(tripId, trip?.endedAt) {
        points = withContext(Dispatchers.IO) { db.trips().points(tripId) }
    }
    val t = trip
    val events by remember(t?.startedAt, t?.endedAt) {
        if (t == null) flowOf(emptyList()) else db.events().observeBetween(t.startedAt, t.endedAt)
    }.collectAsStateWithLifecycle(emptyList())
    var selected by remember { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t?.let { "Viaje del ${Format.dateTime(it.startedAt)}" } ?: "Viaje") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Borrar viaje") }
                },
            )
        },
    ) { padding ->
        if (t == null) return@Scaffold
        Row(Modifier.fillMaxSize().padding(padding).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Recorrido a la izquierda (apaisado), datos y eventos a la derecha.
            Card(Modifier.weight(1.3f).fillMaxSize()) {
                if (points.size < 2) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Sin recorrido: no hubo GPS en este viaje.", color = Color.Gray)
                    }
                } else {
                    RouteMap(points, events, selected, onSelect = { selected = it }, Modifier.fillMaxSize())
                }
            }
            Column(
                Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(TripFormat.summaryLine(t), fontWeight = FontWeight.SemiBold)
                Text(
                    "Línea: más clara = más rápido (hasta ${SPEED_FULL_KMH.toInt()} km/h). Pellizca para acercar.",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray,
                )
                HorizontalDivider()
                if (events.isEmpty()) Text("Sin eventos en este viaje.", color = Color.Gray)
                events.forEach { e ->
                    EventRow(
                        e, selected = e.id == selected,
                        onSelect = { selected = e.id },
                        onClip = e.segmentId?.let { id -> { onOpenClip(id) } },
                        onMaps = if (e.latitude != null && e.longitude != null) {
                            { TripFormat.openInMaps(context, e.latitude, e.longitude, Labels.eventType(e.type)) }
                        } else null,
                        onReport = { onReport(e.id) },
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar este viaje?") },
            text = { Text("Se borra el recorrido. Los clips y los eventos no se tocan.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        withContext(Dispatchers.IO) { db.trips().delete(tripId) }
                        onBack()
                    }
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun EventRow(
    e: EventEntity,
    selected: Boolean,
    onSelect: () -> Unit,
    onClip: (() -> Unit)?,
    onMaps: (() -> Unit)?,
    onReport: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .pointerInput(e.id) { detectTapGestures { onSelect() } }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(EventColors.of(e.type)))
            Spacer(Modifier.width(8.dp))
            Text(
                "${Format.time(e.timestamp)} ${Labels.eventType(e.type)} · ${TelemetryFormat.speed(e.speedKmh)}" +
                    Labels.eventValue(e.type, e.value),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        e.details?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.Gray) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onClip != null) OutlinedButton(onClick = onClip) { Text("Ver clip") }
            if (onMaps != null) OutlinedButton(onClick = onMaps) { Text("Mapa") }
            OutlinedButton(onClick = onReport) { Text("Informe") }
        }
        if (onClip == null) {
            Text("El clip ya se borró (no estaba protegido).", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
    }
}

/**
 * Recorrido sin mapa de fondo: una línea fina, de un solo tono, más clara cuanto más rápido;
 * los eventos como puntos con un anillo del color del fondo. Tocar un punto lo selecciona.
 */
@Composable
private fun RouteMap(
    points: List<TripPointEntity>,
    events: List<EventEntity>,
    selected: Long?,
    onSelect: (Long) -> Unit,
    modifier: Modifier,
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val transform = rememberTransformableState { z, p, _ ->
        zoom = (zoom * z).coerceIn(1f, 20f)
        pan += p
    }
    val slow = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val fast = Color(0xFFB3E5FC)
    val surface = MaterialTheme.colorScheme.surface
    val located = events.filter { it.latitude != null && it.longitude != null }

    Box(modifier.clip(RoundedCornerShape(12.dp))) {
        var size by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
        Canvas(
            Modifier.fillMaxSize()
                .transformable(transform)
                .pointerInput(located, zoom, pan) {
                    detectTapGestures(onDoubleTap = { zoom = 1f; pan = Offset.Zero }) { tap ->
                        if (size == androidx.compose.ui.geometry.Size.Zero) return@detectTapGestures
                        val proj = projection(points, located, size.width, size.height)
                        // Pasar el toque a coordenadas sin zoom.
                        val c = Offset(size.width / 2, size.height / 2)
                        val p = (tap - c - pan) / zoom + c
                        located.minByOrNull { hypot(proj.x(it.longitude!!) - p.x, proj.y(it.latitude!!) - p.y) }
                            ?.takeIf { hypot(proj.x(it.longitude!!) - p.x, proj.y(it.latitude!!) - p.y) < 40f / zoom }
                            ?.let { onSelect(it.id) }
                    }
                }
                .graphicsLayer {
                    scaleX = zoom; scaleY = zoom
                    translationX = pan.x; translationY = pan.y
                },
        ) {
            size = this.size
            val proj = projection(points, located, size.width, size.height)
            val stroke = 2.dp.toPx() / zoom
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                // Huecos largos (sin GPS) no se unen con una recta.
                if (b.timestamp - a.timestamp > 60_000) continue
                val speed = ((a.speedKmh ?: 0f) + (b.speedKmh ?: 0f)) / 2
                drawLine(
                    lerp(slow, fast, (speed / SPEED_FULL_KMH).coerceIn(0f, 1f)),
                    Offset(proj.x(a.longitude), proj.y(a.latitude)),
                    Offset(proj.x(b.longitude), proj.y(b.latitude)),
                    strokeWidth = stroke, cap = StrokeCap.Round,
                )
            }
            // Inicio y fin.
            val first = points.first()
            val last = points.last()
            drawCircle(Color.White, 4.dp.toPx() / zoom, Offset(proj.x(first.longitude), proj.y(first.latitude)))
            drawCircle(Color.White, 4.dp.toPx() / zoom, Offset(proj.x(last.longitude), proj.y(last.latitude)), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            for (e in located) {
                val c = Offset(proj.x(e.longitude!!), proj.y(e.latitude!!))
                val r = (if (e.id == selected) 9.dp else 6.dp).toPx() / zoom
                drawCircle(surface, r + 2.dp.toPx() / zoom, c)
                drawCircle(EventColors.of(e.type), r, c)
            }
        }
        Text(
            "● inicio  ○ fin",
            style = MaterialTheme.typography.labelSmall, color = Color.Gray,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
        )
    }
}

private fun projection(points: List<TripPointEntity>, events: List<EventEntity>, w: Float, h: Float): RouteProjection =
    RouteProjection(
        points.map { it.latitude } + events.mapNotNull { it.latitude },
        points.map { it.longitude } + events.mapNotNull { it.longitude },
        w, h, padding = 24f,
    )

/** Colores de los eventos: siempre acompañados del nombre del evento en la lista. */
object EventColors {
    fun of(type: String): Color = when (type) {
        "IMPACT" -> Color(0xFFFF5252)
        "HARD_BRAKE" -> Color(0xFFFFAB40)
        "FORWARD_COLLISION" -> Color(0xFFFF4081)
        "MANUAL_LOCK" -> Color(0xFF40C4FF)
        "OVERSPEED" -> Color(0xFFFFD740)
        "PLATE_SCAN" -> Color(0xFFE0E0E0)
        else -> Color(0xFFB388FF)
    }
}
