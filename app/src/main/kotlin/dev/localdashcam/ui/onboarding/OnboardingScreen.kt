package dev.localdashcam.ui.onboarding

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.localdashcam.ui.theme.Card1
import dev.localdashcam.ui.theme.Card2
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.OkGreen
import dev.localdashcam.util.Permissions

enum class StepKey(val short: String) {
    WELCOME("Bienvenida"), CAMERA("Cámara"), MIC("Micrófono"), LOCATION("Ubicación"),
    NOTIFICATIONS("Notificaciones"), BATTERY("Batería"), SAMSUNG("Ajuste de Samsung"), READY("¡Listo!"),
}

/** Un paso de la bienvenida. done = null si es solo informativo. */
data class StepUi(
    val key: StepKey,
    val icon: ImageVector,
    val title: String,
    val why: String,
    val done: Boolean?,
    val optional: Boolean,
    val action: String?,
)

fun onboardingSteps(s: PermissionStatus, askNotifications: Boolean): List<StepUi> = listOfNotNull(
    StepUi(
        StepKey.WELCOME, Icons.Filled.DirectionsCar, "Hola, soy tu dashcam",
        "Grabo la calle mientras manejas, guardo los golpes y te aviso de peligros. " +
            "Todo queda en este teléfono: la app ni siquiera tiene permiso de internet.\n\nTe pido unos permisos, uno por uno.",
        null, false, "Empezar",
    ),
    StepUi(
        StepKey.CAMERA, Icons.Filled.Videocam, "Cámara",
        "Para grabar con la cámara trasera. Es lo único obligatorio.",
        s.camera, false, "Permitir cámara",
    ),
    StepUi(
        StepKey.MIC, Icons.Filled.Mic, "Micrófono",
        "Para que el video tenga sonido (lo que se dice en el auto, bocinas, el golpe). Se puede apagar en Ajustes.",
        s.audio, true, "Permitir micrófono",
    ),
    StepUi(
        StepKey.LOCATION, Icons.Filled.LocationOn, "Ubicación",
        "Para guardar dónde y a qué velocidad ibas. Elige «Mientras la app está en uso» y deja activa «Ubicación precisa».",
        s.location, true, "Permitir ubicación",
    ),
    if (askNotifications) StepUi(
        StepKey.NOTIFICATIONS, Icons.Filled.Notifications, "Notificaciones",
        "Muestra un aviso fijo mientras graba, con un botón para detener desde cualquier pantalla.",
        s.notifications, true, "Permitir notificaciones",
    ) else null,
    StepUi(
        StepKey.BATTERY, Icons.Filled.BatteryChargingFull, "Que Android no la detenga",
        "Así la grabación sigue aunque apagues la pantalla o abras otra app. En el diálogo, toca «Permitir».",
        s.battery, true, "Quitar restricción",
    ),
    StepUi(
        StepKey.SAMSUNG, Icons.Filled.PhoneAndroid, "Un paso más en Samsung",
        "1. Toca «Abrir información de la app» → Batería → «Sin restricciones».\n" +
            "2. Ajustes → Batería → Límites de uso en segundo plano → agrega Dashcam Local a «Apps que nunca se suspenden».",
        null, true, "Abrir información de la app",
    ),
    StepUi(
        StepKey.READY, Icons.Filled.Flag, "¡Todo listo!",
        "Pon el teléfono en el soporte, con la cámara mirando la calle, y toca el botón rojo. Buen viaje.",
        null, false, "Ir a la cámara",
    ),
)

/**
 * Bienvenida paso a paso: un permiso por pantalla, con su porqué.
 * Solo la cámara es obligatoria; el resto se puede saltar.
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
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }

    val status = remember(refresh) { PermissionStatus.read(context) }
    val steps = onboardingSteps(status, Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
    // Si ya se concedió la cámara (se volvió desde Ajustes), empezar en lo que falta.
    var current by rememberSaveable {
        mutableIntStateOf(
            if (!status.camera) 0 else steps.indexOfFirst { it.done == false }.takeIf { it >= 0 } ?: steps.lastIndex,
        )
    }
    // Al conceder el permiso que se acaba de pedir, pasar solo al siguiente paso.
    val step = steps[current.coerceIn(steps.indices)]
    var asked by remember { mutableStateOf<StepKey?>(null) }
    LaunchedEffect(status, step.key) {
        if (asked == step.key && step.done == true) {
            asked = null
            current = (current + 1).coerceAtMost(steps.lastIndex)
        }
    }
    val openAppSettings = { settingsLauncher.launch(Permissions.appDetailsIntent(context)) }

    OnboardingContent(
        steps, current,
        onSelect = { current = it },
        onAction = {
            asked = step.key
            when (step.key) {
                StepKey.WELCOME -> current++
                StepKey.CAMERA -> permissionLauncher.launch(arrayOf(Permissions.CAMERA))
                StepKey.MIC -> permissionLauncher.launch(arrayOf(Permissions.AUDIO))
                StepKey.LOCATION -> permissionLauncher.launch(Permissions.LOCATION)
                StepKey.NOTIFICATIONS -> permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                StepKey.BATTERY -> settingsLauncher.launch(Permissions.requestIgnoreBatteryOptimizationsIntent(context))
                StepKey.SAMSUNG -> openAppSettings()
                StepKey.READY -> onContinue()
            }
        },
        onNext = { current = (current + 1).coerceAtMost(steps.lastIndex) },
        onAppSettings = openAppSettings,
        canFinish = status.camera,
    )
}

@Composable
fun OnboardingContent(
    steps: List<StepUi>,
    current: Int,
    onSelect: (Int) -> Unit,
    onAction: () -> Unit,
    onNext: () -> Unit,
    onAppSettings: () -> Unit,
    canFinish: Boolean,
) {
    val step = steps[current.coerceIn(steps.indices)]
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Izquierda: la lista de pasos, con su estado.
        Column(
            Modifier.width(280.dp).fillMaxHeight().background(Card1).verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        ) {
            Text("Dashcam Local", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
            Text("Configuración · paso ${current + 1} de ${steps.size}", color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(10.dp))
            steps.forEachIndexed { i, st ->
                Row(
                    Modifier.fillMaxWidth().clickable { onSelect(i) }
                        .background(if (i == current) Card2 else Color.Transparent)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        when (st.done) {
                            true -> Icons.Filled.CheckCircle
                            false -> Icons.Filled.RadioButtonUnchecked
                            null -> st.icon
                        },
                        null,
                        tint = when {
                            st.done == true -> OkGreen
                            i == current -> MaterialTheme.colorScheme.primary
                            else -> Muted
                        },
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        st.key.short, maxLines = 1,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (i == current) Color.White else Muted,
                        fontWeight = if (i == current) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }

        // Derecha: el paso actual, grande.
        AnimatedContent(
            targetState = current,
            transitionSpec = { (slideInHorizontally { it / 4 } + fadeIn()) togetherWith fadeOut() },
            modifier = Modifier.weight(1f).fillMaxHeight(),
            label = "step",
        ) { idx ->
            val st = steps[idx.coerceIn(steps.indices)]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 40.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.size(84.dp).clip(CircleShape)
                        .background(if (st.done == true) OkGreen.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(st.icon, null, tint = if (st.done == true) OkGreen else MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(st.title + if (st.optional) "  (opcional)" else "", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(st.why, style = MaterialTheme.typography.bodyLarge, color = Muted, modifier = Modifier.widthIn(max = 520.dp))
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    when {
                        st.done == true -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.CheckCircle, null, tint = OkGreen)
                                Spacer(Modifier.width(8.dp))
                                Text("Listo", color = OkGreen, style = MaterialTheme.typography.titleMedium)
                            }
                            Button(onClick = onNext, modifier = Modifier.height(56.dp)) { Text("Siguiente") }
                        }
                        st.key == StepKey.READY -> Button(
                            onClick = onAction, enabled = canFinish, modifier = Modifier.height(56.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        ) { Text(if (canFinish) st.action.orEmpty() else "Falta permitir la cámara", style = MaterialTheme.typography.titleMedium) }
                        else -> {
                            Button(onClick = onAction, modifier = Modifier.height(56.dp)) {
                                Text(st.action.orEmpty(), style = MaterialTheme.typography.titleMedium)
                            }
                            if (st.optional) TextButton(onClick = onNext, modifier = Modifier.height(56.dp)) { Text("Ahora no") }
                        }
                    }
                }
                if (st.done == false) {
                    Spacer(Modifier.height(8.dp))
                    // Si se negó dos veces, Android ya no muestra el diálogo: queda ir a los ajustes de la app.
                    TextButton(onClick = onAppSettings) { Text("¿No aparece el diálogo? Abrir los ajustes de la app") }
                }
            }
        }
    }
}

data class PermissionStatus(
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
