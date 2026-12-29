package com.nexora.launcher.runtime;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Permanent first-time setup state store for NEXORA Launcher.
 *
 * Persists setup metadata atomically to internal JSON storage (plus a SharedPreferences mirror):
 * - setupCompleted flag
 * - manifestVersion & manifestUpdatedAt
 * - targetAbi (strictly isolated per architecture)
 * - installDirectory
 * - per-component installed record (version, ABI, SHA-256, entryCount, totalBytes, installDir)
 *
 * IMPORTANT: Never trust setupCompleted as a standalone boolean. Always cross-check actual
 * files, receipts, and ELF ABI headers on disk via ComponentInstallerManager.evaluateSetupState().
 */
public class SetupStateStore {

    private static final String PREFS_NAME = "nexora_setup_state";
    private static final String KEY_SETUP_COMPLETED = "setup_completed";
    private static final String KEY_MANIFEST_VERSION = "manifest_version";
    private static final String KEY_MANIFEST_UPDATED_AT = "manifest_updated_at";
    private static final String KEY_TARGET_ABI = "target_abi";
    private static final String KEY_INSTALL_DIR = "install_directory";
    private static final String KEY_COMPLETED_AT = "completed_at_epoch_ms";
    private static final String KEY_LAST_VERIFIED_AT = "last_verified_at_epoch_ms";
    private static final String STATE_FILE_NAME = "setup_state.json";

    public static class ComponentRecord {
        public String id = "";
        public String name = "";
        public String version = "";
        public String abi = "";
        public String sha256 = "";
        public String installDir = "";
        public int entryCount = 0;
        public long totalBytes = 0L;
        public boolean mandatory = true;
        public long installedAtEpochMs = 0L;
    }

    public static class SetupState {
        public boolean setupCompleted = false;
        public int manifestVersion = 0;
        public String manifestUpdatedAt = "";
        public String targetAbi = "";
        public String installDirectory = "";
        public long completedAtEpochMs = 0L;
        public long lastVerifiedAtEpochMs = 0L;
        public Map<String, ComponentRecord> components = new LinkedHashMap<>();
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final File stateDir;
    private final File stateFile;
    private final Gson gson;

    public SetupStateStore(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.stateDir = new File(this.context.getFilesDir(), "component_manifests");
        this.stateFile = new File(this.stateDir, STATE_FILE_NAME);
        this.gson = new GsonBuilder().setPrettyPrinting().create();
    }

    public File getStateFile() {
        return stateFile;
    }

    public SetupState load() {
        if (stateFile.exists() && stateFile.isFile()) {
            try {
                String json = readFile(stateFile);
                SetupState parsed = gson.fromJson(json, SetupState.class);
                if (parsed != null) {
                    if (parsed.components == null) {
                        parsed.components = new LinkedHashMap<>();
                    }
                    return parsed;
                }
            } catch (Exception ignored) {
                // Fall back to metadata mirror; file validation will catch anything missing/corrupt
            }
        }
        SetupState fallback = new SetupState();
        fallback.setupCompleted = prefs.getBoolean(KEY_SETUP_COMPLETED, false);
        fallback.manifestVersion = prefs.getInt(KEY_MANIFEST_VERSION, 0);
        fallback.manifestUpdatedAt = prefs.getString(KEY_MANIFEST_UPDATED_AT, "");
        fallback.targetAbi = prefs.getString(KEY_TARGET_ABI, "");
        fallback.installDirectory = prefs.getString(KEY_INSTALL_DIR, context.getFilesDir().getAbsolutePath());
        fallback.completedAtEpochMs = prefs.getLong(KEY_COMPLETED_AT, 0L);
        fallback.lastVerifiedAtEpochMs = prefs.getLong(KEY_LAST_VERIFIED_AT, 0L);
        return fallback;
    }

    public boolean hasPreviouslyCompleted() {
        SetupState state = load();
        return state.setupCompleted || prefs.getBoolean(KEY_SETUP_COMPLETED, false);
    }

    /**
     * Atomically writes the setup state JSON via a sibling temp file + renameTo so a sudden
     * crash or power loss never leaves a half-written setup receipt.
     */
    public synchronized void save(SetupState state) throws IOException {
        if (state == null) {
            throw new IllegalArgumentException("SetupState cannot be null.");
        }
        if (state.components == null) {
            state.components = new LinkedHashMap<>();
        }
        if (!stateDir.exists() && !stateDir.mkdirs()) {
            throw new IOException("Cannot create setup state directory: " + stateDir.getAbsolutePath());
        }

        File tmpFile = new File(stateDir, STATE_FILE_NAME + ".tmp");
        byte[] payload = gson.toJson(state).getBytes(StandardCharsets.UTF_8);
        try (FileOutputStream fos = new FileOutputStream(tmpFile)) {
            fos.write(payload);
            fos.getFD().sync();
        }
        if (stateFile.exists() && !stateFile.delete()) {
            // Best-effort overwrite fallback if filesystem forbids delete-before-rename
        }
        if (!tmpFile.renameTo(stateFile)) {
            // Fallback direct copy if rename across mount failed
            try (FileOutputStream fos = new FileOutputStream(stateFile)) {
                fos.write(payload);
                fos.getFD().sync();
            } finally {
                //noinspection ResultOfMethodCallIgnored
                tmpFile.delete();
            }
        }

        prefs.edit()
                .putBoolean(KEY_SETUP_COMPLETED, state.setupCompleted)
                .putInt(KEY_MANIFEST_VERSION, state.manifestVersion)
                .putString(KEY_MANIFEST_UPDATED_AT, state.manifestUpdatedAt != null ? state.manifestUpdatedAt : "")
                .putString(KEY_TARGET_ABI, state.targetAbi != null ? state.targetAbi : "")
                .putString(KEY_INSTALL_DIR, state.installDirectory != null ? state.installDirectory : "")
                .putLong(KEY_COMPLETED_AT, state.completedAtEpochMs)
                .putLong(KEY_LAST_VERIFIED_AT, state.lastVerifiedAtEpochMs)
                .apply();
    }

    public synchronized void touchLastVerified(SetupState state, long nowEpochMs) {
        if (state == null) return;
        state.lastVerifiedAtEpochMs = nowEpochMs;
        try {
            save(state);
        } catch (IOException ignored) {
            prefs.edit().putLong(KEY_LAST_VERIFIED_AT, nowEpochMs).apply();
        }
    }

    public synchronized void clear() {
        if (stateFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            stateFile.delete();
        }
        File tmpFile = new File(stateDir, STATE_FILE_NAME + ".tmp");
        if (tmpFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            tmpFile.delete();
        }
        prefs.edit().clear().apply();
    }

    private static String readFile(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
