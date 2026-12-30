package com.nexora.launcher.compose.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface InstanceDao {
    @Query("SELECT * FROM instances ORDER BY COALESCE(lastPlayedAtMs, createdAtMs) DESC")
    fun observeAll(): Flow<List<InstanceEntity>>

    @Query("SELECT * FROM instances WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): InstanceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InstanceEntity)

    @Query("UPDATE instances SET name = :newName WHERE id = :id")
    suspend fun rename(id: String, newName: String)

    @Query("UPDATE instances SET playtimeMinutes = playtimeMinutes + :deltaMinutes, lastPlayedAtMs = :playedAtMs WHERE id = :id")
    suspend fun addPlaytime(id: String, deltaMinutes: Long, playedAtMs: Long)

    @Query("DELETE FROM instances WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface AccountMetadataDao {
    @Query("SELECT * FROM account_metadata ORDER BY isActive DESC, COALESCE(lastUsedAtMs, createdAtMs) DESC")
    fun observeAll(): Flow<List<AccountMetadataEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AccountMetadataEntity)

    @Query("UPDATE account_metadata SET isActive = CASE WHEN id = :activeId THEN 1 ELSE 0 END")
    suspend fun setActive(activeId: String)

    @Query("DELETE FROM account_metadata WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DownloadRecordDao {
    @Query("SELECT * FROM download_records ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<DownloadRecordEntity>>

    @Query("SELECT * FROM download_records WHERE dedupeKey = :key AND status IN ('QUEUED', 'RUNNING', 'PAUSED') LIMIT 1")
    suspend fun findActiveByDedupeKey(key: String): DownloadRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadRecordEntity)

    @Query("UPDATE download_records SET status = :status, downloadedBytes = :downloadedBytes, errorMessage = :errorMessage, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateProgress(
        id: String,
        status: String,
        downloadedBytes: Long,
        errorMessage: String?,
        updatedAtMs: Long,
    )

    @Query("DELETE FROM download_records WHERE status IN ('VERIFIED', 'CANCELLED')")
    suspend fun clearHistory()

    @Query("DELETE FROM download_records WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BackgroundTaskDao {
    @Query("SELECT * FROM background_tasks ORDER BY startedAtMs DESC LIMIT 100")
    fun observeRecent(): Flow<List<BackgroundTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BackgroundTaskEntity)

    @Query("DELETE FROM background_tasks WHERE finishedAtMs IS NOT NULL")
    suspend fun clearCompleted()
}

@Dao
interface PlaytimeSessionDao {
    @Query("SELECT * FROM playtime_sessions ORDER BY startedAtMs DESC LIMIT 100")
    fun observeRecent(): Flow<List<PlaytimeSessionEntity>>

    @Query("SELECT COALESCE(SUM(durationMinutes), 0) FROM playtime_sessions WHERE instanceId = :instanceId")
    suspend fun totalMinutesForInstance(instanceId: String): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PlaytimeSessionEntity)
}
