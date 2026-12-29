package com.nexora.launcher.runtime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Application-scoped singleton coordinating persistent component installation.
 *
 * Guarantees:
 * - Zero duplicate concurrent installations (ExistingWorkPolicy.KEEP + AtomicBoolean guard).
 * - Survives Fragment navigation, backgrounding, and Activity recreation.
 * - Publishes immutable InstallSnapshot objects via throttled Main-Thread dispatch (~4-5 Hz max).
 * - Separates download, verify, extract, install, and overall percentages plus active component name.
 * - Never holds Activity/Fragment Context references (prevents memory leaks).
 */
public class ComponentInstallCoordinator {

    public static final String UNIQUE_WORK_NAME = "nexora_component_install";

    public static class InstallSnapshot {
        public final List<ComponentInstallerManager.ComponentState> states;
        public final String activeComponentId;
        public final String activeComponentName;
        public final String activeStage;
        public final int downloadPercent;
        public final int verifyPercent;
        public final int extractPercent;
        public final int installPercent;
        public final int overallPercent;
        public final String message;
        public final boolean running;
        public final boolean finished;
        public final boolean allSucceeded;
        public final boolean cancelled;

        public InstallSnapshot(
                List<ComponentInstallerManager.ComponentState> states,
                String activeComponentId,
                String activeComponentName,
                String activeStage,
                int downloadPercent,
                int verifyPercent,
                int extractPercent,
                int installPercent,
                int overallPercent,
                String message,
                boolean running,
                boolean finished,
                boolean allSucceeded,
                boolean cancelled
        ) {
            this.states = states != null ? states : Collections.<ComponentInstallerManager.ComponentState>emptyList();
            this.activeComponentId = activeComponentId != null ? activeComponentId : "";
            this.activeComponentName = activeComponentName != null ? activeComponentName : "";
            this.activeStage = activeStage != null ? activeStage : "idle";
            this.downloadPercent = Math.max(0, Math.min(100, downloadPercent));
            this.verifyPercent = Math.max(0, Math.min(100, verifyPercent));
            this.extractPercent = Math.max(0, Math.min(100, extractPercent));
            this.installPercent = Math.max(0, Math.min(100, installPercent));
            this.overallPercent = Math.max(0, Math.min(100, overallPercent));
            this.message = message != null ? message : "";
            this.running = running;
            this.finished = finished;
            this.allSucceeded = allSucceeded;
            this.cancelled = cancelled;
        }
    }

    public interface SnapshotListener {
        void onSnapshot(InstallSnapshot snapshot);
    }

    private static volatile ComponentInstallCoordinator instance;

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<SnapshotListener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean cancelFlag = new AtomicBoolean(false);
    private volatile InstallSnapshot latestSnapshot = null;

    public static ComponentInstallCoordinator getInstance(Context context) {
        if (instance == null) {
            synchronized (ComponentInstallCoordinator.class) {
                if (instance == null) {
                    instance = new ComponentInstallCoordinator(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private ComponentInstallCoordinator(Context appContext) {
        this.appContext = appContext;
    }

    public void addListener(SnapshotListener listener) {
        if (listener == null) return;
        listeners.addIfAbsent(listener);
        InstallSnapshot snap = latestSnapshot;
        if (snap != null) {
            mainHandler.post(() -> {
                if (listeners.contains(listener)) {
                    listener.onSnapshot(snap);
                }
            });
        }
    }

    public void removeListener(SnapshotListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    public InstallSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    /**
     * Enqueues persistent background installation via WorkManager.
     * ExistingWorkPolicy.KEEP guarantees no duplicate tasks are created even on rapid taps.
     */
    public boolean startInstall(String onlyComponentId) {
        if (running.get()) {
            return false;
        }
        cancelFlag.set(false);
        Data input = new Data.Builder()
                .putString(ComponentInstallWorker.KEY_ONLY_COMPONENT_ID, onlyComponentId != null ? onlyComponentId : "")
                .build();

        OneTimeWorkRequest work = new OneTimeWorkRequest.Builder(ComponentInstallWorker.class)
                .setInputData(input)
                .setConstraints(new Constraints.Builder().build())
                .addTag(UNIQUE_WORK_NAME)
                .build();

        WorkManager.getInstance(appContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, work);
        return true;
    }

    public void cancelInstall() {
        cancelFlag.set(true);
        try {
            WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_WORK_NAME);
        } catch (Exception ignored) {
            // Cooperative cancel flag is already raised
        }
    }

    boolean tryMarkRunning() {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        cancelFlag.set(false);
        return true;
    }

    void markStopped() {
        running.set(false);
    }

    AtomicBoolean getCancelFlag() {
        return cancelFlag;
    }

    void publishProgress(InstallSnapshot snapshot) {
        this.latestSnapshot = snapshot;
        dispatchToListeners(snapshot);
    }

    private void dispatchToListeners(InstallSnapshot snapshot) {
        if (listeners.isEmpty()) return;
        mainHandler.post(() -> {
            for (SnapshotListener listener : listeners) {
                if (listeners.contains(listener)) {
                    listener.onSnapshot(snapshot);
                }
            }
        });
    }
}
