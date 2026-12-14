package dev.localdashcam.core.power

/** Una muestra del registro: hora, % de batería y si estaba cargando. */
data class BatterySample(val timestampMs: Long, val percent: Int, val charging: Boolean)

/** Resultado: % por hora (positivo = se descarga) y el tramo de tiempo usado. */
data class BatteryRateEstimate(val percentPerHour: Double, val charging: Boolean, val spanMs: Long, val samples: Int)

/**
 * Consumo de batería en %/hora a partir del registro térmico (una muestra cada 30 s).
 * Usa solo el último tramo continuo con el mismo estado de carga (enchufar o desenchufar
 * cambia la pendiente) y una regresión lineal, porque el % viene en saltos de 1.
 */
object BatteryRate {
    /** Menos tiempo que esto da números poco fiables con resolución de 1%. */
    const val MIN_SPAN_MS = 10 * 60 * 1000L
    /** Un hueco mayor (la app no grababa) corta el tramo. */
    const val MAX_GAP_MS = 5 * 60 * 1000L

    fun estimate(samples: List<BatterySample>, minSpanMs: Long = MIN_SPAN_MS): BatteryRateEstimate? {
        if (samples.size < 2) return null
        val sorted = samples.sortedBy { it.timestampMs }
        val last = sorted.last()
        var start = sorted.size - 1
        while (start > 0) {
            val prev = sorted[start - 1]
            if (prev.charging != last.charging || sorted[start].timestampMs - prev.timestampMs > MAX_GAP_MS) break
            start--
        }
        val run = sorted.subList(start, sorted.size)
        val span = run.last().timestampMs - run.first().timestampMs
        if (run.size < 2 || span < minSpanMs) return null

        val t0 = run.first().timestampMs
        var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
        for (s in run) {
            val x = (s.timestampMs - t0) / 3_600_000.0
            val y = s.percent.toDouble()
            sx += x; sy += y; sxx += x * x; sxy += x * y
        }
        val n = run.size
        val den = n * sxx - sx * sx
        if (den == 0.0) return null
        val slope = (n * sxy - sx * sy) / den // % por hora (negativo si baja)
        return BatteryRateEstimate(-slope, last.charging, span, n)
    }
}
