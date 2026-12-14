package dev.localdashcam.core.plates

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PeruPlateTest {

    @Test
    fun `formatos validos con guion`() {
        assertEquals("ABC-123", PeruPlate.normalize("ABC123"))
        assertEquals("A1B-234", PeruPlate.normalize("a1b234"))
        assertEquals("ABC-123", PeruPlate.normalize("ABC-123"))
        assertEquals("1234-5A", PeruPlate.normalize("12345A"))
        assertEquals("1234-AB", PeruPlate.normalize("1234AB"))
    }

    @Test
    fun `corrige una confusion letra-digito`() {
        assertEquals("K0P-812", PeruPlate.normalize("K0P812")) // el 2.º puede ser dígito: se deja igual
        assertEquals("KOP-812", PeruPlate.normalize("KOP812"))
        assertEquals("ABC-100", PeruPlate.normalize("ABC1O0"))
        assertEquals("BAX-123", PeruPlate.normalize("8AX123"))
    }

    @Test
    fun `descarta lo que no es placa peruana`() {
        assertNull(PeruPlate.normalize("AB1234X"))
        assertNull(PeruPlate.normalize("ABCDE2")) // dos correcciones: demasiado dudoso
        assertNull(PeruPlate.normalize("123456"))
        assertNull(PeruPlate.normalize("ABCDEF"))
        assertNull(PeruPlate.normalize("AB12"))
    }

    @Test
    fun `votacion junta lecturas parecidas y descarta sueltas dudosas`() {
        val v = PlateVoter()
        v.add("ABC123", 0.9f, 0)
        v.add("ABC123", 0.85f, 200)
        v.add("ABC128", 0.7f, 400) // un carácter mal: se suma a ABC-123
        v.add("XYZ789", 0.8f, 600) // suelta y no muy segura: no sale
        v.add("F6Q421", 0.97f, 800) // suelta pero muy segura: sale
        v.add("HELLO1", 0.99f, 900) // no es placa
        val r = v.results()
        assertEquals(listOf("ABC-123", "F6Q-421"), r.map { it.text })
        assertEquals(3, r[0].votes)
        assertEquals(0L, r[0].best.timestampMs) // la lectura más segura (0.9)
    }
}
