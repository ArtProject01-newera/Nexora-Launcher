package com.nexora.launcher.compose.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entities for NEXORA Launcher Full Edition local persistence.
 * Security rule: NEVER store plaintext Microsoft passwords or raw OAuth refresh tokens here;
 * sensitive tokens belong exclusively inside Android Keystore / EncryptedSharedPreferences.
 */
@Entity(
    tableName = "instances",
    indices = [Index(value = ["versionId"]), Index(value = ["lastPlayedAtMs"])],
)
data class InstanceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val versionId: String,
    val loader: String,
    val loaderVersion: String? = null,
    val javaMajor: Int = 21,
    val runtimePolicy: String = "AUTOMATIC",
    val ramMb: Int = 1536,
    val rendererId: String = "GL4ES",
    val directoryPath: String,
    val playtimeMinutes: Long = 0L,
    val notes: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastPlayedAtMs: Long? = null,
)

@Entity(
    tableName = "account_metadata",
    indices = [Index(value = ["uuid"], unique = true)],
)
data class AccountMetadataEntity(
    @PrimaryKey val id: String,
    val username: String,
    val uuid: String,
    val accountType: String, // "MICROSOFT" or "OFFLINE"
    val hasEntitlement: Boolean = false,
    val skinUrl: String? = null,
    val capeUrl: String? = null,
    val isActive: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastUsedAtMs: Long? = null,
)

@Entity(
    tableName = "download_records",
    indices = [Index(value = ["status"]), Index(value = ["dedupeKey"])],
)
data class DownloadRecordEntity(
    @PrimaryKey val id: String,
    val dedupeKey: String,
    val kind: String,
    val title: String,
    val url: String,
    val destinationPath: String,
    val expectedHash: String? = null,
    val hashAlgorithm: String? = null, // "SHA-1" | "SHA-256" | "SHA-512"
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val status: String, // "QUEUED" | "RUNNING" | "PAUSED" | "VERIFIED" | "FAILED" | "CANCELLED"
    val errorMessage: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "background_tasks")
data class BackgroundTaskEntity(
    @PrimaryKey val id: String,
    val taskType: String,
    val title: String,
    val detail: String,
    val progressPct: Int = 0,
    val status: String,
    val errorLog: String? = null,
    val startedAtMs: Long = System.currentTimeMillis(),
    val finishedAtMs: Long? = null,
)

@Entity(
    tableName = "playtime_sessions",
    indices = [Index(value = ["instanceId"])],
)
data class PlaytimeSessionEntity(
    @PrimaryKey val id: String,
    val instanceId: String,
    val versionId: String,
    val rendererId: String,
    val launchDurationMs: Long = 0L,
    val durationMinutes: Long = 0L,
    val exitCode: Int? = null,
    val startedAtMs: Long = System.currentTimeMillis(),
    val endedAtMs: Long? = null,
)
