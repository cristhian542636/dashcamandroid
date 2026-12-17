package dev.localdashcam.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.localdashcam.ui.common.GeoPoint
import dev.localdashcam.ui.theme.DashcamTheme

/** Dónde quedan las capturas (se revisan a mano, no se comparan). */
const val SHOTS = "build/screenshots"

/**
 * Dibuja y guarda una captura. El reloj de animación se avanza a mano: así las animaciones
 * que no terminan nunca (el botón que late) no dejan la prueba esperando.
 */
fun ComposeContentTestRule.shot(name: String, settle: Boolean = false, content: @Composable () -> Unit) {
    mainClock.autoAdvance = false
    setContent { DashcamTheme { content() } }
    mainClock.advanceTimeBy(700)
    if (settle) {
        // Lo que se calcula en segundo plano (el mapa de calles) necesita tiempo real.
        repeat(40) {
            Thread.sleep(75)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            mainClock.advanceTimeByFrame()
        }
    }
    onRoot().captureRoboImage("$SHOTS/$name.png")
}

/** Una calle dibujada, para no necesitar la cámara en las capturas. */
@Composable
fun FakeRoad() {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF5B7FA6), Color(0xFFB7C6D3)), endY = h * 0.5f))
        drawRect(Color(0xFF6E7A72), Offset(0f, h * 0.45f), androidx.compose.ui.geometry.Size(w, h * 0.55f))
        val road = Path().apply {
            moveTo(w * 0.46f, h * 0.45f); lineTo(w * 0.54f, h * 0.45f); lineTo(w * 1.05f, h); lineTo(-w * 0.05f, h); close()
        }
        drawPath(road, Color(0xFF3B3E44))
        for (i in 0 until 6) {
            val t0 = i / 6f
            val t1 = t0 + 0.07f
            fun y(t: Float) = h * 0.45f + (h * 0.55f) * t * t
            val x = w * 0.5f
            drawLine(Color(0xFFEDEDED), Offset(x, y(t0)), Offset(x, y(t1)), strokeWidth = 2f + 10f * t1)
        }
        // Un auto adelante.
        drawRoundRect(Color(0xFF8A1C1C), Offset(w * 0.44f, h * 0.52f), androidx.compose.ui.geometry.Size(w * 0.12f, h * 0.12f))
        drawRect(Color(0xFF1C2228), Offset(w * 0.455f, h * 0.535f), androidx.compose.ui.geometry.Size(w * 0.09f, h * 0.04f))
    }
}

/** Una ruta de ejemplo por la Av. Arequipa (Miraflores → Lince), sobre el mapa real. */
val SAMPLE_ROUTE: List<GeoPoint> = listOf(
    -12.11902 to -77.02892, -12.11607 to -77.02941, -12.11312 to -77.0299, -12.11018 to -77.03042,
    -12.10723 to -77.03096, -12.10429 to -77.03149, -12.10135 to -77.03202, -12.0984 to -77.03252,
    -12.09544 to -77.03296, -12.09247 to -77.03328, -12.0895 to -77.03366,
).map { GeoPoint(it.first, it.second) }
