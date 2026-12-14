package dev.localdashcam.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SegmentStatus { RECORDING, COMPLETE, CORRUPT }

/** Por qué está bloqueado un clip. null = no bloqueado. */
enum class LockReason { MANUAL, IMPACT, HARD_BRAKE, COLLISION_WARNING }

@Entity(tableName = "segments", indices = [Index("startedAt"), Index("locked")])
data class SegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filePath: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val sizeBytes: Long = 0,
    val status: SegmentStatus = SegmentStatus.RECORDING,
    val locked: Boolean = false,
    val lockReason: LockReason? = null,
    val resolution: String,
    val fps: Int,
    val codec: String,
    val hasAudio: Boolean,
) {
    val durationMs: Long? get() = endedAt?.let { it - startedAt }
}

/** Un punto de GPS por segundo, asociado al segmento que se grababa en ese momento. */
@Entity(
    tableName = "location_points",
    foreignKeys = [ForeignKey(
        entity = SegmentEntity::class, parentColumns = ["id"], childColumns = ["segmentId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("segmentId"), Index("timestamp")],
)
data class LocationPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val segmentId: Long,
    val timestamp: Long,
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Float?,
    val accuracyM: Float?,
    val bearingDeg: Float?,
)

/**
 * Evento registrado (golpe, frenada, aviso térmico; en la Fase 2 detecciones de IA).
 * Sobrevive al borrado del clip: segmentId pasa a null.
 */
@Entity(
    tableName = "events",
    foreignKeys = [ForeignKey(
        entity = SegmentEntity::class, parentColumns = ["id"], childColumns = ["segmentId"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index("segmentId"), Index("timestamp"), Index("type")],
)
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val timestamp: Long,
    val segmentId: Long?,
    val latitude: Double?,
    val longitude: Double?,
    val speedKmh: Float?,
    /** Magnitud principal del evento (g del golpe, estado térmico…). */
    val value: Double?,
    val details: String? = null,
)

/** Registro periódico de temperatura para ajustar la política térmica después. */
@Entity(tableName = "thermal_log", indices = [Index("timestamp")])
data class ThermalLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val batteryTempC: Float?,
    /** PowerManager.THERMAL_STATUS_* */
    val thermalStatus: Int,
    /** PowerManager.getThermalHeadroom(10 s); NaN o null si no está disponible. */
    val headroom: Float?,
    val batteryPercent: Int?,
    val charging: Boolean?,
    val profile: String?,
    val recording: Boolean,
)

/**
 * Fase 3: un viaje = un periodo de grabación continuo (pausas cortas lo continúan).
 * No depende de los clips: sobrevive cuando el bucle los borra.
 */
@Entity(tableName = "trips", indices = [Index("startedAt")])
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    /** Se actualiza mientras se graba: siempre es la última hora conocida del viaje. */
    val endedAt: Long,
    val distanceM: Double = 0.0,
    val maxSpeedKmh: Float = 0f,
    val movingMs: Long = 0,
) {
    val averageKmh: Double get() = if (movingMs <= 0) 0.0 else distanceM / (movingMs / 1000.0) * 3.6
}

/** Ruta resumida del viaje: un punto cada ~5 s o 50 m. */
@Entity(
    tableName = "trip_points",
    foreignKeys = [ForeignKey(
        entity = TripEntity::class, parentColumns = ["id"], childColumns = ["tripId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("tripId"), Index("timestamp")],
)
data class TripPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val timestamp: Long,
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Float?,
)

/** Fase 3: patente leída en los clips alrededor de un evento. */
@Entity(
    tableName = "plate_reads",
    foreignKeys = [ForeignKey(
        entity = EventEntity::class, parentColumns = ["id"], childColumns = ["eventId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("eventId")],
)
data class PlateReadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventId: Long,
    val text: String,
    /** 0..1, combinada entre los cuadros que coincidieron. */
    val confidence: Float,
    /** Cuántos cuadros leyeron este mismo texto. */
    val votes: Int,
    /** Hora (reloj de pared) del mejor cuadro. */
    val timestamp: Long,
    /** Recorte JPG de la placa en la carpeta privada de la app. */
    val cropPath: String?,
)
