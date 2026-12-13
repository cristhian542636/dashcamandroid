package dev.localdashcam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val RecordRed = Color(0xFFE53935)
val LockAmber = Color(0xFFFFB300)
val OkGreen = Color(0xFF43A047)

private val colors = darkColorScheme(
    primary = Color(0xFF64B5F6),
    secondary = LockAmber,
    error = RecordRed,
    background = Color.Black,
    surface = Color(0xFF121417),
)

/** Siempre oscuro: se usa de noche dentro del auto y en pantallas OLED. */
@Composable
fun DashcamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
