package com.nexora.launcher.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.MainActivity;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.runtime.ComponentDownloadManager;
import com.nexora.launcher.runtime.ComponentInstallCoordinator;
import com.nexora.launcher.runtime.ComponentInstallerManager;
import com.nexora.launcher.runtime.SetupStateStore;

import java.util.List;

/**
 * Native landscape NEXORA First-Time Component Setup, Repair Components, and Component Manager.
 *
 * Performance & lifecycle design:
 * - Zero disk/manifest/ELF I/O on the Main Thread (initialization & evaluation run on ioExecutor).
 * - Downloads & extractions run persistently via WorkManager (ComponentInstallCoordinator).
 * - RecyclerView with ViewHolder reuse, stable IDs, and payload-based partial row updates.
 * - Safe Main-Thread Handler dispatch with strict view-lifecycle teardown in onDestroyView().
 * - Preserves existing design and never fakes progress or INSTALLED state.
 */
public class ComponentInstallerFragment extends Fragment {

    public static final String ARG_MODE = "installer_mode";
    public static final String MODE_SETUP = "setup";
    public static final String MODE_REPAIR = "repair";
    public static final String MODE_MANAGE = "manage";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile ComponentInstallerManager installerManager;
    private volatile SetupStateStore setupStateStore;
    private ComponentInstallCoordinator coordinator;
    private ComponentInstallerAdapter componentAdapter;

    private List<ComponentInstallerManager.ComponentState> currentStates;
    private ComponentInstallerManager.SetupEvaluation lastEvaluation;
    private String detectedAbiLabel = "";
    private String abiDisplayLabel = "";
    private int manifestSchemaVersion = 1;
    private String manifestUpdatedAt = "";
    private String installRootPath = "";
    private String localPkgPath = "";
    private String mode = MODE_MANAGE;
    private boolean isInstalling = false;
    private boolean isScanning = false;
    private boolean isPersistingCompletion = false;
    private boolean reviewingDetailsAfterComplete = false;
    private boolean lastNetworkOnline = false;

    private LinearLayout panelInstallerMain;
    private LinearLayout panelSetupCompleted;
    private LinearLayout bannerRepairMode;
    private TextView txtInstallerTitle;
    private TextView txtInstallerModeBadge;
    private TextView txtInstallerSubtitle;
    private TextView txtRepairBannerMsg;
    private TextView txtInfoArch;
    private TextView txtInfoManifest;
    private TextView txtInfoPkgPath;
    private TextView txtInstallSummary;
    private TextView txtInstallStatusDesc;
    private TextView txtInstallPercent;
    private ProgressBar progressInstaller;
    private LinearLayout btnInstallAll;
    private TextView txtBtnInstallTitle;
    private TextView txtBtnInstallSub;
    private MaterialButton btnOpenTasks;
    private MaterialButton btnRescan;
    private MaterialButton btnCancel;
    private RecyclerView recyclerComponents;
    private TextView txtCompletedMeta;
    private LinearLayout containerCompletedSummary;
    private MaterialButton btnReviewComponents;
    private LinearLayout btnStartNexora;

    private final ComponentInstallCoordinator.SnapshotListener snapshotListener =
            new ComponentInstallCoordinator.SnapshotListener() {
                @Override
                public void onSnapshot(ComponentInstallCoordinator.InstallSnapshot snapshot) {
                    applyInstallSnapshot(snapshot);
                }
            };

    public static ComponentInstallerFragment newInstance(String mode) {
        ComponentInstallerFragment f = new ComponentInstallerFragment();
        Bundle args = new Bundle();
        args.putString(ARG_MODE, mode != null ? mode : MODE_MANAGE);
        f.setArguments(args);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_installer, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (getArguments() != null) {
            mode = getArguments().getString(ARG_MODE, MODE_MANAGE);
        }

        final Context appContext = requireContext().getApplicationContext();
        coordinator = ComponentInstallCoordinator.getInstance(appContext);

        panelInstallerMain = view.findViewById(R.id.panel_installer_main);
        panelSetupCompleted = view.findViewById(R.id.panel_setup_completed);
        bannerRepairMode = view.findViewById(R.id.banner_repair_mode);
        txtInstallerTitle = view.findViewById(R.id.txt_installer_title);
        txtInstallerModeBadge = view.findViewById(R.id.txt_installer_mode_badge);
        txtInstallerSubtitle = view.findViewById(R.id.txt_installer_subtitle);
        txtRepairBannerMsg = view.findViewById(R.id.txt_repair_banner_msg);
        txtInfoArch = view.findViewById(R.id.txt_info_arch);
        txtInfoManifest = view.findViewById(R.id.txt_info_manifest);
        txtInfoPkgPath = view.findViewById(R.id.txt_info_pkg_path);
        txtInstallSummary = view.findViewById(R.id.txt_install_summary);
        txtInstallStatusDesc = view.findViewById(R.id.txt_install_status_desc);
        txtInstallPercent = view.findViewById(R.id.txt_install_percent);
        progressInstaller = view.findViewById(R.id.progress_installer);
        btnInstallAll = view.findViewById(R.id.btn_install_all);
        txtBtnInstallTitle = view.findViewById(R.id.txt_btn_install_title);
        txtBtnInstallSub = view.findViewById(R.id.txt_btn_install_sub);
        btnOpenTasks = view.findViewById(R.id.btn_open_tasks);
        btnRescan = view.findViewById(R.id.btn_rescan_components);
        btnCancel = view.findViewById(R.id.btn_cancel_install);
        recyclerComponents = view.findViewById(R.id.recycler_components);
        txtCompletedMeta = view.findViewById(R.id.txt_completed_meta);
        containerCompletedSummary = view.findViewById(R.id.container_completed_summary);
        btnReviewComponents = view.findViewById(R.id.btn_review_components);
        btnStartNexora = view.findViewById(R.id.btn_start_nexora);

        setupRecyclerView();
        applyHeaderForMode();
        bindClickListeners(appContext);

        // Attach listener to re-hydrate seamlessly if WorkManager is already running
        coordinator.addListener(snapshotListener);

        if (coordinator.isRunning()) {
            isInstalling = true;
            btnRescan.setEnabled(false);
            btnCancel.setVisibility(View.VISIBLE);
            btnCancel.setEnabled(true);
            btnInstallAll.setEnabled(false);
            if (componentAdapter != null) {
                componentAdapter.setInstalling(true);
            }
            // Populate metadata strings asynchronously without clobbering active WorkManager progress
            initMetadataAsync(appContext, false);
        } else {
            initMetadataAsync(appContext, true);
        }
    }

    @Override
    public void onDestroyView() {
        if (coordinator != null) {
            coordinator.removeListener(snapshotListener);
        }
        mainHandler.removeCallbacksAndMessages(null);
        if (recyclerComponents != null) {
            recyclerComponents.setAdapter(null);
        }
        componentAdapter = null;
        super.onDestroyView();
    }

    private void setupRecyclerView() {
        Context ctx = requireContext();
        LinearLayoutManager layoutManager = new LinearLayoutManager(ctx);
        recyclerComponents.setLayoutManager(layoutManager);
        recyclerComponents.setItemAnimator(null); // Prevent progress-tick flicker & layout thrashing
        recyclerComponents.setHasFixedSize(false);

        DividerItemDecoration divider = new DividerItemDecoration(ctx, DividerItemDecoration.VERTICAL);
        GradientDrawable line = new GradientDrawable();
        line.setShape(GradientDrawable.RECTANGLE);
        line.setSize(0, dp(1));
        line.setColor(ContextCompat.getColor(ctx, R.color.nexora_border));
        divider.setDrawable(line);
        recyclerComponents.addItemDecoration(divider);
    }

    private void ensureAdapter(String abi) {
        if (componentAdapter != null) return;
        if (recyclerComponents == null) return;
        componentAdapter = new ComponentInstallerAdapter(abi, componentId -> startInstallation(componentId));
        componentAdapter.setInstalling(isInstalling);
        recyclerComponents.setAdapter(componentAdapter);
    }

    private void bindClickListeners(Context appContext) {
        btnOpenTasks.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openTasksScreen();
            }
        });

        btnRescan.setOnClickListener(v -> {
            if (!isInstalling && !isScanning) {
                reviewingDetailsAfterComplete = false;
                refreshStatesAsync(appContext);
            }
        });

        btnCancel.setOnClickListener(v -> {
            if (isInstalling && coordinator != null) {
                btnCancel.setEnabled(false);
                boolean wasActive = coordinator.isRunning();
                coordinator.cancelInstall();
                if (wasActive) {
                    txtInstallStatusDesc.setText("Menjeda download (file sementara disimpan)...");
                } else {
                    isInstalling = false;
                    btnCancel.setVisibility(View.GONE);
                    btnRescan.setEnabled(!isScanning);
                    if (componentAdapter != null) {
                        componentAdapter.setInstalling(false);
                    }
                    txtInstallStatusDesc.setText("Instalasi dibatalkan sebelum dimulai.");
                    if (currentStates != null) {
                        render(
                                currentStates,
                                "",
                                "idle",
                                ComponentInstallerManager.computeDownloadPercent(currentStates),
                                0,
                                0,
                                ComponentInstallerManager.computeOverallPercent(currentStates),
                                "Instalasi dibatalkan sebelum dimulai.",
                                lastNetworkOnline
                        );
                    }
                }
            }
        });

        btnInstallAll.setOnClickListener(v -> {
            if (isInstalling || isScanning || currentStates == null) return;
            if (ComponentInstallerManager.areAllMandatoryInstalled(currentStates)) {
                if (MODE_SETUP.equals(mode) || MODE_REPAIR.equals(mode)) {
                    showSetupCompletedScreen(currentStates);
                } else if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToTab(R.id.nav_dashboard);
                }
                return;
            }
            if (ComponentInstallerManager.hasAnyActionableComponent(currentStates)) {
                startInstallation(null);
            }
        });

        btnReviewComponents.setOnClickListener(v -> {
            reviewingDetailsAfterComplete = true;
            panelSetupCompleted.setVisibility(View.GONE);
            panelInstallerMain.setVisibility(View.VISIBLE);
        });

        btnStartNexora.setOnClickListener(v -> finalizeSetupAndStart(appContext));
    }

    private void initMetadataAsync(Context appContext, boolean runFullScan) {
        if (runFullScan) {
            isScanning = true;
            btnRescan.setEnabled(false);
            btnInstallAll.setEnabled(false);
            txtInstallStatusDesc.setText("Memeriksa komponen terpasang & manifest resmi...");
        }

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                ComponentInstallerManager mgr = installerManager;
                if (mgr == null) {
                    mgr = new ComponentInstallerManager(appContext);
                    installerManager = mgr;
                }
                SetupStateStore store = setupStateStore;
                if (store == null) {
                    store = new SetupStateStore(appContext);
                    setupStateStore = store;
                }

                final String abi = mgr.getDetectedAbi();
                final String abiDisp = mgr.getAbiDisplayLabel();
                final int schemaVer = Math.max(1, mgr.getManifestSchemaVersion());
                final String updatedAt = mgr.getManifestUpdatedAt();
                final String rootPath = mgr.getInstallRootDirectory().getAbsolutePath();
                final String pkgPath = mgr.getLocalPackageDirectory().getAbsolutePath();
                final boolean online = mgr.isNetworkAvailable();

                final ComponentInstallerManager.SetupEvaluation eval = runFullScan
                        ? mgr.evaluateSetupState(store)
                        : null;

                mainHandler.post(() -> {
                    if (!isAdded() || getView() == null) return;
                    detectedAbiLabel = abi;
                    abiDisplayLabel = abiDisp;
                    manifestSchemaVersion = schemaVer;
                    manifestUpdatedAt = updatedAt;
                    installRootPath = rootPath;
                    localPkgPath = pkgPath;
                    lastNetworkOnline = online;

                    txtInfoArch.setText("Arsitektur: " + abiDisplayLabel);
                    txtInfoManifest.setText("Manifest: v" + manifestSchemaVersion
                            + (manifestUpdatedAt.isEmpty() ? "" : " · " + manifestUpdatedAt));
                    txtInfoPkgPath.setText("Install root: " + installRootPath
                            + "\nPaket lokal: " + localPkgPath);

                    ensureAdapter(detectedAbiLabel);

                    if (runFullScan && eval != null) {
                        isScanning = false;
                        btnRescan.setEnabled(!isInstalling);
                        if (!isInstalling) {
                            applyEvaluation(eval, online);
                        }
                    }
                });
            } catch (final Throwable err) {
                mainHandler.post(() -> {
                    if (!isAdded() || getView() == null) return;
                    isScanning = false;
                    btnRescan.setEnabled(!isInstalling);
                    txtInstallStatusDesc.setText("Gagal memeriksa komponen: "
                            + (err.getMessage() != null ? err.getMessage() : "Kesalahan internal"));
                });
            }
        });
    }

    private void refreshStatesAsync(Context appContext) {
        if (isInstalling || isScanning) return;
        initMetadataAsync(appContext, true);
    }

    private void applyEvaluation(ComponentInstallerManager.SetupEvaluation eval, boolean online) {
        lastEvaluation = eval;
        currentStates = eval.states;
        lastNetworkOnline = online;

        if (eval.setupStatus == ComponentInstallerManager.SetupStatus.NEEDS_REPAIR && !MODE_MANAGE.equals(mode)) {
            mode = MODE_REPAIR;
            applyHeaderForMode();
            if (!eval.repairReasons.isEmpty()) {
                txtRepairBannerMsg.setText("Perbaikan diperlukan (" + eval.repairReasons.size()
                        + " komponen): " + eval.repairReasons.get(0));
            }
        }

        int downloadPct = ComponentInstallerManager.computeDownloadPercent(currentStates);
        int overall = ComponentInstallerManager.computeOverallPercent(currentStates);
        boolean allMandatoryInstalled = eval.allMandatoryValid;
        boolean actionable = ComponentInstallerManager.hasAnyActionableComponent(currentStates);
        ComponentInstallerManager mgr = installerManager;
        int blockedCount = 0;
        if (mgr != null) {
            blockedCount = mgr.getBlockedMandatoryComponents(currentStates).size();
        }

        boolean offlineBundledReady = ComponentInstallerManager.isFullBundleOfflineReady(currentStates);
        boolean hasRemotePending = hasPendingRemote(currentStates);

        String statusMsg;
        if (allMandatoryInstalled) {
            statusMsg = "Semua komponen wajib sudah terpasang & terverifikasi.";
        } else if (offlineBundledReady && !hasRemotePending) {
            statusMsg = "Semua komponen wajib tersedia di dalam APK. Tekan PASANG OFFLINE (tanpa internet).";
        } else if (MODE_REPAIR.equals(mode) && actionable && online) {
            statusMsg = "Tekan PERBAIKI SEKARANG untuk mengunduh ulang hanya komponen yang rusak/hilang.";
        } else if (actionable && online && blockedCount > 0) {
            statusMsg = "Siap mengunduh komponen resmi. " + blockedCount
                    + " komponen wajib masih memerlukan arsip lokal.";
        } else if (actionable && online) {
            statusMsg = "Tekan DOWNLOAD & INSTALL untuk mengunduh & memasang komponen resmi.";
        } else if (actionable) {
            statusMsg = "Mode offline: arsip lokal siap dipasang.";
        } else if (!online) {
            statusMsg = "Tidak ada koneksi internet dan arsip lokal belum lengkap.";
        } else if (blockedCount > 0) {
            statusMsg = blockedCount + " komponen wajib belum memiliki sumber download resmi.";
        } else {
            statusMsg = "Siap.";
        }

        render(currentStates, "", "idle", downloadPct, 0, 0, overall, statusMsg, online);

        if (allMandatoryInstalled
                && (MODE_SETUP.equals(mode) || MODE_REPAIR.equals(mode))
                && !reviewingDetailsAfterComplete) {
            showSetupCompletedScreen(currentStates);
        } else {
            panelSetupCompleted.setVisibility(View.GONE);
            panelInstallerMain.setVisibility(View.VISIBLE);
        }
    }

    private void applyInstallSnapshot(ComponentInstallCoordinator.InstallSnapshot snap) {
        if (!isAdded() || getView() == null || snap == null) return;

        isInstalling = snap.running;
        if (!snap.states.isEmpty()) {
            currentStates = snap.states;
        }

        ensureAdapter(detectedAbiLabel);
        if (componentAdapter != null) {
            componentAdapter.setInstalling(isInstalling);
        }

        btnRescan.setEnabled(!isInstalling && !isScanning);
        btnCancel.setVisibility(isInstalling ? View.VISIBLE : View.GONE);
        if (isInstalling) {
            btnCancel.setEnabled(true);
        }

        List<ComponentInstallerManager.ComponentState> listToShow = currentStates != null
                ? currentStates
                : snap.states;

        String statusMsg = snap.message;
        if (isInstalling && snap.activeComponentName != null && !snap.activeComponentName.isEmpty()
                && (statusMsg == null || !statusMsg.contains(snap.activeComponentName))) {
            statusMsg = snap.activeComponentName + " · " + (statusMsg != null ? statusMsg : "");
        }

        render(
                listToShow,
                snap.activeComponentName,
                snap.activeStage,
                snap.downloadPercent,
                snap.verifyPercent,
                snap.extractPercent,
                snap.overallPercent,
                statusMsg,
                lastNetworkOnline
        );

        if (snap.finished && !snap.running) {
            boolean allMandatoryDone = ComponentInstallerManager.areAllMandatoryInstalled(listToShow);
            if (allMandatoryDone && (MODE_SETUP.equals(mode) || MODE_REPAIR.equals(mode))) {
                reviewingDetailsAfterComplete = false;
                showSetupCompletedScreen(listToShow);
            }
        }
    }

    private void applyHeaderForMode() {
        if (btnOpenTasks != null) {
            btnOpenTasks.setVisibility(MODE_MANAGE.equals(mode) ? View.VISIBLE : View.GONE);
        }
        if (MODE_REPAIR.equals(mode)) {
            txtInstallerTitle.setText("Repair Runtime");
            txtInstallerModeBadge.setText("PERBAIKAN WAJIB");
            txtInstallerModeBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_warning));
            txtInstallerSubtitle.setText("Komponen yang hilang atau rusak terdeteksi. Komponen valid tetap aman dan tidak akan diunduh ulang.");
            bannerRepairMode.setVisibility(View.VISIBLE);
        } else if (MODE_SETUP.equals(mode)) {
            txtInstallerTitle.setText("First-Time Setup");
            txtInstallerModeBadge.setText("SETUP WAJIB");
            txtInstallerModeBadge.setTextColor(0xFFC084FC);
            txtInstallerSubtitle.setText("Selesaikan instalasi komponen penting sesuai arsitektur perangkat sebelum masuk ke Home.");
            bannerRepairMode.setVisibility(View.GONE);
        } else {
            txtInstallerTitle.setText("Component Installer");
            txtInstallerModeBadge.setText("TERVERIFIKASI");
            txtInstallerModeBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_ok));
            txtInstallerSubtitle.setText("Kelola, perbaiki runtime, dan periksa integritas komponen tanpa mengunduh ulang file valid.");
            bannerRepairMode.setVisibility(View.GONE);
        }
    }

    private void showSetupCompletedScreen(List<ComponentInstallerManager.ComponentState> states) {
        if (!isAdded() || getView() == null) return;
        if (!ComponentInstallerManager.areAllMandatoryInstalled(states)) {
            return;
        }
        panelInstallerMain.setVisibility(View.GONE);
        panelSetupCompleted.setVisibility(View.VISIBLE);

        int installedCount = ComponentInstallerManager.countInstalled(states);
        txtCompletedMeta.setText(
                installedCount + " komponen terverifikasi · ABI " + detectedAbiLabel
                        + " · Manifest v" + manifestSchemaVersion
        );

        Context ctx = requireContext();
        containerCompletedSummary.removeAllViews();
        for (ComponentInstallerManager.ComponentState st : states) {
            if (!st.spec.supportedOnAbi || st.status != ComponentInstallerManager.Status.INSTALLED) {
                continue;
            }
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(8, 12, 8, 12);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);

            ImageView icon = new ImageView(ctx);
            icon.setImageResource(R.drawable.ic_check_green);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(18), dp(18));
            iconLp.setMarginEnd(dp(10));
            row.addView(icon, iconLp);

            LinearLayout textCol = new LinearLayout(ctx);
            textCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

            TextView title = new TextView(ctx);
            title.setText(st.spec.name + (st.spec.mandatory ? "" : " (Opsional)"));
            title.setTextColor(ContextCompat.getColor(ctx, R.color.nexora_text_primary));
            title.setTextSize(12.5f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);

            String shaShort = (st.expectedSha256 != null && st.expectedSha256.length() >= 12)
                    ? " · SHA-256 " + st.expectedSha256.substring(0, 12)
                    : "";
            TextView meta = new TextView(ctx);
            meta.setText((st.version.isEmpty() ? "verified" : st.version)
                    + " · " + detectedAbiLabel
                    + shaShort);
            meta.setTextColor(ContextCompat.getColor(ctx, R.color.nexora_text_secondary));
            meta.setTextSize(10f);
            meta.setTypeface(android.graphics.Typeface.MONOSPACE);

            textCol.addView(title);
            textCol.addView(meta);
            row.addView(textCol, colLp);

            TextView okTag = new TextView(ctx);
            okTag.setText("VERIFIED");
            okTag.setTextColor(ContextCompat.getColor(ctx, R.color.nexora_ok));
            okTag.setTextSize(10f);
            okTag.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
            row.addView(okTag);

            containerCompletedSummary.addView(row);
        }
    }

    private void finalizeSetupAndStart(Context appContext) {
        if (isPersistingCompletion || currentStates == null) return;
        isPersistingCompletion = true;
        btnStartNexora.setEnabled(false);
        btnStartNexora.setAlpha(0.65f);

        final List<ComponentInstallerManager.ComponentState> snapshotStates =
                ComponentInstallerManager.snapshotStates(currentStates);

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                ComponentInstallerManager mgr = installerManager;
                if (mgr == null) {
                    mgr = new ComponentInstallerManager(appContext);
                    installerManager = mgr;
                }
                SetupStateStore store = setupStateStore;
                if (store == null) {
                    store = new SetupStateStore(appContext);
                    setupStateStore = store;
                }
                mgr.persistCompletedSetup(store, snapshotStates);
                mainHandler.post(() -> {
                    if (!isAdded() || getView() == null) return;
                    isPersistingCompletion = false;
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).completeSetupAndOpenHome();
                    }
                });
            } catch (final Throwable err) {
                mainHandler.post(() -> {
                    if (!isAdded() || getView() == null) return;
                    isPersistingCompletion = false;
                    btnStartNexora.setEnabled(true);
                    btnStartNexora.setAlpha(1.0f);
                    panelSetupCompleted.setVisibility(View.GONE);
                    panelInstallerMain.setVisibility(View.VISIBLE);
                    txtInstallStatusDesc.setText("Gagal menyimpan status setup: "
                            + (err.getMessage() != null ? err.getMessage() : "Validasi gagal"));
                });
            }
        });
    }

    private void startInstallation(@Nullable String onlyComponentId) {
        if (coordinator == null || isInstalling || isScanning) return;
        if (currentStates == null) return;

        isInstalling = true;
        btnRescan.setEnabled(false);
        btnCancel.setVisibility(View.VISIBLE);
        btnCancel.setEnabled(true);
        btnInstallAll.setEnabled(false);
        txtBtnInstallTitle.setText("MEMPROSES");
        txtBtnInstallSub.setText("Menjadwalkan...");
        if (componentAdapter != null) {
            componentAdapter.setInstalling(true);
        }

        boolean enqueued = coordinator.startInstall(onlyComponentId);
        if (!enqueued) {
            txtInstallStatusDesc.setText("Instalasi sedang berlangsung...");
        }
    }

    private void render(
            List<ComponentInstallerManager.ComponentState> states,
            String activeComponentName,
            String activeStage,
            int downloadPercent,
            int verifyPercent,
            int extractPercent,
            int overallPercent,
            String message,
            boolean online
    ) {
        if (!isAdded() || getView() == null || states == null) return;

        int totalSupported = ComponentInstallerManager.countSupported(states);
        int installedCount = ComponentInstallerManager.countInstalled(states);
        long downloadBytes = ComponentInstallerManager.getTotalDownloadBytes(states);

        StringBuilder summary = new StringBuilder();
        summary.append("Terpasang: ").append(installedCount).append('/').append(totalSupported);
        if (isInstalling) {
            if (activeComponentName != null && !activeComponentName.isEmpty()) {
                summary.append(" · ").append(activeComponentName);
            }
            summary.append(" · Unduh: ").append(downloadPercent).append('%');
            summary.append(" · Verif: ").append(verifyPercent).append('%');
            summary.append(" · Ekstrak: ").append(extractPercent).append('%');
            summary.append(" · Instal: ").append(overallPercent).append('%');
        } else {
            summary.append(" · Ukuran unduh: ").append(ComponentDownloadManager.formatBytes(downloadBytes));
            summary.append(" · Unduh: ").append(downloadPercent).append('%');
            summary.append(" · Instal: ").append(overallPercent).append('%');
        }

        txtInstallSummary.setText(summary.toString());
        txtInstallStatusDesc.setText(message != null ? message : "");
        txtInstallPercent.setText(overallPercent + "%");
        progressInstaller.setProgress(overallPercent);

        boolean allMandatoryInstalled = ComponentInstallerManager.areAllMandatoryInstalled(states);
        boolean offlineBundledReady = ComponentInstallerManager.isFullBundleOfflineReady(states);
        boolean actionable = ComponentInstallerManager.hasAnyActionableComponent(states);
        boolean hasRemotePending = hasPendingRemote(states);

        boolean hasRepairNeeded = hasRepairableComponents(states);
        if (isInstalling) {
            btnInstallAll.setEnabled(false);
            txtBtnInstallTitle.setText("MEMPROSES");
            txtBtnInstallSub.setText(formatStageLabel(activeStage) + " · " + overallPercent + "%");
        } else if (allMandatoryInstalled) {
            btnInstallAll.setEnabled(true);
            if (MODE_SETUP.equals(mode) || MODE_REPAIR.equals(mode)) {
                txtBtnInstallTitle.setText("LANJUTKAN");
                txtBtnInstallSub.setText("Buka ringkasan setup");
            } else {
                txtBtnInstallTitle.setText("BUKA HOME");
                txtBtnInstallSub.setText("Semua komponen wajib siap");
            }
        } else if (offlineBundledReady && !hasRemotePending) {
            btnInstallAll.setEnabled(true);
            txtBtnInstallTitle.setText("PASANG OFFLINE");
            txtBtnInstallSub.setText("Dari paket APK · Tanpa internet");
        } else if ((MODE_REPAIR.equals(mode) || hasRepairNeeded) && actionable && hasRemotePending && online) {
            btnInstallAll.setEnabled(true);
            txtBtnInstallTitle.setText("PERBAIKI RUNTIME");
            txtBtnInstallSub.setText(ComponentDownloadManager.formatBytes(downloadBytes) + " · Hanya yg rusak/hilang");
        } else if (installedCount > 0 && actionable && hasRemotePending && online) {
            btnInstallAll.setEnabled(true);
            txtBtnInstallTitle.setText("UNDUH YG HILANG");
            txtBtnInstallSub.setText(ComponentDownloadManager.formatBytes(downloadBytes) + " · File valid dilewati");
        } else if (actionable && hasRemotePending && online) {
            btnInstallAll.setEnabled(true);
            txtBtnInstallTitle.setText("DOWNLOAD & INSTALL");
            txtBtnInstallSub.setText(ComponentDownloadManager.formatBytes(downloadBytes) + " · HTTPS + SHA-256");
        } else if (actionable) {
            btnInstallAll.setEnabled(true);
            txtBtnInstallTitle.setText("PASANG LOKAL");
            txtBtnInstallSub.setText("Gunakan arsip lokal tersedia");
        } else if (!online) {
            btnInstallAll.setEnabled(false);
            txtBtnInstallTitle.setText("OFFLINE");
            txtBtnInstallSub.setText("Hubungkan internet");
        } else {
            btnInstallAll.setEnabled(false);
            txtBtnInstallTitle.setText("BELUM LENGKAP");
            txtBtnInstallSub.setText("Menunggu arsip lokal");
        }

        ensureAdapter(detectedAbiLabel);
        if (componentAdapter != null) {
            componentAdapter.submitList(states);
        }
    }

    private static String formatStageLabel(String stage) {
        if ("downloading".equals(stage) || "download".equals(stage)) return "Mengunduh";
        if ("verifying".equals(stage) || "verify".equals(stage)) return "Verifikasi SHA-256";
        if ("extracting".equals(stage) || "extract".equals(stage)) return "Mengekstrak";
        if ("installing".equals(stage) || "install".equals(stage)) return "Memasang";
        if ("preparing".equals(stage)) return "Menyiapkan";
        return "Memproses";
    }

    private boolean hasPendingRemote(List<ComponentInstallerManager.ComponentState> states) {
        if (states == null) return false;
        for (ComponentInstallerManager.ComponentState st : states) {
            if (st.spec.supportedOnAbi && st.status != ComponentInstallerManager.Status.INSTALLED && st.isRemoteDownload()) {
                return true;
            }
        }
        return false;
    }

    private boolean hasRepairableComponents(List<ComponentInstallerManager.ComponentState> states) {
        if (states == null) return false;
        for (ComponentInstallerManager.ComponentState st : states) {
            if (st.spec.supportedOnAbi && st.repairNeeded) {
                return true;
            }
        }
        return false;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
