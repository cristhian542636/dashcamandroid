package dev.localdashcam.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Colores con significado: siempre acompañados de un ícono o una palabra.
val RecordRed = Color(0xFFFF4D4F)
val LockAmber = Color(0xFFFFB300)
val OkGreen = Color(0xFF3DDC84)
val WarnYellow = Color(0xFFFFD54F)
val Accent = Color(0xFF4FC3F7)

/** Fondos en capas: negro para la cámara, gris muy oscuro para tarjetas. */
val Ink = Color(0xFF0B0D10)
val Card1 = Color(0xFF161A20)
val Card2 = Color(0xFF1F242C)
val Muted = Color(0xFF9AA3AE)

private val colors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00243A),
    primaryContainer = Color(0xFF0D3B57),
    onPrimaryContainer = Color(0xFFCDEBFF),
    secondary = LockAmber,
    onSecondary = Color.Black,
    tertiary = OkGreen,
    error = RecordRed,
    background = Ink,
    onBackground = Color(0xFFECEFF3),
    surface = Ink,
    onSurface = Color(0xFFECEFF3),
    surfaceVariant = Card2,
    onSurfaceVariant = Muted,
    surfaceContainerLowest = Ink,
    surfaceContainerLow = Card1,
    surfaceContainer = Card1,
    surfaceContainerHigh = Card2,
    surfaceContainerHighest = Color(0xFF283039),
    outline = Color(0xFF3A434E),
    outlineVariant = Color(0xFF2A313A),
)

/** Letra algo más grande que la estándar: se lee de reojo, en el auto. */
private val type = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Bold),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        bodyLarge = t.bodyLarge.copy(fontSize = 17.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 15.sp),
        bodySmall = t.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = t.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    )
}

private val shapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

/** Siempre oscuro: se usa de noche dentro del auto y en pantallas OLED. */
@Composable
fun DashcamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, shapes = shapes) {
        // Fondo oscuro y texto claro por defecto en todas las pantallas.
        androidx.compose.material3.Surface(color = colors.background, contentColor = colors.onBackground, content = content)
    }
}
