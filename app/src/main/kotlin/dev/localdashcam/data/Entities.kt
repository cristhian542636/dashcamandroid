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
