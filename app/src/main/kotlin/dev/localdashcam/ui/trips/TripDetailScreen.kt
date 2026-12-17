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
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.app
import dev.localdashcam.core.map.MapScene
import dev.localdashcam.core.map.RoadMap
import dev.localdashcam.core.metadata.TelemetryFormat
import dev.localdashcam.core.trips.RouteProjection
import dev.localdashcam.data.EventEntity
import dev.localdashcam.data.TripEntity
import dev.localdashcam.data.TripPointEntity
import dev.localdashcam.map.MapPainter
import dev.localdashcam.map.MapStyle
import dev.localdashcam.map.RoadMapStore
import dev.localdashcam.ui.common.AppScreen
import dev.localdashcam.ui.common.EventBadge
import dev.localdashcam.ui.common.EventLook
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.common.Friendly
import dev.localdashcam.ui.common.Labels
import dev.localdashcam.ui.common.StatTile
import dev.localdashcam.ui.theme.Card1
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.OkGreen
import dev.localdashcam.ui.theme.RecordRed
import dev.localdashcam.ui.theme.WarnYellow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Velocidad a la que la línea alcanza el tono más claro. */
private const val SPEED_FULL_KMH = 100f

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

    if (t != null) {
        TripDetailContent(
            t, points, events, selected, onSelect = { selected = it },
            onBack = onBack, onDelete = { confirmDelete = true },
            onOpenClip = onOpenClip,
            onMaps = { e -> TripFormat.openInMaps(context, e.latitude!!, e.longitude!!, Labels.eventType(e.type)) },
            onReport = onReport,
        )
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
fun TripDetailContent(
    t: TripEntity,
    points: List<TripPointEntity>,
    events: List<EventEntity>,
    selected: Long?,
    onSelect: (Long) -> Unit,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onOpenClip: (Long) -> Unit,
    onMaps: (EventEntity) -> Unit,
    onReport: (Long) -> Unit,
) {
    AppScreen(
        "Viaje · ${Friendly.day(t.startedAt)}",
        onBack,
        subtitle = "${Friendly.clock(t.startedAt)} – ${Friendly.clock(t.endedAt)}",
        actions = { IconButton(onClick = onDelete, modifier = Modifier.size(56.dp)) { Icon(Icons.Filled.Delete, "Borrar viaje") } },
    ) { mod ->
        Row(mod.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Recorrido a la izquierda (apaisado), datos y eventos a la derecha.
            Box(Modifier.weight(1.2f).fillMaxSize().clip(MaterialTheme.shapes.medium).background(Card1)) {
                if (points.size < 2) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Sin recorrido: no hubo GPS en este viaje.", color = Muted)
                    }
                } else {
                    RouteMap(points, events, selected, onSelect = onSelect, Modifier.fillMaxSize())
                }
            }
            Column(
                Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(Friendly.km(t.distanceM), "recorridos", Icons.Filled.Route, Modifier.weight(1f))
                    StatTile(Friendly.duration(t.endedAt - t.startedAt), "de viaje", Icons.Filled.Schedule, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("${t.averageKmh.toInt()} km/h", "promedio", Icons.Filled.Speed, Modifier.weight(1f))
                    StatTile("${t.maxSpeedKmh.toInt()} km/h", "máxima", Icons.Filled.Speed, Modifier.weight(1f), tint = WarnYellow)
                }
                Text(
                    if (events.isEmpty()) "Viaje tranquilo: sin eventos" else "Qué pasó (${events.size})",
                    style = MaterialTheme.typography.titleLarge,
                )
                if (points.size >= 2) {
                    Text("Toca un punto del recorrido o un evento para ubicarlo. Pellizca para acercar.", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                events.forEach { e ->
                    EventRow(
                        e, selected = e.id == selected,
                        onSelect = { onSelect(e.id) },
                        onClip = e.segmentId?.let { id -> { onOpenClip(id) } },
                        onMaps = if (e.latitude != null && e.longitude != null) { { onMaps(e) } } else null,
                        onReport = { onReport(e.id) },
                    )
                }
            }
        }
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
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Card1)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .pointerInput(e.id) { detectTapGestures { onSelect() } }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EventBadge(e.type, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(Labels.eventType(e.type), style = MaterialTheme.typography.titleMedium)
                Text(
                    "${Friendly.clock(e.timestamp)} · ${TelemetryFormat.speed(e.speedKmh)}${Labels.eventValue(e.type, e.value)}",
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )
            }
        }
        e.details?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Muted) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (onClip != null) TextButton(onClick = onClip) { Icon(Icons.Filled.PlayCircle, null, Modifier.size(18.dp)); Text(" Ver video") }
            if (onMaps != null) TextButton(onClick = onMaps) { Icon(Icons.Filled.Map, null, Modifier.size(18.dp)); Text(" Mapa") }
            TextButton(onClick = onReport) { Icon(Icons.Filled.Description, null, Modifier.size(18.dp)); Text(" Informe") }
        }
        if (onClip == null) {
            Text("El video ya se borró (no estaba protegido).", style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

/**
 * Recorrido sobre el mapa de calles que viene en la app (sin Internet): una línea más clara
 * cuanto más rápido; los tramos sin GPS, punteados. Los eventos son puntos con un anillo del
 * color del fondo. Tocar un punto lo selecciona. Al acercar aparecen más calles y nombres.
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
        zoom = (zoom * z).coerceIn(1f, 40f)
        pan += p
    }
    val slow = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
    val fast = Color(0xFFE1F5FE)
    val surface = MaterialTheme.colorScheme.surface
    val located = events.filter { it.latitude != null && it.longitude != null }

    val context = LocalContext.current
    val density = LocalDensity.current.density
    val roadMap by produceState<RoadMap?>(null) { value = RoadMapStore.get(context) }
    val style = remember(density) { MapStyle.dark(density) }
    var size by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }

    // Calles de la zona visible: se recalculan al cambiar de escalón de zoom (x1,5) o al
    // moverse un cuarto de pantalla, en segundo plano; mientras, queda la escena anterior.
    val zoomStep = (ln(zoom) / ln(1.5f)).roundToInt()
    val sceneZoom = 1.5f.pow(zoomStep)
    val cx = size.width / 2
    val cy = size.height / 2
    val stepX = (size.width / 4 / sceneZoom).coerceAtLeast(1f)
    val stepY = (size.height / 4 / sceneZoom).coerceAtLeast(1f)
    val qx = ((cx - pan.x / zoom) / stepX).roundToInt()
    val qy = ((cy - pan.y / zoom) / stepY).roundToInt()
    val scene by produceState(MapScene.EMPTY, roadMap, size, zoomStep, qx, qy) {
        val map = roadMap ?: return@produceState
        if (size.width <= 0f) return@produceState
        val centerX = qx * stepX
        val centerY = qy * stepY
        val halfW = size.width / sceneZoom
        val halfH = size.height / sceneZoom
        value = withContext(Dispatchers.Default) {
            MapPainter.scene(
                map, projection(points, located, size.width, size.height, density),
                centerX - halfW, centerY - halfH, centerX + halfW, centerY + halfH,
                sceneZoom, style,
            )
        }
    }

    Box(modifier.clip(RoundedCornerShape(12.dp)).onSizeChanged { size = it.toSize() }) {
        Canvas(
            Modifier.fillMaxSize()
                .transformable(transform)
                .pointerInput(located, zoom, pan) {
                    detectTapGestures(onDoubleTap = { zoom = 1f; pan = Offset.Zero }) { tap ->
                        if (size == androidx.compose.ui.geometry.Size.Zero) return@detectTapGestures
                        val proj = projection(points, located, size.width, size.height, density)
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
            drawIntoCanvas { MapPainter.draw(it.nativeCanvas, scene, style, zoom) }
            val proj = projection(points, located, size.width, size.height, density)
            val stroke = 4.dp.toPx() / zoom
            val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx() / zoom, 6.dp.toPx() / zoom))
            // Borde oscuro debajo, para que la ruta se lea sobre las calles.
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                if (b.timestamp - a.timestamp > GAP_MS) continue
                drawLine(
                    Card1, Offset(proj.x(a.longitude), proj.y(a.latitude)), Offset(proj.x(b.longitude), proj.y(b.latitude)),
                    strokeWidth = stroke + 3.dp.toPx() / zoom, cap = StrokeCap.Round,
                )
            }
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                val from = Offset(proj.x(a.longitude), proj.y(a.latitude))
                val to = Offset(proj.x(b.longitude), proj.y(b.latitude))
                if (b.timestamp - a.timestamp > GAP_MS) {
                    // Hueco sin GPS (túnel, edificios): se une, punteado, para no cortar el viaje.
                    drawLine(Muted, from, to, strokeWidth = stroke * 0.6f, cap = StrokeCap.Round, pathEffect = dash)
                    continue
                }
                val speed = ((a.speedKmh ?: 0f) + (b.speedKmh ?: 0f)) / 2
                drawLine(
                    lerp(slow, fast, (speed / SPEED_FULL_KMH).coerceIn(0f, 1f)),
                    from, to, strokeWidth = stroke, cap = StrokeCap.Round,
                )
            }
            // Inicio y fin.
            val first = points.first()
            val last = points.last()
            drawCircle(OkGreen, 7.dp.toPx() / zoom, Offset(proj.x(first.longitude), proj.y(first.latitude)))
            drawCircle(RecordRed, 7.dp.toPx() / zoom, Offset(proj.x(last.longitude), proj.y(last.latitude)))
            for (e in located) {
                val c = Offset(proj.x(e.longitude!!), proj.y(e.latitude!!))
                val r = (if (e.id == selected) 9.dp else 6.dp).toPx() / zoom
                drawCircle(surface, r + 2.dp.toPx() / zoom, c)
                drawCircle(EventColors.of(e.type), r, c)
            }
        }
        Row(
            Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(8.dp))
                .background(Card1.copy(alpha = 0.85f)).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("● ", color = OkGreen, style = MaterialTheme.typography.labelMedium)
            Text("salida   ", color = Muted, style = MaterialTheme.typography.labelMedium)
            Text("● ", color = RecordRed, style = MaterialTheme.typography.labelMedium)
            Text("llegada   · más claro = más rápido · punteado = sin GPS", color = Muted, style = MaterialTheme.typography.labelMedium)
        }
        roadMap?.let {
            Text(
                it.source.substringBefore(" 20"),
                Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Card1.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp),
                color = Muted, style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/** Más de esto sin puntos GPS se dibuja como hueco (punteado). */
private const val GAP_MS = 60_000L

private fun projection(points: List<TripPointEntity>, events: List<EventEntity>, w: Float, h: Float, density: Float): RouteProjection =
    RouteProjection(
        points.map { it.latitude } + events.mapNotNull { it.latitude },
        points.map { it.longitude } + events.mapNotNull { it.longitude },
        w, h, padding = 40f * density,
    )

/** Colores de los eventos: siempre acompañados del nombre del evento en la lista. */
object EventColors {
    fun of(type: String): Color = EventLook.color(type)
}
