package com.nexora.launcher.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.gson.JsonObject;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.minecraft.InstalledVersionStore;
import com.nexora.launcher.minecraft.MinecraftInstaller;
import com.nexora.launcher.minecraft.ResumableDownloader;
import com.nexora.launcher.minecraft.VersionManifestService;
import com.nexora.launcher.runtime.JavaRuntimeManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class VersionsFragment extends Fragment {

    private VersionManifestService manifestService;
    private JavaRuntimeManager runtimeManager;
    private MinecraftInstaller installer;
    private InstalledVersionStore installedStore;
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

    private String filterType = "release";
    private VersionManifestService.VersionEntry selectedEntry;
    private JsonObject selectedVersionJson;
    private AtomicBoolean cancelFlag = new AtomicBoolean(false);
    private boolean installing = false;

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
        installer = new MinecraftInstaller(NexoraApplication.getInstance().getFileManager());
        installedStore = new InstalledVersionStore(NexoraApplication.getInstance().getFileManager());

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

        RecyclerView recycler = view.findViewById(R.id.recycler_versions);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new VersionAdapter(this::selectVersion);
        recycler.setAdapter(adapter);

        btnRefresh.setOnClickListener(v -> fetchManifest());
        btnRelease.setOnClickListener(v -> setFilter("release"));
        btnSnapshot.setOnClickListener(v -> setFilter("snapshot"));
        btnAll.setOnClickListener(v -> setFilter("all"));
        btnInstall.setOnClickListener(v -> startInstallation());
        btnCancel.setOnClickListener(v -> {
            cancelFlag.set(true);
            btnCancel.setEnabled(false);
            txtInstallProgress.setText("Pausing after current chunk (partial progress kept)...");
        });

        updateFilterButtonColors();
        if (NexoraSessionState.get().getCachedManifest() != null) {
            renderList();
        } else {
            fetchManifest();
        }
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
        NexoraSessionState.get().setSelectedVersionId(entry.id);
        btnInstall.setEnabled(false);
        txtDetail.setText("Selected " + entry.id + " — loading official metadata...");

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                JsonObject json = manifestService.fetchVersionJson(entry.url);
                int javaMajor = json.has("javaVersion")
                        ? json.getAsJsonObject("javaVersion").get("majorVersion").getAsInt()
                        : JavaRuntimeManager.recommendJavaMajor(entry.id);
                JsonObject client = json.getAsJsonObject("downloads").getAsJsonObject("client");
                long sizeBytes = client.get("size").getAsLong();
                String sha1 = client.get("sha1").getAsString();
                int libCount = json.getAsJsonArray("libraries").size();
                boolean hasLogging = json.has("logging");
                String abi = runtimeManager.getPrimaryAbi();
                boolean abiOk = JavaRuntimeManager.isJavaSupportedOnAbi(javaMajor, abi);
                boolean isInstalled = installedStore.isInstalled(entry.id);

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
                    selectedVersionJson = json;
                    txtDetail.setText(summary);
                    if (!installing) {
                        btnInstall.setEnabled(true);
                        btnInstall.setText(isInstalled ? "Verify / Repair " + entry.id : "Install " + entry.id);
                    }
                });
            } catch (Exception ex) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() ->
                        txtDetail.setText("Failed to inspect " + entry.id + ": " + ex.getMessage())
                );
            }
        });
    }

    private void startInstallation() {
        if (installing || selectedVersionJson == null || selectedEntry == null) return;
        installing = true;
        cancelFlag = new AtomicBoolean(false);
        btnInstall.setEnabled(false);
        btnCancel.setVisibility(View.VISIBLE);
        btnCancel.setEnabled(true);
        progressInstall.setVisibility(View.VISIBLE);
        progressInstall.setProgress(0);
        txtInstallProgress.setVisibility(View.VISIBLE);
        txtInstallProgress.setText("Preparing official Mojang download pipeline...");

        final JsonObject targetJson = selectedVersionJson;
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                MinecraftInstaller.InstallSummary summary = installer.installVersion(
                        targetJson,
                        cancelFlag,
                        (phase, item, done, total) -> {
                            int pct = Math.min(100, Math.round((done * 100f) / Math.max(1, total)));
                            if (!isAdded()) return;
                            requireActivity().runOnUiThread(() -> {
                                progressInstall.setProgress(pct);
                                txtInstallProgress.setText(phase + " (" + pct + "%): " + item);
                            });
                        }
                );
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    installing = false;
                    btnCancel.setVisibility(View.GONE);
                    btnInstall.setEnabled(true);
                    btnInstall.setText("Verify / Repair " + summary.versionId);
                    progressInstall.setProgress(100);
                    txtInstallProgress.setText(
                            "Installed " + summary.versionId
                                    + " · downloaded=" + summary.downloaded
                                    + ", resumed=" + summary.resumed
                                    + ", cached=" + summary.skippedCached
                    );
                    renderList();
                });
            } catch (ResumableDownloader.InterruptedIOExceptionWrapper paused) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    installing = false;
                    btnCancel.setVisibility(View.GONE);
                    btnInstall.setEnabled(true);
                    btnInstall.setText("Resume " + selectedEntry.id);
                    txtInstallProgress.setText("Paused — tap Resume to continue from saved .part file.");
                });
            } catch (Exception ex) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    installing = false;
                    btnCancel.setVisibility(View.GONE);
                    btnInstall.setEnabled(true);
                    txtInstallProgress.setText("Install error: " + ex.getMessage());
                });
            }
        });
    }
}
