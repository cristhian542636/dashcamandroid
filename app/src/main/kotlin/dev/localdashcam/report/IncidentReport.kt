package dev.localdashcam.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.media.MediaMetadataRetriever
import dev.localdashcam.core.map.RoadMap
import dev.localdashcam.core.metadata.TelemetryFormat
import dev.localdashcam.core.trips.RouteProjection
import dev.localdashcam.data.AppDatabase
import dev.localdashcam.data.EventEntity
import dev.localdashcam.data.PlateReadEntity
import dev.localdashcam.data.SegmentEntity
import dev.localdashcam.map.MapPainter
import dev.localdashcam.map.MapStyle
import dev.localdashcam.map.RoadMapStore
import dev.localdashcam.plates.PlateScanner
import dev.localdashcam.ui.common.Format
import dev.localdashcam.ui.common.Labels
import dev.localdashcam.ui.trips.TripFormat
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Todo lo que va en el informe, ya reunido. */
data class ReportData(
    val event: EventEntity,
    val clips: List<SegmentEntity>,
    val hashes: Map<Long, String>,
    /** (hora, km/h) desde 30 s antes hasta 30 s después. */
    val speeds: List<Pair<Long, Float>>,
    val route: List<Triple<Long, Double, Double>>,
    val plates: List<PlateReadEntity>,
    val nearbyEvents: List<EventEntity>,
    /** Hora → cuadro del video. */
    val frames: List<Pair<Long, Bitmap>>,
    /** Intervalo cubierto por el gráfico de velocidad. */
    val from: Long,
    val to: Long,
    /** Informe de un clip completo (lectura de patentes de todo el video), no de un instante. */
    val wholeClip: Boolean = false,
    /** Mapa de calles para el fondo del recorrido (null: se dibuja sin calles). */
    val roadMap: RoadMap? = null,
)

/**
 * Informe de incidente en PDF, pensado para el seguro o una denuncia. Se arma en el celular
 * con lo que ya está guardado; nada se envía a ningún lado salvo que tú lo compartas.
 */
class IncidentReport(private val context: Context, private val db: AppDatabase) {

    fun outputDir(): File = File(context.cacheDir, "exports").apply { mkdirs() }

    /** Reúne los datos (lento: lee video y calcula huellas). Llamar fuera del hilo principal. */
    suspend fun collect(eventId: Long, onProgress: (String) -> Unit = {}): ReportData {
        val event = db.events().get(eventId) ?: error("El evento ya no existe")
        if (event.type == PlateScanner.TYPE_CLIP_SCAN) return collectClip(event, onProgress)
        val t = event.timestamp
        val clips = db.segments().overlapping(t - WINDOW_MS, t + WINDOW_MS).filter { File(it.filePath).exists() }

        onProgress("Leyendo velocidades…")
        val speeds = db.locations().between(t - WINDOW_MS, t + WINDOW_MS)
            .mapNotNull { p -> p.speedKmh?.let { p.timestamp to it } }
            .ifEmpty {
                db.trips().pointsBetween(t - WINDOW_MS, t + WINDOW_MS).mapNotNull { p -> p.speedKmh?.let { p.timestamp to it } }
            }
        val route = db.trips().pointsBetween(t - ROUTE_MS, t + ROUTE_MS).map { Triple(it.timestamp, it.latitude, it.longitude) }

        onProgress("Extrayendo imágenes del video…")
        val frames = listOf(t - 2_000, t, t + 2_000).mapNotNull { at -> frameAt(clips, at)?.let { at to it } }

        onProgress("Calculando huellas SHA-256 de los clips…")
        val hashes = clips.associate { it.id to sha256(File(it.filePath)) }

        return ReportData(
            roadMap = RoadMapStore.get(context),
            event = event,
            clips = clips,
            hashes = hashes,
            speeds = speeds,
            route = route,
            plates = db.plates().forEvent(eventId),
            nearbyEvents = db.events().between(t - WINDOW_MS, t + WINDOW_MS)
                .filter { it.id != eventId && !it.type.startsWith("THERMAL") && it.type !in SCAN_TYPES },
            frames = frames,
            from = t - WINDOW_MS,
            to = t + WINDOW_MS,
        )
    }

    /** Informe de todo un clip: velocidad y recorrido completos, inicio/mitad/final y sus patentes. */
    private suspend fun collectClip(event: EventEntity, onProgress: (String) -> Unit): ReportData {
        val clip = event.segmentId?.let { db.segments().get(it) } ?: error("El clip ya no existe")
        val from = clip.startedAt
        val to = clip.endedAt ?: error("El clip todavía se está grabando")
        val clips = listOf(clip).filter { File(it.filePath).exists() }

        onProgress("Leyendo velocidades…")
        val points = db.locations().forSegment(clip.id)
        val speeds = points.mapNotNull { p -> p.speedKmh?.let { p.timestamp to it } }
        val route = points.map { Triple(it.timestamp, it.latitude, it.longitude) }
            .ifEmpty { db.trips().pointsBetween(from, to).map { Triple(it.timestamp, it.latitude, it.longitude) } }

        onProgress("Extrayendo imágenes del video…")
        val frames = listOf(from + 1_000, (from + to) / 2, to - 1_000).mapNotNull { at -> frameAt(clips, at)?.let { at to it } }

        onProgress("Calculando la huella SHA-256 del clip…")
        val hashes = clips.associate { it.id to sha256(File(it.filePath)) }

        return ReportData(
            roadMap = RoadMapStore.get(context),
            event = event,
            clips = clips,
            hashes = hashes,
            speeds = speeds,
            route = route,
            plates = db.plates().forEvent(event.id).sortedBy { it.timestamp },
            nearbyEvents = db.events().between(from, to)
                .filter { it.id != event.id && !it.type.startsWith("THERMAL") && it.type !in SCAN_TYPES },
            frames = frames,
            from = from,
            to = to,
            wholeClip = true,
        )
    }

    private fun frameAt(clips: List<SegmentEntity>, at: Long): Bitmap? {
        val clip = clips.firstOrNull { at >= it.startedAt && at <= (it.endedAt ?: Long.MAX_VALUE) } ?: return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(clip.filePath)
            val us = (at - clip.startedAt) * 1000
            retriever.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, 960, 540)
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Dibuja el PDF y lo guarda en la caché de la app (desde ahí se comparte). */
    fun write(data: ReportData): File {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
        draw(page.canvas, data)
        doc.finishPage(page)
        var pageNo = 2
        if (data.wholeClip && data.plates.isNotEmpty()) {
            for ((i, chunk) in data.plates.chunked(PLATES_PER_PAGE).withIndex()) {
                val pp = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo++).create())
                drawPlateTable(pp.canvas, chunk, first = i == 0)
                doc.finishPage(pp)
            }
        }
        if (data.clips.isNotEmpty()) {
            val page2 = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            drawClips(page2.canvas, data)
            doc.finishPage(page2)
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(data.event.timestamp))
        val file = File(outputDir(), "${if (data.wholeClip) "Informe_clip" else "Informe"}_${stamp}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    // ------------------------------------------------------------------ dibujo

    private val title = text(18f, bold = true)
    private val h2 = text(12f, bold = true)
    private val body = text(9.5f)
    private val small = text(7.5f, color = GRAY)
    private val mono = text(7f, mono = true)

    private fun draw(c: Canvas, d: ReportData) {
        val e = d.event
        var y = MARGIN + 18f
        c.drawText(if (d.wholeClip) "Informe del clip" else "Informe de incidente", MARGIN, y, title)
        y += 14f
        c.drawText(
            "Dashcam Local · generado el ${Format.dateTime(System.currentTimeMillis())} en el celular",
            MARGIN, y, small,
        )
        y += 22f

        c.drawText(if (d.wholeClip) "Clip" else "Evento", MARGIN, y, h2)
        y += 14f
        val rows = if (d.wholeClip) clipRows(d) else buildList {
            add("Tipo" to Labels.eventType(e.type))
            add("Fecha y hora" to longDate(e.timestamp))
            add("Velocidad" to TelemetryFormat.speed(e.speedKmh))
            Labels.eventValue(e.type, e.value).removePrefix(" · ").takeIf { it.isNotEmpty() }?.let { add("Medición" to it) }
            e.details?.let { add("Detalle" to it) }
            if (e.latitude != null && e.longitude != null) {
                add("Ubicación" to (TelemetryFormat.coordinates(e.latitude, e.longitude) ?: ""))
                add("Mapa" to TripFormat.mapsLink(e.latitude, e.longitude))
            } else {
                add("Ubicación" to "sin GPS en ese momento")
            }
            if (d.nearbyEvents.isNotEmpty()) {
                add("Otros eventos ±30 s" to d.nearbyEvents.joinToString { "${Format.time(it.timestamp)} ${Labels.eventType(it.type)}" })
            }
        }
        for ((k, v) in rows) {
            c.drawText(k, MARGIN, y, small)
            c.drawText(v, MARGIN + 110f, y, body)
            y += 13f
        }
        y += 8f

        // Tres cuadros del video.
        c.drawText(
            if (d.wholeClip) "Imágenes del video (inicio, mitad y final)" else "Imágenes del video (2 s antes, momento del evento, 2 s después)",
            MARGIN, y, h2,
        )
        y += 8f
        val gap = 6f
        val fw = (CONTENT_W - 2 * gap) / 3
        val fh = fw * 9f / 16f
        if (d.frames.isEmpty()) {
            y += 12f
            c.drawText("El clip ya no está en el celular (no estaba protegido).", MARGIN, y, body)
            y += 8f
        } else {
            for ((i, f) in d.frames.withIndex()) {
                val r = RectF(MARGIN + i * (fw + gap), y, MARGIN + i * (fw + gap) + fw, y + fh)
                c.drawBitmap(f.second, null, r, Paint(Paint.FILTER_BITMAP_FLAG))
                c.drawText(Format.time(f.first), r.left, r.bottom + 10f, small)
            }
            y += fh + 14f
        }
        y += 10f

        // Velocidad ±30 s.
        c.drawText(if (d.wholeClip) "Velocidad durante el clip" else "Velocidad (30 s antes y después)", MARGIN, y, h2)
        y += 6f
        val chart = RectF(MARGIN + 28f, y, PAGE_W - MARGIN, y + 110f)
        drawSpeedChart(c, chart, d.speeds, d.from, d.to, marker = if (d.wholeClip) null else e.timestamp)
        y = chart.bottom + 26f

        // Recorrido ±2 min y patentes, lado a lado.
        val half = (CONTENT_W - 12f) / 2
        c.drawText(if (d.wholeClip) "Recorrido del clip" else "Recorrido (2 min antes y después)", MARGIN, y, h2)
        c.drawText("Patentes leídas en el video", MARGIN + half + 12f, y, h2)
        y += 6f
        val routeBox = RectF(MARGIN, y, MARGIN + half, minOf(y + 150f, PAGE_H - MARGIN - 20f))
        drawRoute(c, routeBox, d.route, if (d.wholeClip) null else e, d.roadMap)
        var py = y + 14f
        val px = MARGIN + half + 12f
        if (d.plates.isEmpty()) {
            c.drawText("Ninguna (o todavía se están procesando).", px, py, body)
        } else if (d.wholeClip) {
            c.drawText("${d.plates.size} patente(s): ver la lista con fotos en la página 2.", px, py, body)
            py += 16f
            for (p in d.plates.take(6)) {
                c.drawText(p.text, px, py, text(12f, bold = true, mono = true))
                c.drawText(Format.time(p.timestamp), px + 90f, py, small)
                py += 16f
            }
        } else {
            for (p in d.plates.take(8)) {
                c.drawText(p.text, px, py, text(12f, bold = true, mono = true))
                c.drawText(
                    "${(p.confidence * 100).toInt()}% · ${p.votes} cuadros · ${Format.time(p.timestamp)}",
                    px + 90f, py, small,
                )
                py += 16f
            }
            c.drawText("La lectura automática puede equivocarse: verifícala en el video.", px, py + 4f, small)
        }

        c.drawText(
            "Las huellas SHA-256 de los clips (página 2) permiten comprobar que el video no se modificó.",
            MARGIN, PAGE_H - MARGIN, small,
        )
    }

    private fun clipRows(d: ReportData): List<Pair<String, String>> = buildList {
        add("Fecha y hora" to "${longDate(d.from)} – ${Format.time(d.to)}")
        add("Duración" to Format.duration(d.to - d.from))
        d.speeds.maxOfOrNull { it.second }?.let { add("Velocidad máxima" to TelemetryFormat.speed(it)) }
        val start = d.route.firstOrNull()
        val end = d.route.lastOrNull()
        if (start != null && end != null) {
            add("Inicio" to (TelemetryFormat.coordinates(start.second, start.third) ?: ""))
            add("Mapa (inicio)" to TripFormat.mapsLink(start.second, start.third))
            add("Final" to (TelemetryFormat.coordinates(end.second, end.third) ?: ""))
            add("Mapa (final)" to TripFormat.mapsLink(end.second, end.third))
        } else {
            add("Ubicación" to "sin GPS en este clip")
        }
        add("Patentes leídas" to "${d.plates.size}")
        if (d.nearbyEvents.isNotEmpty()) {
            add("Eventos en el clip" to d.nearbyEvents.joinToString { "${Format.time(it.timestamp)} ${Labels.eventType(it.type)}" })
        }
    }

    /** Lista de patentes del clip con su recorte, hora y cuántos cuadros coincidieron. */
    private fun drawPlateTable(c: Canvas, plates: List<PlateReadEntity>, first: Boolean) {
        var y = MARGIN + 18f
        c.drawText(if (first) "Patentes leídas en el clip" else "Patentes leídas (continuación)", MARGIN, y, h2)
        y += 8f
        val rowH = 44f
        val plateFont = text(14f, bold = true, mono = true)
        for (p in plates) {
            val crop = p.cropPath?.let { BitmapFactory.decodeFile(it) }
            if (crop != null) {
                val h = rowH - 8f
                val w = (h * crop.width / crop.height).coerceAtMost(150f)
                c.drawBitmap(crop, null, RectF(MARGIN, y + 4f, MARGIN + w, y + 4f + h), Paint(Paint.FILTER_BITMAP_FLAG))
                crop.recycle()
            }
            c.drawText(p.text, MARGIN + 160f, y + 22f, plateFont)
            c.drawText(
                "${Format.time(p.timestamp)} · ${p.votes} cuadros · ${(p.confidence * 100).toInt()}%",
                MARGIN + 160f, y + 35f, small,
            )
            y += rowH
            c.drawLine(MARGIN, y, PAGE_W - MARGIN, y, Paint().apply { color = LIGHT_GRAY; strokeWidth = 0.5f })
        }
        c.drawText(
            "La lectura automática puede equivocarse: verifica cada patente en el video a esa hora.",
            MARGIN, PAGE_H - MARGIN, small,
        )
    }

    private fun drawClips(c: Canvas, d: ReportData) {
        var y = MARGIN + 18f
        c.drawText("Clips de video", MARGIN, y, h2)
        y += 16f
        for (clip in d.clips) {
            val f = File(clip.filePath)
            c.drawText(f.name, MARGIN, y, body)
            y += 12f
            c.drawText(
                "${Format.time(clip.startedAt)} – ${clip.endedAt?.let { Format.time(it) } ?: "?"} · " +
                    "${clip.resolution}${clip.fps} · ${clip.codec} · ${Format.bytes(clip.sizeBytes)}" +
                    if (clip.locked) " · protegido" else " · NO protegido: se borrará con el tiempo",
                MARGIN, y, small,
            )
            y += 11f
            c.drawText("SHA-256: ${d.hashes[clip.id] ?: "—"}", MARGIN, y, mono)
            y += 18f
        }
        y += 6f
        for (line in listOf(
            "Para verificar un clip en una computadora:",
            "  Windows:  certutil -hashfile ARCHIVO.mp4 SHA256",
            "  macOS / Linux:  shasum -a 256 ARCHIVO.mp4",
            "El resultado debe coincidir exactamente con la huella de arriba.",
        )) {
            c.drawText(line, MARGIN, y, if (line.startsWith("  ")) mono else body)
            y += 12f
        }
    }

    private fun drawSpeedChart(c: Canvas, r: RectF, speeds: List<Pair<Long, Float>>, from: Long, to: Long, marker: Long?) {
        val grid = Paint().apply { color = LIGHT_GRAY; strokeWidth = 0.5f }
        val maxV = maxOf(20f, (speeds.maxOfOrNull { it.second } ?: 0f) * 1.15f)
        val step = if (maxV > 80) 40 else 20
        var v = 0
        while (v <= maxV) {
            val y = r.bottom - v / maxV * r.height()
            c.drawLine(r.left, y, r.right, y, grid)
            c.drawText("$v", r.left - 22f, y + 3f, small)
            v += step
        }
        val span = (to - from).coerceAtLeast(1)
        fun x(t: Long) = r.left + ((t - from).toFloat() / span) * r.width()
        if (marker != null) {
            for (s in listOf(-30, -15, 0, 15, 30)) {
                val xx = x(marker + s * 1000L)
                c.drawText(if (s == 0) "evento" else "${if (s > 0) "+" else ""}$s s", xx - 10f, r.bottom + 11f, small)
            }
            // Momento del evento.
            c.drawLine(x(marker), r.top, x(marker), r.bottom, Paint().apply { color = EVENT_RED; strokeWidth = 1f })
        } else {
            for (k in 0..4) {
                val t = from + span * k / 4
                c.drawText(Format.time(t), x(t) - 16f, r.bottom + 11f, small)
            }
        }
        c.drawText("km/h", r.left - 26f, r.top - 3f, small)
        if (speeds.size < 2) {
            c.drawText("Sin datos de velocidad (sin GPS).", r.left + 8f, r.centerY(), body)
            return
        }
        val path = Path()
        speeds.forEachIndexed { i, (t, s) ->
            val px = x(t)
            val py = r.bottom - s / maxV * r.height()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SERIES; style = Paint.Style.STROKE; strokeWidth = 1.5f
            strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
        })
    }

    /**
     * Recorrido sobre el mapa de calles (sin Internet). Los tramos sin GPS por más de 1 minuto
     * se unen con una línea gris punteada.
     */
    internal fun drawRoute(c: Canvas, r: RectF, route: List<Triple<Long, Double, Double>>, e: EventEntity?, roadMap: RoadMap?) {
        val lats = route.map { it.second } + listOfNotNull(e?.latitude)
        val lons = route.map { it.third } + listOfNotNull(e?.longitude)
        if (lats.isEmpty()) {
            c.drawRect(r, Paint().apply { color = LIGHT_GRAY; style = Paint.Style.STROKE; strokeWidth = 0.5f })
            c.drawText("Sin GPS.", r.left + 8f, r.top + 16f, body)
            return
        }
        val proj = RouteProjection(lats, lons, r.width(), r.height(), padding = 14f)
        c.save()
        c.clipRect(r)
        c.translate(r.left, r.top)
        if (roadMap != null) {
            val style = MapStyle.light()
            MapPainter.draw(c, MapPainter.scene(roadMap, proj, 0f, 0f, r.width(), r.height(), 1f, style), style)
        }
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3.5f; strokeCap = Paint.Cap.ROUND
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SERIES; style = Paint.Style.STROKE; strokeWidth = 2f; strokeCap = Paint.Cap.ROUND
        }
        val gap = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GRAY; style = Paint.Style.STROKE; strokeWidth = 1.2f
            pathEffect = DashPathEffect(floatArrayOf(3f, 2.5f), 0f)
        }
        for (pass in 0..1) {
            for (i in 1 until route.size) {
                val a = route[i - 1]
                val b = route[i]
                val isGap = b.first - a.first > GAP_MS
                val paint = when {
                    pass == 0 && isGap -> continue
                    pass == 0 -> halo
                    isGap -> gap
                    else -> line
                }
                c.drawLine(proj.x(a.third), proj.y(a.second), proj.x(b.third), proj.y(b.second), paint)
            }
        }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        val legend: String
        if (e?.latitude != null && e.longitude != null) {
            val cx = proj.x(e.longitude)
            val cy = proj.y(e.latitude)
            c.drawCircle(cx, cy, 5f, dot.apply { color = Color.WHITE })
            c.drawCircle(cx, cy, 3.5f, dot.apply { color = EVENT_RED })
            legend = "Norte arriba · punto rojo = evento"
        } else {
            // Clip completo: verde = inicio, rojo = final.
            val a = route.first()
            val b = route.last()
            c.drawCircle(proj.x(a.third), proj.y(a.second), 3.5f, dot.apply { color = START_GREEN })
            c.drawCircle(proj.x(b.third), proj.y(b.second), 3.5f, dot.apply { color = EVENT_RED })
            legend = "Norte arriba · verde = inicio, rojo = final"
        }
        val tag = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 255, 255, 255) }
        val legendText = legend + if (route.zipWithNext().any { (a, b) -> b.first - a.first > GAP_MS }) " · punteado = sin GPS" else ""
        c.drawRect(0f, r.height() - 12f, small.measureText(legendText) + 8f, r.height(), tag)
        c.drawText(legendText, 4f, r.height() - 3.5f, small)
        roadMap?.let {
            val source = it.source.substringBefore(" 20")
            val tiny = text(5.5f, color = GRAY)
            val w = tiny.measureText(source)
            c.drawRect(r.width() - w - 6f, 0f, r.width(), 9f, tag)
            c.drawText(source, r.width() - w - 3f, 6.5f, tiny)
        }
        c.restore()
        c.drawRect(r, Paint().apply { color = LIGHT_GRAY; style = Paint.Style.STROKE; strokeWidth = 0.5f })
    }

    private fun text(size: Float, bold: Boolean = false, mono: Boolean = false, color: Int = Color.BLACK) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(if (mono) Typeface.MONOSPACE else Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun longDate(ms: Long): String =
        SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy, HH:mm:ss", Locale("es")).format(Date(ms))

    companion object {
        private const val PAGE_W = 595 // A4 en puntos
        private const val PAGE_H = 842
        private const val MARGIN = 40f
        private const val CONTENT_W = PAGE_W - 2 * MARGIN
        private const val WINDOW_MS = 30_000L
        private const val ROUTE_MS = 120_000L
        /** Más de esto sin puntos GPS se dibuja como hueco (punteado). */
        private const val GAP_MS = 60_000L
        private const val PLATES_PER_PAGE = 16
        private val SCAN_TYPES = setOf("PLATE_SCAN", PlateScanner.TYPE_CLIP_SCAN)
        private val START_GREEN = Color.rgb(56, 142, 60)
        private val GRAY = Color.rgb(110, 110, 110)
        private val LIGHT_GRAY = Color.rgb(200, 200, 200)
        private val SERIES = Color.rgb(25, 118, 210)
        private val EVENT_RED = Color.rgb(211, 47, 47)

        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered(1 shl 20).use { input ->
                val buf = ByteArray(1 shl 20)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
