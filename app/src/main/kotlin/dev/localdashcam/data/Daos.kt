package dev.localdashcam.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SegmentDao {
    @Insert suspend fun insert(segment: SegmentEntity): Long
    @Update suspend fun update(segment: SegmentEntity)

    @Query("SELECT * FROM segments WHERE id = :id") suspend fun get(id: Long): SegmentEntity?
    @Query("SELECT * FROM segments") suspend fun all(): List<SegmentEntity>
    @Query("SELECT * FROM segments WHERE status = 'RECORDING'") suspend fun recording(): List<SegmentEntity>

    @Query("SELECT * FROM segments WHERE status != 'RECORDING' ORDER BY startedAt DESC")
    fun observeFinished(): Flow<List<SegmentEntity>>

    @Query("SELECT * FROM segments WHERE id = :id") fun observe(id: Long): Flow<SegmentEntity?>
    /** Clips que cubren al menos parte del intervalo (para informes y lectura de patentes). */
    @Query("SELECT * FROM segments WHERE startedAt <= :to AND (endedAt IS NULL OR endedAt >= :from) ORDER BY startedAt")
    suspend fun overlapping(from: Long, to: Long): List<SegmentEntity>

    @Query("UPDATE segments SET locked = 1, lockReason = :reason WHERE id IN (:ids) AND locked = 0")
    suspend fun lock(ids: List<Long>, reason: LockReason)

    @Query("UPDATE segments SET locked = 0, lockReason = NULL WHERE id = :id")
    suspend fun unlock(id: Long)

    @Query("DELETE FROM segments WHERE id IN (:ids)") suspend fun delete(ids: List<Long>)

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM segments") fun observeTotalBytes(): Flow<Long>
    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM segments WHERE locked = 1") fun observeLockedBytes(): Flow<Long>
}

@Dao
interface LocationDao {
    @Insert suspend fun insert(point: LocationPointEntity)
    @Query("SELECT * FROM location_points WHERE segmentId = :segmentId ORDER BY timestamp")
    suspend fun forSegment(segmentId: Long): List<LocationPointEntity>
    @Query("SELECT * FROM location_points WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp")
    suspend fun between(from: Long, to: Long): List<LocationPointEntity>
}

@Dao
interface EventDao {
    @Insert suspend fun insert(event: EventEntity): Long
    @Query("SELECT * FROM events ORDER BY timestamp DESC") fun observeAll(): Flow<List<EventEntity>>
    @Query("SELECT * FROM events WHERE segmentId = :segmentId ORDER BY timestamp")
    suspend fun forSegment(segmentId: Long): List<EventEntity>
    @Query("SELECT * FROM events WHERE segmentId = :segmentId ORDER BY timestamp")
    fun observeForSegment(segmentId: Long): Flow<List<EventEntity>>
    @Query("SELECT * FROM events WHERE id = :id") suspend fun get(id: Long): EventEntity?
    @Query("SELECT * FROM events WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp")
    suspend fun between(from: Long, to: Long): List<EventEntity>
    /** Eventos de conducción (sin los térmicos) en un rango de tiempo: los de un viaje. */
    @Query("SELECT * FROM events WHERE timestamp BETWEEN :from AND :to AND type NOT LIKE 'THERMAL%' AND type NOT IN ('PLATE_SCAN', 'CLIP_SCAN') ORDER BY timestamp")
    fun observeBetween(from: Long, to: Long): Flow<List<EventEntity>>

    /** Qué tipos de evento tiene cada clip (para los íconos de la galería). */
    @Query("SELECT DISTINCT segmentId, type FROM events WHERE segmentId IS NOT NULL AND type NOT LIKE 'THERMAL%'")
    fun observeSegmentTypes(): Flow<List<SegmentEventType>>
}

data class SegmentEventType(val segmentId: Long, val type: String)

/** Un viaje con su cantidad de eventos, para la lista. */
data class TripSummary(
    @androidx.room.Embedded val trip: TripEntity,
    val eventCount: Int,
)

@Dao
interface TripDao {
    @Insert suspend fun insert(trip: TripEntity): Long
    @Update suspend fun update(trip: TripEntity)
    @Query("SELECT * FROM trips WHERE id = :id") suspend fun get(id: Long): TripEntity?
    @Query("SELECT * FROM trips WHERE id = :id") fun observe(id: Long): Flow<TripEntity?>
    @Query("SELECT * FROM trips ORDER BY startedAt DESC LIMIT 1") suspend fun latest(): TripEntity?
    @Query(
        """SELECT trips.*, (SELECT COUNT(*) FROM events e WHERE e.timestamp BETWEEN trips.startedAt AND trips.endedAt
           AND e.type NOT LIKE 'THERMAL%' AND e.type NOT IN ('GREEN_LIGHT', 'LEAD_DEPARTED', 'PLATE_SCAN', 'CLIP_SCAN')) AS eventCount FROM trips ORDER BY startedAt DESC""",
    )
    fun observeSummaries(): Flow<List<TripSummary>>
    @Insert suspend fun insertPoint(point: TripPointEntity)
    @Query("SELECT * FROM trip_points WHERE tripId = :tripId ORDER BY timestamp")
    suspend fun points(tripId: Long): List<TripPointEntity>
    @Query("SELECT * FROM trip_points WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp")
    suspend fun pointsBetween(from: Long, to: Long): List<TripPointEntity>
    @Query("DELETE FROM trips WHERE id = :id") suspend fun delete(id: Long)
    /** Viajes sin movimiento (se abrió la app y no se manejó): no aportan nada a la lista. */
    @Query("DELETE FROM trips WHERE distanceM < 50 AND endedAt < :before") suspend fun deleteEmpty(before: Long)
}

@Dao
interface PlateDao {
    @Insert suspend fun insert(read: PlateReadEntity): Long
    @Query("SELECT * FROM plate_reads WHERE eventId = :eventId ORDER BY votes DESC, confidence DESC")
    suspend fun forEvent(eventId: Long): List<PlateReadEntity>
    @Query("SELECT * FROM plate_reads WHERE eventId IN (:eventIds) ORDER BY votes DESC, confidence DESC")
    fun observeForEvents(eventIds: List<Long>): Flow<List<PlateReadEntity>>
    @Query("DELETE FROM plate_reads WHERE eventId = :eventId") suspend fun deleteForEvent(eventId: Long)
    /** Clips en los que se leyó al menos una patente. */
    @Query("SELECT DISTINCT e.segmentId FROM plate_reads p JOIN events e ON p.eventId = e.id WHERE e.segmentId IS NOT NULL")
    fun observeSegmentsWithPlates(): Flow<List<Long>>
}

@Dao
interface ThermalLogDao {
    @Insert suspend fun insert(entry: ThermalLogEntity)
    @Query("SELECT * FROM thermal_log WHERE timestamp >= :since ORDER BY timestamp")
    suspend fun since(since: Long): List<ThermalLogEntity>
    @Query("DELETE FROM thermal_log WHERE timestamp < :before") suspend fun deleteBefore(before: Long)
}
