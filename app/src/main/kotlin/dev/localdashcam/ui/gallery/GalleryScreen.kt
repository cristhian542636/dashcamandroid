package dev.localdashcam.ui.gallery

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
fun GalleryScreen(onOpen: (Long) -> Unit, onBack: () -> Unit) {
    Text("Galería (paso 13)")
}

@Composable
fun PlayerScreen(segmentId: Long, onBack: () -> Unit) {
    Text("Reproductor (paso 13)")
}
