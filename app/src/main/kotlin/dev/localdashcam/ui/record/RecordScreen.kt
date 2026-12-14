package dev.localdashcam.ui.record

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.ai.AiPhase
import dev.localdashcam.ai.AiState
import dev.localdashcam.app
import dev.localdashcam.core.model.Resolution
import dev.localdashcam.core.model.VideoCodec
import dev.localdashcam.core.thermal.ThermalStatus
import dev.localdashcam.data.ScreenMode
import dev.localdashcam.data.Settings
import dev.localdashcam.recording.BannerKind
import dev.localdashcam.recording.RecorderState
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.common.Friendly
import dev.localdashcam.ui.common.NavButton
import dev.localdashcam.ui.common.RecordButton
import dev.localdashcam.ui.common.StatusPill
import dev.localdashcam.ui.theme.Accent
import dev.localdashcam.ui.theme.Card1
import dev.localdashcam.ui.theme.LockAmber
import dev.localdashcam.ui.theme.Muted
import dev.localdashcam.ui.theme.OkGreen
import dev.localdashcam.ui.theme.RecordRed
import kotlinx.coroutines.delay

private const val BANNER_MS = 6_000L
private const val REDIM_AFTER_MS = 15_000L

/** Lo que muestra la pantalla de grabación, ya traducido a palabras simples. */
data class RecordUi(
    val recording: Boolean,
    val elapsedMs: Long,
    val speedKmh: Int?,
    val heat: ThermalStatus,
    val keptText: String,
    val assistant: AssistantLook?,
    val limitKmh: Int?,
    val overLimit: Boolean,
    val banner: BannerUi?,
)

data class AssistantLook(val text: String, val color: Color, val on: Boolean)
data class BannerUi(val text: String, val kind: BannerKind)

@Composable
fun RecordScreen(
    onStart: () -> Unit,
    onStop: () -> Unit,
    onLock: () -> Unit,
    onHome: () -> Unit,
    onGallery: () -> Unit,
    onSettings: () -> Unit,
    onTrips: () -> Unit,
) {
    val context = LocalContext.current
    val hub = context.app.recorderHub
    val state by hub.state.collectAsStateWithLifecycle()
    val ai by hub.ai.collectAsStateWithLifecycle()
    val settings by context.app.settings.settings.collectAsStateWithLifecycle(Settings())

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    // Pantalla encendida mientras graba (salvo modo "según el sistema").
    val view = LocalView.current
    val keepOn = state.recording && settings.screenMode != ScreenMode.SYSTEM
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    // Modo atenuado: se activa solo al grabar si el ajuste lo pide; tocar lo despierta 15 s.
    var dimmed by remember { mutableStateOf(false) }
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.recording, settings.screenMode, lastTouch) {
        if (state.recording && settings.screenMode == ScreenMode.DIM) {
            delay(REDIM_AFTER_MS)
            dimmed = true
        } else if (!state.recording) {
            dimmed = false
        }
    }
    WindowBrightness(if (dimmed) 0.01f else null)

    if (dimmed) {
        DimView(state, now) {
            dimmed = false
            lastTouch = System.currentTimeMillis()
        }
        return
    }

    // Aviso de colisión: marco rojo que parpadea.
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(ai.lastAlertAtMs) {
        if (ai.lastAlertAtMs == null) return@LaunchedEffect
        repeat(6) {
            flash = !flash
            delay(200)
        }
        flash = false
    }

    val ui = recordUi(state, ai, settings, now)
    RecordContent(
        ui = ui,
        flash = flash,
        onStart = onStart, onStop = onStop, onLock = onLock,
        onHome = onHome, onGallery = onGallery, onTrips = onTrips, onSettings = onSettings,
        onDim = { dimmed = true },
        onTouch = { lastTouch = System.currentTimeMillis() },
        background = { CameraPreview(Modifier.fillMaxSize()) },
        debugOverlay = {
            if (settings.debugOverlay && settings.aiEnabled && state.recording) DetectionOverlay(ai, Modifier.fillMaxSize())
        },
    )
}

private fun recordUi(state: RecorderState, ai: AiState, settings: Settings, now: Long): RecordUi {
    val aiOn = settings.aiEnabled && state.recording
    val assistant = if (!settings.aiEnabled) null else when {
        !state.recording -> AssistantLook("Asistente listo", Muted, false)
        ai.phase == AiPhase.RUNNING -> AssistantLook("Asistente activo", OkGreen, true)
        ai.phase == AiPhase.LOADING -> AssistantLook("Asistente cargando…", Muted, false)
        ai.phase == AiPhase.PAUSED_THERMAL -> AssistantLook("Asistente en pausa (calor)", LockAmber, false)
        ai.phase == AiPhase.UNAVAILABLE -> AssistantLook("Asistente no disponible", RecordRed, false)
        else -> AssistantLook("Asistente apagado", Muted, false)
    }
    val speed = if (state.gpsFix) state.speedKmh?.toInt() else null
    val limit = ai.speedLimitKmh.takeIf { aiOn && settings.speedLimitEnabled }
    val banner = state.banner?.takeIf { now - it.atMillis < BANNER_MS }?.let { BannerUi(it.text, it.kind) }
    return RecordUi(
        recording = state.recording,
        elapsedMs = state.segmentStartedAt?.let { now - it } ?: 0,
        speedKmh = speed,
        heat = state.thermalStatus,
        keptText = "Guarda ~${Friendly.hoursKept(settings.storageQuotaGb * 1024L * 1024 * 1024, bytesPerHour(settings))}",
        assistant = assistant,
        limitKmh = limit,
        overLimit = limit != null && speed != null && speed > limit + settings.overspeedToleranceKmh,
        banner = banner,
    )
}

/** Cuánto ocupa una hora de video con la calidad elegida (estimación). */
fun bytesPerHour(s: Settings): Long {
    val mbps = if (s.bitrateMbps > 0) s.bitrateMbps.toDouble() else when (s.resolution) {
        Resolution.UHD -> if (s.codec == VideoCodec.H265) 28.0 else 45.0
        else -> if (s.codec == VideoCodec.H265) 10.0 else 16.0
    }
    return ((mbps + if (s.recordAudio) 0.13 else 0.0) * 1_000_000 / 8 * 3600).toLong()
}

/** La pantalla de grabación sin datos de la app: se puede dibujar con datos de ejemplo. */
@Composable
fun RecordContent(
    ui: RecordUi,
    flash: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onLock: () -> Unit,
    onHome: () -> Unit,
    onGallery: () -> Unit,
    onTrips: () -> Unit,
    onSettings: () -> Unit,
    onDim: () -> Unit,
    onTouch: () -> Unit,
    background: @Composable () -> Unit,
    debugOverlay: @Composable () -> Unit = {},
) {
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTouch),
    ) {
        background()
        debugOverlay()
        if (flash) Box(Modifier.fillMaxSize().border(14.dp, RecordRed))

        // Arriba: estado de la grabación a la izquierda, indicadores a la derecha.
        Box(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            RecordingPill(ui.recording, ui.elapsedMs, Modifier.align(Alignment.CenterStart))
            Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ui.speedKmh != null) {
                    StatusPill(Icons.Filled.GpsFixed, "GPS", OkGreen)
                } else {
                    StatusPill(Icons.Filled.GpsNotFixed, if (ui.recording) "Buscando GPS…" else "GPS al grabar", Muted)
                }
                val (heatText, heatColor) = Friendly.heat(ui.heat)
                StatusPill(Icons.Filled.Thermostat, heatText, heatColor)
                StatusPill(Icons.Filled.SdStorage, ui.keptText, Accent)
                ui.assistant?.let {
                    StatusPill(if (it.on) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, it.text, it.color)
                }
            }
        }

        // Velocidad grande y límite de la última señal.
        Row(
            Modifier.align(Alignment.CenterStart).padding(start = 20.dp, bottom = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Speedometer(ui.speedKmh, ui.overLimit)
            if (ui.limitKmh != null) {
                Spacer(Modifier.width(16.dp))
                SpeedLimitSign(ui.limitKmh, ui.overLimit)
            }
        }

        // Avisos: tarjeta grande arriba al centro.
        AnimatedVisibility(
            visible = ui.banner != null,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) {
            ui.banner?.let { AlertCard(it) }
        }

        // Abajo: barra de botones con nombre.
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavButton(Icons.Filled.Home, "Inicio", onHome)
            NavButton(Icons.Filled.VideoLibrary, "Videos", onGallery)
            NavButton(Icons.Filled.Route, "Viajes", onTrips)
            RecordButton(ui.recording, if (ui.recording) onStop else onStart)
            NavButton(Icons.Filled.Lock, "Proteger", onLock, enabled = ui.recording, tint = LockAmber)
            NavButton(Icons.Filled.BrightnessLow, "Oscurecer", onDim, enabled = ui.recording)
            NavButton(Icons.Filled.Settings, "Ajustes", onSettings)
        }
    }
}

@Composable
private fun RecordingPill(recording: Boolean, elapsedMs: Long, modifier: Modifier) {
    val blink = rememberInfiniteTransition(label = "blink")
    val a by blink.animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Row(
        modifier.clip(CircleShape).background(if (recording) RecordRed.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).alpha(if (recording) a else 1f).clip(CircleShape).background(if (recording) Color.White else Muted))
        Spacer(Modifier.width(8.dp))
        Text(
            if (recording) "Grabando · ${Format.duration(elapsedMs)}" else "Listo para grabar",
            color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** Velocidad grande, animada; roja si te pasaste del límite. */
@Composable
private fun Speedometer(speedKmh: Int?, over: Boolean) {
    val shown by animateIntAsState(speedKmh ?: 0, label = "speed")
    Column(
        Modifier.clip(MaterialTheme.shapes.large).background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (speedKmh == null) "--" else "$shown",
            color = if (over) RecordRed else Color.White,
            fontSize = 64.sp, fontWeight = FontWeight.Bold, lineHeight = 64.sp,
        )
        Text("km/h", color = Muted, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun AlertCard(b: BannerUi) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(b) { if (b.kind != BannerKind.INFO) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    val (icon: ImageVector, color: Color) = when (b.kind) {
        BannerKind.WARNING -> Icons.Filled.Warning to RecordRed
        BannerKind.LOCK -> Icons.Filled.Lock to LockAmber
        BannerKind.INFO -> Icons.Filled.Info to Accent
    }
    Row(
        Modifier.widthIn(max = 560.dp).clip(MaterialTheme.shapes.large).background(Card1)
            .border(2.dp, color, MaterialTheme.shapes.large)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.Black, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(b.text, style = MaterialTheme.typography.titleMedium, color = Color.White)
    }
}

@Composable
private fun CameraPreview(modifier: Modifier) {
    val context = LocalContext.current
    val hub = context.app.recorderHub
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    DisposableEffect(previewView) {
        hub.previewSurfaceProvider.value = previewView.surfaceProvider
        onDispose { hub.previewSurfaceProvider.value = null }
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}

/**
 * Vista atenuada: casi todo negro (OLED apagado) con un texto mínimo que se desplaza cada
 * minuto para no marcar la pantalla. Tocar en cualquier parte la despierta.
 */
@Composable
private fun DimView(state: RecorderState, now: Long, onWake: () -> Unit) {
    val minute = now / 60_000
    val dx = ((minute * 37) % 120).toInt()
    val dy = ((minute * 53) % 80).toInt()
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onWake),
    ) {
        Column(Modifier.padding(start = (24 + dx).dp, top = (24 + dy).dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.recording) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(RecordRed.copy(alpha = 0.6f)))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    "${Format.time(now)}  ${if (state.gpsFix) "${state.speedKmh?.toInt() ?: "--"} km/h" else ""}",
                    color = Color.DarkGray, fontSize = 14.sp, fontFamily = FontFamily.Monospace,
                )
            }
            Text("Sigue grabando · toca para ver la cámara", color = Color(0xFF202020), fontSize = 11.sp)
        }
    }
}

/** Ajusta el brillo solo de esta ventana (null = el del sistema). */
@Composable
private fun WindowBrightness(level: Float?) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(level) {
        val window = activity.window
        window.attributes = window.attributes.apply {
            screenBrightness = level ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        onDispose {
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
}

/** Límite vigente como una señal R-30: círculo blanco, anillo rojo; fondo rojo si te pasaste. */
@Composable
fun SpeedLimitSign(kmh: Int, over: Boolean, modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "over")
    val s by pulse.animateFloat(1f, 1.08f, infiniteRepeatable(tween(400), RepeatMode.Reverse), label = "s")
    Box(
        modifier.size(84.dp)
            .clip(CircleShape)
            .background(if (over) RecordRed else Color.White)
            .border(9.dp, if (over) Color.White else RecordRed, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            kmh.toString(),
            color = if (over) Color.White else Color.Black,
            fontWeight = FontWeight.Bold,
            fontSize = (if (kmh >= 100) 26 else 32).sp * (if (over) s else 1f),
        )
    }
}
