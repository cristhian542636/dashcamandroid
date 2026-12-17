package dev.localdashcam.screens

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.localdashcam.data.AppDatabase
import dev.localdashcam.data.EventEntity
import dev.localdashcam.map.RoadMapStore
import dev.localdashcam.report.IncidentReport
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** El recuadro "Recorrido" del informe PDF, dibujado 4 veces más grande para revisarlo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ReportMapShots {

    @Test
    fun report_route() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val map = runBlocking { RoadMapStore.get(context) }
        val start = 1_765_720_000_000L
        // ±2 min alrededor del evento, con un hueco de 90 s sin GPS a la mitad.
        val route = SAMPLE_ROUTE.mapIndexed { i, p -> Triple(start + i * 20_000L + if (i >= 6) 90_000L else 0L, p.lat, p.lon) }
        val ev = EventEntity(1, "HARD_BRAKE", start + 60_000, 1, SAMPLE_ROUTE[3].lat, SAMPLE_ROUTE[3].lon, 46f, 0.7)
        val scale = 4f
        val w = 251f
        val h = 150f
        val bmp = Bitmap.createBitmap((w * scale + 8).toInt(), (h * scale + 8).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.scale(scale, scale)
        IncidentReport(context, db).drawRoute(c, RectF(1f, 1f, 1f + w, 1f + h), route, ev, map)
        val out = File("build/outputs/roborazzi/$SHOTS/50_informe_recorrido.png").apply { parentFile?.mkdirs() }
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        db.close()
    }
}
