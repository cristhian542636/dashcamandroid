package dev.localdashcam.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.localdashcam.ui.gallery.GalleryScreen
import dev.localdashcam.ui.gallery.PlayerScreen
import dev.localdashcam.ui.home.HomeScreen
import dev.localdashcam.ui.onboarding.OnboardingScreen
import dev.localdashcam.ui.record.RecordScreen
import dev.localdashcam.ui.performance.PerformanceScreen
import dev.localdashcam.ui.report.ReportScreen
import dev.localdashcam.ui.settings.SettingsScreen
import dev.localdashcam.ui.trips.TripDetailScreen
import dev.localdashcam.ui.trips.TripsScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val RECORD = "record"
    const val HOME = "home"
    const val GALLERY = "gallery"
    const val PLAYER = "player/{id}"
    const val SETTINGS = "settings"
    const val PERFORMANCE = "performance"
    const val TRIPS = "trips"
    const val TRIP = "trip/{id}"
    const val REPORT = "report/{id}"
    fun report(eventId: Long) = "report/$eventId"
    fun player(id: Long) = "player/$id"
    fun trip(id: Long) = "trip/$id"
}

@Composable
fun AppNav(
    hasCamera: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onLock: () -> Unit,
) {
    val nav = rememberNavController()
    // Transiciones suaves entre pantallas (entrar deslizando un poco, salir con fundido).
    NavHost(
        nav,
        startDestination = if (hasCamera) Routes.RECORD else Routes.ONBOARDING,
        enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 12 } },
        exitTransition = { fadeOut(tween(160)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 12 } },
    ) {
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
                onHome = { nav.navigate(Routes.HOME) { launchSingleTop = true } },
                onGallery = { nav.navigate(Routes.GALLERY) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onTrips = { nav.navigate(Routes.TRIPS) },
            )
        }
        composable(Routes.HOME) {
            val toCamera: () -> Unit = { if (!nav.popBackStack(Routes.RECORD, inclusive = false)) nav.navigate(Routes.RECORD) }
            HomeScreen(
                onDrive = { onStart(); toCamera() },
                onCamera = toCamera,
                onTrip = { nav.navigate(Routes.trip(it)) },
                onTrips = { nav.navigate(Routes.TRIPS) },
                onClip = { nav.navigate(Routes.player(it)) },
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
                onReport = { nav.navigate(Routes.report(it)) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onPermissions = { nav.navigate(Routes.ONBOARDING) },
                onPerformance = { nav.navigate(Routes.PERFORMANCE) },
            )
        }
        composable(Routes.TRIPS) {
            TripsScreen(onOpen = { nav.navigate(Routes.trip(it)) }, onBack = { nav.popBackStack() })
        }
        composable(Routes.TRIP, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            TripDetailScreen(
                tripId = entry.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() },
                onOpenClip = { nav.navigate(Routes.player(it)) },
                onReport = { nav.navigate(Routes.report(it)) },
            )
        }
        composable(Routes.REPORT, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            ReportScreen(eventId = entry.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
        }
        composable(Routes.PERFORMANCE) {
            PerformanceScreen(onBack = { nav.popBackStack() })
        }
    }
}
