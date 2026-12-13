package dev.localdashcam.core.impact

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SegmentLockTrackerTest {

    @Test
    fun `bloquea anterior y actual, y deja pendiente el siguiente`() {
        val t = SegmentLockTracker()
        assertEquals(listOf(4L, 5L), t.onEvent(currentId = 5, previousId = 4))
        assertTrue(t.isNextLockPending)
        assertEquals(6L, t.onSegmentStarted(6))
        assertNull(t.onSegmentStarted(7))
        assertFalse(t.isNextLockPending)
    }

    @Test
    fun `primer segmento sin anterior`() {
        val t = SegmentLockTracker()
        assertEquals(listOf(1L), t.onEvent(currentId = 1, previousId = null))
    }

    @Test
    fun `evento en el hueco entre segmentos`() {
        val t = SegmentLockTracker()
        assertEquals(listOf(4L), t.onEvent(currentId = null, previousId = 4))
        assertEquals(5L, t.onSegmentStarted(5))
    }

    @Test
    fun `varios eventos en el mismo segmento bloquean el siguiente una sola vez`() {
        val t = SegmentLockTracker()
        t.onEvent(5, 4)
        t.onEvent(5, 4)
        assertEquals(6L, t.onSegmentStarted(6))
        assertNull(t.onSegmentStarted(7))
    }
}
