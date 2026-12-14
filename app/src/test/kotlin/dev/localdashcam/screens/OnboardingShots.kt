package dev.localdashcam.screens

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import dev.localdashcam.ui.onboarding.OnboardingContent
import dev.localdashcam.ui.onboarding.PermissionStatus
import dev.localdashcam.ui.onboarding.onboardingSteps
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xhdpi", application = Application::class)
class OnboardingShots {
    @get:Rule val rule = createComposeRule()

    private fun step(name: String, status: PermissionStatus, index: Int) = rule.shot(name) {
        OnboardingContent(onboardingSteps(status, true), index, {}, {}, {}, {}, canFinish = status.camera)
    }

    private val none = PermissionStatus(false, false, false, false, false)

    @Test fun welcome() = step("40_bienvenida", none, 0)
    @Test fun camera() = step("41_permiso_camara", none, 1)
    @Test fun location_after_camera() = step("42_permiso_ubicacion", none.copy(camera = true, audio = true), 3)
    @Test fun ready() = step("43_listo", PermissionStatus(true, true, true, true, false), 7)
}
