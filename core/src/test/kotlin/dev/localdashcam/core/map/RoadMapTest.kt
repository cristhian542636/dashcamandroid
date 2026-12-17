package dev.localdashcam.core.map

import dev.localdashcam.core.trips.RouteProjection
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RoadMapTest {

    private class Way(val cls: Int, val name: String?, val pts: List<Pair<Double, Double>>)

    /** Mismo formato que tools/map/build_map.py. */
    private fun encode(ways: List<Way>): ByteArray {
        val bytes = ByteArrayOutputStream()
        val d = DataOutputStream(bytes)
        fun varint(v0: Int) {
            var v = v0
            while (true) {
                val b = v and 0x7F
                v = v ushr 7
                if (v != 0) d.writeByte(b or 0x80) else { d.writeByte(b); return }
            }
        }
        fun zz(v: Int) = (v shl 1) xor (v shr 31)
        d.write("DCMAP".toByteArray()); d.writeByte(1); d.writeUTF("© prueba")
        val names = ways.mapNotNull { it.name }.distinct().sorted()
        varint(names.size)
        names.forEach { val b = it.toByteArray(); varint(b.size); d.write(b) }
        varint(ways.size)
        for (w in ways) {
            d.writeByte(w.cls)
            varint(w.name?.let { names.indexOf(it) + 1 } ?: 0)
            varint(w.pts.size)
            var pla = 0; var plo = 0
            for ((lat, lon) in w.pts) {
                val la = (lat * 1e5).roundToInt(); val lo = (lon * 1e5).roundToInt()
                varint(zz(la - pla)); varint(zz(lo - plo)); pla = la; plo = lo
            }
        }
        return bytes.toByteArray()
    }

    // Una cuadrícula chica en Miraflores: una avenida larga y dos calles.
    private val sample = listOf(
        Way(5, "Ca. Uno", listOf(-12.1200 to -77.0300, -12.1200 to -77.0290)),
        Way(5, null, listOf(-12.1210 to -77.0300, -12.1210 to -77.0290)),
        Way(2, "Av. Larga", listOf(-12.1150 to -77.0400, -12.1150 to -77.0200)),
        Way(1, "Panamericana Sur", listOf(-13.0000 to -76.5000, -13.1000 to -76.4000)),
    )
    private val map = RoadMap.read(encode(sample).inputStream())

    @Test
    fun `lee vias, clases, nombres y coordenadas`() {
        assertEquals("© prueba", map.source)
        assertEquals(4, map.wayCount)
        assertEquals(RoadClass.LOCAL, map.roadClass(0))
        assertEquals("Ca. Uno", map.name(0))
        assertNull(map.name(1))
        assertEquals(RoadClass.PRIMARY, map.roadClass(2))
        assertTrue(map.roadClass(3).isHighway)
        assertEquals(2, map.pointCount(2))
        assertEquals(-12.115, map.latitude(2, 0), 1e-6)
        assertEquals(-77.02, map.longitude(2, 1), 1e-6)
    }

    @Test
    fun `filtra por zona y por clase`() {
        val lima = GeoBounds(-12.2, -77.1, -12.0, -76.9)
        assertEquals(listOf(0, 1, 2), map.ways(lima, RoadClass.LOCAL))
        assertEquals(listOf(2), map.ways(lima, RoadClass.SECONDARY))
        assertEquals(listOf(3), map.ways(GeoBounds(-13.05, -76.46, -13.04, -76.44), RoadClass.LOCAL))
        assertTrue(map.ways(GeoBounds(-5.0, -80.0, -4.0, -79.0), RoadClass.LOCAL).isEmpty())
    }

    @Test
    fun `rechaza un archivo que no es mapa`() {
        assertThrows(java.io.IOException::class.java) { RoadMap.read("hola mundo".toByteArray().inputStream()) }
    }

    private fun projection() = RouteProjection(listOf(-12.1220, -12.1140), listOf(-77.0410, -77.0190), 1000f, 500f, padding = 0f)

    @Test
    fun `a escala ciudad solo avenidas, con zoom tambien las calles`() {
        val proj = projection()
        // ~2,7 m por unidad: sin zoom ya entran las calles.
        val near = MapSceneBuilder.build(map, proj, 0f, 0f, 1000f, 500f)
        assertTrue(near.lines.getValue(RoadClass.LOCAL).isNotEmpty())
        val far = MapSceneBuilder.build(map, proj, 0f, 0f, 1000f, 500f, zoom = 0.1f)
        assertTrue(far.lines.getValue(RoadClass.LOCAL).isEmpty())
        assertTrue(far.lines.getValue(RoadClass.PRIMARY).isNotEmpty())
    }

    @Test
    fun `los segmentos caen donde proyecta la ruta`() {
        val proj = projection()
        val scene = MapSceneBuilder.build(map, proj, 0f, 0f, 1000f, 500f)
        val av = scene.lines.getValue(RoadClass.PRIMARY)
        assertEquals(4, av.size)
        assertEquals(proj.x(-77.04), av[0], 0.5f)
        assertEquals(proj.y(-12.115), av[1], 0.5f)
    }

    @Test
    fun `la proyeccion inversa vuelve al mismo punto`() {
        val proj = projection()
        assertEquals(-77.03, proj.longitude(proj.x(-77.03)), 1e-9)
        assertEquals(-12.118, proj.latitude(proj.y(-12.118)), 1e-9)
        assertTrue(abs(proj.metersPerUnit - 2.45) < 0.2)
    }

    @Test
    fun `nombres horizontales, sin encimarse y solo si caben`() {
        val proj = projection()
        // La calle mide ~110 m = ~45 px: entra un nombre de 28 px (+12 de margen), no uno de 210.
        val scene = MapSceneBuilder.build(map, proj, 0f, 0f, 1000f, 500f, measure = { it.length * 4f })
        val texts = scene.labels.map { it.text }
        assertTrue("Av. Larga" in texts)
        assertTrue("Ca. Uno" in texts)
        scene.labels.forEach { assertEquals(0f, it.angleDeg, 0.01f) }
        val narrow = MapSceneBuilder.build(map, proj, 0f, 0f, 1000f, 500f, measure = { it.length * 30f })
        assertFalse("Ca. Uno" in narrow.labels.map { it.text })
    }

    @Test
    fun `sin funcion de medida no hay nombres`() {
        assertTrue(MapSceneBuilder.build(map, projection(), 0f, 0f, 1000f, 500f).labels.isEmpty())
    }

    @Test
    fun `el mapa real de la app se lee y tiene Lima`() {
        val file = File("../app/src/main/assets/map/peru_lima.bin")
        if (!file.exists()) return
        val real = file.inputStream().use { RoadMap.read(it) }
        assertTrue(real.wayCount > 100_000)
        assertTrue(real.source.contains("OpenStreetMap"))
        val miraflores = GeoBounds(-12.125, -77.04, -12.11, -77.02)
        val names = real.ways(miraflores, RoadClass.LOCAL).mapNotNull { real.name(it) }.toSet()
        assertTrue(names.any { it.contains("Larco") || it.contains("Benavides") || it.contains("Pardo") })
        // Panamericana Sur a la altura de Ica: fuera de Lima, solo carreteras.
        val ica = GeoBounds(-14.2, -75.9, -13.9, -75.6)
        val classes = real.ways(ica, RoadClass.LOCAL).map { real.roadClass(it) }.toSet()
        assertTrue(classes.isNotEmpty())
        assertTrue(classes.all { it <= RoadClass.PRIMARY })
    }
}
