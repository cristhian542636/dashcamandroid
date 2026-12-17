package dev.localdashcam.screens

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import dev.localdashcam.ui.gallery.ClipFilter
import dev.localdashcam.ui.gallery.ClipUi
import dev.localdashcam.ui.gallery.GalleryContent
import dev.localdashcam.ui.gallery.PlateUi
import dev.localdashcam.ui.gallery.PlayerClipUi
import dev.localdashcam.ui.gallery.PlayerContent
import dev.localdashcam.ui.gallery.PlayerEventUi
import dev.localdashcam.ui.gallery.ScanUi
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xhdpi", application = Application::class)
class VideoScreensShots {
    @get:Rule val rule = createComposeRule()

    private val now = 1_765_720_000_000L // un domingo a media mañana
    private val min = 60_000L
    private val day = 24 * 60 * min

    private fun clip(id: Long, at: Long, locked: Boolean = false, events: List<String> = emptyList(), plates: Boolean = false, corrupt: Boolean = false) =
        ClipUi(id, null, at, at + 3 * min, 180_000_000, locked, if (locked) "Golpe" else null, corrupt, events, plates)

    private val clips = listOf(
        clip(1, now - 20 * min),
        clip(2, now - 23 * min, events = listOf("HARD_BRAKE", "LANE_DEPARTURE"), plates = true),
        clip(3, now - 26 * min, locked = true, events = listOf("IMPACT")),
        clip(4, now - day - 50 * min, events = listOf("LANE_DEPARTURE")),
        clip(5, now - day - 53 * min),
        clip(6, now - 6 * day, plates = true),
        clip(7, now - 6 * day - 3 * min, corrupt = true),
    )

    @Test fun gallery() = rule.shot("10_videos") {
        GalleryContent(clips, "Usan 1,2 GB · protegidos 180 MB", ClipFilter.ALL, {}, now, {}, {})
    }

    @Test fun gallery_empty() = rule.shot("11_videos_vacio") {
        GalleryContent(emptyList(), "Usan 0 B", ClipFilter.PLATES, {}, now, {}, {})
    }

    private val playerClip = PlayerClipUi(
        "Hoy · 08:31", 3 * min, true, true, "Golpe", false,
        listOf("Video: 1920x1080 a 30 cuadros/s · H264 · con audio", "Tamaño: 180 MB"),
    )

    private fun player(name: String, clip: PlayerClipUi, events: List<PlayerEventUi>) = rule.shot(name) {
        PlayerContent(
            clip, events, positionMs = 72_000, hasOlder = true, hasNewer = false,
            onBack = {}, onOlder = {}, onNewer = {}, onSeek = {}, onToggleLock = {}, onShare = {}, onExport = {},
            onDelete = {}, onReadPlates = {}, onRescan = {}, onReport = {}, video = { FakeRoad() },
        )
    }

    @Test fun player_events() = player(
        "12_reproductor",
        playerClip,
        listOf(
            PlayerEventUi(1, "HARD_BRAKE", 64_000, "Frenada fuerte", "08:32 · 46 km/h · 0,7 g", null, null, emptyList(), ScanUi.Idle),
            PlayerEventUi(
                2, "IMPACT", 118_000, "Golpe", "08:33 · 12 km/h · 2,9 g", null, null,
                listOf(PlateUi("ABC-123", "08:33:02", 9, null), PlateUi("B7K-420", "08:32:57", 4, null)), ScanUi.Idle,
            ),
            PlayerEventUi(3, "CLIP_SCAN", 0, "Patentes del clip completo", "Todo el video", null, null, emptyList(), ScanUi.Running(0.42f)),
        ),
    )

    @Test fun player_quiet() = player("13_reproductor_sin_eventos", playerClip.copy(locked = false, lockText = null), emptyList())
}
