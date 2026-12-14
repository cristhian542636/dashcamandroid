package dev.localdashcam.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.app
import dev.localdashcam.data.SegmentStatus
import dev.localdashcam.ui.common.AppScreen
import dev.localdashcam.ui.common.EmptyState
import dev.localdashcam.ui.common.EventBadge
import dev.localdashcam.ui.common.EventLook
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.common.Friendly
import dev.localdashcam.ui.common.Labels
import dev.localdashcam.ui.common.VideoThumb
import dev.localdashcam.ui.theme.Card1
import dev.localdashcam.ui.theme.LockAmber
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.RecordRed

enum class ClipFilter(val label: String, val icon: ImageVector?) {
    ALL("Todos", null),
    LOCKED("Protegidos", Icons.Filled.Lock),
    EVENTS("Con eventos", Icons.Filled.Warning),
    PLATES("Con patentes", Icons.Filled.Badge),
}

/** Un clip como lo ve la galería. */
data class ClipUi(
    val id: Long,
    val path: String?,
    val startedAt: Long,
    val endedAt: Long?,
    val sizeBytes: Long,
    val locked: Boolean,
    val lockText: String?,
    val corrupt: Boolean,
    /** Tipos de evento del clip (sin las lecturas de patentes). */
    val events: List<String>,
    val hasPlates: Boolean,
)

private val SCANS = setOf("PLATE_SCAN", "CLIP_SCAN")

@Composable
fun GalleryScreen(onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val db = LocalContext.current.app.database
    val segments by remember { db.segments().observeFinished() }.collectAsStateWithLifecycle(null)
    val types by remember { db.events().observeSegmentTypes() }.collectAsStateWithLifecycle(emptyList())
    val plates by remember { db.plates().observeSegmentsWithPlates() }.collectAsStateWithLifecycle(emptyList())
    val total by remember { db.segments().observeTotalBytes() }.collectAsStateWithLifecycle(0L)
    val locked by remember { db.segments().observeLockedBytes() }.collectAsStateWithLifecycle(0L)
    var filter by rememberSaveable { mutableStateOf(ClipFilter.ALL) }

    val byClip = types.groupBy({ it.segmentId }, { it.type })
    val plateSet = plates.toSet()
    val clips = segments?.map { s ->
        ClipUi(
            id = s.id, path = s.filePath, startedAt = s.startedAt, endedAt = s.endedAt, sizeBytes = s.sizeBytes,
            locked = s.locked, lockText = if (s.locked) Labels.lockReason(s.lockReason) else null,
            corrupt = s.status == SegmentStatus.CORRUPT,
            events = byClip[s.id].orEmpty().filter { it !in SCANS }.distinct(),
            hasPlates = s.id in plateSet,
        )
    }
    GalleryContent(
        clips = clips,
        usage = "Usan ${Format.bytes(total)} · protegidos ${Format.bytes(locked)}",
        filter = filter, onFilter = { filter = it },
        now = System.currentTimeMillis(),
        onOpen = onOpen, onBack = onBack,
    )
}

@Composable
fun GalleryContent(
    clips: List<ClipUi>?,
    usage: String,
    filter: ClipFilter,
    onFilter: (ClipFilter) -> Unit,
    now: Long,
    onOpen: (Long) -> Unit,
    onBack: () -> Unit,
) {
    AppScreen(title = "Mis videos", subtitle = clips?.let { "${it.size} videos · $usage" }, onBack = onBack) { mod ->
        Column(mod.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ClipFilter.entries.forEach { f ->
                    FilterChip(
                        selected = f == filter,
                        onClick = { onFilter(f) },
                        label = { Text(f.label, style = MaterialTheme.typography.labelLarge) },
                        leadingIcon = f.icon?.let { { Icon(it, null, Modifier.size(18.dp)) } },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = Color.Black, selectedLeadingIconColor = Color.Black),
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
            if (clips == null) return@Column
            val shown = when (filter) {
                ClipFilter.ALL -> clips
                ClipFilter.LOCKED -> clips.filter { it.locked }
                ClipFilter.EVENTS -> clips.filter { it.events.isNotEmpty() }
                ClipFilter.PLATES -> clips.filter { it.hasPlates }
            }
            if (shown.isEmpty()) {
                val (title, body) = when (filter) {
                    ClipFilter.ALL -> "Todavía no hay videos" to "Toca el botón rojo en la cámara y empieza a manejar: los videos aparecen aquí."
                    ClipFilter.LOCKED -> "Nada protegido" to "Los videos con golpes se protegen solos. También puedes tocar «Proteger» mientras grabas."
                    ClipFilter.EVENTS -> "Sin eventos" to "Ningún video tiene golpes, frenadas ni avisos."
                    ClipFilter.PLATES -> "Sin patentes leídas" to "Abre un video y toca «Leer patentes» para buscarlas."
                }
                EmptyState(Icons.Filled.VideoLibrary, title, body)
                return@Column
            }
            val groups = shown.groupBy { Friendly.day(it.startedAt, now) }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(250.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                groups.forEach { (day, list) ->
                    item(key = "h_$day", span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                            Text(day, style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.width(10.dp))
                            Text("${list.size} ${if (list.size == 1) "video" else "videos"}", color = Muted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    items(list, key = { it.id }) { ClipCard(it) { onOpen(it.id) } }
                }
            }
        }
    }
}

@Composable
private fun ClipCard(c: ClipUi, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Card1).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            VideoThumb(c.path, Modifier.fillMaxSize())
            if (c.locked) {
                Row(
                    Modifier.align(Alignment.TopStart).padding(8.dp).clip(CircleShape).background(LockAmber)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Lock, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Protegido", color = Color.Black, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                c.events.sortedByDescending { it in EventLook.IMPORTANT }.take(3).forEach {
                    Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.65f))) { EventBadge(it, 30.dp) }
                }
                if (c.hasPlates) Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.65f))) { EventBadge("CLIP_SCAN", 30.dp) }
            }
            c.endedAt?.let {
                Text(
                    Friendly.duration(it - c.startedAt),
                    color = Color.White, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                Friendly.clock(c.startedAt) + (c.endedAt?.let { " – ${Friendly.clock(it)}" } ?: ""),
                style = MaterialTheme.typography.titleMedium,
            )
            val line = when {
                c.corrupt -> "Video dañado (se cortó la grabación)"
                c.events.isNotEmpty() -> c.events.sortedByDescending { it in EventLook.IMPORTANT }.joinToString(" · ") { Labels.eventType(it) }
                c.hasPlates -> "Patentes leídas"
                else -> "Sin eventos"
            }
            Text(
                line, maxLines = 1, style = MaterialTheme.typography.bodySmall,
                color = when {
                    c.corrupt -> RecordRed
                    c.events.isNotEmpty() -> EventLook.color(c.events.maxBy { it in EventLook.IMPORTANT })
                    else -> Muted
                },
            )
        }
    }
}
