package dev.localdashcam.ui.trips

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.app
import dev.localdashcam.ui.common.AppScreen
import dev.localdashcam.ui.common.EmptyState
import dev.localdashcam.ui.common.EventBadge
import dev.localdashcam.ui.common.EventLook
import dev.localdashcam.ui.common.Friendly
import dev.localdashcam.ui.common.GeoPoint
import dev.localdashcam.ui.common.MiniRoute
import dev.localdashcam.ui.common.StatTile
import dev.localdashcam.ui.theme.Card1
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.RecordRed
import dev.localdashcam.ui.theme.WarnYellow
import java.util.Calendar

data class TripRowUi(
    val id: Long,
    val startedAt: Long,
    val endedAt: Long,
    val distanceM: Double,
    val movingMs: Long,
    val maxKmh: Int,
    /** Tipos de evento del viaje (con repetidos, para contar). */
    val events: List<String>,
)

enum class Period(val label: String) { WEEK("Esta semana"), MONTH("Este mes"), ALL("Todo") }

/** Eventos que cuentan para el resumen de un viaje (no avisos neutros ni lecturas de patentes). */
private val COUNTED = setOf("IMPACT", "HARD_BRAKE", "FORWARD_COLLISION", "MANUAL_LOCK", "OVERSPEED", "LANE_DEPARTURE")

@Composable
fun TripsScreen(onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val db = LocalContext.current.app.database
    val trips by remember { db.trips().observeSummaries() }.collectAsStateWithLifecycle(null)
    val events by remember { db.events().observeBetween(0, Long.MAX_VALUE) }.collectAsStateWithLifecycle(emptyList())
    var period by rememberSaveable { mutableStateOf(Period.WEEK) }
    val rows = trips?.map { s ->
        val t = s.trip
        TripRowUi(
            t.id, t.startedAt, t.endedAt, t.distanceM, t.movingMs, t.maxSpeedKmh.toInt(),
            events.filter { it.timestamp in t.startedAt..t.endedAt && it.type in COUNTED }.map { it.type },
        )
    }
    TripsContent(
        rows, period, { period = it }, System.currentTimeMillis(), onOpen, onBack,
        route = { id ->
            val pts by produceState(emptyList<GeoPoint>(), id) {
                value = db.trips().points(id).map { GeoPoint(it.latitude, it.longitude) }
            }
            pts
        },
    )
}

private fun periodStart(p: Period, now: Long): Long = Calendar.getInstance().apply {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    when (p) {
        Period.WEEK -> add(Calendar.DAY_OF_YEAR, -6)
        Period.MONTH -> set(Calendar.DAY_OF_MONTH, 1)
        Period.ALL -> timeInMillis = 0
    }
}.timeInMillis

@Composable
fun TripsContent(
    rows: List<TripRowUi>?,
    period: Period,
    onPeriod: (Period) -> Unit,
    now: Long,
    onOpen: (Long) -> Unit,
    onBack: () -> Unit,
    route: @Composable (Long) -> List<GeoPoint>,
) {
    AppScreen("Mis viajes", onBack, subtitle = "Se guardan solos cuando grabas mientras manejas") { mod ->
        if (rows == null) return@AppScreen
        if (rows.isEmpty()) {
            EmptyState(Icons.Filled.Route, "Todavía no hay viajes", "Empieza a grabar y maneja: el recorrido, los km y los sustos quedan aquí.", mod)
            return@AppScreen
        }
        val from = periodStart(period, now)
        val inPeriod = rows.filter { it.startedAt >= from }
        Row(mod.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Resumen del período a la izquierda.
            Column(Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Period.entries.forEachIndexed { i, p ->
                        SegmentedButton(
                            selected = p == period, onClick = { onPeriod(p) },
                            shape = SegmentedButtonDefaults.itemShape(i, Period.entries.size),
                            colors = SegmentedButtonDefaults.colors(activeContainerColor = MaterialTheme.colorScheme.primary, activeContentColor = androidx.compose.ui.graphics.Color.Black),
                            label = { Text(p.label, maxLines = 1, style = MaterialTheme.typography.labelMedium) },
                            icon = {},
                        )
                    }
                }
                val ev = inPeriod.flatMap { it.events }
                StatTile(Friendly.km(inPeriod.sumOf { it.distanceM }), "en ${inPeriod.size} ${if (inPeriod.size == 1) "viaje" else "viajes"}", Icons.Filled.Route, Modifier.fillMaxWidth())
                StatTile(Friendly.duration(inPeriod.sumOf { it.movingMs }), "en movimiento", Icons.Filled.Schedule, Modifier.fillMaxWidth())
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("${ev.count { it == "LANE_DEPARTURE" }}", "salidas de carril", Icons.Filled.SwapHoriz, Modifier.weight(1f).fillMaxHeight(), tint = WarnYellow)
                    StatTile("${ev.count { it == "HARD_BRAKE" }}", "frenadas", Icons.AutoMirrored.Filled.TrendingDown, Modifier.weight(1f).fillMaxHeight(), tint = EventLook.color("HARD_BRAKE"))
                }
                StatTile("${ev.count { it == "IMPACT" }}", "golpes", Icons.Filled.CarCrash, Modifier.fillMaxWidth(), tint = RecordRed)
            }
            // Lista por día a la derecha.
            val groups = inPeriod.groupBy { Friendly.day(it.startedAt, now) }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (inPeriod.isEmpty()) {
                    item { Text("Sin viajes en este período.", color = Muted, modifier = Modifier.padding(top = 8.dp)) }
                }
                groups.forEach { (day, list) ->
                    item(key = "h_$day") { Text(day, style = MaterialTheme.typography.titleMedium, color = Muted) }
                    items(list, key = { it.id }) { TripCard(it, route(it.id)) { onOpen(it.id) } }
                }
            }
        }
    }
}

@Composable
private fun TripCard(t: TripRowUi, route: List<GeoPoint>, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Card1).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiniRoute(route, Modifier.width(120.dp).height(76.dp).clip(MaterialTheme.shapes.small))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${Friendly.clock(t.startedAt)} – ${Friendly.clock(t.endedAt)}", style = MaterialTheme.typography.bodyMedium, color = Muted)
            Text("${Friendly.km(t.distanceM)} · ${Friendly.duration(t.endedAt - t.startedAt)}", style = MaterialTheme.typography.titleLarge)
            Text("Máxima ${t.maxKmh} km/h", style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        val counts = t.events.groupingBy { it }.eachCount().entries.sortedByDescending { it.key in EventLook.IMPORTANT }
        if (counts.isEmpty()) {
            Text("Sin sustos", color = Muted, style = MaterialTheme.typography.bodySmall)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                counts.take(3).forEach { (type, n) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        EventBadge(type, 34.dp)
                        Text("$n", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
