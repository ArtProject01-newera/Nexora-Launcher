package com.nexora.launcher.runtime;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.nexora.launcher.tasks.TaskItem;
import com.nexora.launcher.tasks.TaskManager;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Persistent AndroidX WorkManager worker executing NEXORA component downloads & extractions
 * strictly off the Main Thread.
 *
 * Survives leaving the Installer screen, pressing Home, Activity recreation, and low-memory trims.
 * Cooperatively stops in onStopped() so resumable .part archives are safely preserved.
 */
public class ComponentInstallWorker extends Worker {

    public static final String KEY_ONLY_COMPONENT_ID = "only_component_id";
    public static final String KEY_RESULT_MESSAGE = "result_message";
    public static final String KEY_PROGRESS_PERCENT = "progress_percent";
    public static final String KEY_ACTIVE_COMPONENT = "active_component";
    public static final String KEY_ACTIVE_STAGE = "active_stage";

    private volatile AtomicBoolean activeCancelFlag;

    public ComponentInstallWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context appCtx = getApplicationContext();
        ComponentInstallCoordinator coordinator = ComponentInstallCoordinator.getInstance(appCtx);
        if (!coordinator.tryMarkRunning()) {
            return Result.success(new Data.Builder()
                    .putString(KEY_RESULT_MESSAGE, "Instalasi sudah berjalan.")
                    .build());
        }

        AtomicBoolean cancelFlag = coordinator.getCancelFlag();
        this.activeCancelFlag = cancelFlag;
        String onlyIdRaw = getInputData().getString(KEY_ONLY_COMPONENT_ID);
        String onlyComponentId = (onlyIdRaw != null && !onlyIdRaw.isEmpty()) ? onlyIdRaw : null;
        TaskManager taskManager = TaskManager.getInstance(appCtx);
        String trackedTaskKey = onlyComponentId != null ? onlyComponentId : "bundle";

        final boolean[] succeededBox = new boolean[]{false};
        final String[] finalMessageBox = new String[]{""};
        final String[] lastActiveName = new String[]{
                onlyComponentId != null ? onlyComponentId : "Java Runtime & Components"
        };

        try {
            ComponentInstallerManager manager = new ComponentInstallerManager(appCtx);
            List<ComponentInstallerManager.ComponentState> initialStates = manager.inspectAll();
            taskManager.upsertJavaRuntimeTask(
                    trackedTaskKey,
                    onlyComponentId != null ? ("Component: " + onlyComponentId) : "Java Runtime & Components",
                    "",
                    TaskItem.TaskStatus.QUEUED,
                    ComponentInstallerManager.computeOverallPercent(initialStates),
                    "Preparing component queue...",
                    "",
                    ""
            );

            coordinator.publishProgress(new ComponentInstallCoordinator.InstallSnapshot(
                    ComponentInstallerManager.snapshotStates(initialStates),
                    "",
                    "",
                    "preparing",
                    ComponentInstallerManager.computeDownloadPercent(initialStates),
                    0,
                    0,
                    0,
                    ComponentInstallerManager.computeOverallPercent(initialStates),
                    "Menyiapkan antrean komponen...",
                    true,
                    false,
                    false,
                    false
            ));

            manager.installPending(initialStates, onlyComponentId, cancelFlag, new ComponentInstallerManager.DetailedInstallListener() {
                @Override
                public void onDetailedProgress(
                        List<ComponentInstallerManager.ComponentState> states,
                        String activeComponentId,
                        String activeComponentName,
                        String activeStage,
                        int downloadPercent,
                        int verifyPercent,
                        int extractPercent,
                        int installPercent,
                        int overallPercent,
                        String message
                ) {
                    coordinator.publishProgress(new ComponentInstallCoordinator.InstallSnapshot(
                            states,
                            activeComponentId,
                            activeComponentName,
                            activeStage,
                            downloadPercent,
                            verifyPercent,
                            extractPercent,
                            installPercent,
                            overallPercent,
                            message,
                            true,
                            false,
                            false,
                            false
                    ));
                    setProgressAsync(new Data.Builder()
                            .putInt(KEY_PROGRESS_PERCENT, overallPercent)
                            .putString(KEY_ACTIVE_COMPONENT, activeComponentName != null ? activeComponentName : "")
                            .putString(KEY_ACTIVE_STAGE, activeStage != null ? activeStage : "")
                            .build());
                    if (activeComponentName != null && !activeComponentName.isEmpty()) {
                        lastActiveName[0] = activeComponentName;
                    }
                    TaskItem.TaskStatus stageStatus = mapComponentStage(activeStage);
                    taskManager.upsertJavaRuntimeTask(
                            trackedTaskKey,
                            onlyComponentId != null ? lastActiveName[0] : "Java Runtime & Components",
                            activeComponentName != null ? activeComponentName : "",
                            stageStatus,
                            overallPercent,
                            message != null ? message : "",
                            "",
                            ""
                    );
                }

                @Override
                public void onStateUpdated(List<ComponentInstallerManager.ComponentState> states, int downloadPercent, int overallPercent, String message) {
                    onDetailedProgress(states, "", "", "running", downloadPercent, 0, 0, overallPercent, overallPercent, message);
                }

                @Override
                public void onFinished(List<ComponentInstallerManager.ComponentState> states, boolean allSucceeded, String message) {
                    succeededBox[0] = allSucceeded;
                    finalMessageBox[0] = message != null ? message : "";
                    boolean wasCancelled = cancelFlag.get() || isStopped();
                    int dlPct = ComponentInstallerManager.computeDownloadPercent(states);
                    int overall = ComponentInstallerManager.computeOverallPercent(states);
                    if (allSucceeded && ComponentInstallerManager.areAllMandatoryInstalled(states)) {
                        overall = 100;
                    }
                    coordinator.publishProgress(new ComponentInstallCoordinator.InstallSnapshot(
                            states,
                            "",
                            "",
                            wasCancelled ? "paused" : (allSucceeded ? "done" : "error"),
                            dlPct,
                            allSucceeded ? 100 : 0,
                            allSucceeded ? 100 : 0,
                            allSucceeded ? 100 : overall,
                            overall,
                            finalMessageBox[0],
                            false,
                            true,
                            allSucceeded,
                            wasCancelled
                    ));
                    TaskItem.TaskStatus endStatus = wasCancelled
                            ? TaskItem.TaskStatus.PAUSED
                            : (allSucceeded ? TaskItem.TaskStatus.COMPLETED : TaskItem.TaskStatus.FAILED);
                    taskManager.upsertJavaRuntimeTask(
                            trackedTaskKey,
                            onlyComponentId != null ? lastActiveName[0] : "Java Runtime & Components",
                            lastActiveName[0],
                            endStatus,
                            overall,
                            allSucceeded ? "Verified" : (wasCancelled ? "Paused — ready to resume" : "Verification/Download failed"),
                            (allSucceeded || wasCancelled) ? "" : finalMessageBox[0],
                            (allSucceeded || wasCancelled) ? "" : finalMessageBox[0]
                    );
                }
            });

            Data out = new Data.Builder()
                    .putString(KEY_RESULT_MESSAGE, finalMessageBox[0])
                    .build();
            if (cancelFlag.get() || isStopped()) {
                return Result.success(out);
            }
            return succeededBox[0] ? Result.success(out) : Result.failure(out);
        } catch (Throwable err) {
            boolean oom = err instanceof OutOfMemoryError;
            String msg = oom
                    ? "Memori perangkat tidak mencukupi (OOM) saat memasang komponen. Tutup aplikasi lain lalu coba lagi."
                    : (err.getMessage() != null ? err.getMessage() : "Kesalahan instalasi background");
            coordinator.publishProgress(new ComponentInstallCoordinator.InstallSnapshot(
                    coordinator.getLatestSnapshot() != null
                            ? coordinator.getLatestSnapshot().states
                            : null,
                    "",
                    "",
                    "error",
                    coordinator.getLatestSnapshot() != null ? coordinator.getLatestSnapshot().downloadPercent : 0,
                    0,
                    0,
                    coordinator.getLatestSnapshot() != null ? coordinator.getLatestSnapshot().installPercent : 0,
                    coordinator.getLatestSnapshot() != null ? coordinator.getLatestSnapshot().overallPercent : 0,
                    msg,
                    false,
                    true,
                    false,
                    false
            ));
            taskManager.upsertJavaRuntimeTask(
                    trackedTaskKey,
                    onlyComponentId != null ? lastActiveName[0] : "Java Runtime & Components",
                    lastActiveName[0],
                    TaskItem.TaskStatus.FAILED,
                    coordinator.getLatestSnapshot() != null ? coordinator.getLatestSnapshot().overallPercent : 0,
                    "Failed",
                    msg,
                    msg
            );
            return Result.failure(new Data.Builder().putString(KEY_RESULT_MESSAGE, msg).build());
        } finally {
            coordinator.markStopped();
        }
    }

    private static TaskItem.TaskStatus mapComponentStage(String stage) {
        if (stage == null) return TaskItem.TaskStatus.DOWNLOADING;
        if ("verifying".equalsIgnoreCase(stage) || "verify".equalsIgnoreCase(stage)) {
            return TaskItem.TaskStatus.VERIFYING;
        }
        if ("extracting".equalsIgnoreCase(stage) || "extract".equalsIgnoreCase(stage)
                || "installing".equalsIgnoreCase(stage) || "install".equalsIgnoreCase(stage)) {
            return TaskItem.TaskStatus.INSTALLING;
        }
        if ("paused".equalsIgnoreCase(stage)) return TaskItem.TaskStatus.PAUSED;
        if ("done".equalsIgnoreCase(stage) || "completed".equalsIgnoreCase(stage)) {
            return TaskItem.TaskStatus.COMPLETED;
        }
        if ("error".equalsIgnoreCase(stage) || "failed".equalsIgnoreCase(stage)) {
            return TaskItem.TaskStatus.FAILED;
        }
        return TaskItem.TaskStatus.DOWNLOADING;
    }

    @Override
    public void onStopped() {
        super.onStopped();
        AtomicBoolean flag = this.activeCancelFlag;
        if (flag != null) {
            flag.set(true);
        }
    }
}
