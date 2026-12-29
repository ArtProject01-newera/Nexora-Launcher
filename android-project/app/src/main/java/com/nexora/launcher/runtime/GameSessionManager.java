package com.nexora.launcher.runtime;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Process-scoped state coordinator for persistent Minecraft Java game sessions.
 *
 * Strictly decouples UI Activity lifecycles (MainActivity, GameplayActivity) from the
 * active game runtime lifecycle:
 * - Entering onPause / onStop / Home / Discord / Browser / screen-off NEVER stops the session.
 * - Persists lightweight session metadata & PID so the launcher accurately detects
 *   KILLED_BY_SYSTEM if Android terminates the process under extreme RAM pressure.
 * - Tracks surface attachment, renderer preservation, and Android trim-memory levels.
 */
public class GameSessionManager {

    private static final String PREFS_NAME = "nexora_game_session";
    private static final String KEY_STATE = "state";
    private static final String KEY_VERSION = "version_id";
    private static final String KEY_ACCOUNT = "account_name";
    private static final String KEY_JAVA = "java_major";
    private static final String KEY_ABI = "abi";
    private static final String KEY_RENDERER = "renderer";
    private static final String KEY_MIN_RAM = "min_ram_mb";
    private static final String KEY_MAX_RAM = "max_ram_mb";
    private static final String KEY_START_MS = "start_ms";
    private static final String KEY_PID = "pid";
    private static final String KEY_NATIVE_ATTACHED = "native_attached";

    public enum SessionState {
        IDLE,
        STARTING,
        RUNNING_FOREGROUND,
        RUNNING_BACKGROUND,
        STOPPING,
        STOPPED,
        ERROR,
        KILLED_BY_SYSTEM
    }

    public enum RendererState {
        UNINITIALIZED,
        ACTIVE_ATTACHED,
        DETACHED_BACKGROUND,
        RESTORING,
        RELEASED
    }

    public interface SessionStore {
        void save(SessionSnapshot snapshot);
        SessionSnapshot load();
        void clear();
    }

    public interface Listener {
        void onSessionChanged(SessionSnapshot snapshot);
        void onMemoryPressure(int level, String advisory);
    }

    public interface StopDelegate {
        void onStopRequested(String reason);
    }

    public static final class SessionSnapshot {
        public final SessionState state;
        public final RendererState rendererState;
        public final String versionId;
        public final String accountName;
        public final int javaMajor;
        public final String abi;
        public final String rendererName;
        public final int minRamMb;
        public final int maxRamMb;
        public final long startedAtMs;
        public final long lastForegroundAtMs;
        public final int processId;
        public final int lastTrimLevel;
        public final boolean nativeRuntimeAttached;
        public final String statusDetail;

        public SessionSnapshot(
                SessionState state,
                RendererState rendererState,
                String versionId,
                String accountName,
                int javaMajor,
                String abi,
                String rendererName,
                int minRamMb,
                int maxRamMb,
                long startedAtMs,
                long lastForegroundAtMs,
                int processId,
                int lastTrimLevel,
                boolean nativeRuntimeAttached,
                String statusDetail
        ) {
            this.state = state != null ? state : SessionState.IDLE;
            this.rendererState = rendererState != null ? rendererState : RendererState.UNINITIALIZED;
            this.versionId = versionId != null ? versionId : "";
            this.accountName = accountName != null ? accountName : "";
            this.javaMajor = javaMajor;
            this.abi = abi != null ? abi : "";
            this.rendererName = rendererName != null ? rendererName : "";
            this.minRamMb = minRamMb;
            this.maxRamMb = maxRamMb;
            this.startedAtMs = startedAtMs;
            this.lastForegroundAtMs = lastForegroundAtMs;
            this.processId = processId;
            this.lastTrimLevel = lastTrimLevel;
            this.nativeRuntimeAttached = nativeRuntimeAttached;
            this.statusDetail = statusDetail != null ? statusDetail : "";
        }

        public boolean isActive() {
            return state == SessionState.STARTING
                    || state == SessionState.RUNNING_FOREGROUND
                    || state == SessionState.RUNNING_BACKGROUND;
        }

        public boolean isInBackground() {
            return state == SessionState.RUNNING_BACKGROUND;
        }

        public long getElapsedMs(long nowMs) {
            if (startedAtMs <= 0L) return 0L;
            return Math.max(0L, nowMs - startedAtMs);
        }

        public static SessionSnapshot idle() {
            return new SessionSnapshot(
                    SessionState.IDLE,
                    RendererState.UNINITIALIZED,
                    "",
                    "",
                    0,
                    "",
                    "",
                    0,
                    0,
                    0L,
                    0L,
                    0,
                    0,
                    false,
                    "No active game session"
            );
        }
    }

    private final SessionStore store;
    private final int currentPid;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();

    private SessionSnapshot current = SessionSnapshot.idle();
    private StopDelegate stopDelegate;

    public GameSessionManager(Context context) {
        this(new SharedPrefsSessionStore(context.getApplicationContext()), Process.myPid());
    }

    /**
     * JVM-testable constructor with injectable store and process ID.
     */
    public GameSessionManager(SessionStore store, int currentPid) {
        this.store = store;
        this.currentPid = currentPid;
        recoverPreviousSessionIfNeeded();
    }

    private void recoverPreviousSessionIfNeeded() {
        if (store == null) return;
        SessionSnapshot saved = store.load();
        if (saved == null) return;
        if (saved.isActive() && saved.processId > 0 && saved.processId != currentPid) {
            // Android terminated the previous game process while it was active/backgrounded.
            current = new SessionSnapshot(
                    SessionState.KILLED_BY_SYSTEM,
                    RendererState.RELEASED,
                    saved.versionId,
                    saved.accountName,
                    saved.javaMajor,
                    saved.abi,
                    saved.rendererName,
                    saved.minRamMb,
                    saved.maxRamMb,
                    saved.startedAtMs,
                    saved.lastForegroundAtMs,
                    saved.processId,
                    saved.lastTrimLevel,
                    false,
                    "Previous Minecraft session (PID " + saved.processId + ") was stopped by Android."
            );
            store.clear();
        }
    }

    public void addListener(Listener listener) {
        if (listener == null) return;
        listeners.add(listener);
        listener.onSessionChanged(getSnapshot());
    }

    public void removeListener(Listener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public void setStopDelegate(StopDelegate delegate) {
        synchronized (lock) {
            this.stopDelegate = delegate;
        }
    }

    public SessionSnapshot getSnapshot() {
        synchronized (lock) {
            return current;
        }
    }

    public boolean isSessionActive() {
        return getSnapshot().isActive();
    }

    public void startSession(
            String versionId,
            String accountName,
            int javaMajor,
            String abi,
            String rendererName,
            int minRamMb,
            int maxRamMb,
            boolean nativeRuntimeAttached,
            String detail
    ) {
        long now = System.currentTimeMillis();
        SessionSnapshot next = new SessionSnapshot(
                SessionState.STARTING,
                RendererState.UNINITIALIZED,
                versionId,
                accountName,
                javaMajor,
                abi,
                rendererName,
                minRamMb,
                maxRamMb,
                now,
                now,
                currentPid,
                0,
                nativeRuntimeAttached,
                detail != null ? detail : "Starting Minecraft runtime…"
        );
        updateState(next, true);
    }

    public void markRunningForeground(String detail) {
        SessionSnapshot next;
        synchronized (lock) {
            if (!current.isActive()) return;
            long now = System.currentTimeMillis();
            next = new SessionSnapshot(
                    SessionState.RUNNING_FOREGROUND,
                    current.rendererState == RendererState.DETACHED_BACKGROUND
                            ? RendererState.RESTORING
                            : current.rendererState,
                    current.versionId,
                    current.accountName,
                    current.javaMajor,
                    current.abi,
                    current.rendererName,
                    current.minRamMb,
                    current.maxRamMb,
                    current.startedAtMs > 0L ? current.startedAtMs : now,
                    now,
                    currentPid,
                    current.lastTrimLevel,
                    current.nativeRuntimeAttached,
                    detail != null ? detail : "Minecraft running"
            );
            current = next;
        }
        persistAndNotify(next, true);
    }

    /**
     * Called when GameplayActivity or MainActivity leaves the foreground (Home, Discord, Browser, screen-off).
     * Never stops or restarts the JVM or game session.
     */
    public void markRunningBackground(String reason) {
        SessionSnapshot next;
        synchronized (lock) {
            if (!current.isActive()) return;
            next = new SessionSnapshot(
                    SessionState.RUNNING_BACKGROUND,
                    current.rendererState == RendererState.ACTIVE_ATTACHED
                            ? RendererState.DETACHED_BACKGROUND
                            : current.rendererState,
                    current.versionId,
                    current.accountName,
                    current.javaMajor,
                    current.abi,
                    current.rendererName,
                    current.minRamMb,
                    current.maxRamMb,
                    current.startedAtMs,
                    current.lastForegroundAtMs,
                    currentPid,
                    current.lastTrimLevel,
                    current.nativeRuntimeAttached,
                    reason != null ? reason : "Running in background — session preserved"
            );
            current = next;
        }
        persistAndNotify(next, true);
    }

    public void updateRendererState(RendererState rendererState, String detail) {
        SessionSnapshot next;
        synchronized (lock) {
            if (!current.isActive() && rendererState != RendererState.RELEASED) return;
            next = new SessionSnapshot(
                    current.state,
                    rendererState,
                    current.versionId,
                    current.accountName,
                    current.javaMajor,
                    current.abi,
                    current.rendererName,
                    current.minRamMb,
                    current.maxRamMb,
                    current.startedAtMs,
                    current.lastForegroundAtMs,
                    current.processId,
                    current.lastTrimLevel,
                    current.nativeRuntimeAttached,
                    detail != null ? detail : current.statusDetail
            );
            current = next;
        }
        persistAndNotify(next, false);
    }

    public void setNativeRuntimeAttached(boolean attached, String detail) {
        SessionSnapshot next;
        synchronized (lock) {
            next = new SessionSnapshot(
                    current.state,
                    current.rendererState,
                    current.versionId,
                    current.accountName,
                    current.javaMajor,
                    current.abi,
                    current.rendererName,
                    current.minRamMb,
                    current.maxRamMb,
                    current.startedAtMs,
                    current.lastForegroundAtMs,
                    current.processId,
                    current.lastTrimLevel,
                    attached,
                    detail != null ? detail : current.statusDetail
            );
            current = next;
        }
        persistAndNotify(next, current.isActive());
    }

    /**
     * Records Android memory-trim signals safely without terminating or restarting the JVM.
     */
    public void onSystemMemoryTrim(int trimLevel) {
        String advisory;
        if (trimLevel >= 80) { // TRIM_MEMORY_COMPLETE
            advisory = "Critical RAM pressure — Android may stop background processes. Save your world.";
        } else if (trimLevel >= 60) { // TRIM_MEMORY_MODERATE
            advisory = "High RAM pressure — consider closing other apps to keep Minecraft alive.";
        } else if (trimLevel >= 15) { // TRIM_MEMORY_RUNNING_CRITICAL
            advisory = "Low RAM while running — releasing non-essential launcher caches only.";
        } else if (trimLevel >= 20) { // TRIM_MEMORY_UI_HIDDEN
            advisory = "Launcher UI hidden — keeping game runtime intact.";
        } else {
            advisory = "Memory pressure level " + trimLevel + " — session preserved.";
        }

        SessionSnapshot next;
        synchronized (lock) {
            next = new SessionSnapshot(
                    current.state,
                    current.rendererState,
                    current.versionId,
                    current.accountName,
                    current.javaMajor,
                    current.abi,
                    current.rendererName,
                    current.minRamMb,
                    current.maxRamMb,
                    current.startedAtMs,
                    current.lastForegroundAtMs,
                    current.processId,
                    trimLevel,
                    current.nativeRuntimeAttached,
                    current.isActive() ? advisory : current.statusDetail
            );
            current = next;
        }
        persistAndNotify(next, current.isActive());
        for (Listener l : listeners) {
            l.onMemoryPressure(trimLevel, advisory);
        }
    }

    public void requestStop(String reason) {
        StopDelegate delegate;
        SessionSnapshot next;
        synchronized (lock) {
            if (!current.isActive()) return;
            delegate = this.stopDelegate;
            next = new SessionSnapshot(
                    SessionState.STOPPING,
                    RendererState.RELEASED,
                    current.versionId,
                    current.accountName,
                    current.javaMajor,
                    current.abi,
                    current.rendererName,
                    current.minRamMb,
                    current.maxRamMb,
                    current.startedAtMs,
                    current.lastForegroundAtMs,
                    current.processId,
                    current.lastTrimLevel,
                    current.nativeRuntimeAttached,
                    reason != null ? reason : "Stopping Minecraft session…"
            );
            current = next;
        }
        persistAndNotify(next, true);
        if (delegate != null) {
            delegate.onStopRequested(reason != null ? reason : "User stopped game");
        }
    }

    public void markStopped(String reason) {
        SessionSnapshot next;
        synchronized (lock) {
            next = new SessionSnapshot(
                    SessionState.STOPPED,
                    RendererState.RELEASED,
                    current.versionId,
                    current.accountName,
                    current.javaMajor,
                    current.abi,
                    current.rendererName,
                    current.minRamMb,
                    current.maxRamMb,
                    current.startedAtMs,
                    current.lastForegroundAtMs,
                    0,
                    0,
                    false,
                    reason != null ? reason : "Game session stopped"
            );
            current = next;
        }
        if (store != null) store.clear();
        for (Listener l : listeners) {
            l.onSessionChanged(next);
        }
    }

    public void markError(String errorMessage) {
        SessionSnapshot next;
        synchronized (lock) {
            next = new SessionSnapshot(
                    SessionState.ERROR,
                    RendererState.RELEASED,
                    current.versionId,
                    current.accountName,
                    current.javaMajor,
                    current.abi,
                    current.rendererName,
                    current.minRamMb,
                    current.maxRamMb,
                    current.startedAtMs,
                    current.lastForegroundAtMs,
                    0,
                    current.lastTrimLevel,
                    false,
                    errorMessage != null ? errorMessage : "Runtime error"
            );
            current = next;
        }
        if (store != null) store.clear();
        for (Listener l : listeners) {
            l.onSessionChanged(next);
        }
    }

    public void resetToIdle() {
        SessionSnapshot next = SessionSnapshot.idle();
        synchronized (lock) {
            current = next;
        }
        if (store != null) store.clear();
        for (Listener l : listeners) {
            l.onSessionChanged(next);
        }
    }

    private void updateState(SessionSnapshot next, boolean persist) {
        synchronized (lock) {
            current = next;
        }
        persistAndNotify(next, persist);
    }

    private void persistAndNotify(SessionSnapshot next, boolean persist) {
        if (persist && store != null) {
            store.save(next);
        }
        for (Listener l : listeners) {
            l.onSessionChanged(next);
        }
    }

    public static String formatElapsed(long elapsedMs) {
        long totalSec = Math.max(0L, elapsedMs / 1000L);
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hours > 0) {
            return String.format(java.util.Locale.US, "%dh %02dm %02ds", hours, mins, secs);
        }
        return String.format(java.util.Locale.US, "%02d:%02d", mins, secs);
    }

    private static final class SharedPrefsSessionStore implements SessionStore {
        private final SharedPreferences prefs;

        SharedPrefsSessionStore(Context appContext) {
            this.prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        }

        @Override
        public void save(SessionSnapshot s) {
            prefs.edit()
                    .putString(KEY_STATE, s.state.name())
                    .putString(KEY_VERSION, s.versionId)
                    .putString(KEY_ACCOUNT, s.accountName)
                    .putInt(KEY_JAVA, s.javaMajor)
                    .putString(KEY_ABI, s.abi)
                    .putString(KEY_RENDERER, s.rendererName)
                    .putInt(KEY_MIN_RAM, s.minRamMb)
                    .putInt(KEY_MAX_RAM, s.maxRamMb)
                    .putLong(KEY_START_MS, s.startedAtMs)
                    .putInt(KEY_PID, s.processId)
                    .putBoolean(KEY_NATIVE_ATTACHED, s.nativeRuntimeAttached)
                    .apply();
        }

        @Override
        public SessionSnapshot load() {
            String rawState = prefs.getString(KEY_STATE, null);
            if (rawState == null) return null;
            SessionState state;
            try {
                state = SessionState.valueOf(rawState);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
            return new SessionSnapshot(
                    state,
                    RendererState.UNINITIALIZED,
                    prefs.getString(KEY_VERSION, ""),
                    prefs.getString(KEY_ACCOUNT, ""),
                    prefs.getInt(KEY_JAVA, 0),
                    prefs.getString(KEY_ABI, ""),
                    prefs.getString(KEY_RENDERER, ""),
                    prefs.getInt(KEY_MIN_RAM, 0),
                    prefs.getInt(KEY_MAX_RAM, 0),
                    prefs.getLong(KEY_START_MS, 0L),
                    0L,
                    prefs.getInt(KEY_PID, 0),
                    0,
                    prefs.getBoolean(KEY_NATIVE_ATTACHED, false),
                    ""
            );
        }

        @Override
        public void clear() {
            prefs.edit().clear().apply();
        }
    }
}
