package com.nexora.launcher.compose.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.nexora.launcher.R
import com.nexora.launcher.compose.download.ChecksumVerifier
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * WorkManager foreground CoroutineWorker for resumable downloads with real
 * streaming SHA-1/SHA-256 verification and automatic partial-file cleanup on corruption.
 */
class NexoraBackgroundWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE) ?: "NEXORA Download"
        val url = inputData.getString(KEY_URL).orEmpty()
        val destPath = inputData.getString(KEY_DEST_PATH).orEmpty()
        val expectedHash = inputData.getString(KEY_EXPECTED_HASH).orEmpty()
        val hashAlgo = inputData.getString(KEY_HASH_ALGO) ?: "SHA-256"

        if (url.isBlank() || destPath.isBlank()) {
            return Result.failure(Data.Builder().putString(KEY_ERROR, "Missing URL or destination path.").build())
        }

        val destFile = File(destPath)
        val partFile = File("$destPath.part")
        destFile.parentFile?.mkdirs()

        // Skip redownload if valid file already exists and passes checksum
        if (destFile.isFile && expectedHash.isNotBlank()) {
            val check = ChecksumVerifier.verify(destFile, expectedHash, hashAlgo, deleteOnMismatch = true)
            if (check.matches) {
                return Result.success(Data.Builder().putString(KEY_DEST_PATH, destFile.absolutePath).build())
            }
        }

        setForeground(createForegroundInfo(title, 0, "Connecting..."))

        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        val existingBytes = if (partFile.isFile) partFile.length() else 0L
        val reqBuilder = Request.Builder().url(url)
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        return try {
            client.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.retry()
                }
                val body = response.body ?: return Result.failure(
                    Data.Builder().putString(KEY_ERROR, "Empty HTTP response body.").build()
                )
                val append = response.code == 206 && existingBytes > 0L
                val totalBytes = if (append) existingBytes + body.contentLength() else body.contentLength()
                var written = if (append) existingBytes else 0L
                var lastReportedPct = -1

                FileOutputStream(partFile, append).use { fos ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (!isStopped) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            fos.write(buffer, 0, read)
                            written += read
                            if (totalBytes > 0L) {
                                val pct = ((written * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    setProgress(
                                        Data.Builder()
                                            .putInt(KEY_PROGRESS, pct)
                                            .putLong(KEY_BYTES_WRITTEN, written)
                                            .putLong(KEY_BYTES_TOTAL, totalBytes)
                                            .build()
                                    )
                                    setForeground(createForegroundInfo(title, pct, "$pct%"))
                                }
                            }
                        }
                    }
                }

                if (isStopped) {
                    return Result.failure(Data.Builder().putString(KEY_ERROR, "Cancelled by user.").build())
                }

                if (expectedHash.isNotBlank()) {
                    val verify = ChecksumVerifier.verify(partFile, expectedHash, hashAlgo, deleteOnMismatch = true)
                    if (!verify.matches) {
                        return Result.failure(
                            Data.Builder()
                                .putString(KEY_ERROR, "$hashAlgo checksum mismatch; corrupt partial file deleted.")
                                .build()
                        )
                    }
                }

                if (destFile.exists()) destFile.delete()
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = true)
                    partFile.delete()
                }

                Result.success(Data.Builder().putString(KEY_DEST_PATH, destFile.absolutePath).build())
            }
        } catch (ex: Exception) {
            Result.failure(Data.Builder().putString(KEY_ERROR, ex.message ?: "Download failed").build())
        }
    }

    private fun createForegroundInfo(title: String, progressPct: Int, statusText: String): ForegroundInfo {
        ensureChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(statusText)
            .setOngoing(true)
            .setProgress(100, progressPct, progressPct == 0)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "NEXORA Background Tasks",
                        NotificationManager.IMPORTANCE_LOW,
                    )
                )
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "nexora_bg_tasks"
        private const val NOTIFICATION_ID = 4201
        const val KEY_TITLE = "title"
        const val KEY_URL = "url"
        const val KEY_DEST_PATH = "dest_path"
        const val KEY_EXPECTED_HASH = "expected_hash"
        const val KEY_HASH_ALGO = "hash_algo"
        const val KEY_PROGRESS = "progress"
        const val KEY_BYTES_WRITTEN = "bytes_written"
        const val KEY_BYTES_TOTAL = "bytes_total"
        const val KEY_ERROR = "error"
    }
}
