package com.nexora.launcher.compose.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        InstanceEntity::class,
        AccountMetadataEntity::class,
        DownloadRecordEntity::class,
        BackgroundTaskEntity::class,
        PlaytimeSessionEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class NexoraDatabase : RoomDatabase() {
    abstract fun instanceDao(): InstanceDao
    abstract fun accountMetadataDao(): AccountMetadataDao
    abstract fun downloadRecordDao(): DownloadRecordDao
    abstract fun backgroundTaskDao(): BackgroundTaskDao
    abstract fun playtimeSessionDao(): PlaytimeSessionDao

    companion object {
        private const val DB_NAME = "nexora_launcher.db"

        @Volatile
        private var instance: NexoraDatabase? = null

        fun getInstance(context: Context): NexoraDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NexoraDatabase::class.java,
                    DB_NAME,
                )
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
