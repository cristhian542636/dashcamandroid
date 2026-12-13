package dev.localdashcam.core.storage

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LoopStoragePolicyTest {

    private val mb = 1024L * 1024L
    private val plenty = 100L * StorageConfig.GB
    private val config = StorageConfig(quotaBytes = 1000 * mb, lockedShareMax = 0.25, minDeviceFreeBytes = 0)

    private fun seg(id: Long, sizeMb: Long = 100, locked: Boolean = false, inProgress: Boolean = false) =
        StoredSegment(id = id, startedAtMillis = id * 60_000, sizeBytes = sizeMb * mb, locked = locked, inProgress = inProgress)

    @Test
    fun `no borra nada si cabe en la cuota`() {
        val plan = LoopStoragePolicy.plan((1L..5L).map { seg(it) }, config, plenty, nextSegmentBytes = 100 * mb)
        assertTrue(plan.toDelete.isEmpty())
        assertFalse(plan.insufficientSpace)
    }

    @Test
    fun `borra los mas antiguos primero hasta dejar sitio para el proximo segmento`() {
        // 10 × 100 MB = 1000 MB (cuota llena) + próximo de 150 MB → hay que liberar 150 MB → 2 segmentos.
        val segments = (1L..10L).map { seg(it) }.shuffled()
        val plan = LoopStoragePolicy.plan(segments, config, plenty, nextSegmentBytes = 150 * mb)
        assertEquals(listOf(1L, 2L), plan.toDelete.map { it.id })
        assertEquals(800 * mb, plan.totalBytesAfter)
        assertFalse(plan.insufficientSpace)
    }

    @Test
    fun `nunca borra bloqueados ni el segmento en curso`() {
        val segments = listOf(
            seg(1, locked = true), seg(2, locked = true), seg(3), seg(4), seg(5), seg(6),
            seg(7), seg(8), seg(9), seg(10, inProgress = true),
        )
        val plan = LoopStoragePolicy.plan(segments, config, plenty, nextSegmentBytes = 100 * mb)
        assertEquals(listOf(3L), plan.toDelete.map { it.id })
    }

    @Test
    fun `avisa cuando los bloqueados superan su tope`() {
        val segments = listOf(seg(1, locked = true), seg(2, locked = true), seg(3, sizeMb = 60, locked = true))
        val plan = LoopStoragePolicy.plan(segments, config, plenty)
        assertTrue(plan.lockedOverCap) // 260 MB > 250 MB
        assertTrue(plan.toDelete.isEmpty())
    }

    @Test
    fun `marca espacio insuficiente si ni borrando todo lo permitido alcanza`() {
        val segments = (1L..9L).map { seg(it, locked = true) } + seg(10)
        val plan = LoopStoragePolicy.plan(segments, config, plenty, nextSegmentBytes = 200 * mb)
        assertEquals(listOf(10L), plan.toDelete.map { it.id })
        assertTrue(plan.insufficientSpace)
    }

    @Test
    fun `borra aunque no se llegue a la cuota si el celular se queda sin espacio libre`() {
        val cfg = config.copy(minDeviceFreeBytes = 500 * mb)
        // 300 MB de clips (muy por debajo de la cuota) pero solo 450 MB libres en el celular.
        val segments = (1L..3L).map { seg(it) }
        val plan = LoopStoragePolicy.plan(segments, cfg, deviceFreeBytes = 450 * mb, nextSegmentBytes = 100 * mb)
        // Necesita libre >= 500 + 100 → liberar 150 MB → 2 segmentos.
        assertEquals(listOf(1L, 2L), plan.toDelete.map { it.id })
        assertFalse(plan.insufficientSpace)
    }

    @Test
    fun `desempata por id cuando dos segmentos empiezan a la misma hora`() {
        val a = StoredSegment(id = 7, startedAtMillis = 0, sizeBytes = 600 * mb, locked = false)
        val b = StoredSegment(id = 3, startedAtMillis = 0, sizeBytes = 600 * mb, locked = false)
        val plan = LoopStoragePolicy.plan(listOf(a, b), config, plenty)
        assertEquals(listOf(3L), plan.toDelete.map { it.id })
    }

    @Test
    fun `estima el tamano de un segmento`() {
        // 16 Mbps × 60 s = 120 MB (decimales)
        assertEquals(120_000_000L, LoopStoragePolicy.estimateSegmentBytes(16_000_000, 60))
    }

    @Test
    fun `rechaza configuraciones invalidas`() {
        assertThrows<IllegalArgumentException> { StorageConfig(quotaBytes = 0) }
        assertThrows<IllegalArgumentException> { StorageConfig(lockedShareMax = 1.5) }
    }
}

class BitrateEstimateTest {
    @Test
    fun `usa el bitrate del usuario si lo fijo`() {
        org.junit.jupiter.api.Assertions.assertEquals(
            12_000_000L,
            BitrateEstimate.bitsPerSecond(dev.localdashcam.core.model.Resolution.UHD, 12, audio = false),
        )
    }

    @Test
    fun `automatico depende de la resolucion e incluye audio`() {
        val fhd = BitrateEstimate.bitsPerSecond(dev.localdashcam.core.model.Resolution.FHD, 0, audio = true)
        val uhd = BitrateEstimate.bitsPerSecond(dev.localdashcam.core.model.Resolution.UHD, 0, audio = true)
        assertTrue(uhd > fhd)
        org.junit.jupiter.api.Assertions.assertEquals(20_256_000L, fhd)
    }
}
