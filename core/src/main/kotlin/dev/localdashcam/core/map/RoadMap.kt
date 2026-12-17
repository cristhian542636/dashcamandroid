package dev.localdashcam.core.map

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

/** Clase de vía, de la más importante a la menos (mismo código que tools/map/build_map.py). */
enum class RoadClass {
    MOTORWAY, TRUNK, PRIMARY, SECONDARY, TERTIARY, LOCAL;

    val isHighway: Boolean get() = this == MOTORWAY || this == TRUNK
}

/** Rectángulo geográfico en grados. */
data class GeoBounds(val minLat: Double, val minLon: Double, val maxLat: Double, val maxLon: Double)

/**
 * Mapa de calles sin Internet (assets/map/peru_lima.bin, ver tools/map/build_map.py).
 * Guarda las coordenadas en enteros de 1e-5 grados (~1 m) en arreglos planos para ocupar
 * poca memoria (~10 MB para Lima y las carreteras del Perú).
 */
class RoadMap private constructor(
    /** Atribución que exige la licencia (ODbL): se muestra en cada mapa. */
    val source: String,
    private val names: Array<String>,
    private val classes: ByteArray,
    private val nameIndex: IntArray,
    private val start: IntArray,
    private val lat: IntArray,
    private val lon: IntArray,
    private val minLat: IntArray,
    private val maxLat: IntArray,
    private val minLon: IntArray,
    private val maxLon: IntArray,
) {
    val wayCount: Int get() = classes.size

    fun roadClass(way: Int): RoadClass = RoadClass.entries[classes[way].toInt()]

    fun name(way: Int): String? = nameIndex[way].takeIf { it >= 0 }?.let { names[it] }

    fun pointCount(way: Int): Int = start[way + 1] - start[way]

    fun latitude(way: Int, k: Int): Double = lat[start[way] + k] / E5

    fun longitude(way: Int, k: Int): Double = lon[start[way] + k] / E5

    /** Vías que tocan [bounds], de clase [maxClass] o más importante. */
    fun ways(bounds: GeoBounds, maxClass: RoadClass): List<Int> {
        val bMinLat = Math.floor(bounds.minLat * E5).toInt()
        val bMaxLat = Math.ceil(bounds.maxLat * E5).toInt()
        val bMinLon = Math.floor(bounds.minLon * E5).toInt()
        val bMaxLon = Math.ceil(bounds.maxLon * E5).toInt()
        val max = maxClass.ordinal
        val out = ArrayList<Int>()
        for (w in 0 until wayCount) {
            if (classes[w] > max) continue
            if (maxLat[w] < bMinLat || minLat[w] > bMaxLat || maxLon[w] < bMinLon || minLon[w] > bMaxLon) continue
            out.add(w)
        }
        return out
    }

    companion object {
        private const val E5 = 1e5
        private val MAGIC = "DCMAP".toByteArray()

        fun read(input: InputStream): RoadMap {
            val d = DataInputStream(input.buffered(64 * 1024))
            val magic = ByteArray(5).also { d.readFully(it) }
            if (!magic.contentEquals(MAGIC)) throw IOException("No es un mapa de Dashcam Local")
            val version = d.readUnsignedByte()
            if (version != 1) throw IOException("Versión de mapa no soportada: $version")
            val source = d.readUTF()
            val names = Array(d.varint()) {
                val bytes = ByteArray(d.varint()).also { b -> d.readFully(b) }
                String(bytes, Charsets.UTF_8)
            }
            val n = d.varint()
            val classes = ByteArray(n)
            val nameIndex = IntArray(n)
            val start = IntArray(n + 1)
            val minLat = IntArray(n)
            val maxLat = IntArray(n)
            val minLon = IntArray(n)
            val maxLon = IntArray(n)
            var lat = IntArray(1 shl 20)
            var lon = IntArray(1 shl 20)
            var p = 0
            for (w in 0 until n) {
                classes[w] = d.readUnsignedByte().coerceAtMost(RoadClass.LOCAL.ordinal).toByte()
                nameIndex[w] = d.varint() - 1
                val count = d.varint()
                if (p + count > lat.size) {
                    val size = maxOf(lat.size * 2, p + count)
                    lat = lat.copyOf(size)
                    lon = lon.copyOf(size)
                }
                start[w] = p
                var la = 0
                var lo = 0
                var a = Int.MAX_VALUE; var b = Int.MIN_VALUE; var c = Int.MAX_VALUE; var e = Int.MIN_VALUE
                repeat(count) {
                    la += unzigzag(d.varint())
                    lo += unzigzag(d.varint())
                    lat[p] = la
                    lon[p] = lo
                    p++
                    if (la < a) a = la
                    if (la > b) b = la
                    if (lo < c) c = lo
                    if (lo > e) e = lo
                }
                minLat[w] = a; maxLat[w] = b; minLon[w] = c; maxLon[w] = e
            }
            start[n] = p
            return RoadMap(source, names, classes, nameIndex, start, lat.copyOf(p), lon.copyOf(p), minLat, maxLat, minLon, maxLon)
        }

        private fun DataInputStream.varint(): Int {
            var result = 0
            var shift = 0
            while (true) {
                val b = readUnsignedByte()
                result = result or ((b and 0x7F) shl shift)
                if (b < 0x80) return result
                shift += 7
                if (shift > 28) throw IOException("varint demasiado largo")
            }
        }

        private fun unzigzag(v: Int): Int = (v ushr 1) xor -(v and 1)
    }
}
