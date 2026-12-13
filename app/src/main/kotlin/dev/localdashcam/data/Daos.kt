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
}

@Dao
interface EventDao {
    @Insert suspend fun insert(event: EventEntity): Long
    @Query("SELECT * FROM events ORDER BY timestamp DESC") fun observeAll(): Flow<List<EventEntity>>
    @Query("SELECT * FROM events WHERE segmentId = :segmentId ORDER BY timestamp")
    suspend fun forSegment(segmentId: Long): List<EventEntity>
}

@Dao
interface ThermalLogDao {
    @Insert suspend fun insert(entry: ThermalLogEntity)
    @Query("SELECT * FROM thermal_log WHERE timestamp >= :since ORDER BY timestamp")
    suspend fun since(since: Long): List<ThermalLogEntity>
    @Query("DELETE FROM thermal_log WHERE timestamp < :before") suspend fun deleteBefore(before: Long)
}
