package dev.localdashcam.ui.onboarding

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.localdashcam.ui.theme.OkGreen
import dev.localdashcam.util.Permissions

/**
 * Configuración inicial: permisos y exclusión de la optimización de batería de Samsung.
 * Solo la cámara es obligatoria; el resto mejora la experiencia y se puede saltar.
 */
@SuppressLint("BatteryLife")
@Composable
fun OnboardingScreen(onContinue: () -> Unit) {
    val context = LocalContext.current
    // Se incrementa al volver a la app (p. ej. desde Ajustes) para recalcular el estado.
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh++
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refresh++
    }

    val status = remember(refresh) { PermissionStatus.read(context) }
    val camera = status.camera
    val audio = status.audio
    val location = status.location
    val notifications = status.notifications
    val battery = status.battery

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Configuración inicial", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Todo el video se guarda solo en este celular. Concede estos permisos para grabar mientras manejas.",
            style = MaterialTheme.typography.bodyMedium,
        )

        StepCard(
            done = camera, title = "Cámara (obligatorio)",
            body = "Para grabar con la cámara principal trasera.",
            action = "Conceder", onAction = { permissionLauncher.launch(arrayOf(Permissions.CAMERA)) },
            onSettings = { settingsLauncher.launch(Permissions.appDetailsIntent(context)) },
        )
        StepCard(
            done = audio, title = "Micrófono",
            body = "Para grabar el audio de la cabina. Lo puedes desactivar en Ajustes.",
            action = "Conceder", onAction = { permissionLauncher.launch(arrayOf(Permissions.AUDIO)) },
            onSettings = { settingsLauncher.launch(Permissions.appDetailsIntent(context)) },
        )
        StepCard(
            done = location, title = "Ubicación precisa",
            body = "Para guardar la posición y velocidad de cada clip. Elige \"Mientras la app está en uso\" y \"Ubicación precisa\".",
            action = "Conceder", onAction = { permissionLauncher.launch(Permissions.LOCATION) },
            onSettings = { settingsLauncher.launch(Permissions.appDetailsIntent(context)) },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            StepCard(
                done = notifications, title = "Notificaciones",
                body = "Para mostrar la notificación fija de grabación con el botón Detener.",
                action = "Conceder",
                onAction = { permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) },
                onSettings = { settingsLauncher.launch(Permissions.appDetailsIntent(context)) },
            )
        }
        StepCard(
            done = battery, title = "Sin restricción de batería",
            body = "Evita que Android detenga la grabación. Acepta \"Permitir\" en el diálogo.",
            action = "Permitir",
            onAction = { settingsLauncher.launch(Permissions.requestIgnoreBatteryOptimizationsIntent(context)) },
            onSettings = null,
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Samsung: evitar que la app se duerma", fontWeight = FontWeight.SemiBold)
                Text(
                    "1. Toca \"Abrir información de la app\" → Batería → elige \"Sin restricciones\".\n" +
                        "2. Ajustes → Batería → Límites de uso en segundo plano: desactiva " +
                        "\"Poner apps sin usar en suspensión\" y agrega Dashcam Local a " +
                        "\"Apps que nunca se suspenden\".",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { settingsLauncher.launch(Permissions.appDetailsIntent(context)) }) {
                    Text("Abrir información de la app")
                }
            }
        }

        Spacer(Modifier.size(8.dp))
        Button(onClick = onContinue, enabled = camera, modifier = Modifier.fillMaxWidth()) {
            Text(if (camera) "Continuar" else "Concede la cámara para continuar")
        }
    }
}

@Composable
private fun StepCard(
    done: Boolean,
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
    onSettings: (() -> Unit)?,
) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = if (done) "Listo" else "Pendiente",
                tint = if (done) OkGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(body, style = MaterialTheme.typography.bodySmall)
            }
            if (!done) {
                Column(horizontalAlignment = Alignment.End) {
                    Button(onClick = onAction) { Text(action) }
                    // Si el usuario negó el permiso dos veces, Android ya no muestra el diálogo:
                    // queda el acceso directo a los ajustes de la app.
                    if (onSettings != null) {
                        OutlinedButton(onClick = onSettings) { Text("Ajustes") }
                    }
                }
            }
        }
    }
}

private data class PermissionStatus(
    val camera: Boolean,
    val audio: Boolean,
    val location: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
) {
    companion object {
        fun read(context: android.content.Context) = PermissionStatus(
            camera = Permissions.hasCamera(context),
            audio = Permissions.hasAudio(context),
            location = Permissions.hasFineLocation(context),
            notifications = Permissions.hasNotifications(context),
            battery = Permissions.isIgnoringBatteryOptimizations(context),
        )
    }
}
