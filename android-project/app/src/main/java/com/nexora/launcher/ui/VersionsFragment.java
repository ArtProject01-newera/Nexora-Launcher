package com.nexora.launcher.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.gson.JsonObject;
import com.nexora.launcher.MainActivity;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.minecraft.InstalledVersionStore;
import com.nexora.launcher.minecraft.VersionManifestService;
import com.nexora.launcher.runtime.JavaRuntimeManager;
import com.nexora.launcher.tasks.TaskItem;
import com.nexora.launcher.tasks.TaskManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Official Mojang Minecraft version browser integrated directly with NEXORA TaskManager
 * and AndroidX WorkManager so installs persist safely across screens and restarts.
 */
public class VersionsFragment extends Fragment implements TaskManager.TasksListener {

    private VersionManifestService manifestService;
    private JavaRuntimeManager runtimeManager;
    private InstalledVersionStore installedStore;
    private TaskManager taskManager;
    private VersionAdapter adapter;

    private TextView txtStatus;
    private TextView txtDetail;
    private TextView txtInstallProgress;
    private ProgressBar progressInstall;
    private MaterialButton btnRefresh;
    private MaterialButton btnRelease;
    private MaterialButton btnSnapshot;
    private MaterialButton btnAll;
    private MaterialButton btnInstall;
    private MaterialButton btnCancel;
    private MaterialButton btnOpenTasks;

    private String filterType = "release";
    private VersionManifestService.VersionEntry selectedEntry;
    private JsonObject selectedVersionJson;
    private TaskItem.TaskStatus lastSelectedTaskStatus;
    private String lastShownErrorKey = "";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_versions, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        manifestService = new VersionManifestService();
        runtimeManager = new JavaRuntimeManager(requireContext());
        installedStore = new InstalledVersionStore(NexoraApplication.getInstance().getFileManager());
        taskManager = TaskManager.getInstance(requireContext());

        txtStatus = view.findViewById(R.id.txt_versions_status);
        txtDetail = view.findViewById(R.id.txt_version_detail);
        txtInstallProgress = view.findViewById(R.id.txt_install_progress);
        progressInstall = view.findViewById(R.id.progress_install);
        btnRefresh = view.findViewById(R.id.btn_versions_refresh);
        btnRelease = view.findViewById(R.id.btn_filter_release);
        btnSnapshot = view.findViewById(R.id.btn_filter_snapshot);
        btnAll = view.findViewById(R.id.btn_filter_all);
        btnInstall = view.findViewById(R.id.btn_install_version);
        btnCancel = view.findViewById(R.id.btn_cancel_install);
        btnOpenTasks = view.findViewById(R.id.btn_versions_open_tasks);

        RecyclerView recycler = view.findViewById(R.id.recycler_versions);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new VersionAdapter(this::selectVersion);
        recycler.setAdapter(adapter);

        btnRefresh.setOnClickListener(v -> fetchManifest());
        btnRelease.setOnClickListener(v -> setFilter("release"));
        btnSnapshot.setOnClickListener(v -> setFilter("snapshot"));
        btnAll.setOnClickListener(v -> setFilter("all"));
        btnInstall.setOnClickListener(v -> startOrResumeInstallation());
        btnCancel.setOnClickListener(v -> pauseSelectedInstallation());
        btnOpenTasks.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openTasksScreen();
            }
        });

        updateFilterButtonColors();
        if (NexoraSessionState.get().getCachedManifest() != null) {
            renderList();
        } else {
            fetchManifest();
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        if (taskManager != null) {
            taskManager.addListener(this);
        }
    }

    @Override
    public void onStop() {
        if (taskManager != null) {
            taskManager.removeListener(this);
        }
        super.onStop();
    }

    @Override
    public void onTasksUpdated(List<TaskItem> tasks) {
        if (!isAdded()) return;
        syncSelectedTaskUi();
    }

    private void setFilter(String next) {
        filterType = next;
        updateFilterButtonColors();
        renderList();
    }

    private void updateFilterButtonColors() {
        int active = ContextCompat.getColor(requireContext(), R.color.nexora_accent);
        int idle = ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary);
        btnRelease.setTextColor("release".equals(filterType) ? active : idle);
        btnSnapshot.setTextColor("snapshot".equals(filterType) ? active : idle);
        btnAll.setTextColor("all".equals(filterType) ? active : idle);
    }

    private void fetchManifest() {
        btnRefresh.setEnabled(false);
        txtStatus.setText(R.string.manifest_loading);
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                VersionManifestService.VersionManifest manifest = manifestService.fetchManifest();
                NexoraSessionState.get().setCachedManifest(manifest);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    btnRefresh.setEnabled(true);
                    renderList();
                });
            } catch (Exception ex) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    btnRefresh.setEnabled(true);
                    txtStatus.setText("Error: " + ex.getMessage());
                });
            }
        });
    }

    private void renderList() {
        VersionManifestService.VersionManifest manifest = NexoraSessionState.get().getCachedManifest();
        if (manifest == null) return;
        List<VersionManifestService.VersionEntry> filtered = new ArrayList<>();
        for (VersionManifestService.VersionEntry entry : manifest.versions) {
            if ("all".equals(filterType) || filterType.equals(entry.type)) {
                filtered.add(entry);
            }
            if (filtered.size() >= 80) break;
        }
        Set<String> installed = installedStore.getInstalledVersionIds();
        txtStatus.setText(
                "Official Mojang feed · " + installed.size() + " installed · Showing "
                        + filtered.size() + " of " + manifest.versions.size()
        );
        adapter.submitList(filtered, NexoraSessionState.get().getSelectedVersionId(), installed);
    }

    private void selectVersion(VersionManifestService.VersionEntry entry) {
        selectedEntry = entry;
        selectedVersionJson = null;
        lastSelectedTaskStatus = null;
        lastShownErrorKey = "";
        NexoraSessionState.get().setSelectedVersionId(entry.id);
        btnInstall.setEnabled(false);
        txtDetail.setText("Selected " + entry.id + " — loading official metadata...");
        syncSelectedTaskUi();

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                JsonObject json = manifestService.fetchVersionJson(entry.url);
                int javaMajor = json.has("javaVersion")
                        ? json.getAsJsonObject("javaVersion").get("majorVersion").getAsInt()
                        : JavaRuntimeManager.recommendJavaMajor(entry.id);
                JsonObject client = json.getAsJsonObject("downloads").getAsJsonObject("client");
                long sizeBytes = client.get("size").getAsLong();
                String sha1 = client.get("sha1").getAsString();
                int libCount = json.has("libraries") ? json.getAsJsonArray("libraries").size() : 0;
                boolean hasLogging = json.has("logging");
                String abi = runtimeManager.getPrimaryAbi();
                boolean abiOk = JavaRuntimeManager.isJavaSupportedOnAbi(javaMajor, abi);

                String summary = String.format(
                        Locale.US,
                        "Minecraft %s · Java %d (%s)\nClient: %.1f MB · Libraries: %d · Logging: %s\nSHA-1: %s",
                        entry.id,
                        javaMajor,
                        abiOk ? abi + " OK" : abi + " unsupported",
                        sizeBytes / (1024f * 1024f),
                        libCount,
                        hasLogging ? "included" : "none",
                        sha1.substring(0, Math.min(16, sha1.length())) + "..."
                );
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (selectedEntry == null || !entry.id.equals(selectedEntry.id)) return;
                    selectedVersionJson = json;
                    txtDetail.setText(summary);
                    syncSelectedTaskUi();
                });
            } catch (Exception ex) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (selectedEntry == null || !entry.id.equals(selectedEntry.id)) return;
                    txtDetail.setText("Failed to inspect " + entry.id + ": " + ex.getMessage());
                    syncSelectedTaskUi();
                });
            }
        });
    }

    private void startOrResumeInstallation() {
        if (selectedEntry == null) return;
        TaskItem existing = taskManager.findMinecraftTask(selectedEntry.id);
        if (existing != null && existing.isActive()) {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openTasksScreen();
            }
            return;
        }
        if (existing != null && existing.canResume()) {
            lastShownErrorKey = "";
            taskManager.resumeTask(existing.id);
            syncSelectedTaskUi();
            return;
        }
        if (selectedVersionJson == null && (selectedEntry.url == null || selectedEntry.url.isEmpty())) {
            return;
        }
        lastShownErrorKey = "";
        taskManager.enqueueMinecraftInstall(selectedEntry.id, selectedEntry.url, selectedVersionJson);
        syncSelectedTaskUi();
    }

    private void pauseSelectedInstallation() {
        if (selectedEntry == null) return;
        TaskItem existing = taskManager.findMinecraftTask(selectedEntry.id);
        if (existing != null && existing.canPause()) {
            btnCancel.setEnabled(false);
            txtInstallProgress.setText("Pausing after current chunk (partial progress kept)...");
            taskManager.pauseTask(existing.id);
        }
    }

    private void syncSelectedTaskUi() {
        if (!isAdded() || selectedEntry == null) {
            return;
        }
        TaskItem task = taskManager.findMinecraftTask(selectedEntry.id);
        boolean isInstalled = installedStore.isInstalled(selectedEntry.id);

        if (task == null) {
            progressInstall.setVisibility(View.GONE);
            txtInstallProgress.setVisibility(View.GONE);
            btnCancel.setVisibility(View.GONE);
            btnInstall.setEnabled(selectedVersionJson != null);
            btnInstall.setText(isInstalled ? "Verify / Repair " + selectedEntry.id : "Install " + selectedEntry.id);
            lastSelectedTaskStatus = null;
            return;
        }

        TaskItem.TaskStatus prevStatus = lastSelectedTaskStatus;
        lastSelectedTaskStatus = task.status;

        if (task.status == TaskItem.TaskStatus.COMPLETED && prevStatus != TaskItem.TaskStatus.COMPLETED) {
            renderList();
        }

        progressInstall.setVisibility(View.VISIBLE);
        progressInstall.setIndeterminate(task.status == TaskItem.TaskStatus.QUEUED && task.progressPercent <= 0);
        if (!progressInstall.isIndeterminate()) {
            progressInstall.setProgress(TaskItem.clampPercent(task.progressPercent));
        }
        txtInstallProgress.setVisibility(View.VISIBLE);

        if (task.isActive()) {
            btnInstall.setEnabled(false);
            btnInstall.setText(task.status.label + " " + task.progressPercent + "%");
            btnCancel.setVisibility(task.canPause() ? View.VISIBLE : View.GONE);
            btnCancel.setEnabled(true);
            String speed = TaskItem.formatSpeed(task.speedBytesPerSec);
            String label = task.status.label + " (" + task.progressPercent + "%): " + task.fileName;
            if (!speed.isEmpty()) label += " · " + speed;
            if (!task.verifyStatus.isEmpty()) label += " · " + task.verifyStatus;
            txtInstallProgress.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
            txtInstallProgress.setText(label);
        } else if (task.status == TaskItem.TaskStatus.PAUSED) {
            btnCancel.setVisibility(View.GONE);
            btnInstall.setEnabled(true);
            btnInstall.setText("Resume " + selectedEntry.id);
            txtInstallProgress.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_warning));
            txtInstallProgress.setText("Paused (" + task.progressPercent + "%) — " + task.verifyStatus);
        } else if (task.status == TaskItem.TaskStatus.FAILED) {
            btnCancel.setVisibility(View.GONE);
            btnInstall.setEnabled(true);
            btnInstall.setText("Retry " + selectedEntry.id);
            txtInstallProgress.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_danger));
            String errSummary = !task.errorMessage.isEmpty() ? task.errorMessage : "Installation failed.";
            if (!task.expectedHash.isEmpty() || !task.actualHash.isEmpty()) {
                errSummary += "\nExpected: " + task.expectedHash + "\nActual:   " + task.actualHash;
            }
            txtInstallProgress.setText(errSummary);

            String errKey = task.id + ":" + task.attempts + ":" + task.updatedAtMs;
            if (prevStatus != null && prevStatus != TaskItem.TaskStatus.FAILED) {
                if (!errKey.equals(lastShownErrorKey)) {
                    lastShownErrorKey = errKey;
                    showInstallFailureDialog(task);
                }
            }
        } else if (task.status == TaskItem.TaskStatus.CANCELLED) {
            btnCancel.setVisibility(View.GONE);
            btnInstall.setEnabled(true);
            btnInstall.setText("Install " + selectedEntry.id);
            txtInstallProgress.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
            txtInstallProgress.setText("Cancelled — tap Install to start again.");
        } else {
            btnCancel.setVisibility(View.GONE);
            btnInstall.setEnabled(selectedVersionJson != null || isInstalled);
            btnInstall.setText(isInstalled ? "Verify / Repair " + selectedEntry.id : "Install " + selectedEntry.id);
            progressInstall.setProgress(100);
            txtInstallProgress.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_ok));
            txtInstallProgress.setText("Installed " + selectedEntry.id + " · " + task.verifyStatus);
        }
    }

    private void showInstallFailureDialog(TaskItem task) {
        if (!isAdded()) return;
        StringBuilder msg = new StringBuilder();
        if (!task.failedFileName.isEmpty()) {
            msg.append("File: ").append(task.failedFileName).append("\n\n");
        }
        msg.append(task.errorMessage);
        if (!task.expectedHash.isEmpty() && !task.actualHash.isEmpty()) {
            msg.append("\n\nExpected SHA-1:\n").append(task.expectedHash)
                    .append("\n\nActual SHA-1:\n").append(task.actualHash);
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Install Failed")
                .setMessage(msg.toString())
                .setPositiveButton("Retry", (d, w) -> taskManager.retryTask(task.id))
                .setNeutralButton("Open Tasks", (d, w) -> {
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).openTasksScreen();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }
}
