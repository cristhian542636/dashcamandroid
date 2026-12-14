package dev.localdashcam.ui.settings

import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.BuildConfig
import dev.localdashcam.alert.AlertPlayer
import dev.localdashcam.app
import dev.localdashcam.core.alert.AlertTone
import dev.localdashcam.core.alert.Beep
import dev.localdashcam.core.model.Resolution
import dev.localdashcam.core.model.VideoCodec
import dev.localdashcam.data.AiBackend
import dev.localdashcam.data.ScreenMode
import dev.localdashcam.data.Settings
import dev.localdashcam.recording.CameraPipeline
import dev.localdashcam.storage.ThermalLogExporter
import dev.localdashcam.ui.common.AppScreen
import dev.localdashcam.ui.common.Expandable
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.common.Friendly
import dev.localdashcam.ui.common.LevelChoice
import dev.localdashcam.ui.common.SectionTitle
import dev.localdashcam.ui.common.SettingSwitch
import dev.localdashcam.ui.record.bytesPerHour
import dev.localdashcam.ui.theme.Card1
import dev.localdashcam.ui.theme.Muted
import kotlinx.coroutines.launch
import java.util.Locale

/** Espacio del teléfono, para el ajuste de cuánto guardar. */
data class StorageInfo(val maxQuotaGb: Int, val availableBytes: Long)

@Composable
fun SettingsScreen(onBack: () -> Unit, onPermissions: () -> Unit, onPerformance: () -> Unit) {
    val context = LocalContext.current
    val store = context.app.settings
    val s by store.settings.collectAsStateWithLifecycle(Settings())
    val scope = rememberCoroutineScope()
    val hevc = remember { CameraPipeline.deviceSupportsHevc() }
    val storage = remember {
        val stat = StatFs(context.app.clipStorage.clipsDir.path)
        val totalGb = (stat.totalBytes / (1024L * 1024 * 1024)).toInt()
        StorageInfo(((totalGb * 0.8).toInt() / 8 * 8).coerceAtLeast(8), stat.availableBytes)
    }
    val alertPlayer = remember { AlertPlayer(context) }
    DisposableEffect(Unit) { onDispose { alertPlayer.release() } }
    SettingsContent(
        s, hevc, storage,
        update = { transform -> scope.launch { store.update(transform) } },
        onListen = { alertPlayer.play(it, urgent = true) },
        onBack = onBack, onPermissions = onPermissions, onPerformance = onPerformance,
        onExportCsv = { scope.launch { context.startActivity(ThermalLogExporter.shareIntent(context, context.app.database)) } },
    )
}

@Composable
fun SettingsContent(
    s: Settings,
    hevcSupported: Boolean,
    storage: StorageInfo,
    update: ((Settings) -> Settings) -> Unit,
    onListen: (List<Beep>) -> Unit,
    onBack: () -> Unit,
    onPermissions: () -> Unit,
    onPerformance: () -> Unit,
    onExportCsv: () -> Unit,
    advancedOpen: Boolean = false,
) {
    AppScreen("Ajustes", onBack, subtitle = "Todo queda en tu teléfono · versión ${BuildConfig.VERSION_NAME}") { mod ->
        Column(mod.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionTitle("Grabación")
                val quality = SettingsPresets.quality(s, hevcSupported)
                LevelChoice(
                    "Calidad de video",
                    when (quality) {
                        SettingsPresets.Quality.NORMAL -> "Buena imagen y cabe más video. Recomendada."
                        SettingsPresets.Quality.HIGH -> "Más detalle para leer patentes de lejos. Ocupa algo más."
                        SettingsPresets.Quality.MAX -> "4K: el máximo detalle. Ocupa mucho y calienta más el teléfono."
                        null -> "Personalizada (cambiada en Opciones avanzadas)."
                    },
                    SettingsPresets.Quality.entries.map { it to it.label },
                    quality,
                    { q -> update { SettingsPresets.apply(q, it, hevcSupported) } },
                    icon = Icons.Filled.HighQuality,
                )
                QuotaCard(s, storage) { gb -> update { it.copy(storageQuotaGb = gb) } }
                SettingSwitch(Icons.Filled.Mic, "Grabar sonido", "Se oye lo que pasa dentro del auto.", s.recordAudio, { v -> update { it.copy(recordAudio = v) } })
                SettingSwitch(
                    Icons.Filled.Subtitles, "Fecha, hora y velocidad en el video", "Útil como prueba en un reclamo.",
                    s.overlayEnabled, { v -> update { it.copy(overlayEnabled = v) } },
                )
                SettingSwitch(
                    Icons.Filled.PlayCircle, "Grabar apenas abro la app", "No tienes que tocar el botón rojo.",
                    s.autoStartOnOpen, { v -> update { it.copy(autoStartOnOpen = v) } },
                )
                LevelChoice(
                    "Pantalla mientras grabas",
                    "Atenuada ahorra batería y calor; la grabación sigue igual.",
                    listOf(ScreenMode.NORMAL to "Encendida", ScreenMode.DIM to "Atenuada", ScreenMode.SYSTEM to "Se apaga"),
                    s.screenMode,
                    { m -> update { it.copy(screenMode = m) } },
                    icon = Icons.Filled.BrightnessMedium,
                )

                SectionTitle("Avisos al manejar", "Suenan por los parlantes del auto (Bluetooth) o del teléfono. Toca «Escuchar» para oír cada uno.")
                SettingSwitch(
                    Icons.Filled.Visibility, "Asistente de manejo",
                    "Mira la calle con la cámara para avisarte. Funciona sin internet.",
                    s.aiEnabled, { v -> update { it.copy(aiEnabled = v) } },
                )
                SettingSwitch(
                    Icons.Filled.Warning, "Choque adelante", "Si el auto de adelante se acerca muy rápido.",
                    s.collisionAlertEnabled, { v -> update { it.copy(collisionAlertEnabled = v) } },
                    enabled = s.aiEnabled, onListen = { onListen(AlertTone.COLLISION) },
                )
                if (s.aiEnabled && s.collisionAlertEnabled) {
                    LevelChoice(
                        "¿Cuándo avisar del choque?",
                        "«Antes» te da más tiempo, pero en el tráfico puede sonar más seguido.",
                        SettingsPresets.Timing.entries.map { it to it.label },
                        SettingsPresets.timing(s),
                        { t -> update { SettingsPresets.apply(t, it) } },
                        icon = Icons.Filled.Timer,
                    )
                }
                SettingSwitch(
                    Icons.Filled.Speed, "Exceso de velocidad", "Lee las señales de límite y avisa si te pasas.",
                    s.speedLimitEnabled, { v -> update { it.copy(speedLimitEnabled = v) } },
                    enabled = s.aiEnabled, onListen = { onListen(AlertTone.OVERSPEED) },
                )
                SettingSwitch(
                    Icons.Filled.SwapHoriz, "Salida de carril", "En vías rápidas, si te sales del carril. Puede sonar al cambiar de carril.",
                    s.laneDepartureEnabled, { v -> update { it.copy(laneDepartureEnabled = v) } },
                    enabled = s.aiEnabled, onListen = { onListen(AlertTone.LANE) },
                )
                SettingSwitch(
                    Icons.Filled.Traffic, "Semáforo en verde", "Si cambió a verde y sigues detenido.",
                    s.greenLightEnabled, { v -> update { it.copy(greenLightEnabled = v) } },
                    enabled = s.aiEnabled, onListen = { onListen(AlertTone.GO) },
                )
                SettingSwitch(
                    Icons.Filled.DirectionsCar, "El auto de adelante avanzó", "Si arrancó y tú sigues detenido.",
                    s.leadDepartureEnabled, { v -> update { it.copy(leadDepartureEnabled = v) } },
                    enabled = s.aiEnabled, onListen = { onListen(AlertTone.GO) },
                )

                SectionTitle("Golpes y patentes")
                val level = SettingsPresets.sensitivity(s)
                LevelChoice(
                    "Sensibilidad a golpes y frenadas",
                    when (level) {
                        SettingsPresets.Level.LOW -> "Solo golpes fuertes. Para calles con muchos baches."
                        SettingsPresets.Level.MEDIUM -> "Recomendada: protege el video de golpes y frenadas bruscas."
                        SettingsPresets.Level.HIGH -> "Detecta hasta toques suaves. Puede proteger videos de más."
                        null -> "Personalizada (cambiada en Opciones avanzadas)."
                    },
                    SettingsPresets.Level.entries.map { it to it.label },
                    level,
                    { l -> update { SettingsPresets.apply(l, it) } },
                    icon = Icons.Filled.CarCrash,
                )
                SettingSwitch(
                    Icons.Filled.Badge, "Leer patentes tras un golpe o frenada",
                    "Las busca cerca de ese momento, en el teléfono. Son datos de terceros: úsalas solo para un reclamo o denuncia.",
                    s.platesEnabled, { v -> update { it.copy(platesEnabled = v) } },
                )

                SectionTitle("Teléfono")
                OutlinedButton(onClick = onPermissions, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.BatteryChargingFull, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Revisar permisos y batería")
                }
                Text(
                    "Privacidad: el video, el GPS y los registros se guardan solo en este teléfono. La app no tiene permiso de internet.",
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )

                Expandable("Opciones avanzadas", "Formato de video, umbrales, calibración de la cámara, depuración", initiallyOpen = advancedOpen) {
                    AdvancedSettings(s, hevcSupported, update, onListen, onPerformance, onExportCsv)
                }
            }
        }
    }
}

@Composable
private fun QuotaCard(s: Settings, storage: StorageInfo, onCommit: (Int) -> Unit) {
    val maxQuota = storage.maxQuotaGb
    var local by remember(s.storageQuotaGb) { mutableFloatStateOf(s.storageQuotaGb.toFloat().coerceIn(8f, maxQuota.toFloat())) }
    val gb = (local / 8).toInt().coerceAtLeast(1) * 8
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Card1).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SdStorage, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Espacio para videos: $gb GB ≈ ${Friendly.hoursKept(gb * 1024L * 1024 * 1024, bytesPerHour(s))} de video",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Al llenarse se borran los más viejos, nunca los protegidos. Libre en el teléfono: ${Format.bytes(storage.availableBytes)}.",
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )
            }
        }
        Slider(
            value = local, onValueChange = { local = it }, onValueChangeFinished = { onCommit(gb) },
            valueRange = 8f..maxQuota.toFloat(),
        )
    }
}

/** Todos los valores técnicos, para ajustar fino. */
@Composable
private fun AdvancedSettings(
    s: Settings,
    hevcSupported: Boolean,
    update: ((Settings) -> Settings) -> Unit,
    onListen: (List<Beep>) -> Unit,
    onPerformance: () -> Unit,
    onExportCsv: () -> Unit,
) {
    Section("Formato de video")
    Text("Los cambios de video se aplican desde el próximo clip.", style = MaterialTheme.typography.bodySmall, color = Muted)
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
        listOf(0 to "Auto", 10 to "10", 16 to "16", 24 to "24", 40 to "40", 60 to "60 Mbps"),
        s.bitrateMbps,
    ) { b -> update { it.copy(bitrateMbps = b) } }

    HorizontalDivider()
    Section("Umbrales de golpes y frenadas")
    SliderRow({ "Golpe: ${fmt(it)} g (más alto = menos sensible)" }, s.impactG, 1.5f..5f, steps = 34) { v ->
        update { it.copy(impactG = round1(v)) }
    }
    SliderRow({ "Frenada brusca: ${fmt(it)} g" }, s.brakeG, 0.3f..1.2f, steps = 8) { v ->
        update { it.copy(brakeG = round1(v)) }
    }
    SliderRow({ "Frenada sostenida al menos: ${(it / 50).toInt() * 50} ms" }, s.brakeSustainMs.toFloat(), 100f..1000f, steps = 17) { v ->
        update { it.copy(brakeSustainMs = (v / 50).toInt() * 50) }
    }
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
    Section("Asistente (IA)")
    SliderRow(
        { "Avisar si el choque sería en menos de ${fmt(it)} s" },
        s.ttcThresholdS, 1.0f..3.5f, steps = 24,
    ) { v -> update { it.copy(ttcThresholdS = round1(v)) } }
    SliderRow(
        { "Aviso de choque solo yendo a más de ${(it / 5).toInt() * 5} km/h" },
        s.collisionMinSpeedKmh.toFloat(), 0f..60f, steps = 11,
    ) { v -> update { it.copy(collisionMinSpeedKmh = (v / 5).toInt() * 5) } }
    SliderRow(
        { "Salida de carril solo sobre ${(it / 10).toInt() * 10} km/h" },
        s.laneMinSpeedKmh.toFloat(), 40f..100f, steps = 5,
    ) { v -> update { it.copy(laneMinSpeedKmh = (v / 10).toInt() * 10) } }
    SliderRow(
        { "Avisar exceso a partir de +${it.toInt()} km/h sobre el límite" },
        s.overspeedToleranceKmh.toFloat(), 0f..15f, steps = 14,
    ) { v -> update { it.copy(overspeedToleranceKmh = v.toInt()) } }
    OutlinedButton(onClick = { onListen(AlertTone.COLLISION) }) { Text("Probar sonido del aviso de choque") }

    SwitchRow("Modo depuración: cajas y carril sobre la cámara", s.debugOverlay) { v ->
        update { it.copy(debugOverlay = v) }
    }
    Text(
        "Calibración del carril: con el modo depuración activo, el trapecio verde debe cubrir tu " +
            "carril y su borde superior quedar en el horizonte.",
        style = MaterialTheme.typography.bodySmall, color = Muted,
    )
    SliderRow({ "Centro del carril: ${Math.round(it * 100)}% del ancho" }, s.laneCenterX, 0.3f..0.7f, steps = 39) { v ->
        update { it.copy(laneCenterX = Math.round(v * 100) / 100f) }
    }
    SliderRow({ "Horizonte: ${Math.round(it * 100)}% desde arriba" }, s.horizonY, 0.25f..0.7f, steps = 44) { v ->
        update { it.copy(horizonY = Math.round(v * 100) / 100f) }
    }
    Choice("Dónde corre la IA", AiBackend.entries.map { it to it.label }, s.aiBackend) { b ->
        update { it.copy(aiBackend = b) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onPerformance) { Text("Rendimiento de la IA") }
        OutlinedButton(onClick = {
            val d = Settings()
            update {
                it.copy(
                    ttcThresholdS = d.ttcThresholdS, collisionMinSpeedKmh = d.collisionMinSpeedKmh,
                    laneCenterX = d.laneCenterX, horizonY = d.horizonY, aiBackend = d.aiBackend,
                    laneMinSpeedKmh = d.laneMinSpeedKmh, overspeedToleranceKmh = d.overspeedToleranceKmh,
                )
            }
        }) { Text("Restablecer IA") }
    }

    HorizontalDivider()
    Section("Registros")
    OutlinedButton(onClick = onExportCsv) { Text("Exportar registro de temperaturas (CSV)") }
}

private fun fmt(v: Float) = String.format(Locale.getDefault(), "%.1f", v)
private fun round1(v: Float) = Math.round(v * 10) / 10f

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = if (enabled) Color.Unspecified else Muted)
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
