package dev.localdashcam.screens

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import dev.localdashcam.data.Settings
import dev.localdashcam.ui.settings.SettingsContent
import dev.localdashcam.ui.settings.StorageInfo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xhdpi", application = Application::class)
class SettingsShots {
    @get:Rule val rule = createComposeRule()

    private fun settings(name: String, s: Settings = Settings(), advanced: Boolean = false) = rule.shot(name) {
        SettingsContent(
            s, hevcSupported = true, storage = StorageInfo(400, 310L * 1024 * 1024 * 1024),
            update = {}, onListen = {}, onBack = {}, onPermissions = {}, onPerformance = {}, onExportCsv = {},
            advancedOpen = advanced,
        )
    }

    @Test fun settings() = settings("30_ajustes")

    /** Página completa, alta, para revisar todo de una vez. */
    @Config(qualifiers = "w891dp-h2600dp-xhdpi")
    @Test fun settings_full() = settings("31_ajustes_completo")

    @Config(qualifiers = "w891dp-h2600dp-xhdpi")
    @Test fun settings_advanced() = settings("32_ajustes_avanzadas", Settings(bitrateMbps = 40), advanced = true)
}
