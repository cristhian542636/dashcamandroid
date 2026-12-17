package dev.localdashcam.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.app
import dev.localdashcam.ui.common.AppCard
import dev.localdashcam.ui.common.EventBadge
import dev.localdashcam.ui.common.EventLook
import dev.localdashcam.ui.common.Friendly
import dev.localdashcam.ui.common.GeoPoint
import dev.localdashcam.ui.common.Labels
import dev.localdashcam.ui.common.MiniRoute
import dev.localdashcam.ui.common.StatTile
import dev.localdashcam.ui.common.VideoThumb
import dev.localdashcam.ui.theme.Card1
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.RecordRed
import dev.localdashcam.ui.theme.WarnYellow
import java.util.Calendar
import kotlinx.coroutines.flow.combine

data class HomeUi(
    val recording: Boolean,
    val lastTrip: LastTripUi?,
    val week: WeekUi,
    val recent: List<RecentEventUi>,
)

data class LastTripUi(
    val id: Long,
    val title: String,
    val km: String,
    val duration: String,
    val events: Int,
    val route: List<GeoPoint>,
)

data class WeekUi(val km: String, val driving: String, val trips: Int, val laneDepartures: Int, val brakes: Int, val impacts: Int)

data class RecentEventUi(val eventId: Long, val segmentId: Long, val type: String, val whenText: String, val thumbPath: String?)

private const val WEEK_MS = 7 * 24 * 3600 * 1000L

/** Pantalla de inicio "Hoy": empezar a manejar, el último viaje y tu semana. */
@Composable
fun HomeScreen(
    onDrive: () -> Unit,
    onCamera: () -> Unit,
    onTrip: (Long) -> Unit,
    onTrips: () -> Unit,
    onClip: (Long) -> Unit,
    onGallery: () -> Unit,
    onSettings: () -> Unit,
) {
    val app = LocalContext.current.app
    val db = app.database
    val state by app.recorderHub.state.collectAsStateWithLifecycle()
    val now = remember { System.currentTimeMillis() }
    val weekAgo = now - WEEK_MS

    val trips by remember { db.trips().observeSummaries() }.collectAsStateWithLifecycle(emptyList())
    val weekEvents by remember { db.events().observeBetween(weekAgo, Long.MAX_VALUE) }.collectAsStateWithLifecycle(emptyList())
    val recent by remember {
        db.events().observeAll().combine(db.segments().observeFinished()) { events, segments ->
            val byId = segments.associateBy { it.id }
            events.asSequence()
                .filter { it.type in EventLook.IMPORTANT && it.segmentId != null && it.segmentId in byId }
                .distinctBy { it.segmentId }
                .take(10)
                .map { RecentEventUi(it.id, it.segmentId!!, it.type, "${Friendly.day(it.timestamp)} · ${Friendly.clock(it.timestamp)}", byId[it.segmentId]?.filePath) }
                .toList()
        }
    }.collectAsStateWithLifecycle(emptyList())

    val latest = trips.firstOrNull()
    val route by produceState(emptyList<GeoPoint>(), latest?.trip?.id) {
        value = latest?.let { s -> db.trips().points(s.trip.id).map { GeoPoint(it.latitude, it.longitude) } }.orEmpty()
    }

    val weekTrips = trips.filter { it.trip.startedAt >= weekAgo }
    val ui = HomeUi(
        recording = state.recording,
        lastTrip = latest?.let {
            val t = it.trip
            LastTripUi(
                id = t.id,
                title = "${Friendly.day(t.startedAt)} · ${Friendly.clock(t.startedAt)} – ${Friendly.clock(t.endedAt)}",
                km = Friendly.km(t.distanceM),
                duration = Friendly.duration(t.endedAt - t.startedAt),
                events = it.eventCount,
                route = route,
            )
        },
        week = WeekUi(
            km = Friendly.km(weekTrips.sumOf { it.trip.distanceM }),
            driving = Friendly.duration(weekTrips.sumOf { it.trip.movingMs }),
            trips = weekTrips.size,
            laneDepartures = weekEvents.count { it.type == "LANE_DEPARTURE" },
            brakes = weekEvents.count { it.type == "HARD_BRAKE" },
            impacts = weekEvents.count { it.type == "IMPACT" },
        ),
        recent = recent,
    )
    HomeContent(ui, now, onDrive, onCamera, onTrip, onTrips, onClip, onGallery, onSettings)
}

private fun greeting(now: Long): String = when (Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Buenos días"
    in 12..18 -> "Buenas tardes"
    else -> "Buenas noches"
}

@Composable
fun HomeContent(
    ui: HomeUi,
    now: Long,
    onDrive: () -> Unit,
    onCamera: () -> Unit,
    onTrip: (Long) -> Unit,
    onTrips: () -> Unit,
    onClip: (Long) -> Unit,
    onGallery: () -> Unit,
    onSettings: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Izquierda: saludo, botón principal y la semana.
        Column(Modifier.weight(0.9f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting(now), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(Friendly.day(now, now) + " · todo se guarda solo en tu teléfono", style = MaterialTheme.typography.bodyMedium, color = Muted)
                }
                IconButton(onClick = onSettings, modifier = Modifier.size(56.dp)) { Icon(Icons.Filled.Settings, "Ajustes") }
            }
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (ui.recording) onCamera() else onDrive()
                },
                modifier = Modifier.fillMaxWidth().height(64.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RecordRed, contentColor = Color.White),
                shape = MaterialTheme.shapes.large,
            ) {
                Icon(if (ui.recording) Icons.Filled.Videocam else Icons.Filled.DirectionsCar, null, Modifier.size(30.dp))
                Spacer(Modifier.width(12.dp))
                Text(if (ui.recording) "Grabando · volver a la cámara" else "Empezar a manejar", style = MaterialTheme.typography.titleLarge)
            }
            Text("Tu semana", style = MaterialTheme.typography.titleMedium, color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(ui.week.km, "recorridos", Icons.Filled.Route, Modifier.weight(1f))
                StatTile(ui.week.driving, "manejando", Icons.Filled.Schedule, Modifier.weight(1f))
            }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("${ui.week.laneDepartures}", "salidas de carril", Icons.Filled.SwapHoriz, Modifier.weight(1f).fillMaxHeight(), tint = WarnYellow)
                StatTile("${ui.week.brakes}", "frenadas", Icons.AutoMirrored.Filled.TrendingDown, Modifier.weight(1f).fillMaxHeight(), tint = EventLook.color("HARD_BRAKE"))
                StatTile("${ui.week.impacts}", "golpes", Icons.Filled.CarCrash, Modifier.weight(1f).fillMaxHeight(), tint = RecordRed)
            }
            if (ui.week.trips > 0 && ui.week.laneDepartures + ui.week.brakes + ui.week.impacts == 0) {
                Text("¡Semana tranquila! Sin sustos en ${ui.week.trips} ${if (ui.week.trips == 1) "viaje" else "viajes"}.", color = Muted)
            }
        }

        // Derecha: último viaje y videos con eventos.
        Column(Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Header("Último viaje", "Ver todos", onTrips)
            val t = ui.lastTrip
            if (t == null) {
                AppCard { Text("Aún no hay viajes. Se guardan solos cuando grabas mientras manejas.", color = Muted) }
            } else {
                AppCard(onClick = { onTrip(t.id) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        MiniRoute(t.route, Modifier.width(130.dp).height(84.dp).clip(MaterialTheme.shapes.small))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${t.km} · ${t.duration}", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                if (t.events == 0) "Sin eventos" else "${t.events} ${if (t.events == 1) "evento" else "eventos"} · toca para ver",
                                color = if (t.events == 0) Muted else WarnYellow, style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
            Header("Videos con eventos", "Mis videos", onGallery)
            if (ui.recent.isEmpty()) {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VideoLibrary, null, tint = Muted)
                        Spacer(Modifier.width(12.dp))
                        Text("Ningún golpe ni frenada fuerte. Los videos con eventos aparecen aquí.", color = Muted)
                    }
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(ui.recent, key = { it.eventId }) { RecentCard(it) { onClip(it.segmentId) } }
                }
            }
        }
    }
}

@Composable
private fun Header(title: String, action: String, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun RecentCard(e: RecentEventUi, onClick: () -> Unit) {
    Column(Modifier.width(150.dp).clip(MaterialTheme.shapes.medium).background(Card1).clickable(onClick = onClick)) {
        Box {
            VideoThumb(e.thumbPath, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            Box(Modifier.padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))) { EventBadge(e.type, 30.dp) }
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(Labels.eventType(e.type), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(e.whenText, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1)
        }
    }
}
