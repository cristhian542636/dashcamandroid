package dev.localdashcam

import dev.localdashcam.core.model.Resolution
import dev.localdashcam.core.model.VideoCodec
import dev.localdashcam.data.Settings
import dev.localdashcam.ui.settings.SettingsPresets
import dev.localdashcam.ui.settings.SettingsPresets.Level
import dev.localdashcam.ui.settings.SettingsPresets.Quality
import dev.localdashcam.ui.settings.SettingsPresets.Timing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsPresetsTest {
    private val d = Settings()

    @Test fun defaults_are_normal_medium_normal() {
        assertEquals(Quality.NORMAL, SettingsPresets.quality(d, hevc = true))
        assertEquals(Level.MEDIUM, SettingsPresets.sensitivity(d))
        assertEquals(Timing.NORMAL, SettingsPresets.timing(d))
    }

    @Test fun every_preset_round_trips() {
        for (hevc in listOf(true, false)) for (q in Quality.entries) {
            assertEquals(q, SettingsPresets.quality(SettingsPresets.apply(q, d, hevc), hevc))
        }
        for (l in Level.entries) assertEquals(l, SettingsPresets.sensitivity(SettingsPresets.apply(l, d)))
        for (t in Timing.entries) assertEquals(t, SettingsPresets.timing(SettingsPresets.apply(t, d)))
    }

    @Test fun max_uses_4k_and_hevc_only_when_supported() {
        val withHevc = SettingsPresets.apply(Quality.MAX, d, hevc = true)
        assertEquals(Resolution.UHD, withHevc.resolution)
        assertEquals(VideoCodec.H265, withHevc.codec)
        assertEquals(VideoCodec.H264, SettingsPresets.apply(Quality.MAX, d, hevc = false).codec)
    }

    @Test fun hand_tuned_values_are_custom() {
        assertNull(SettingsPresets.quality(d.copy(bitrateMbps = 40), hevc = true))
        assertNull(SettingsPresets.sensitivity(d.copy(impactG = 2.7f)))
        assertNull(SettingsPresets.timing(d.copy(ttcThresholdS = 2.2f)))
    }

    @Test fun presets_keep_other_settings() {
        val s = d.copy(recordAudio = false, storageQuotaGb = 64)
        val r = SettingsPresets.apply(Level.HIGH, SettingsPresets.apply(Quality.HIGH, s, hevc = true))
        assertEquals(false, r.recordAudio)
        assertEquals(64, r.storageQuotaGb)
    }
}
