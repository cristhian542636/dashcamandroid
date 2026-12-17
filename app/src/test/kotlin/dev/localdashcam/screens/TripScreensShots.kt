package dev.localdashcam.screens

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import dev.localdashcam.data.EventEntity
import dev.localdashcam.data.TripEntity
import dev.localdashcam.data.TripPointEntity
import dev.localdashcam.ui.trips.Period
import dev.localdashcam.ui.trips.TripDetailContent
import dev.localdashcam.ui.trips.TripRowUi
import dev.localdashcam.ui.trips.TripsContent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xhdpi", application = Application::class)
class TripScreensShots {
    @get:Rule val rule = createComposeRule()

    private val now = 1_765_720_000_000L
    private val min = 60_000L
    private val day = 24 * 60 * min

    private val rows = listOf(
        TripRowUi(1, now - 90 * min, now - 55 * min, 14_200.0, 30 * min, 72, listOf("HARD_BRAKE", "LANE_DEPARTURE", "LANE_DEPARTURE")),
        TripRowUi(2, now - day - 4 * 60 * min, now - day - 3 * 60 * min - 20 * min, 21_800.0, 35 * min, 88, emptyList()),
        TripRowUi(3, now - day - 9 * 60 * min, now - day - 8 * 60 * min - 30 * min, 9_400.0, 25 * min, 64, listOf("IMPACT")),
        TripRowUi(4, now - 3 * day, now - 3 * day + 22 * min, 6_100.0, 18 * min, 55, listOf("LANE_DEPARTURE")),
    )

    @Test fun trips() = rule.shot("20_viajes", settle = true) {
        TripsContent(rows, Period.WEEK, {}, now, {}, {}, route = { SAMPLE_ROUTE })
    }

    @Test fun trip_detail() = rule.shot("21_viaje", settle = true) {
        val start = now - 90 * min
        val pts = SAMPLE_ROUTE.mapIndexed { i, p -> TripPointEntity(i.toLong(), 1, start + i * 50_000L, p.lat, p.lon, 20f + i * 6) }
        val ev = listOf(
            EventEntity(1, "HARD_BRAKE", start + 12 * min, 11, pts[4].latitude, pts[4].longitude, 46f, 0.7),
            EventEntity(2, "LANE_DEPARTURE", start + 21 * min, null, pts[7].latitude, pts[7].longitude, 72f, null, "Saliendo del carril hacia la derecha"),
        )
        TripDetailContent(
            TripEntity(1, start, start + 35 * min, 14_200.0, 72f, 30 * min), pts, ev, selected = 1,
            onSelect = {}, onBack = {}, onDelete = {}, onOpenClip = {}, onMaps = {}, onReport = {},
        )
    }
}
