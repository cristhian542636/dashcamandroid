package dev.localdashcam.core.map

import dev.localdashcam.core.trips.RouteProjection
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Nombre de una calle ya ubicado: centro y ángulo (grados, siempre legible: -90..90). */
data class MapLabel(val text: String, val x: Float, val y: Float, val angleDeg: Float, val roadClass: RoadClass)

/**
 * Lo que hay que dibujar de fondo: por cada clase, segmentos sueltos (x0, y0, x1, y1, ...)
 * en las coordenadas de [RouteProjection], listos para Canvas.drawLines; y los nombres.
 */
class MapScene(val lines: Map<RoadClass, FloatArray>, val labels: List<MapLabel>) {
    val isEmpty: Boolean get() = lines.values.all { it.isEmpty() }

    companion object {
        val EMPTY = MapScene(emptyMap(), emptyList())
    }
}

/**
 * Desde qué escala (metros por píxel) aparece cada clase. Con más zoom, más detalle:
 * a nivel ciudad solo avenidas; acercando, todas las calles.
 */
data class MapDetail(
    val localMaxMpp: Double = 6.0,
    val tertiaryMaxMpp: Double = 15.0,
    val secondaryMaxMpp: Double = 40.0,
    val primaryMaxMpp: Double = 150.0,
    val maxLabels: Int = 60,
) {
    fun maxClass(metersPerPixel: Double): RoadClass = when {
        metersPerPixel <= localMaxMpp -> RoadClass.LOCAL
        metersPerPixel <= tertiaryMaxMpp -> RoadClass.TERTIARY
        metersPerPixel <= secondaryMaxMpp -> RoadClass.SECONDARY
        metersPerPixel <= primaryMaxMpp -> RoadClass.PRIMARY
        else -> RoadClass.TRUNK
    }
}

object MapSceneBuilder {

    /**
     * @param left, top, right, bottom zona visible, en coordenadas de [proj].
     * @param zoom píxeles de pantalla por unidad de [proj] (1 sin zoom).
     * @param measure ancho en píxeles de un nombre; null = sin nombres.
     */
    fun build(
        map: RoadMap,
        proj: RouteProjection,
        left: Float, top: Float, right: Float, bottom: Float,
        zoom: Float = 1f,
        detail: MapDetail = MapDetail(),
        measure: ((String) -> Float)? = null,
        labelHeightPx: Float = 12f,
    ): MapScene {
        val mpp = proj.metersPerUnit / zoom
        val maxClass = detail.maxClass(mpp)
        val bounds = GeoBounds(
            minLat = proj.latitude(bottom), minLon = proj.longitude(left),
            maxLat = proj.latitude(top), maxLon = proj.longitude(right),
        )
        val ways = map.ways(bounds, maxClass)
        val tol = 1f / zoom
        val buffers = RoadClass.entries.associateWith { FloatList() }
        val candidates = ArrayList<Candidate>()
        val xs = FloatList()
        val ys = FloatList()
        for (w in ways) {
            xs.clear(); ys.clear()
            val n = map.pointCount(w)
            for (k in 0 until n) {
                val x = proj.x(map.longitude(w, k))
                val y = proj.y(map.latitude(w, k))
                if (xs.size == 0 || k == n - 1 || hypot(x - xs.last(), y - ys.last()) >= tol) {
                    xs.add(x); ys.add(y)
                }
            }
            if (xs.size < 2) continue
            val cls = map.roadClass(w)
            val out = buffers.getValue(cls)
            var best = -1
            var bestLen = 0f
            for (i in 1 until xs.size) {
                out.add(xs[i - 1]); out.add(ys[i - 1]); out.add(xs[i]); out.add(ys[i])
                val len = hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
                if (len > bestLen) { bestLen = len; best = i }
            }
            val name = map.name(w)
            if (measure != null && name != null && best > 0) {
                candidates += Candidate(name, cls, xs[best - 1], ys[best - 1], xs[best], ys[best], bestLen * zoom)
            }
        }
        val labels = if (measure == null) emptyList() else placeLabels(
            candidates, measure, labelHeightPx, zoom, left, top, right, bottom, detail.maxLabels,
        )
        return MapScene(buffers.mapValues { it.value.toArray() }, labels)
    }

    private class Candidate(
        val text: String, val cls: RoadClass,
        val x0: Float, val y0: Float, val x1: Float, val y1: Float,
        val lengthPx: Float,
    )

    private class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
        fun overlaps(o: Box) = l < o.r && o.l < r && t < o.b && o.t < b
    }

    /** Nombres sobre el tramo recto más largo de cada vía, sin encimarse ni repetirse cerca. */
    private fun placeLabels(
        candidates: List<Candidate>,
        measure: (String) -> Float,
        heightPx: Float,
        zoom: Float,
        left: Float, top: Float, right: Float, bottom: Float,
        maxLabels: Int,
    ): List<MapLabel> {
        val placed = ArrayList<Box>()
        val byName = HashMap<String, MutableList<Pair<Float, Float>>>()
        val out = ArrayList<MapLabel>()
        val sorted = candidates.sortedWith(compareBy<Candidate> { it.cls.ordinal }.thenByDescending { it.lengthPx })
        for (c in sorted) {
            if (out.size >= maxLabels) break
            val w = measure(c.text)
            if (c.lengthPx < w + heightPx) continue
            val cx = (c.x0 + c.x1) / 2
            val cy = (c.y0 + c.y1) / 2
            if (cx < left || cx > right || cy < top || cy > bottom) continue
            var angle = Math.toDegrees(atan2((c.y1 - c.y0).toDouble(), (c.x1 - c.x0).toDouble())).toFloat()
            if (angle > 90f) angle -= 180f
            if (angle <= -90f) angle += 180f
            // Caja (en píxeles) que ocupa el texto girado, con un margen.
            val rad = Math.toRadians(angle.toDouble())
            val hw = (abs(cos(rad)) * w / 2 + abs(sin(rad)) * heightPx / 2).toFloat() + 3f
            val hh = (abs(sin(rad)) * w / 2 + abs(cos(rad)) * heightPx / 2).toFloat() + 3f
            val px = cx * zoom
            val py = cy * zoom
            val box = Box(px - hw, py - hh, px + hw, py + hh)
            if (placed.any { it.overlaps(box) }) continue
            val same = byName.getOrPut(c.text) { ArrayList() }
            if (same.any { hypot(it.first - px, it.second - py) < SAME_NAME_MIN_PX }) continue
            placed += box
            same += px to py
            out += MapLabel(c.text, cx, cy, angle, c.cls)
        }
        return out
    }

    /** Distancia mínima (píxeles) entre dos rótulos con el mismo nombre. */
    private const val SAME_NAME_MIN_PX = 220f
}

/** Lista de Float sin cajas (boxing): el mapa puede tener cientos de miles de puntos. */
internal class FloatList {
    private var data = FloatArray(64)
    var size = 0
        private set

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }

    operator fun get(i: Int): Float = data[i]

    fun last(): Float = data[size - 1]

    fun clear() { size = 0 }

    fun toArray(): FloatArray = data.copyOf(size)
}
