package dev.localdashcam.ui.gallery

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.app
import dev.localdashcam.data.SegmentEntity
import dev.localdashcam.data.SegmentStatus
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.common.Labels
import dev.localdashcam.ui.theme.LockAmber
import dev.localdashcam.ui.theme.RecordRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val dao = context.app.database.segments()
    val segments by remember { dao.observeFinished() }.collectAsStateWithLifecycle(emptyList())
    val total by remember { dao.observeTotalBytes() }.collectAsStateWithLifecycle(0L)
    val locked by remember { dao.observeLockedBytes() }.collectAsStateWithLifecycle(0L)
    var onlyLocked by rememberSaveable { mutableStateOf(false) }
    val shown = if (onlyLocked) segments.filter { it.locked } else segments

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Clips · ${Format.bytes(total)} (protegidos ${Format.bytes(locked)})") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                },
                actions = {
                    FilterChip(selected = !onlyLocked, onClick = { onlyLocked = false }, label = { Text("Todos") })
                    FilterChip(
                        selected = onlyLocked, onClick = { onlyLocked = true },
                        label = { Text("Protegidos") }, modifier = Modifier.padding(horizontal = 8.dp),
                    )
                },
            )
        },
    ) { padding ->
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(if (onlyLocked) "No hay clips protegidos" else "Todavía no hay clips")
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(240.dp),
                modifier = Modifier.fillMaxSize().padding(padding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
            ) {
                items(shown, key = { it.id }) { segment -> ClipCard(segment) { onOpen(segment.id) } }
            }
        }
    }
}

@Composable
private fun ClipCard(segment: SegmentEntity, onClick: () -> Unit) {
    val thumb by produceState<android.graphics.Bitmap?>(null, segment.filePath) {
        value = Thumbnails.load(segment.filePath)
    }
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.DarkGray)) {
            thumb?.let {
                Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Row(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                if (segment.status == SegmentStatus.CORRUPT) {
                    Icon(Icons.Filled.Warning, "Dañado", tint = RecordRed)
                }
                if (segment.locked) {
                    Row(
                        Modifier.background(LockAmber, MaterialTheme.shapes.small).padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Lock, null, tint = Color.Black, modifier = Modifier.padding(end = 2.dp))
                        Text(Labels.lockReason(segment.lockReason), color = Color.Black, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Column(Modifier.padding(8.dp)) {
            Text(Format.dateTime(segment.startedAt), fontWeight = FontWeight.SemiBold)
            Text(
                "${Format.duration(segment.durationMs ?: 0)} · ${segment.resolution}${segment.fps} ${segment.codec} · ${Format.bytes(segment.sizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
