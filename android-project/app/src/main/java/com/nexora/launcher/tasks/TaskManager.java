package com.nexora.launcher.tasks;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.content.ContentManager;
import com.nexora.launcher.files.MinecraftFileManager;
import com.nexora.launcher.runtime.ComponentInstallCoordinator;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Application-scoped central Task Manager coordinating:
 * - Minecraft Version installations (via AndroidX WorkManager MinecraftInstallWorker)
 * - Java Runtime / Component downloads (mirrored from ComponentInstallWorker)
 * - Mod / Resource Pack / Shader downloads (with retry payload stored for direct Tasks retry)
 * - File imports (SAF)
 *
 * Persists task state atomically to tasks.json so unfinished tasks survive app restarts safely.
 */
public class TaskManager {

    public interface TasksListener {
        void onTasksUpdated(List<TaskItem> tasks);
    }

    private static final String WORK_PREFIX = "nexora_mc_install_";
    private static final long MIN_NOTIFY_INTERVAL_MS = 180L;
    private static final long MIN_PERSIST_INTERVAL_MS = 1800L;

    private static volatile TaskManager instance;

    private final Context appContext;
    private final TaskStore store;
    private final Gson gson = new Gson();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private final Map<String, TaskItem> tasks = new LinkedHashMap<>();
    private final CopyOnWriteArrayList<TasksListener> listeners = new CopyOnWriteArrayList<>();

    private final ConcurrentHashMap<String, AtomicBoolean> stopFlags = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicBoolean> pauseFlags = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicBoolean> cancelFlags = new ConcurrentHashMap<>();

    private volatile long lastNotifyMs = 0L;
    private volatile long lastPersistMs = 0L;
    private volatile boolean notifyPending = false;

    public static TaskManager getInstance(Context context) {
        if (instance == null) {
            synchronized (TaskManager.class) {
                if (instance == null) {
                    instance = new TaskManager(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private TaskManager(Context appContext) {
        this.appContext = appContext;
        File storeFile = new File(new File(appContext.getFilesDir(), "tasks"), "tasks.json");
        this.store = new TaskStore(storeFile);
        List<TaskItem> loaded = store.loadAndRecover();
        synchronized (lock) {
            for (TaskItem item : loaded) {
                tasks.put(item.id, item);
            }
        }
    }

    public void addListener(TasksListener listener) {
        if (listener == null) return;
        listeners.addIfAbsent(listener);
        List<TaskItem> snapshot = getTasksSnapshot();
        mainHandler.post(() -> {
            if (listeners.contains(listener)) {
                listener.onTasksUpdated(snapshot);
            }
        });
    }

    public void removeListener(TasksListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public List<TaskItem> getTasksSnapshot() {
        List<TaskItem> out = new ArrayList<>();
        synchronized (lock) {
            for (TaskItem item : tasks.values()) {
                out.add(item.copy());
            }
        }
        Collections.sort(out, new Comparator<TaskItem>() {
            @Override
            public int compare(TaskItem a, TaskItem b) {
                int pa = statusSortPriority(a.status);
                int pb = statusSortPriority(b.status);
                if (pa != pb) return Integer.compare(pa, pb);
                return Long.compare(b.updatedAtMs, a.updatedAtMs);
            }
        });
        return out;
    }

    public TaskItem getTask(String taskId) {
        if (taskId == null) return null;
        synchronized (lock) {
            TaskItem item = tasks.get(taskId);
            return item != null ? item.copy() : null;
        }
    }

    public TaskItem findMinecraftTask(String versionId) {
        if (versionId == null || versionId.isEmpty()) return null;
        String targetId = minecraftTaskId(versionId);
        synchronized (lock) {
            TaskItem item = tasks.get(targetId);
            return item != null ? item.copy() : null;
        }
    }

    public TaskItem enqueueMinecraftInstall(String versionId, String versionUrl, JsonObject cachedVersionJson) {
        if (versionId == null || versionId.trim().isEmpty()) {
            throw new IllegalArgumentException("versionId is required");
        }
        String cleanId = versionId.trim();
        String taskId = minecraftTaskId(cleanId);

        // Save version JSON immediately so WorkManager worker starts offline-ready even if app closes
        if (cachedVersionJson != null) {
            persistVersionJsonSafely(cleanId, cachedVersionJson);
        }

        TaskItem item;
        synchronized (lock) {
            TaskItem existing = tasks.get(taskId);
            if (existing != null && existing.isActive()) {
                return existing.copy();
            }
            long now = System.currentTimeMillis();
            if (existing == null) {
                existing = new TaskItem();
                existing.id = taskId;
                existing.type = TaskItem.TaskType.MINECRAFT_INSTALL;
                existing.createdAtMs = now;
                tasks.put(taskId, existing);
            }
            JsonObject payload = new JsonObject();
            payload.addProperty("versionId", cleanId);
            payload.addProperty("versionUrl", versionUrl != null ? versionUrl : "");
            existing.title = "Minecraft " + cleanId;
            existing.fileName = cleanId + ".jar";
            existing.status = TaskItem.TaskStatus.QUEUED;
            existing.verifyStatus = "Queued — SHA-1 enforced";
            existing.errorMessage = "";
            existing.failedFileName = "";
            existing.expectedHash = "";
            existing.actualHash = "";
            existing.technicalDetail = "";
            existing.speedBytesPerSec = 0L;
            existing.resumable = true;
            existing.attempts = existing.attempts + 1;
            existing.payloadJson = gson.toJson(payload);
            existing.updatedAtMs = now;
            if (existing.progressPercent >= 100) {
                existing.progressPercent = 0;
            }
            item = existing.copy();
        }

        resetRuntimeFlags(taskId);
        persistNow();
        dispatchSnapshotImmediate();

        enqueueMinecraftWork(taskId, cleanId, versionUrl != null ? versionUrl : "");
        return item;
    }

    private void enqueueMinecraftWork(String taskId, String versionId, String versionUrl) {
        Data input = new Data.Builder()
                .putString(MinecraftInstallWorker.KEY_TASK_ID, taskId)
                .putString(MinecraftInstallWorker.KEY_VERSION_ID, versionId)
                .putString(MinecraftInstallWorker.KEY_VERSION_URL, versionUrl)
                .build();

        OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(MinecraftInstallWorker.class)
                .setInputData(input)
                .setConstraints(new Constraints.Builder().build())
                .addTag(WORK_PREFIX + versionId)
                .build();

        WorkManager.getInstance(appContext)
                .enqueueUniqueWork(WORK_PREFIX + versionId, ExistingWorkPolicy.REPLACE, req);
    }

    public TaskItem createTask(
            TaskItem.TaskType type,
            String title,
            String fileName,
            boolean resumable,
            JsonObject payload
    ) {
        long now = System.currentTimeMillis();
        TaskItem item = new TaskItem();
        item.id = type.name().toLowerCase() + "_" + UUID.randomUUID().toString().substring(0, 8);
        item.type = type;
        item.title = title != null ? title : type.label;
        item.fileName = fileName != null ? fileName : "";
        item.status = TaskItem.TaskStatus.QUEUED;
        item.resumable = resumable;
        item.attempts = 1;
        item.payloadJson = payload != null ? gson.toJson(payload) : "";
        item.createdAtMs = now;
        item.updatedAtMs = now;

        synchronized (lock) {
            tasks.put(item.id, item);
        }
        resetRuntimeFlags(item.id);
        persistNow();
        dispatchSnapshotImmediate();
        return item.copy();
    }

    public void upsertJavaRuntimeTask(
            String componentId,
            String title,
            String fileName,
            TaskItem.TaskStatus status,
            int progressPercent,
            String verifyStatus,
            String errorMessage,
            String technicalDetail
    ) {
        String keyId = (componentId != null && !componentId.isEmpty())
                ? "java_rt_" + componentId
                : "java_rt_bundle";
        boolean urgent = false;
        synchronized (lock) {
            long now = System.currentTimeMillis();
            TaskItem item = tasks.get(keyId);
            if (item == null) {
                item = new TaskItem();
                item.id = keyId;
                item.type = TaskItem.TaskType.JAVA_RUNTIME;
                item.createdAtMs = now;
                item.attempts = 1;
                JsonObject payload = new JsonObject();
                payload.addProperty("componentId", componentId != null ? componentId : "");
                item.payloadJson = gson.toJson(payload);
                tasks.put(keyId, item);
                urgent = true;
            }
            if (item.status != status) urgent = true;
            item.title = (title != null && !title.isEmpty()) ? title : "Java Runtime";
            if (fileName != null && !fileName.isEmpty()) {
                item.fileName = fileName;
            }
            item.status = status;
            item.progressPercent = TaskItem.clampPercent(progressPercent);
            item.resumable = true;
            item.verifyStatus = verifyStatus != null ? verifyStatus : "";
            item.errorMessage = errorMessage != null ? errorMessage : "";
            item.technicalDetail = technicalDetail != null ? technicalDetail : "";
            item.updatedAtMs = now;
            if (!item.isActive()) {
                item.speedBytesPerSec = 0L;
            }
        }
        if (urgent) {
            persistNow();
            dispatchSnapshotImmediate();
        } else {
            persistThrottled();
            dispatchSnapshotThrottled();
        }
    }

    public void updateProgress(
            String taskId,
            TaskItem.TaskStatus status,
            String fileName,
            int progressPercent,
            long bytesDownloaded,
            long totalBytes,
            long speedBytesPerSec,
            String verifyStatus
    ) {
        boolean stageChanged = false;
        synchronized (lock) {
            TaskItem item = tasks.get(taskId);
            if (item == null) return;
            // Do not let late worker callbacks overwrite an explicit user pause/cancel
            if ((item.status == TaskItem.TaskStatus.PAUSED || item.status == TaskItem.TaskStatus.CANCELLED)
                    && (isPauseRequested(taskId) || isCancelRequested(taskId))) {
                return;
            }
            if (item.status != status) {
                stageChanged = true;
            }
            item.status = status;
            if (fileName != null && !fileName.isEmpty()) {
                item.fileName = fileName;
            }
            item.progressPercent = TaskItem.clampPercent(progressPercent);
            item.bytesDownloaded = Math.max(0L, bytesDownloaded);
            item.totalBytes = totalBytes;
            item.speedBytesPerSec = Math.max(0L, speedBytesPerSec);
            if (verifyStatus != null) {
                item.verifyStatus = verifyStatus;
            }
            item.updatedAtMs = System.currentTimeMillis();
        }
        if (stageChanged) {
            persistNow();
            dispatchSnapshotImmediate();
        } else {
            persistThrottled();
            dispatchSnapshotThrottled();
        }
    }

    public void completeTask(String taskId, String fileName, long totalBytes, String verifyStatus) {
        synchronized (lock) {
            TaskItem item = tasks.get(taskId);
            if (item == null) return;
            item.status = TaskItem.TaskStatus.COMPLETED;
            if (fileName != null && !fileName.isEmpty()) {
                item.fileName = fileName;
            }
            item.progressPercent = 100;
            if (totalBytes > 0L) {
                item.bytesDownloaded = totalBytes;
                item.totalBytes = totalBytes;
            }
            item.speedBytesPerSec = 0L;
            item.verifyStatus = verifyStatus != null && !verifyStatus.isEmpty() ? verifyStatus : "Verified";
            item.errorMessage = "";
            item.failedFileName = "";
            item.expectedHash = "";
            item.actualHash = "";
            item.technicalDetail = "";
            item.updatedAtMs = System.currentTimeMillis();
        }
        clearRuntimeFlags(taskId);
        persistNow();
        dispatchSnapshotImmediate();
    }

    public void failTask(
            String taskId,
            String failedFileName,
            String errorMessage,
            String expectedHash,
            String actualHash,
            String technicalDetail
    ) {
        synchronized (lock) {
            TaskItem item = tasks.get(taskId);
            if (item == null) return;
            item.status = TaskItem.TaskStatus.FAILED;
            item.speedBytesPerSec = 0L;
            item.failedFileName = failedFileName != null ? failedFileName : item.fileName;
            item.errorMessage = errorMessage != null ? errorMessage : "Task failed";
            item.expectedHash = expectedHash != null ? expectedHash : "";
            item.actualHash = actualHash != null ? actualHash : "";
            item.technicalDetail = technicalDetail != null ? technicalDetail : "";
            item.verifyStatus = (!item.expectedHash.isEmpty() || !item.actualHash.isEmpty())
                    ? "SHA-1 Mismatch"
                    : "Failed";
            item.updatedAtMs = System.currentTimeMillis();
        }
        clearRuntimeFlags(taskId);
        persistNow();
        dispatchSnapshotImmediate();
    }

    public void markPaused(String taskId, String verifyStatus) {
        synchronized (lock) {
            TaskItem item = tasks.get(taskId);
            if (item == null || item.status == TaskItem.TaskStatus.COMPLETED
                    || item.status == TaskItem.TaskStatus.CANCELLED) {
                return;
            }
            item.status = TaskItem.TaskStatus.PAUSED;
            item.speedBytesPerSec = 0L;
            item.verifyStatus = verifyStatus != null ? verifyStatus : "Paused";
            item.updatedAtMs = System.currentTimeMillis();
        }
        persistNow();
        dispatchSnapshotImmediate();
    }

    public void markCancelled(String taskId, String verifyStatus) {
        synchronized (lock) {
            TaskItem item = tasks.get(taskId);
            if (item == null || item.status == TaskItem.TaskStatus.COMPLETED) {
                return;
            }
            item.status = TaskItem.TaskStatus.CANCELLED;
            item.speedBytesPerSec = 0L;
            item.verifyStatus = verifyStatus != null ? verifyStatus : "Cancelled";
            item.updatedAtMs = System.currentTimeMillis();
        }
        persistNow();
        dispatchSnapshotImmediate();
    }

    public void pauseTask(String taskId) {
        TaskItem item = getTask(taskId);
        if (item == null || !item.canPause()) return;
        getOrCreateFlag(pauseFlags, taskId).set(true);
        getOrCreateFlag(stopFlags, taskId).set(true);
        markPaused(taskId, "Paused — partial progress kept");

        if (item.type == TaskItem.TaskType.MINECRAFT_INSTALL) {
            String versionId = getPayloadString(item.payloadJson, "versionId");
            if (!versionId.isEmpty()) {
                try {
                    WorkManager.getInstance(appContext).cancelUniqueWork(WORK_PREFIX + versionId);
                } catch (Exception ignored) {
                    // Cooperative stop flag already raised
                }
            }
        } else if (item.type == TaskItem.TaskType.JAVA_RUNTIME) {
            ComponentInstallCoordinator.getInstance(appContext).cancelInstall();
        }
    }

    public void resumeTask(String taskId) {
        TaskItem item = getTask(taskId);
        if (item == null || !item.canResume()) return;
        restartTaskInternal(item);
    }

    public void retryTask(String taskId) {
        TaskItem item = getTask(taskId);
        if (item == null || !item.canRetry()) return;
        restartTaskInternal(item);
    }

    private void restartTaskInternal(TaskItem item) {
        resetRuntimeFlags(item.id);
        if (item.type == TaskItem.TaskType.MINECRAFT_INSTALL) {
            String versionId = getPayloadString(item.payloadJson, "versionId");
            String versionUrl = getPayloadString(item.payloadJson, "versionUrl");
            if (!versionId.isEmpty()) {
                enqueueMinecraftInstall(versionId, versionUrl, null);
            }
        } else if (item.type == TaskItem.TaskType.JAVA_RUNTIME) {
            String componentId = getPayloadString(item.payloadJson, "componentId");
            upsertJavaRuntimeTask(
                    componentId,
                    item.title,
                    item.fileName,
                    TaskItem.TaskStatus.QUEUED,
                    item.progressPercent,
                    "Queued — resuming...",
                    "",
                    ""
            );
            ComponentInstallCoordinator.getInstance(appContext)
                    .startInstall(componentId.isEmpty() ? null : componentId);
        } else if (item.type == TaskItem.TaskType.MOD_DOWNLOAD
                || item.type == TaskItem.TaskType.RESOURCE_PACK
                || item.type == TaskItem.TaskType.SHADER_DOWNLOAD) {
            synchronized (lock) {
                TaskItem live = tasks.get(item.id);
                if (live != null) {
                    live.status = TaskItem.TaskStatus.QUEUED;
                    live.errorMessage = "";
                    live.failedFileName = "";
                    live.expectedHash = "";
                    live.actualHash = "";
                    live.technicalDetail = "";
                    live.attempts = live.attempts + 1;
                    live.verifyStatus = "Queued for retry...";
                    live.updatedAtMs = System.currentTimeMillis();
                }
            }
            persistNow();
            dispatchSnapshotImmediate();
            runModrinthPayloadAsync(item.id, item.payloadJson);
        }
    }

    public void cancelTask(String taskId) {
        TaskItem item = getTask(taskId);
        if (item == null || !item.canCancel()) return;
        getOrCreateFlag(cancelFlags, taskId).set(true);
        getOrCreateFlag(stopFlags, taskId).set(true);
        markCancelled(taskId, "Cancelled by user");

        if (item.type == TaskItem.TaskType.MINECRAFT_INSTALL) {
            String versionId = getPayloadString(item.payloadJson, "versionId");
            if (!versionId.isEmpty()) {
                try {
                    WorkManager.getInstance(appContext).cancelUniqueWork(WORK_PREFIX + versionId);
                } catch (Exception ignored) {
                    // Cooperative stop flag already raised
                }
            }
        } else if (item.type == TaskItem.TaskType.JAVA_RUNTIME) {
            ComponentInstallCoordinator.getInstance(appContext).cancelInstall();
        }
    }

    public void removeTask(String taskId) {
        synchronized (lock) {
            TaskItem item = tasks.get(taskId);
            if (item == null || item.isActive()) return;
            tasks.remove(taskId);
        }
        clearRuntimeFlags(taskId);
        persistNow();
        dispatchSnapshotImmediate();
    }

    public int retryAllFailed() {
        List<TaskItem> toRetry = new ArrayList<>();
        synchronized (lock) {
            for (TaskItem item : tasks.values()) {
                if (item.status == TaskItem.TaskStatus.FAILED && item.canRetry()) {
                    toRetry.add(item.copy());
                }
            }
        }
        for (TaskItem item : toRetry) {
            restartTaskInternal(item);
        }
        return toRetry.size();
    }

    public int clearCompleted() {
        int removed = 0;
        synchronized (lock) {
            List<String> keys = new ArrayList<>();
            for (Map.Entry<String, TaskItem> entry : tasks.entrySet()) {
                if (entry.getValue().status == TaskItem.TaskStatus.COMPLETED) {
                    keys.add(entry.getKey());
                }
            }
            for (String key : keys) {
                tasks.remove(key);
                removed++;
            }
        }
        if (removed > 0) {
            persistNow();
            dispatchSnapshotImmediate();
        }
        return removed;
    }

    /**
     * Runs a Modrinth download task (Mods, Resource Packs, Shaders) from stored JSON payload
     * so retries work directly from the Tasks screen without navigating back.
     */
    public void runModrinthPayloadAsync(final String taskId, final String payloadJson) {
        NexoraApplication app = NexoraApplication.getInstance();
        if (app == null) {
            failTask(taskId, "", "Application context unavailable.", "", "", "");
            return;
        }
        app.getIoExecutor().execute(() -> {
            String filename = getPayloadString(payloadJson, "filename");
            String categoryName = getPayloadString(payloadJson, "category");
            String downloadUrl = getPayloadString(payloadJson, "downloadUrl");
            String sha512 = getPayloadString(payloadJson, "sha512");
            long declaredSize = getPayloadLong(payloadJson, "sizeBytes", -1L);
            try {
                ContentManager.Category category = ContentManager.Category.valueOf(categoryName);
                ContentManager cm = new ContentManager(app.getFileManager());
                updateProgress(taskId, TaskItem.TaskStatus.DOWNLOADING, filename, 0,
                        0L, declaredSize, 0L, "Downloading from Modrinth...");

                final long startMs = System.currentTimeMillis();
                final long[] lastSampleMs = new long[]{startMs};
                final long[] lastBytes = new long[]{0L};
                final long[] lastEmitMs = new long[]{0L};

                File installed = cm.installFromModrinth(
                        category,
                        filename,
                        downloadUrl,
                        sha512,
                        (read, total) -> {
                            long now = System.currentTimeMillis();
                            long denom = total > 0L ? total : declaredSize;
                            if (now - lastEmitMs[0] < 180L && (denom <= 0L || read < denom)) {
                                return;
                            }
                            long dt = Math.max(1L, now - lastSampleMs[0]);
                            long db = Math.max(0L, read - lastBytes[0]);
                            long speed = (db * 1000L) / dt;
                            lastSampleMs[0] = now;
                            lastBytes[0] = read;
                            lastEmitMs[0] = now;
                            int pct = denom > 0L ? (int) Math.min(99, Math.round((read * 100f) / denom)) : 0;
                            updateProgress(taskId, TaskItem.TaskStatus.DOWNLOADING, filename,
                                    pct, read, denom, speed, "Verifying SHA-512 after download");
                        }
                );
                String verifyLabel = (sha512 != null && !sha512.isEmpty())
                        ? "SHA-512 Verified"
                        : "Archive Verified";
                completeTask(taskId, installed.getName(), installed.length(), verifyLabel);
            } catch (Exception ex) {
                String msg = ex.getMessage() != null ? ex.getMessage() : "Modrinth download failed";
                failTask(taskId, filename, msg, sha512, "",
                        "File: " + filename + "\nURL: " + downloadUrl + "\nError: " + msg);
            }
        });
    }

    public AtomicBoolean getOrCreateStopFlag(String taskId) {
        return getOrCreateFlag(stopFlags, taskId);
    }

    public boolean isPauseRequested(String taskId) {
        AtomicBoolean f = pauseFlags.get(taskId);
        return f != null && f.get();
    }

    public boolean isCancelRequested(String taskId) {
        AtomicBoolean f = cancelFlags.get(taskId);
        return f != null && f.get();
    }

    void resetRuntimeFlags(String taskId) {
        getOrCreateFlag(stopFlags, taskId).set(false);
        getOrCreateFlag(pauseFlags, taskId).set(false);
        getOrCreateFlag(cancelFlags, taskId).set(false);
    }

    void clearRuntimeFlags(String taskId) {
        stopFlags.remove(taskId);
        pauseFlags.remove(taskId);
        cancelFlags.remove(taskId);
    }

    private AtomicBoolean getOrCreateFlag(ConcurrentHashMap<String, AtomicBoolean> map, String taskId) {
        AtomicBoolean existing = map.get(taskId);
        if (existing != null) return existing;
        AtomicBoolean created = new AtomicBoolean(false);
        AtomicBoolean raced = map.putIfAbsent(taskId, created);
        return raced != null ? raced : created;
    }

    private void persistVersionJsonSafely(String versionId, JsonObject versionJson) {
        try {
            NexoraApplication app = NexoraApplication.getInstance();
            MinecraftFileManager fm = (app != null && app.getFileManager() != null)
                    ? app.getFileManager()
                    : new MinecraftFileManager(appContext);
            fm.ensureDirectoryStructure();
            File versionDir = new File(fm.getVersionsDir(), versionId);
            if (!versionDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                versionDir.mkdirs();
            }
            File target = new File(versionDir, versionId + ".json");
            File tmp = new File(versionDir, versionId + ".json.tmp");
            try (FileWriter fw = new FileWriter(tmp)) {
                gson.toJson(versionJson, fw);
            }
            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(target);
        } catch (IOException ignored) {
            // Worker will fall back to fetching official Mojang URL
        }
    }

    private void persistNow() {
        lastPersistMs = System.currentTimeMillis();
        List<TaskItem> copy = getTasksSnapshot();
        store.saveAll(copy);
    }

    private void persistThrottled() {
        long now = System.currentTimeMillis();
        if (now - lastPersistMs >= MIN_PERSIST_INTERVAL_MS) {
            persistNow();
        }
    }

    private void dispatchSnapshotImmediate() {
        if (listeners.isEmpty()) return;
        lastNotifyMs = System.currentTimeMillis();
        notifyPending = false;
        final List<TaskItem> snapshot = getTasksSnapshot();
        mainHandler.post(() -> {
            for (TasksListener l : listeners) {
                if (listeners.contains(l)) {
                    l.onTasksUpdated(snapshot);
                }
            }
        });
    }

    private void dispatchSnapshotThrottled() {
        if (listeners.isEmpty()) return;
        long now = System.currentTimeMillis();
        long elapsed = now - lastNotifyMs;
        if (elapsed >= MIN_NOTIFY_INTERVAL_MS) {
            dispatchSnapshotImmediate();
        } else if (!notifyPending) {
            notifyPending = true;
            long delay = Math.max(40L, MIN_NOTIFY_INTERVAL_MS - elapsed);
            mainHandler.postDelayed(() -> {
                notifyPending = false;
                dispatchSnapshotImmediate();
            }, delay);
        }
    }

    private static int statusSortPriority(TaskItem.TaskStatus status) {
        if (status == null) return 9;
        switch (status) {
            case DOWNLOADING:
            case VERIFYING:
            case INSTALLING:
                return 0;
            case QUEUED:
                return 1;
            case PAUSED:
                return 2;
            case FAILED:
                return 3;
            case CANCELLED:
                return 4;
            case COMPLETED:
            default:
                return 5;
        }
    }

    public static String minecraftTaskId(String versionId) {
        return "mc_" + versionId.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String getPayloadString(String payloadJson, String key) {
        if (payloadJson == null || payloadJson.isEmpty()) return "";
        try {
            JsonObject o = JsonParser.parseString(payloadJson).getAsJsonObject();
            return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsString() : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    private static long getPayloadLong(String payloadJson, String key, long fallback) {
        if (payloadJson == null || payloadJson.isEmpty()) return fallback;
        try {
            JsonObject o = JsonParser.parseString(payloadJson).getAsJsonObject();
            return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsLong() : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }
}
