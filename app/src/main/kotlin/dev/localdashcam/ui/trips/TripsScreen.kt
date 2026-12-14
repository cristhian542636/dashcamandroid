package dev.localdashcam.ui.trips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.app
import dev.localdashcam.data.TripSummary
import dev.localdashcam.ui.common.Format

/** Lista de viajes (los más recientes primero). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsScreen(onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val dao = LocalContext.current.app.database.trips()
    val trips by remember { dao.observeSummaries() }.collectAsStateWithLifecycle(null)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Viajes") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            )
        },
    ) { padding ->
        val list = trips
        if (list != null && list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Todavía no hay viajes. Se registran solos al grabar mientras manejas.")
            }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(list.orEmpty(), key = { it.trip.id }) { TripCard(it) { onOpen(it.trip.id) } }
        }
    }
}

@Composable
private fun TripCard(summary: TripSummary, onClick: () -> Unit) {
    val t = summary.trip
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${Format.dateTime(t.startedAt)} – ${Format.time(t.endedAt)}",
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                if (summary.eventCount > 0) {
                    Text(
                        "${summary.eventCount} ${if (summary.eventCount == 1) "evento" else "eventos"}",
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Text(
                TripFormat.summaryLine(t),
                style = MaterialTheme.typography.bodyMedium, color = Color.LightGray,
            )
        }
    }
}
