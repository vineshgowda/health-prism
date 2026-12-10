package com.vinesh.healthprism.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        DailyMetricEntity::class,
        AnomalyEventEntity::class,
        SyncLogEntity::class,
        DiscoveredSourceEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HealthPrismDatabase : RoomDatabase() {
    abstract fun dao(): HealthPrismDao

    companion object {
        @Volatile
        private var INSTANCE: HealthPrismDatabase? = null

        fun getInstance(context: Context): HealthPrismDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HealthPrismDatabase::class.java,
                    "health_prism.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
