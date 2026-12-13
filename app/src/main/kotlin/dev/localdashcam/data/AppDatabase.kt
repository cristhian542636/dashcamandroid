package dev.localdashcam.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SegmentEntity::class, LocationPointEntity::class, EventEntity::class, ThermalLogEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun segments(): SegmentDao
    abstract fun locations(): LocationDao
    abstract fun events(): EventDao
    abstract fun thermalLog(): ThermalLogDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "dashcam.db").build()
    }
}
