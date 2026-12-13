package dev.localdashcam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.localdashcam.ui.onboarding.OnboardingScreen
import dev.localdashcam.ui.theme.DashcamTheme
import dev.localdashcam.util.Permissions

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DashcamTheme {
                var onboardingDone by remember { mutableStateOf(Permissions.hasCamera(this)) }
                if (!onboardingDone) {
                    OnboardingScreen(onContinue = { onboardingDone = true })
                } else {
                    // La pantalla de grabación llega en el paso 12.
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(getString(R.string.app_name))
                    }
                }
            }
        }
    }
}
