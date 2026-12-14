package dev.localdashcam.ui.record

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.ai.AiPhase
import dev.localdashcam.app
import dev.localdashcam.core.metadata.TelemetryFormat
import dev.localdashcam.core.thermal.ThermalStatus
import dev.localdashcam.data.ScreenMode
import dev.localdashcam.data.Settings
import dev.localdashcam.recording.BannerKind
import dev.localdashcam.recording.RecorderState
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.theme.LockAmber
import dev.localdashcam.ui.theme.RecordRed
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private const val BANNER_MS = 6_000L
private const val REDIM_AFTER_MS = 15_000L

@Composable
fun RecordScreen(
    onStart: () -> Unit,
    onStop: () -> Unit,
    onLock: () -> Unit,
    onGallery: () -> Unit,
    onSettings: () -> Unit,
    onTrips: () -> Unit,
) {
    val context = LocalContext.current
    val hub = context.app.recorderHub
    val state by hub.state.collectAsStateWithLifecycle()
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

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                lastTouch = System.currentTimeMillis()
            },
    ) {
        CameraPreview(Modifier.fillMaxSize())
        AiLayer(
            debug = settings.debugOverlay,
            aiEnabled = settings.aiEnabled && state.recording,
            showLimit = settings.speedLimitEnabled,
            speedKmh = if (state.gpsFix) state.speedKmh?.toDouble() else null,
            toleranceKmh = settings.overspeedToleranceKmh,
        )

        StatusBar(state, now, Modifier.align(Alignment.TopStart).fillMaxWidth())

        val banner = state.banner
        AnimatedVisibility(
            visible = banner != null && now - banner.atMillis < BANNER_MS,
            modifier = Modifier.align(Alignment.Center),
        ) {
            if (banner != null) {
                val color = when (banner.kind) {
                    BannerKind.LOCK -> LockAmber
                    BannerKind.WARNING -> RecordRed
                    BannerKind.INFO -> MaterialTheme.colorScheme.surface
                }
                Text(
                    banner.text,
                    color = if (banner.kind == BannerKind.INFO) Color.White else Color.Black,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(24.dp).clip(RoundedCornerShape(12.dp))
                        .background(color).padding(16.dp),
                )
            }
        }

        Controls(
            recording = state.recording,
            onStart = onStart, onStop = onStop, onLock = onLock,
            onGallery = onGallery, onSettings = onSettings, onTrips = onTrips,
            onDim = { dimmed = true },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        )
    }
}

/**
 * Capa de IA sobre la vista previa: en modo depuración, cajas y carril; siempre, un marco
 * rojo que parpadea cuando salta el aviso de colisión, y una etiqueta con el estado de la IA.
 */
@Composable
private fun AiLayer(debug: Boolean, aiEnabled: Boolean, showLimit: Boolean, speedKmh: Double?, toleranceKmh: Int) {
    val hub = LocalContext.current.app.recorderHub
    val ai by hub.ai.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        if (debug && aiEnabled) DetectionOverlay(ai, Modifier.fillMaxSize())

        var flash by remember { mutableStateOf(false) }
        LaunchedEffect(ai.lastAlertAtMs) {
            if (ai.lastAlertAtMs == null) return@LaunchedEffect
            repeat(6) {
                flash = !flash
                delay(200)
            }
            flash = false
        }
        if (flash) Box(Modifier.fillMaxSize().border(12.dp, RecordRed))

        val limit = ai.speedLimitKmh
        if (aiEnabled && showLimit && limit != null) {
            SpeedLimitSign(
                limit, over = speedKmh != null && speedKmh > limit + toleranceKmh,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 76.dp, end = 12.dp),
            )
        }

        if (aiEnabled) {
            val (text, color) = when (ai.phase) {
                AiPhase.RUNNING -> "IA ${ai.backend ?: ""} ${ai.fps.roundToInt()} fps" to Color.White
                AiPhase.LOADING -> "IA cargando…" to Color.White
                AiPhase.PAUSED_THERMAL -> "IA en pausa (calor)" to LockAmber
                AiPhase.UNAVAILABLE -> "IA no disponible" to RecordRed
                AiPhase.OFF -> "IA apagada" to Color.Gray
            }
            Text(
                text, color = color, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 44.dp, end = 12.dp)
                    .clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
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

@Composable
private fun StatusBar(state: RecorderState, now: Long, modifier: Modifier) {
    Row(
        modifier.background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.recording) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(RecordRed))
            val elapsed = state.segmentStartedAt?.let { now - it } ?: 0
            Text("REC ${Format.duration(elapsed)}", fontFamily = FontFamily.Monospace, color = Color.White)
            Text("${state.profileLabel} ${state.codecLabel}${if (state.audio) " · audio" else ""}", color = Color.White)
        } else {
            Text("Detenido", color = Color.White)
        }
        Spacer(Modifier.weight(1f))
        Text(
            if (state.gpsFix) TelemetryFormat.speed(state.speedKmh) else "Sin GPS",
            color = if (state.gpsFix) Color.White else Color.Gray,
            fontWeight = FontWeight.Bold,
        )
        state.batteryTempC?.let {
            val hot = state.thermalStatus >= ThermalStatus.SEVERE
            Text(
                celsius(it) + if (state.thermalStatus > ThermalStatus.NONE) " (${state.thermalStatus.name})" else "",
                color = if (hot) RecordRed else Color.White,
            )
        }
        if (state.quotaBytes > 0) {
            Text("${Format.bytes(state.usedBytes)} / ${Format.bytes(state.quotaBytes)}", color = Color.White)
        }
    }
}

@Composable
private fun Controls(
    recording: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onLock: () -> Unit,
    onGallery: () -> Unit,
    onSettings: () -> Unit,
    onTrips: () -> Unit,
    onDim: () -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier.background(Color.Black.copy(alpha = 0.55f)).padding(12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onGallery) { Icon(Icons.Filled.VideoLibrary, "Galería", tint = Color.White) }
        IconButton(onClick = onTrips) { Icon(Icons.Filled.Route, "Viajes", tint = Color.White) }
        IconButton(onClick = onSettings, enabled = true) { Icon(Icons.Filled.Settings, "Ajustes", tint = Color.White) }
        FilledIconButton(
            onClick = if (recording) onStop else onStart,
            modifier = Modifier.size(72.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = RecordRed),
        ) {
            Icon(
                if (recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                if (recording) "Detener" else "Grabar",
                modifier = Modifier.size(40.dp), tint = Color.White,
            )
        }
        FilledIconButton(
            onClick = onLock, enabled = recording, modifier = Modifier.size(56.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = LockAmber),
        ) { Icon(Icons.Filled.Lock, "Proteger clip", tint = Color.Black) }
        IconButton(onClick = onDim, enabled = recording) {
            Icon(Icons.Filled.BrightnessLow, "Atenuar pantalla", tint = if (recording) Color.White else Color.Gray)
        }
    }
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
                    "${Format.time(now)}  ${if (state.gpsFix) TelemetryFormat.speed(state.speedKmh) else ""}",
                    color = Color.DarkGray, fontSize = 14.sp, fontFamily = FontFamily.Monospace,
                )
            }
            Text("Toca para ver la cámara", color = Color(0xFF202020), fontSize = 11.sp)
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

private fun celsius(v: Float) = String.format(Locale.getDefault(), "%.0f °C", v)

/** Límite vigente como una señal R-30: círculo blanco, anillo rojo; fondo rojo si te pasaste. */
@Composable
private fun SpeedLimitSign(kmh: Int, over: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.size(64.dp).clip(CircleShape)
            .background(if (over) RecordRed else Color.White)
            .border(7.dp, if (over) Color.White else RecordRed, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            kmh.toString(),
            color = if (over) Color.White else Color.Black,
            fontWeight = FontWeight.Bold,
            fontSize = if (kmh >= 100) 20.sp else 24.sp,
        )
    }
}
