package com.destinationalert.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Local, offline-first store. Schema JSON is exported to `app/schemas/` and every future version
 * bump must ship a [androidx.room.migration.Migration] (no destructive fallback in release).
 */
@Database(
    entities = [
        DestinationEntity::class,
        JourneyEntity::class,
        AlertRuleEntity::class,
        AlertEventEntity::class,
        JourneyLocationEntity::class,
        AudioProfileEntity::class,
        AudioAssetEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun destinationDao(): DestinationDao
    abstract fun journeyDao(): JourneyDao
    abstract fun alertEventDao(): AlertEventDao
    abstract fun journeyLocationDao(): JourneyLocationDao
    abstract fun audioProfileDao(): AudioProfileDao
    abstract fun audioAssetDao(): AudioAssetDao

    companion object {
        const val NAME = "destination_alert.db"

        /** Register migrations here as the schema evolves, e.g. `MIGRATION_1_2`. */
        val MIGRATIONS = arrayOf<androidx.room.migration.Migration>()
    }
}
