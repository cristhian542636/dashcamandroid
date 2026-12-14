package dev.localdashcam.screens

import android.app.Application
import org.robolectric.RobolectricTestRunner
import dev.localdashcam.core.thermal.ThermalStatus
import dev.localdashcam.recording.BannerKind
import dev.localdashcam.ui.home.HomeContent
import dev.localdashcam.ui.home.HomeUi
import dev.localdashcam.ui.home.LastTripUi
import dev.localdashcam.ui.home.RecentEventUi
import dev.localdashcam.ui.home.WeekUi
import dev.localdashcam.ui.record.AssistantLook
import dev.localdashcam.ui.record.BannerUi
import dev.localdashcam.ui.record.RecordContent
import dev.localdashcam.ui.record.RecordUi
import dev.localdashcam.ui.theme.LockAmber
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.OkGreen
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Capturas de las pantallas con datos de ejemplo, para revisar el diseño sin el teléfono.
 * Correr: ./gradlew :app:testDebugUnitTest --tests '*Shots*'  → app/build/screenshots/
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xhdpi", application = Application::class)
class MainScreensShots {
    @get:Rule val rule = createComposeRule()

    private val recording = RecordUi(
        recording = true,
        elapsedMs = 12 * 60_000L + 34_000,
        speedKmh = 47,
        heat = ThermalStatus.NONE,
        keptText = "Guarda ~9 h",
        assistant = AssistantLook("Asistente activo", OkGreen, true),
        limitKmh = 60,
        overLimit = false,
        banner = null,
    )

    private fun record(name: String, ui: RecordUi, flash: Boolean = false) = rule.shot(name) {
        RecordContent(
            ui = ui, flash = flash,
            onStart = {}, onStop = {}, onLock = {}, onHome = {}, onGallery = {}, onTrips = {}, onSettings = {},
            onDim = {}, onTouch = {}, background = { FakeRoad() },
        )
    }

    @Test fun record_recording() = record("01_grabando", recording)

    @Test fun record_idle() = record(
        "02_lista",
        recording.copy(recording = false, elapsedMs = 0, speedKmh = null, limitKmh = null, assistant = AssistantLook("Asistente listo", Muted, false)),
    )

    @Test fun record_overspeed() = record(
        "03_exceso",
        recording.copy(speedKmh = 72, overLimit = true, heat = ThermalStatus.MODERATE, banner = BannerUi("Vas a 72 km/h, el límite es 60", BannerKind.WARNING)),
    )

    @Test fun record_protected() = record(
        "04_protegido",
        recording.copy(
            banner = BannerUi("Video protegido: no se borrará", BannerKind.LOCK),
            assistant = AssistantLook("Asistente en pausa (calor)", LockAmber, false), heat = ThermalStatus.SEVERE,
        ),
    )

    private val home = HomeUi(
        recording = false,
        lastTrip = LastTripUi(7, "Hoy · 08:12 – 08:47", "14,2 km", "35 min", 2, SAMPLE_ROUTE),
        week = WeekUi("86,4 km", "3 h 10 min", 9, 3, 1, 0),
        recent = listOf(
            RecentEventUi(1, 11, "HARD_BRAKE", "Hoy · 08:31", null),
            RecentEventUi(2, 12, "MANUAL_LOCK", "Ayer · 19:05", null),
            RecentEventUi(3, 13, "IMPACT", "Lunes 8 · 13:40", null),
        ),
    )

    private fun home(name: String, ui: HomeUi) = rule.shot(name) {
        HomeContent(ui, 1_765_700_000_000L, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun home_week() = home("05_hoy", home)

    @Test fun home_empty() = home("06_hoy_vacio", HomeUi(false, null, WeekUi("0 km", "0 min", 0, 0, 0, 0), emptyList()))
}
