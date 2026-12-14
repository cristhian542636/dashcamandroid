package dev.localdashcam.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.localdashcam.ui.gallery.GalleryScreen
import dev.localdashcam.ui.gallery.PlayerScreen
import dev.localdashcam.ui.onboarding.OnboardingScreen
import dev.localdashcam.ui.record.RecordScreen
import dev.localdashcam.ui.performance.PerformanceScreen
import dev.localdashcam.ui.settings.SettingsScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val RECORD = "record"
    const val GALLERY = "gallery"
    const val PLAYER = "player/{id}"
    const val SETTINGS = "settings"
    const val PERFORMANCE = "performance"
    fun player(id: Long) = "player/$id"
}

@Composable
fun AppNav(
    hasCamera: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onLock: () -> Unit,
) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = if (hasCamera) Routes.RECORD else Routes.ONBOARDING) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(onContinue = {
                if (!nav.popBackStack(Routes.RECORD, inclusive = false)) {
                    nav.navigate(Routes.RECORD) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                }
            })
        }
        composable(Routes.RECORD) {
            RecordScreen(
                onStart = onStart, onStop = onStop, onLock = onLock,
                onGallery = { nav.navigate(Routes.GALLERY) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.GALLERY) {
            GalleryScreen(onOpen = { nav.navigate(Routes.player(it)) }, onBack = { nav.popBackStack() })
        }
        composable(Routes.PLAYER, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            PlayerScreen(
                segmentId = entry.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() },
                // Saltar al clip anterior/siguiente sin apilar pantallas.
                onOpen = { id -> nav.navigate(Routes.player(id)) { popUpTo(Routes.GALLERY) } },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onPermissions = { nav.navigate(Routes.ONBOARDING) },
                onPerformance = { nav.navigate(Routes.PERFORMANCE) },
            )
        }
        composable(Routes.PERFORMANCE) {
            PerformanceScreen(onBack = { nav.popBackStack() })
        }
    }
}
