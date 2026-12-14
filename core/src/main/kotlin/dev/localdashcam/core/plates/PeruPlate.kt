package dev.localdashcam.core.plates

/**
 * Formatos de placa de Perú y corrección de confusiones típicas del OCR (O↔0, I↔1, …).
 *
 * - Autos (desde 2010): 3 caracteres + 3 dígitos. El 1.º y el 3.º son letras; el 2.º letra
 *   o dígito → "ABC-123", "A1B-234".
 * - Motos: 4 dígitos + dígito/letra + letra → "1234-5A", "1234-AB".
 *
 * El OCR devuelve el texto sin guion; aquí se valida, se corrige y se le pone el guion.
 */
object PeruPlate {

    private enum class Slot { LETTER, DIGIT, ANY }

    private val CAR = listOf(Slot.LETTER, Slot.ANY, Slot.LETTER, Slot.DIGIT, Slot.DIGIT, Slot.DIGIT)
    private val MOTO = listOf(Slot.DIGIT, Slot.DIGIT, Slot.DIGIT, Slot.DIGIT, Slot.ANY, Slot.LETTER)

    private val TO_DIGIT = mapOf('O' to '0', 'Q' to '0', 'D' to '0', 'I' to '1', 'L' to '1', 'Z' to '2', 'S' to '5', 'B' to '8', 'G' to '6', 'T' to '7')
    private val TO_LETTER = mapOf('0' to 'O', '1' to 'I', '2' to 'Z', '5' to 'S', '8' to 'B', '6' to 'G', '7' to 'T', '4' to 'A')

    /**
     * Devuelve la placa con guion si el texto (ya sin relleno) encaja en un formato peruano,
     * corrigiendo como mucho [maxFixes] caracteres; si no, null.
     */
    fun normalize(raw: String, maxFixes: Int = 1): String? {
        val text = raw.uppercase().filter { it.isLetterOrDigit() }
        if (text.length != 6) return null
        val car = fit(text, CAR, maxFixes)
        // Moto: la letra final tiene que leerse como letra (si no, 6 dígitos serían "moto").
        val moto = if (text.last().isLetter()) fit(text, MOTO, maxFixes) else null
        // Si encaja en los dos, gana el que necesitó menos correcciones (a igualdad, auto).
        val best = listOfNotNull(car?.let { it to 0 }, moto?.let { it to 1 })
            .minByOrNull { (fixed, kind) -> fixed.second * 2 + kind } ?: return null
        val (fixed, kind) = best
        val s = fixed.first
        return if (kind == 0) "${s.substring(0, 3)}-${s.substring(3)}" else "${s.substring(0, 4)}-${s.substring(4)}"
    }

    private fun fit(text: String, slots: List<Slot>, maxFixes: Int): Pair<String, Int>? {
        val out = StringBuilder(text.length)
        var fixes = 0
        for ((i, c) in text.withIndex()) {
            val ok = when (slots[i]) {
                Slot.LETTER -> c.isLetter()
                Slot.DIGIT -> c.isDigit()
                Slot.ANY -> true
            }
            if (ok) {
                out.append(c)
                continue
            }
            val fixed = when (slots[i]) {
                Slot.LETTER -> TO_LETTER[c]
                Slot.DIGIT -> TO_DIGIT[c]
                Slot.ANY -> c
            } ?: return null
            out.append(fixed)
            if (++fixes > maxFixes) return null
        }
        return out.toString() to fixes
    }
}

/** Una lectura de un cuadro. */
data class PlateObservation(
    val text: String,
    val confidence: Float,
    val timestampMs: Long,
    /** Lo que quiera guardar quien llama (p. ej. el recorte para la foto). */
    val tag: Any? = null,
)

data class PlateResult(
    val text: String,
    /** Confianza media de las lecturas que coincidieron. */
    val confidence: Float,
    val votes: Int,
    /** La lectura más segura, para guardar su recorte y su hora. */
    val best: PlateObservation,
)

/**
 * Junta las lecturas de muchos cuadros: una placa vista en varios cuadros es mucho más
 * confiable que una lectura suelta. Las lecturas que difieren en un solo carácter de
 * una placa con más votos se suman a ella (es el mismo auto mal leído en un cuadro).
 */
class PlateVoter(
    private val minConfidence: Float = 0.6f,
    private val minVotes: Int = 2,
    /** Una lectura suelta se acepta igual si es muy segura. */
    private val singleConfidence: Float = 0.95f,
) {
    private val observations = ArrayList<PlateObservation>()

    fun add(rawText: String, confidence: Float, timestampMs: Long, tag: Any? = null): Boolean {
        if (confidence < minConfidence) return false
        val text = PeruPlate.normalize(rawText) ?: return false
        observations += PlateObservation(text, confidence, timestampMs, tag)
        return true
    }

    fun results(max: Int = 6): List<PlateResult> {
        val groups = observations.groupBy { it.text }.values.sortedByDescending { it.size }.toMutableList()
        // Fusiona grupos casi iguales (distancia de Hamming 1) en el más votado.
        val merged = ArrayList<MutableList<PlateObservation>>()
        for (g in groups) {
            val target = merged.firstOrNull { hamming(it.first().text, g.first().text) <= 1 }
            if (target != null) target += g else merged += g.toMutableList()
        }
        return merged.mapNotNull { g ->
            val main = g.groupBy { it.text }.maxBy { it.value.size }.key
            val same = g.filter { it.text == main }
            val best = same.maxBy { it.confidence }
            val ok = g.size >= minVotes || best.confidence >= singleConfidence
            if (!ok) null else PlateResult(main, same.map { it.confidence }.average().toFloat(), g.size, best)
        }.sortedByDescending { it.votes }.take(max)
    }

    private fun hamming(a: String, b: String): Int =
        if (a.length != b.length) Int.MAX_VALUE else a.indices.count { a[it] != b[it] }
}
