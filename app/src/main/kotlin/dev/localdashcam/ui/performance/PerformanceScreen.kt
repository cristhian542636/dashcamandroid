package dev.localdashcam.ui.performance

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.localdashcam.ai.AiPhase
import dev.localdashcam.app
import dev.localdashcam.core.power.BatteryRate
import dev.localdashcam.core.power.BatterySample
import dev.localdashcam.core.thermal.ThermalStatus
import dev.localdashcam.data.ThermalLogEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

private const val HISTORY_MS = 2 * 60 * 60 * 1000L

/** Lectura instantánea de la batería (corriente y voltaje), para ver el consumo en vivo. */
private data class PowerNow(val percent: Int?, val charging: Boolean, val currentMa: Int?, val voltageV: Float?)

/**
 * Rendimiento: lo que hace la IA (fps, tiempos, backend), la temperatura y el consumo de
 * batería. Sirve para decidir en el auto si conviene GPU/CPU o bajar la calidad.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerformanceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hub = context.app.recorderHub
    val ai by hub.ai.collectAsStateWithLifecycle()
    val rec by hub.state.collectAsStateWithLifecycle()

    var log by remember { mutableStateOf(emptyList<ThermalLogEntity>()) }
    LaunchedEffect(Unit) {
        while (true) {
            log = withContext(Dispatchers.IO) {
                context.app.database.thermalLog().since(System.currentTimeMillis() - HISTORY_MS)
            }
            delay(30_000)
        }
    }
    var power by remember { mutableStateOf(PowerNow(null, false, null, null)) }
    LaunchedEffect(Unit) {
        val bm = context.getSystemService(BatteryManager::class.java)
        while (true) {
            val intent: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val plugged = (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            val mv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
            val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            // La mayoría informa µA; algunos modelos, mA.
            val ma = when {
                raw == Int.MIN_VALUE || raw == 0 -> null
                abs(raw) > 20_000 -> abs(raw) / 1000
                else -> abs(raw)
            }
            power = PowerNow(
                percent = if (level >= 0 && scale > 0) level * 100 / scale else null,
                charging = plugged,
                currentMa = ma,
                voltageV = if (mv > 0) mv / 1000f else null,
            )
            delay(2_000)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Rendimiento") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp).widthIn(max = 900.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel("IA", Modifier.weight(1f)) {
                    val phase = when (ai.phase) {
                        AiPhase.RUNNING -> "Funcionando"
                        AiPhase.LOADING -> "Cargando modelo"
                        AiPhase.PAUSED_THERMAL -> "En pausa por temperatura"
                        AiPhase.UNAVAILABLE -> "No disponible"
                        AiPhase.OFF -> if (rec.recording) "Apagada" else "Apagada (no se está grabando)"
                    }
                    Metric("Estado", phase)
                    ai.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.Gray) }
                    Metric("Dónde corre", ai.backend ?: "—")
                    Metric("Cuadros analizados", "${f1(ai.fps)} fps (máx. ${ai.maxFps.toInt()})")
                    Metric("Tiempo por cuadro", "${f1(ai.totalMs)} ms")
                    Metric("  preparar imagen", "${f1(ai.preprocessMs)} ms")
                    Metric("  modelo", "${f1(ai.inferenceMs)} ms")
                    Metric("Búsqueda de señales", "${f1(ai.signMs)} ms (cuadro por medio)")
                    Metric("Cuadro analizado", "${ai.frameWidth}x${ai.frameHeight}")
                    Metric("Límite leído", ai.speedLimitKmh?.let { "$it km/h" } ?: "—")
                    Metric("Objetos ahora", ai.objects.size.toString())
                    Metric("Avisos de colisión (sesión)", ai.alerts.toString())
                }
                Panel("Temperatura y batería", Modifier.weight(1f)) {
                    val status = rec.thermalStatus
                    Metric(
                        "Estado térmico de Android",
                        thermalLabel(status),
                        warn = status >= ThermalStatus.MODERATE,
                    )
                    Metric("Batería", rec.batteryTempC?.let { "${f1(it)} °C" } ?: "—")
                    log.lastOrNull()?.headroom?.takeIf { !it.isNaN() }?.let {
                        Metric("Margen térmico (1.0 = límite)", f2(it))
                    }
                    Metric("Nivel", power.percent?.let { "$it %" + if (power.charging) " · cargando" else "" } ?: "—")
                    val watts = if (power.currentMa != null && power.voltageV != null) {
                        " · ${f1(power.currentMa!! * power.voltageV!! / 1000f)} W"
                    } else ""
                    Metric(
                        if (power.charging) "Corriente (neta, cargando)" else "Consumo ahora",
                        power.currentMa?.let { "$it mA$watts" } ?: "—",
                    )
                    val rate = remember(log) {
                        BatteryRate.estimate(
                            log.filter { it.batteryPercent != null && it.charging != null }
                                .map { BatterySample(it.timestamp, it.batteryPercent!!, it.charging!!) },
                        )
                    }
                    Metric(
                        "Consumo por hora",
                        when {
                            rate == null -> "se necesitan 10 min grabando"
                            rate.charging && rate.percentPerHour < 0 -> "+${f1(-rate.percentPerHour)} %/h (carga más de lo que gasta)"
                            rate.charging -> "${f1(rate.percentPerHour)} %/h aun cargando"
                            else -> "${f1(rate.percentPerHour)} %/h (últimos ${rate.spanMs / 60_000} min)"
                        },
                        warn = rate != null && rate.percentPerHour > 0 && rate.charging,
                    )
                }
            }
            Panel("Temperatura de la batería, últimas 2 h", Modifier.fillMaxWidth()) {
                val points = log.mapNotNull { e -> e.batteryTempC?.let { e.timestamp to it } }
                if (points.size < 2) {
                    Text(
                        "Sin datos todavía: se registra cada 30 s mientras graba.",
                        style = MaterialTheme.typography.bodySmall, color = Color.Gray,
                    )
                } else {
                    TemperatureSparkline(points, Modifier.fillMaxWidth().height(96.dp))
                    val min = points.minOf { it.second }
                    val max = points.maxOf { it.second }
                    Text(
                        "mín. ${f1(min)} °C · máx. ${f1(max)} °C · ahora ${f1(points.last().second)} °C",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Text(
                "Consejo: si el estado térmico llega a \"Moderado\" la IA baja a 5 fps; en \"Crítico\" se " +
                    "pausa y el video baja de calidad. Más aire acondicionado sobre el celular ayuda más que cualquier ajuste.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )
        }
    }
}

@Composable
private fun Panel(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun Metric(label: String, value: String, warn: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = Color.Gray)
        Text(
            value, fontWeight = FontWeight.SemiBold,
            color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Una sola serie: línea fina de un solo tono, el punto actual marcado; sin ejes ni leyenda. */
@Composable
private fun TemperatureSparkline(points: List<Pair<Long, Float>>, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Canvas(modifier) {
        val t0 = points.first().first
        val t1 = points.last().first.coerceAtLeast(t0 + 1)
        val lo = points.minOf { it.second } - 0.5f
        val hi = points.maxOf { it.second } + 0.5f
        val pad = 6f
        fun px(t: Long) = pad + (t - t0).toFloat() / (t1 - t0) * (size.width - 2 * pad)
        fun py(v: Float) = pad + (1 - (v - lo) / (hi - lo)) * (size.height - 2 * pad)
        // Guía recesiva en la mitad del rango.
        drawLine(guide, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 1f)
        val path = Path()
        points.forEachIndexed { i, (t, v) ->
            if (i == 0) path.moveTo(px(t), py(v)) else path.lineTo(px(t), py(v))
        }
        drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val (lt, lv) = points.last()
        drawCircle(line, radius = 4.dp.toPx(), center = Offset(px(lt), py(lv)))
    }
}

private fun thermalLabel(s: ThermalStatus): String = when (s) {
    ThermalStatus.NONE -> "Normal"
    ThermalStatus.LIGHT -> "Leve"
    ThermalStatus.MODERATE -> "Moderado"
    ThermalStatus.SEVERE -> "Severo"
    ThermalStatus.CRITICAL -> "Crítico"
    ThermalStatus.EMERGENCY -> "Emergencia"
    ThermalStatus.SHUTDOWN -> "Apagado inminente"
}

private fun f1(v: Float) = String.format(Locale.getDefault(), "%.1f", v)
private fun f2(v: Float) = String.format(Locale.getDefault(), "%.2f", v)
private fun f1(v: Double) = String.format(Locale.getDefault(), "%.1f", v)
