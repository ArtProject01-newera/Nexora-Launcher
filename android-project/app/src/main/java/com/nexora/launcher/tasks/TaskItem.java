package com.nexora.launcher.tasks;

import com.google.gson.JsonObject;

import java.util.Locale;

/**
 * Persistent task record displayed and controlled in the NEXORA Tasks hub.
 * Uses Gson exclusively so unit tests run cleanly without Android framework mocks.
 */
public class TaskItem {

    public enum TaskType {
        MINECRAFT_INSTALL("Minecraft"),
        JAVA_RUNTIME("Java Runtime"),
        MOD_DOWNLOAD("Mod"),
        RESOURCE_PACK("Resource Pack"),
        SHADER_DOWNLOAD("Shader"),
        FILE_IMPORT("File Import");

        public final String label;

        TaskType(String label) {
            this.label = label;
        }

        public static TaskType fromString(String value) {
            if (value != null) {
                for (TaskType t : values()) {
                    if (t.name().equalsIgnoreCase(value)) {
                        return t;
                    }
                }
            }
            return MINECRAFT_INSTALL;
        }
    }

    public enum TaskStatus {
        QUEUED("Queued"),
        DOWNLOADING("Downloading"),
        VERIFYING("Verifying"),
        INSTALLING("Installing"),
        COMPLETED("Completed"),
        FAILED("Failed"),
        PAUSED("Paused"),
        CANCELLED("Cancelled");

        public final String label;

        TaskStatus(String label) {
            this.label = label;
        }

        public static TaskStatus fromString(String value) {
            if (value != null) {
                for (TaskStatus s : values()) {
                    if (s.name().equalsIgnoreCase(value)) {
                        return s;
                    }
                }
            }
            return QUEUED;
        }
    }

    public String id = "";
    public TaskType type = TaskType.MINECRAFT_INSTALL;
    public String title = "";
    public String fileName = "";
    public TaskStatus status = TaskStatus.QUEUED;
    public int progressPercent = 0;
    public long bytesDownloaded = 0L;
    public long totalBytes = -1L;
    public long speedBytesPerSec = 0L;
    public String verifyStatus = "";
    public String errorMessage = "";
    public String failedFileName = "";
    public String expectedHash = "";
    public String actualHash = "";
    public String technicalDetail = "";
    public String payloadJson = "";
    public int attempts = 0;
    public boolean resumable = false;
    public long createdAtMs = 0L;
    public long updatedAtMs = 0L;

    public boolean isActive() {
        return status == TaskStatus.QUEUED
                || status == TaskStatus.DOWNLOADING
                || status == TaskStatus.VERIFYING
                || status == TaskStatus.INSTALLING;
    }

    public boolean canPause() {
        return resumable && (status == TaskStatus.DOWNLOADING
                || status == TaskStatus.QUEUED
                || status == TaskStatus.VERIFYING);
    }

    public boolean canResume() {
        return resumable && status == TaskStatus.PAUSED;
    }

    public boolean canRetry() {
        return (status == TaskStatus.FAILED || status == TaskStatus.CANCELLED)
                && (type != TaskType.FILE_IMPORT || (payloadJson != null && !payloadJson.isEmpty()));
    }

    public boolean canCancel() {
        return isActive() || status == TaskStatus.PAUSED;
    }

    public boolean canRemove() {
        return !isActive();
    }

    public boolean hasErrorOrSha1Details() {
        return (errorMessage != null && !errorMessage.isEmpty())
                || (expectedHash != null && !expectedHash.isEmpty())
                || (actualHash != null && !actualHash.isEmpty())
                || (technicalDetail != null && !technicalDetail.isEmpty());
    }

    public TaskItem copy() {
        TaskItem c = new TaskItem();
        c.id = id;
        c.type = type;
        c.title = title;
        c.fileName = fileName;
        c.status = status;
        c.progressPercent = progressPercent;
        c.bytesDownloaded = bytesDownloaded;
        c.totalBytes = totalBytes;
        c.speedBytesPerSec = speedBytesPerSec;
        c.verifyStatus = verifyStatus;
        c.errorMessage = errorMessage;
        c.failedFileName = failedFileName;
        c.expectedHash = expectedHash;
        c.actualHash = actualHash;
        c.technicalDetail = technicalDetail;
        c.payloadJson = payloadJson;
        c.attempts = attempts;
        c.resumable = resumable;
        c.createdAtMs = createdAtMs;
        c.updatedAtMs = updatedAtMs;
        return c;
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", safe(id));
        o.addProperty("type", type != null ? type.name() : TaskType.MINECRAFT_INSTALL.name());
        o.addProperty("title", safe(title));
        o.addProperty("fileName", safe(fileName));
        o.addProperty("status", status != null ? status.name() : TaskStatus.QUEUED.name());
        o.addProperty("progressPercent", clampPercent(progressPercent));
        o.addProperty("bytesDownloaded", Math.max(0L, bytesDownloaded));
        o.addProperty("totalBytes", totalBytes);
        o.addProperty("speedBytesPerSec", Math.max(0L, speedBytesPerSec));
        o.addProperty("verifyStatus", safe(verifyStatus));
        o.addProperty("errorMessage", safe(errorMessage));
        o.addProperty("failedFileName", safe(failedFileName));
        o.addProperty("expectedHash", safe(expectedHash));
        o.addProperty("actualHash", safe(actualHash));
        o.addProperty("technicalDetail", safe(technicalDetail));
        o.addProperty("payloadJson", safe(payloadJson));
        o.addProperty("attempts", Math.max(0, attempts));
        o.addProperty("resumable", resumable);
        o.addProperty("createdAtMs", createdAtMs);
        o.addProperty("updatedAtMs", updatedAtMs);
        return o;
    }

    public static TaskItem fromJson(JsonObject o) {
        if (o == null) return null;
        TaskItem t = new TaskItem();
        t.id = getString(o, "id", "");
        t.type = TaskType.fromString(getString(o, "type", TaskType.MINECRAFT_INSTALL.name()));
        t.title = getString(o, "title", "");
        t.fileName = getString(o, "fileName", "");
        t.status = TaskStatus.fromString(getString(o, "status", TaskStatus.QUEUED.name()));
        t.progressPercent = clampPercent(getInt(o, "progressPercent", 0));
        t.bytesDownloaded = Math.max(0L, getLong(o, "bytesDownloaded", 0L));
        t.totalBytes = getLong(o, "totalBytes", -1L);
        t.speedBytesPerSec = Math.max(0L, getLong(o, "speedBytesPerSec", 0L));
        t.verifyStatus = getString(o, "verifyStatus", "");
        t.errorMessage = getString(o, "errorMessage", "");
        t.failedFileName = getString(o, "failedFileName", "");
        t.expectedHash = getString(o, "expectedHash", "");
        t.actualHash = getString(o, "actualHash", "");
        t.technicalDetail = getString(o, "technicalDetail", "");
        t.payloadJson = getString(o, "payloadJson", "");
        t.attempts = Math.max(0, getInt(o, "attempts", 0));
        t.resumable = getBoolean(o, "resumable", false);
        t.createdAtMs = getLong(o, "createdAtMs", 0L);
        t.updatedAtMs = getLong(o, "updatedAtMs", 0L);
        return t;
    }

    public static int clampPercent(int pct) {
        return Math.max(0, Math.min(100, pct));
    }

    public static String formatBytes(long bytes) {
        if (bytes < 0L) return "—";
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    public static String formatSpeed(long bytesPerSec) {
        if (bytesPerSec <= 0L) return "";
        return formatBytes(bytesPerSec) + "/s";
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }

    private static String getString(JsonObject o, String key, String fallback) {
        if (!o.has(key) || o.get(key).isJsonNull()) return fallback;
        try {
            return o.get(key).getAsString();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int getInt(JsonObject o, String key, int fallback) {
        if (!o.has(key) || o.get(key).isJsonNull()) return fallback;
        try {
            return o.get(key).getAsInt();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static long getLong(JsonObject o, String key, long fallback) {
        if (!o.has(key) || o.get(key).isJsonNull()) return fallback;
        try {
            return o.get(key).getAsLong();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static boolean getBoolean(JsonObject o, String key, boolean fallback) {
        if (!o.has(key) || o.get(key).isJsonNull()) return fallback;
        try {
            return o.get(key).getAsBoolean();
        } catch (Exception ignored) {
            return fallback;
        }
    }
}
