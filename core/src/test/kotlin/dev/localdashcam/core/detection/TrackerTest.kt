package dev.localdashcam.core.detection

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrackerTest {
    private fun det(cls: DetectionClass, x: Float, w: Float = 0.2f) = Detection(cls, 0.9f, Box(x, 0.4f, x + w, 0.6f))

    @Test
    fun `mantiene el id de un objeto que se mueve poco`() {
        val t = Tracker()
        val id = t.update(listOf(det(DetectionClass.CAR, 0.40f)), 0).single().id
        val after = t.update(listOf(det(DetectionClass.CAR, 0.42f)), 100).single()
        assertEquals(id, after.id)
        assertEquals(2, after.hits)
        assertEquals(2, after.history.size)
    }

    @Test
    fun `un auto que el modelo llama camion sigue siendo el mismo objeto`() {
        val t = Tracker()
        val id = t.update(listOf(det(DetectionClass.CAR, 0.40f)), 0).single().id
        assertEquals(id, t.update(listOf(det(DetectionClass.TRUCK, 0.41f)), 100).single().id)
    }

    @Test
    fun `objetos nuevos o de otra familia reciben id nuevo`() {
        val t = Tracker()
        t.update(listOf(det(DetectionClass.CAR, 0.1f)), 0)
        val tracks = t.update(listOf(det(DetectionClass.CAR, 0.1f), det(DetectionClass.PERSON, 0.12f), det(DetectionClass.CAR, 0.7f)), 100)
        assertEquals(3, tracks.map { it.id }.toSet().size)
        assertEquals(3, tracks.size)
    }

    @Test
    fun `olvida objetos que dejan de verse`() {
        val t = Tracker(maxMissed = 2)
        t.update(listOf(det(DetectionClass.CAR, 0.4f)), 0)
        t.update(emptyList(), 100)
        t.update(emptyList(), 200)
        assertEquals(1, t.active.size)
        t.update(emptyList(), 300)
        assertTrue(t.active.isEmpty())
    }

    @Test
    fun `el historial se limita en el tiempo`() {
        val t = Tracker(historyMs = 1_000)
        for (i in 0..30) t.update(listOf(det(DetectionClass.CAR, 0.4f)), i * 100L)
        val h = t.active.single().history
        assertTrue(h.last().timestampMs - h.first().timestampMs <= 1_000)
    }
}
