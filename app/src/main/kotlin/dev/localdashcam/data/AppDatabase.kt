package dev.localdashcam.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SegmentEntity::class, LocationPointEntity::class, EventEntity::class, ThermalLogEntity::class,
        TripEntity::class, TripPointEntity::class, PlateReadEntity::class,
    ],
    version = 2,
    exportSchema = true,
    // v2 (Fase 3) solo agrega tablas: viajes, ruta resumida y patentes. Nada existente cambia.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun segments(): SegmentDao
    abstract fun locations(): LocationDao
    abstract fun events(): EventDao
    abstract fun thermalLog(): ThermalLogDao
    abstract fun trips(): TripDao
    abstract fun plates(): PlateDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "dashcam.db").build()
    }
}
