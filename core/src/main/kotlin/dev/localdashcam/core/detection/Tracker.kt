package dev.localdashcam.core.detection

/** Una observación de un objeto seguido. */
data class TrackSample(val timestampMs: Long, val box: Box)

class Track(val id: Int, first: Detection, timestampMs: Long) {
    var cls: DetectionClass = first.cls
        private set
    var score: Float = first.score
        private set
    var box: Box = first.box
        private set
    var hits: Int = 1
        private set
    var lastSeenMs: Long = timestampMs
        private set
    var missed: Int = 0
        internal set

    /** Historial reciente (para estimar cómo crece la caja). */
    val history = ArrayDeque<TrackSample>().apply { addLast(TrackSample(timestampMs, first.box)) }

    internal fun update(d: Detection, timestampMs: Long, historyMs: Long) {
        cls = d.cls
        score = d.score
        box = d.box
        hits++
        missed = 0
        lastSeenMs = timestampMs
        history.addLast(TrackSample(timestampMs, d.box))
        while (history.size > 2 && timestampMs - history.first().timestampMs > historyMs) history.removeFirst()
    }
}

/**
 * Seguimiento simple por superposición (IoU) entre cuadros consecutivos. Suficiente a 10–15
 * cuadros por segundo para objetos que se mueven poco entre cuadros, como el auto de adelante.
 */
class Tracker(
    private val minIou: Float = 0.3f,
    private val maxMissed: Int = 5,
    private val historyMs: Long = 1_500,
) {
    private val tracks = mutableListOf<Track>()
    private var nextId = 1

    val active: List<Track> get() = tracks

    fun update(detections: List<Detection>, timestampMs: Long): List<Track> {
        // Emparejamiento voraz: primero los pares con más superposición.
        val pairs = tracks.flatMap { t ->
            detections.indices.filter { detections[it].cls.family == t.cls.family }
                .map { i -> Triple(t, i, t.box.iou(detections[i].box)) }
        }.filter { it.third >= minIou }.sortedByDescending { it.third }

        val matchedTracks = HashSet<Int>()
        val matchedDetections = HashSet<Int>()
        for ((t, i, _) in pairs) {
            if (t.id in matchedTracks || i in matchedDetections) continue
            t.update(detections[i], timestampMs, historyMs)
            matchedTracks += t.id
            matchedDetections += i
        }
        for (t in tracks) if (t.id !in matchedTracks) t.missed++
        tracks.removeAll { it.missed > maxMissed }
        for (i in detections.indices) if (i !in matchedDetections) tracks += Track(nextId++, detections[i], timestampMs)
        return tracks
    }

    fun clear() = tracks.clear()
}
