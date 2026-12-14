package dev.localdashcam.ui.settings

import android.os.StatFs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.BuildConfig
import dev.localdashcam.alert.AlertPlayer
import dev.localdashcam.app
import dev.localdashcam.data.AiBackend
import dev.localdashcam.core.model.Resolution
import dev.localdashcam.core.model.VideoCodec
import dev.localdashcam.data.ScreenMode
import dev.localdashcam.data.Settings
import dev.localdashcam.recording.CameraPipeline
import dev.localdashcam.storage.ThermalLogExporter
import dev.localdashcam.ui.common.Format
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onPermissions: () -> Unit, onPerformance: () -> Unit) {
    val context = LocalContext.current
    val store = context.app.settings
    val s by store.settings.collectAsStateWithLifecycle(Settings())
    val scope = rememberCoroutineScope()
    fun update(transform: (Settings) -> Settings) = scope.launch { store.update(transform) }

    val hevcSupported = remember { CameraPipeline.deviceSupportsHevc() }
    val stat = remember { StatFs(context.app.clipStorage.clipsDir.path) }
    val totalGb = (stat.totalBytes / (1024L * 1024 * 1024)).toInt()
    val maxQuota = ((totalGb * 0.8).toInt() / 8 * 8).coerceAtLeast(8)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajustes") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp).widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Section("Video")
            Text("Los cambios de video se aplican desde el próximo clip.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            Choice("Resolución", listOf(Resolution.FHD to "1080p30", Resolution.UHD to "4K30"), s.resolution) { r ->
                update { it.copy(resolution = r) }
            }
            Choice(
                "Códec",
                listOf(VideoCodec.H264 to "H.264 (compatible)", VideoCodec.H265 to "H.265 (ocupa menos)"),
                s.codec,
                enabled = { it == VideoCodec.H264 || hevcSupported },
            ) { c -> update { it.copy(codec = c) } }
            Choice(
                "Bitrate de video",
                listOf(0 to "Automático", 10 to "10 Mbps", 16 to "16 Mbps", 24 to "24 Mbps", 40 to "40 Mbps", 60 to "60 Mbps"),
                s.bitrateMbps,
            ) { b -> update { it.copy(bitrateMbps = b) } }
            SwitchRow("Grabar audio de la cabina", s.recordAudio) { v -> update { it.copy(recordAudio = v) } }
            SwitchRow("Fecha, hora y velocidad sobre el video", s.overlayEnabled) { v -> update { it.copy(overlayEnabled = v) } }

            HorizontalDivider()
            Section("Almacenamiento")
            SliderRow(
                label = { "Espacio máximo para clips: ${(it / 8).toInt() * 8} GB (libres en el celular: ${Format.bytes(stat.availableBytes)})" },
                value = s.storageQuotaGb.toFloat(),
                range = 8f..maxQuota.toFloat(),
                steps = (maxQuota / 8 - 2).coerceAtLeast(0),
            ) { v -> update { it.copy(storageQuotaGb = (v / 8).toInt().coerceAtLeast(1) * 8) } }
            Text(
                "Al llenarse se borran los clips más antiguos sin proteger. Los protegidos pueden ocupar hasta el 25%.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )

            HorizontalDivider()
            Section("Pantalla e inicio")
            ScreenMode.entries.forEach { mode ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = s.screenMode == mode, onClick = { update { it.copy(screenMode = mode) } })
                    Text(mode.label)
                }
            }
            SwitchRow("Empezar a grabar al abrir la app", s.autoStartOnOpen) { v -> update { it.copy(autoStartOnOpen = v) } }

            HorizontalDivider()
            Section("Detección de golpes y frenadas")
            SliderRow(
                { "Golpe: ${fmt(it)} g (más alto = menos sensible)" }, s.impactG, 1.5f..5f, steps = 34,
            ) { v -> update { it.copy(impactG = round1(v)) } }
            SliderRow(
                { "Frenada brusca: ${fmt(it)} g" }, s.brakeG, 0.3f..1.2f, steps = 8,
            ) { v -> update { it.copy(brakeG = round1(v)) } }
            SliderRow(
                { "Frenada sostenida al menos: ${(it / 50).toInt() * 50} ms" }, s.brakeSustainMs.toFloat(), 100f..1000f, steps = 17,
            ) { v -> update { it.copy(brakeSustainMs = (v / 50).toInt() * 50) } }
            SliderRow(
                { "Confirmar frenada si la velocidad cae: ${it.toInt()} km/h" },
                s.brakeMinSpeedDropKmh, 5f..30f, steps = 24,
            ) { v -> update { it.copy(brakeMinSpeedDropKmh = v.toInt().toFloat()) } }
            OutlinedButton(onClick = {
                val d = Settings()
                update {
                    it.copy(
                        impactG = d.impactG, brakeG = d.brakeG,
                        brakeSustainMs = d.brakeSustainMs, brakeMinSpeedDropKmh = d.brakeMinSpeedDropKmh,
                    )
                }
            }) { Text("Restablecer umbrales") }

            HorizontalDivider()
            Section("IA: detección y aviso de colisión")
            Text(
                "Detecta autos, buses, camiones, motos, bicicletas, peatones y semáforos con un modelo " +
                    "que corre en el celular. Si el auto de adelante se acerca rápido en tu carril, suena " +
                    "un aviso por los parlantes del auto (Bluetooth) o del celular.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )
            SwitchRow("Detección con IA", s.aiEnabled) { v -> update { it.copy(aiEnabled = v) } }
            SwitchRow("Aviso sonoro de colisión frontal", s.collisionAlertEnabled, enabled = s.aiEnabled) { v ->
                update { it.copy(collisionAlertEnabled = v) }
            }
            SliderRow(
                { "Avisar si el choque sería en menos de ${fmt(it)} s (más alto = avisa antes, y más seguido)" },
                s.ttcThresholdS, 1.0f..3.5f, steps = 24,
            ) { v -> update { it.copy(ttcThresholdS = round1(v)) } }
            SliderRow(
                { "Avisar solo yendo a más de ${(it / 5).toInt() * 5} km/h" },
                s.collisionMinSpeedKmh.toFloat(), 0f..60f, steps = 11,
            ) { v -> update { it.copy(collisionMinSpeedKmh = (v / 5).toInt() * 5) } }
            val alertPlayer = remember { AlertPlayer(context) }
            DisposableEffect(Unit) { onDispose { alertPlayer.release() } }
            OutlinedButton(onClick = { alertPlayer.play() }) { Text("Probar sonido del aviso") }
            Text(
                "Suena con el volumen multimedia. Con el auto conectado por Bluetooth debe oírse por sus parlantes.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )

            SwitchRow("Modo depuración: cajas y carril sobre la vista previa", s.debugOverlay) { v ->
                update { it.copy(debugOverlay = v) }
            }
            Text(
                "Calibración del carril: con el modo depuración activo, el trapecio verde debe cubrir tu " +
                    "carril y su borde superior quedar en el horizonte.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )
            SliderRow(
                { "Centro del carril: ${Math.round(it * 100)}% del ancho" }, s.laneCenterX, 0.3f..0.7f, steps = 39,
            ) { v -> update { it.copy(laneCenterX = Math.round(v * 100) / 100f) } }
            SliderRow(
                { "Horizonte: ${Math.round(it * 100)}% desde arriba" }, s.horizonY, 0.25f..0.7f, steps = 44,
            ) { v -> update { it.copy(horizonY = Math.round(v * 100) / 100f) } }
            Choice(
                "Dónde corre la IA",
                AiBackend.entries.map { it to it.label },
                s.aiBackend,
            ) { b -> update { it.copy(aiBackend = b) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPerformance) { Text("Rendimiento de la IA") }
                OutlinedButton(onClick = {
                    val d = Settings()
                    update {
                        it.copy(
                            ttcThresholdS = d.ttcThresholdS, collisionMinSpeedKmh = d.collisionMinSpeedKmh,
                            laneCenterX = d.laneCenterX, horizonY = d.horizonY, aiBackend = d.aiBackend,
                        )
                    }
                }) { Text("Restablecer IA") }
            }

            HorizontalDivider()
            Section("Más avisos al manejar")
            Text(
                "Usan la misma IA. Cada aviso suena distinto y queda registrado en el viaje.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )
            SwitchRow("Salida de carril (dos tonos graves)", s.laneDepartureEnabled, enabled = s.aiEnabled) { v ->
                update { it.copy(laneDepartureEnabled = v) }
            }
            SliderRow(
                { "Salida de carril solo sobre ${(it / 10).toInt() * 10} km/h" },
                s.laneMinSpeedKmh.toFloat(), 40f..100f, steps = 5,
            ) { v -> update { it.copy(laneMinSpeedKmh = (v / 10).toInt() * 10) } }
            Text(
                "No sabe si pusiste el intermitente: al cambiar de carril puede sonar.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )
            SwitchRow("Semáforo en verde (si sigues detenido)", s.greenLightEnabled, enabled = s.aiEnabled) { v ->
                update { it.copy(greenLightEnabled = v) }
            }
            SwitchRow("El auto de adelante avanzó (si sigues detenido)", s.leadDepartureEnabled, enabled = s.aiEnabled) { v ->
                update { it.copy(leadDepartureEnabled = v) }
            }
            SwitchRow("Límite de velocidad por señales y aviso de exceso", s.speedLimitEnabled, enabled = s.aiEnabled) { v ->
                update { it.copy(speedLimitEnabled = v) }
            }
            SliderRow(
                { "Avisar exceso a partir de +${it.toInt()} km/h sobre el límite" },
                s.overspeedToleranceKmh.toFloat(), 0f..15f, steps = 14,
            ) { v -> update { it.copy(overspeedToleranceKmh = v.toInt()) } }

            HorizontalDivider()
            Section("Patentes")
            SwitchRow("Leer patentes en golpes, frenadas, avisos de colisión y bloqueos", s.platesEnabled) { v ->
                update { it.copy(platesEnabled = v) }
            }
            Text(
                "Se leen después, sobre los clips de ±10 s del evento, solo en el celular. " +
                    "Las patentes son datos de terceros: compártelas solo para un reclamo o denuncia.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )

            HorizontalDivider()
            Section("Sistema")
            OutlinedButton(onClick = onPermissions) { Text("Permisos y batería") }
            OutlinedButton(onClick = {
                scope.launch { context.startActivity(ThermalLogExporter.shareIntent(context, context.app.database)) }
            }) { Text("Exportar registro de temperaturas (CSV)") }
            Text(
                "Privacidad: el video, el GPS y los registros se guardan solo en este celular. " +
                    "Nada se envía a internet. Versión ${BuildConfig.VERSION_NAME}.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )
        }
    }
}

private fun fmt(v: Float) = String.format(Locale.getDefault(), "%.1f", v)
private fun round1(v: Float) = Math.round(v * 10) / 10f

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = if (enabled) Color.Unspecified else Color.Gray)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun <T> Choice(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    enabled: (T) -> Boolean = { true },
    onSelect: (T) -> Unit,
) {
    Column {
        Text(label)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, text) ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    enabled = enabled(value),
                    label = { Text(text) },
                )
            }
        }
    }
}

/** Slider que solo guarda al soltar (DataStore no se escribe en cada píxel). */
@Composable
private fun SliderRow(
    label: (Float) -> String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onCommit: (Float) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value.coerceIn(range)) }
    Column {
        Text(label(local))
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onCommit(local) },
            valueRange = range,
            steps = steps,
        )
    }
}
