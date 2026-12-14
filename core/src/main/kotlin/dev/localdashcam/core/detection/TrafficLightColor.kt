package dev.localdashcam.core.detection

import kotlin.math.max
import kotlin.math.min

enum class LightColor { RED, YELLOW, GREEN, UNKNOWN }

/**
 * Color encendido de un semáforo: dentro de la caja, cuenta los píxeles brillantes y
 * saturados por tono. Las luces LED verdes suelen verse verde-celeste, por eso el rango
 * de verde es amplio. Necesita una mayoría clara; si no, UNKNOWN.
 */
object TrafficLightColor {
    private const val MIN_VALUE = 0.55f
    private const val MIN_SATURATION = 0.40f
    private const val MIN_LIT_PIXELS = 3
    private const val MAJORITY = 0.6f

    fun classify(frame: PlanarFrame, box: Box): LightColor {
        val x0 = frame.px(box.left); val x1 = frame.px(box.right)
        val y0 = frame.py(box.top); val y1 = frame.py(box.bottom)
        if (x1 <= x0 || y1 <= y0) return LightColor.UNKNOWN
        var red = 0; var yellow = 0; var green = 0
        for (y in y0..y1) for (x in x0..x1) {
            val r = frame.r(x, y); val g = frame.g(x, y); val b = frame.b(x, y)
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            if (mx < MIN_VALUE) continue
            val sat = (mx - mn) / mx
            if (sat < MIN_SATURATION) continue
            when (hue(r, g, b, mx, mn)) {
                in 0f..20f, in 330f..360f -> red++
                in 20f..65f -> yellow++
                in 95f..200f -> green++
            }
        }
        val lit = red + yellow + green
        if (lit < MIN_LIT_PIXELS) return LightColor.UNKNOWN
        return when {
            red >= lit * MAJORITY -> LightColor.RED
            green >= lit * MAJORITY -> LightColor.GREEN
            yellow >= lit * MAJORITY -> LightColor.YELLOW
            else -> LightColor.UNKNOWN
        }
    }

    internal fun hue(r: Float, g: Float, b: Float, mx: Float, mn: Float): Float {
        val d = mx - mn
        if (d <= 0f) return 0f
        val h = when (mx) {
            r -> 60f * (((g - b) / d) % 6f)
            g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        return if (h < 0) h + 360f else h
    }
}
