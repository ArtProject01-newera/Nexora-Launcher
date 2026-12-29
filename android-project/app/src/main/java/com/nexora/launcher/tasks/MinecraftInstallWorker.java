package com.nexora.launcher.tasks;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.files.MinecraftFileManager;
import com.nexora.launcher.minecraft.MinecraftInstaller;
import com.nexora.launcher.minecraft.ResumableDownloader;
import com.nexora.launcher.minecraft.VersionManifestService;

import java.io.File;
import java.io.FileReader;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Persistent AndroidX WorkManager worker executing official Minecraft: Java Edition
 * installation strictly off the Main Thread.
 *
 * - Verifies every file with mandatory SHA-1 checks via ResumableDownloader + MinecraftInstaller.
 * - Reports real progress, filename, speed, bytes, and SHA-1 verification status to TaskManager.
 * - Preserves partial .part files on pause/OS stop for safe resume after app restart.
 * - Never marks a version or task Completed until final integrity verification succeeds.
 */
public class MinecraftInstallWorker extends Worker {

    public static final String KEY_TASK_ID = "task_id";
    public static final String KEY_VERSION_ID = "version_id";
    public static final String KEY_VERSION_URL = "version_url";
    public static final String KEY_RESULT_MESSAGE = "result_message";

    private final Gson gson = new Gson();
    private volatile AtomicBoolean activeStopFlag;
    private volatile String activeTaskId;
    private volatile TaskManager activeTaskManager;

    public MinecraftInstallWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context appCtx = getApplicationContext();
        TaskManager taskManager = TaskManager.getInstance(appCtx);
        this.activeTaskManager = taskManager;

        String taskId = getInputData().getString(KEY_TASK_ID);
        String versionId = getInputData().getString(KEY_VERSION_ID);
        String versionUrl = getInputData().getString(KEY_VERSION_URL);
        this.activeTaskId = taskId;

        if (taskId == null || taskId.isEmpty() || versionId == null || versionId.isEmpty()) {
            return Result.failure(new Data.Builder()
                    .putString(KEY_RESULT_MESSAGE, "Missing taskId or versionId for Minecraft install.")
                    .build());
        }

        AtomicBoolean stopFlag = taskManager.getOrCreateStopFlag(taskId);
        this.activeStopFlag = stopFlag;

        // If user already paused/cancelled before worker booted, exit quietly without overwriting state
        if (taskManager.isCancelRequested(taskId)) {
            taskManager.markCancelled(taskId, "Cancelled before start");
            return Result.success();
        }
        if (taskManager.isPauseRequested(taskId) || isStopped()) {
            taskManager.markPaused(taskId, "Paused — ready to resume");
            return Result.success();
        }

        NexoraApplication app = NexoraApplication.getInstance();
        MinecraftFileManager fileManager = (app != null && app.getFileManager() != null)
                ? app.getFileManager()
                : new MinecraftFileManager(appCtx);
        fileManager.ensureDirectoryStructure();

        final long[] lastWorkProgressMs = new long[]{0L};

        try {
            taskManager.updateProgress(
                    taskId,
                    TaskItem.TaskStatus.DOWNLOADING,
                    versionId + ".json",
                    1,
                    0L,
                    -1L,
                    0L,
                    "Loading official Mojang metadata..."
            );

            JsonObject versionJson = loadOrFetchVersionJson(fileManager, versionId, versionUrl);
            if (versionJson == null) {
                throw new IllegalStateException("Official version JSON unavailable for " + versionId);
            }

            MinecraftInstaller installer = new MinecraftInstaller(fileManager);
            MinecraftInstaller.InstallSummary summary = installer.installVersion(
                    versionJson,
                    stopFlag,
                    (stage, fileName, done, total, received, expected, speedBps, verifyStatus) -> {
                        TaskItem.TaskStatus status = mapStageToStatus(stage);
                        int pct = Math.max(0, Math.min(99, Math.round((done * 100f) / Math.max(1, total))));
                        if (status == TaskItem.TaskStatus.COMPLETED) {
                            pct = 100;
                        }
                        taskManager.updateProgress(
                                taskId,
                                status,
                                fileName,
                                pct,
                                received,
                                expected,
                                speedBps,
                                verifyStatus
                        );
                        long now = System.currentTimeMillis();
                        if (now - lastWorkProgressMs[0] >= 500L) {
                            lastWorkProgressMs[0] = now;
                            setProgressAsync(new Data.Builder()
                                    .putInt("progress", pct)
                                    .putString("file", fileName != null ? fileName : "")
                                    .putString("stage", stage != null ? stage : "")
                                    .build());
                        }
                    }
            );

            String completeMsg = "SHA-1 verified · downloaded=" + summary.downloaded
                    + ", resumed=" + summary.resumed
                    + ", cached=" + summary.skippedCached;
            taskManager.completeTask(taskId, summary.versionId + ".jar", -1L, completeMsg);
            return Result.success(new Data.Builder()
                    .putString(KEY_RESULT_MESSAGE, "Installed " + summary.versionId)
                    .build());

        } catch (ResumableDownloader.InterruptedIOExceptionWrapper paused) {
            if (taskManager.isCancelRequested(taskId)) {
                taskManager.markCancelled(taskId, "Cancelled by user");
            } else {
                taskManager.markPaused(taskId, "Paused — partial files kept for resume");
            }
            return Result.success(new Data.Builder()
                    .putString(KEY_RESULT_MESSAGE, "Paused/Cancelled")
                    .build());

        } catch (ResumableDownloader.Sha1MismatchException shaErr) {
            String detail = "File: " + shaErr.fileName
                    + "\nExpected SHA-1: " + shaErr.expectedSha1
                    + "\nActual SHA-1: " + shaErr.actualSha1
                    + "\nURL: " + shaErr.url
                    + "\nAttempts: " + shaErr.attempts
                    + "\nAction: Corrupt temporary file deleted automatically. Tap Retry to re-download.";
            taskManager.failTask(
                    taskId,
                    shaErr.fileName,
                    "SHA-1 verification failed for " + shaErr.fileName,
                    shaErr.expectedSha1,
                    shaErr.actualSha1,
                    detail
            );
            return Result.failure(new Data.Builder()
                    .putString(KEY_RESULT_MESSAGE, shaErr.getMessage())
                    .build());

        } catch (Throwable err) {
            if (taskManager.isCancelRequested(taskId)) {
                taskManager.markCancelled(taskId, "Cancelled by user");
                return Result.success();
            }
            if (taskManager.isPauseRequested(taskId) || isStopped()) {
                taskManager.markPaused(taskId, "Paused — partial files kept for resume");
                return Result.success();
            }
            String message = err instanceof OutOfMemoryError
                    ? "Out of memory while installing Minecraft " + versionId
                    : (err.getMessage() != null && !err.getMessage().isEmpty()
                            ? err.getMessage()
                            : "Unknown installation error");
            String detail = "Version: " + versionId
                    + "\nError: " + err.getClass().getSimpleName() + ": " + message;
            taskManager.failTask(taskId, versionId + ".jar", message, "", "", detail);
            return Result.failure(new Data.Builder()
                    .putString(KEY_RESULT_MESSAGE, message)
                    .build());
        } finally {
            taskManager.clearRuntimeFlags(taskId);
        }
    }

    @Override
    public void onStopped() {
        super.onStopped();
        AtomicBoolean flag = this.activeStopFlag;
        if (flag != null) {
            flag.set(true);
        }
        String tid = this.activeTaskId;
        TaskManager tm = this.activeTaskManager;
        if (tid != null && tm != null && !tm.isCancelRequested(tid)) {
            tm.markPaused(tid, "Paused by system — ready to resume");
        }
    }

    private JsonObject loadOrFetchVersionJson(
            MinecraftFileManager fileManager,
            String versionId,
            String versionUrl
    ) throws Exception {
        File versionDir = new File(fileManager.getVersionsDir(), versionId);
        File jsonFile = new File(versionDir, versionId + ".json");
        if (jsonFile.exists() && jsonFile.isFile() && jsonFile.length() > 10L) {
            try (FileReader reader = new FileReader(jsonFile)) {
                JsonObject parsed = gson.fromJson(reader, JsonObject.class);
                if (parsed != null && parsed.has("id") && parsed.has("downloads")) {
                    return parsed;
                }
            } catch (Exception ignored) {
                // Corrupt local JSON — re-fetch cleanly from official Mojang host
            }
        }
        if (versionUrl == null || versionUrl.isEmpty()) {
            throw new IllegalStateException("Missing official Mojang version URL for " + versionId);
        }
        VersionManifestService manifestService = new VersionManifestService();
        return manifestService.fetchVersionJson(versionUrl);
    }

    private static TaskItem.TaskStatus mapStageToStatus(String stage) {
        if ("Verifying".equalsIgnoreCase(stage)) return TaskItem.TaskStatus.VERIFYING;
        if ("Installing".equalsIgnoreCase(stage)) return TaskItem.TaskStatus.INSTALLING;
        if ("Completed".equalsIgnoreCase(stage)) return TaskItem.TaskStatus.COMPLETED;
        return TaskItem.TaskStatus.DOWNLOADING;
    }
}
