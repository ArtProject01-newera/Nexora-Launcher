package com.nexora.launcher.ui;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.MainActivity;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.runtime.ComponentDownloadManager;
import com.nexora.launcher.runtime.ComponentInstallerManager;
import com.nexora.launcher.runtime.SetupStateStore;

import java.util.List;

/**
 * Native landscape NEXORA First-Time Component Setup, Repair Components, and Component Manager.
 *
 * Modes:
 * - MODE_SETUP: First launch onboarding (locks Home until all mandatory components are verified).
 * - MODE_REPAIR: Triggered on launch when a previously valid setup detects missing/corrupt files.
 * - MODE_MANAGE: Opened from the sidebar after setup is complete.
 *
 * Never fakes progress and never marks a component INSTALLED without real disk/SHA-256/ELF validation.
 */
public class ComponentInstallerFragment extends Fragment {

    public static final String ARG_MODE = "installer_mode";
    public static final String MODE_SETUP = "setup";
    public static final String MODE_REPAIR = "repair";
    public static final String MODE_MANAGE = "manage";

    private ComponentInstallerManager installerManager;
    private SetupStateStore setupStateStore;
    private List<ComponentInstallerManager.ComponentState> currentStates;
    private ComponentInstallerManager.SetupEvaluation lastEvaluation;
    private String mode = MODE_MANAGE;
    private boolean isInstalling = false;
    private boolean isPersistingCompletion = false;
    private boolean reviewingDetailsAfterComplete = false;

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
    private MaterialButton btnRescan;
    private MaterialButton btnCancel;
    private LinearLayout containerComponents;
    private TextView txtCompletedMeta;
    private LinearLayout containerCompletedSummary;
    private MaterialButton btnReviewComponents;
    private LinearLayout btnStartNexora;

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

        installerManager = new ComponentInstallerManager(requireContext());
        setupStateStore = new SetupStateStore(requireContext());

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
        btnRescan = view.findViewById(R.id.btn_rescan_components);
        btnCancel = view.findViewById(R.id.btn_cancel_install);
        containerComponents = view.findViewById(R.id.container_components);
        txtCompletedMeta = view.findViewById(R.id.txt_completed_meta);
        containerCompletedSummary = view.findViewById(R.id.container_completed_summary);
        btnReviewComponents = view.findViewById(R.id.btn_review_components);
        btnStartNexora = view.findViewById(R.id.btn_start_nexora);

        txtInfoArch.setText("Arsitektur: " + installerManager.getAbiDisplayLabel());
        txtInfoManifest.setText("Manifest: v" + Math.max(1, installerManager.getManifestSchemaVersion())
                + (installerManager.getManifestUpdatedAt().isEmpty() ? "" : " · " + installerManager.getManifestUpdatedAt()));
        txtInfoPkgPath.setText("Install root: " + installerManager.getInstallRootDirectory().getAbsolutePath()
                + "\nPaket lokal: " + installerManager.getLocalPackageDirectory().getAbsolutePath());

        applyHeaderForMode();

        btnRescan.setOnClickListener(v -> {
            if (!isInstalling) {
                reviewingDetailsAfterComplete = false;
                refreshStates();
            }
        });

        btnCancel.setOnClickListener(v -> {
            if (isInstalling) {
                btnCancel.setEnabled(false);
                installerManager.cancelActiveOperation();
                txtInstallStatusDesc.setText("Menjeda download (file sementara disimpan)...");
            }
        });

        btnInstallAll.setOnClickListener(v -> {
            if (isInstalling || currentStates == null) return;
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

        btnStartNexora.setOnClickListener(v -> finalizeSetupAndStart());

        refreshStates();
    }

    private void applyHeaderForMode() {
        if (MODE_REPAIR.equals(mode)) {
            txtInstallerTitle.setText("Repair Components");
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
            txtInstallerSubtitle.setText("Kelola dan periksa integritas komponen runtime NEXORA Launcher.");
            bannerRepairMode.setVisibility(View.GONE);
        }
    }

    private void refreshStates() {
        lastEvaluation = installerManager.evaluateSetupState(setupStateStore);
        currentStates = lastEvaluation.states;

        if (lastEvaluation.setupStatus == ComponentInstallerManager.SetupStatus.NEEDS_REPAIR && !MODE_MANAGE.equals(mode)) {
            mode = MODE_REPAIR;
            applyHeaderForMode();
            if (!lastEvaluation.repairReasons.isEmpty()) {
                txtRepairBannerMsg.setText("Perbaikan diperlukan (" + lastEvaluation.repairReasons.size()
                        + " komponen): " + lastEvaluation.repairReasons.get(0));
            }
        }

        int downloadPct = ComponentInstallerManager.computeDownloadPercent(currentStates);
        int overall = ComponentInstallerManager.computeOverallPercent(currentStates);
        boolean allMandatoryInstalled = lastEvaluation.allMandatoryValid;
        boolean actionable = ComponentInstallerManager.hasAnyActionableComponent(currentStates);
        boolean online = installerManager.isNetworkAvailable();
        List<String> blocked = installerManager.getBlockedMandatoryComponents(currentStates);

        String statusMsg;
        if (allMandatoryInstalled) {
            statusMsg = "Semua komponen wajib sudah terpasang & terverifikasi.";
        } else if (MODE_REPAIR.equals(mode) && actionable && online) {
            statusMsg = "Tekan PERBAIKI SEKARANG untuk mengunduh ulang hanya komponen yang rusak/hilang.";
        } else if (actionable && online && !blocked.isEmpty()) {
            statusMsg = "Siap mengunduh komponen resmi. " + blocked.size()
                    + " komponen wajib masih memerlukan arsip lokal.";
        } else if (actionable && online) {
            statusMsg = "Tekan DOWNLOAD & INSTALL untuk mengunduh & memasang komponen resmi.";
        } else if (actionable) {
            statusMsg = "Mode offline: arsip lokal siap dipasang.";
        } else if (!online) {
            statusMsg = "Tidak ada koneksi internet dan arsip lokal belum lengkap.";
        } else if (!blocked.isEmpty()) {
            statusMsg = blocked.size() + " komponen wajib belum memiliki sumber download resmi.";
        } else {
            statusMsg = "Siap.";
        }

        render(currentStates, downloadPct, overall, statusMsg);

        if (allMandatoryInstalled
                && (MODE_SETUP.equals(mode) || MODE_REPAIR.equals(mode))
                && !reviewingDetailsAfterComplete) {
            showSetupCompletedScreen(currentStates);
        } else {
            panelSetupCompleted.setVisibility(View.GONE);
            panelInstallerMain.setVisibility(View.VISIBLE);
        }
    }

    private void showSetupCompletedScreen(List<ComponentInstallerManager.ComponentState> states) {
        if (!isAdded()) return;
        if (!ComponentInstallerManager.areAllMandatoryInstalled(states)) {
            return;
        }
        panelInstallerMain.setVisibility(View.GONE);
        panelSetupCompleted.setVisibility(View.VISIBLE);

        int installedCount = ComponentInstallerManager.countInstalled(states);
        txtCompletedMeta.setText(
                installedCount + " komponen terverifikasi · ABI " + installerManager.getDetectedAbi()
                        + " · Manifest v" + Math.max(1, installerManager.getManifestSchemaVersion())
        );

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        containerCompletedSummary.removeAllViews();
        for (ComponentInstallerManager.ComponentState st : states) {
            if (!st.spec.supportedOnAbi || st.status != ComponentInstallerManager.Status.INSTALLED) {
                continue;
            }
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(8, 12, 8, 12);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);

            ImageView icon = new ImageView(requireContext());
            icon.setImageResource(R.drawable.ic_check_green);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                    dp(18), dp(18)
            );
            iconLp.setMarginEnd(dp(10));
            row.addView(icon, iconLp);

            LinearLayout textCol = new LinearLayout(requireContext());
            textCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

            TextView title = new TextView(requireContext());
            title.setText(st.spec.name + (st.spec.mandatory ? "" : " (Opsional)"));
            title.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_primary));
            title.setTextSize(12.5f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);

            String shaShort = (st.expectedSha256 != null && st.expectedSha256.length() >= 12)
                    ? " · SHA-256 " + st.expectedSha256.substring(0, 12)
                    : "";
            TextView meta = new TextView(requireContext());
            meta.setText((st.version.isEmpty() ? "verified" : st.version)
                    + " · " + installerManager.getDetectedAbi()
                    + shaShort);
            meta.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
            meta.setTextSize(10f);
            meta.setTypeface(android.graphics.Typeface.MONOSPACE);

            textCol.addView(title);
            textCol.addView(meta);
            row.addView(textCol, colLp);

            TextView okTag = new TextView(requireContext());
            okTag.setText("VERIFIED");
            okTag.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_ok));
            okTag.setTextSize(10f);
            okTag.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
            row.addView(okTag);

            containerCompletedSummary.addView(row);
        }
    }

    private void finalizeSetupAndStart() {
        if (isPersistingCompletion || currentStates == null) return;
        isPersistingCompletion = true;
        btnStartNexora.setEnabled(false);
        btnStartNexora.setAlpha(0.65f);

        NexoraApplication.getInstance().getIoExecutor().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    installerManager.persistCompletedSetup(setupStateStore, currentStates);
                    if (!isAdded()) return;
                    requireActivity().runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            isPersistingCompletion = false;
                            if (getActivity() instanceof MainActivity) {
                                ((MainActivity) getActivity()).completeSetupAndOpenHome();
                            }
                        }
                    });
                } catch (final Exception err) {
                    if (!isAdded()) return;
                    requireActivity().runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            isPersistingCompletion = false;
                            btnStartNexora.setEnabled(true);
                            btnStartNexora.setAlpha(1.0f);
                            panelSetupCompleted.setVisibility(View.GONE);
                            panelInstallerMain.setVisibility(View.VISIBLE);
                            txtInstallStatusDesc.setText("Gagal menyimpan status setup: "
                                    + (err.getMessage() != null ? err.getMessage() : "Validasi gagal"));
                        }
                    });
                }
            }
        });
    }

    private void startInstallation(@Nullable String onlyComponentId) {
        if (isInstalling || currentStates == null) return;
        isInstalling = true;
        btnRescan.setEnabled(false);
        btnCancel.setVisibility(View.VISIBLE);
        btnCancel.setEnabled(true);
        btnInstallAll.setEnabled(false);
        txtBtnInstallTitle.setText("MEMPROSES");
        txtBtnInstallSub.setText("Mohon tunggu...");

        NexoraApplication.getInstance().getIoExecutor().execute(() ->
                installerManager.installPending(currentStates, onlyComponentId, new ComponentInstallerManager.InstallListener() {
                    @Override
                    public void onStateUpdated(List<ComponentInstallerManager.ComponentState> states, int downloadPercent, int overallPercent, String message) {
                        if (!isAdded()) return;
                        requireActivity().runOnUiThread(() -> render(states, downloadPercent, overallPercent, message));
                    }

                    @Override
                    public void onFinished(List<ComponentInstallerManager.ComponentState> states, boolean allSucceeded, String message) {
                        if (!isAdded()) return;
                        requireActivity().runOnUiThread(() -> {
                            isInstalling = false;
                            btnRescan.setEnabled(true);
                            btnCancel.setVisibility(View.GONE);
                            currentStates = states;
                            render(
                                    states,
                                    ComponentInstallerManager.computeDownloadPercent(states),
                                    ComponentInstallerManager.computeOverallPercent(states),
                                    message
                            );
                            if (ComponentInstallerManager.areAllMandatoryInstalled(states)
                                    && (MODE_SETUP.equals(mode) || MODE_REPAIR.equals(mode))) {
                                reviewingDetailsAfterComplete = false;
                                showSetupCompletedScreen(states);
                            }
                        });
                    }
                })
        );
    }

    private void render(List<ComponentInstallerManager.ComponentState> states, int downloadPercent, int overallPercent, String message) {
        if (!isAdded()) return;

        int totalSupported = ComponentInstallerManager.countSupported(states);
        int installedCount = ComponentInstallerManager.countInstalled(states);
        long downloadBytes = ComponentInstallerManager.getTotalDownloadBytes(states);

        txtInstallSummary.setText(
                "Terpasang: " + installedCount + "/" + totalSupported
                        + " · Ukuran unduh: " + ComponentDownloadManager.formatBytes(downloadBytes)
                        + " · Unduh: " + downloadPercent + "%"
                        + " · Instal: " + overallPercent + "%"
        );
        txtInstallStatusDesc.setText(message);
        txtInstallPercent.setText(overallPercent + "%");
        progressInstaller.setProgress(overallPercent);

        boolean allMandatoryInstalled = ComponentInstallerManager.areAllMandatoryInstalled(states);
        boolean actionable = ComponentInstallerManager.hasAnyActionableComponent(states);
        boolean online = installerManager.isNetworkAvailable();
        boolean hasRemotePending = hasPendingRemote(states);

        if (isInstalling) {
            btnInstallAll.setEnabled(false);
            txtBtnInstallTitle.setText("MEMPROSES");
            txtBtnInstallSub.setText("Unduh " + downloadPercent + "% · Instal " + overallPercent + "%");
        } else if (allMandatoryInstalled) {
            btnInstallAll.setEnabled(true);
            if (MODE_SETUP.equals(mode) || MODE_REPAIR.equals(mode)) {
                txtBtnInstallTitle.setText("LANJUTKAN");
                txtBtnInstallSub.setText("Buka ringkasan setup");
            } else {
                txtBtnInstallTitle.setText("BUKA HOME");
                txtBtnInstallSub.setText("Semua komponen wajib siap");
            }
        } else if (MODE_REPAIR.equals(mode) && actionable && hasRemotePending && online) {
            btnInstallAll.setEnabled(true);
            txtBtnInstallTitle.setText("PERBAIKI SEKARANG");
            txtBtnInstallSub.setText(ComponentDownloadManager.formatBytes(downloadBytes) + " · HTTPS + SHA-256");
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

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        containerComponents.removeAllViews();

        for (ComponentInstallerManager.ComponentState st : states) {
            View row = inflater.inflate(R.layout.item_installer_component, containerComponents, false);
            ImageView iconView = row.findViewById(R.id.img_component_icon);
            TextView titleView = row.findViewById(R.id.txt_component_title);
            TextView descView = row.findViewById(R.id.txt_component_desc);
            TextView metaView = row.findViewById(R.id.txt_component_meta);
            TextView detailView = row.findViewById(R.id.txt_component_detail);
            TextView statusView = row.findViewById(R.id.txt_component_status);
            View dotView = row.findViewById(R.id.dot_component_status);
            ProgressBar spinner = row.findViewById(R.id.spinner_component);
            ProgressBar itemProgress = row.findViewById(R.id.progress_component_item);
            MaterialButton btnRetry = row.findViewById(R.id.btn_component_retry);

            iconView.setImageResource(resolveIconRes(st.spec.id));
            String badgeTag = st.spec.supportedOnAbi && !st.spec.mandatory ? " (Opsional)" : "";
            titleView.setText(st.spec.name + badgeTag);
            descView.setText(st.spec.description);

            String versionText = !st.version.isEmpty() ? st.version : "v-";
            String sizeText = st.packageSizeBytes > 0
                    ? ComponentDownloadManager.formatBytes(st.packageSizeBytes)
                    : (st.status == ComponentInstallerManager.Status.INSTALLED ? "verified" : "-");
            metaView.setText(versionText + " · " + installerManager.getDetectedAbi() + " · " + sizeText
                    + (!st.archiveFormat.isEmpty() ? " · " + st.archiveFormat : ""));

            if (st.repairNeeded && st.status != ComponentInstallerManager.Status.INSTALLED
                    && st.repairReason != null && !st.repairReason.isEmpty()) {
                detailView.setText("Perbaikan: " + st.repairReason);
            } else {
                detailView.setText(st.detail);
            }

            int rowPct = 0;
            int dotColor;
            int textColor;
            String label;

            switch (st.status) {
                case INSTALLED:
                    label = "INSTALLED";
                    rowPct = 100;
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_ok);
                    textColor = dotColor;
                    spinner.setVisibility(View.GONE);
                    dotView.setVisibility(View.VISIBLE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case DOWNLOADING:
                    label = "DOWNLOADING " + st.downloadPercent + "%";
                    rowPct = Math.max(0, Math.min(100, st.downloadPercent));
                    if (st.packageSizeBytes > 0 && st.downloadedBytes > 0) {
                        detailView.setText("DOWNLOADING " + st.downloadPercent + "% ("
                                + ComponentDownloadManager.formatBytes(st.downloadedBytes)
                                + " / " + ComponentDownloadManager.formatBytes(st.packageSizeBytes)
                                + " · " + ComponentDownloadManager.formatSpeed(st.speedBytesPerSec) + ")");
                    }
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_accent_bright);
                    textColor = dotColor;
                    spinner.setVisibility(View.VISIBLE);
                    dotView.setVisibility(View.GONE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case VERIFYING:
                    label = "VERIFYING";
                    rowPct = 88;
                    dotColor = 0xFF38BDF8;
                    textColor = dotColor;
                    spinner.setVisibility(View.VISIBLE);
                    dotView.setVisibility(View.GONE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case INSTALLING:
                    label = "INSTALLING " + st.progressPercent + "%";
                    rowPct = Math.max(0, Math.min(100, st.progressPercent));
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_accent_bright);
                    textColor = dotColor;
                    spinner.setVisibility(View.VISIBLE);
                    dotView.setVisibility(View.GONE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case FAILED:
                    label = "ERROR";
                    rowPct = Math.max(0, Math.min(100, st.downloadPercent));
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_danger);
                    textColor = dotColor;
                    spinner.setVisibility(View.GONE);
                    dotView.setVisibility(View.VISIBLE);
                    btnRetry.setVisibility(View.VISIBLE);
                    btnRetry.setEnabled(!isInstalling && st.isPackageAvailable());
                    final String retryId = st.spec.id;
                    btnRetry.setOnClickListener(v -> startInstallation(retryId));
                    break;
                case READY_TO_DOWNLOAD:
                    label = st.repairNeeded ? "REPAIR NEEDED" : "READY TO DOWNLOAD";
                    rowPct = st.hasResumablePart ? Math.max(10, st.downloadPercent) : 0;
                    dotColor = st.repairNeeded
                            ? ContextCompat.getColor(requireContext(), R.color.nexora_warning)
                            : 0xFF38BDF8;
                    textColor = st.repairNeeded ? 0xFFFDE68A : 0xFFE0F2FE;
                    spinner.setVisibility(View.GONE);
                    dotView.setVisibility(View.VISIBLE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case WAITING:
                    label = st.repairNeeded ? "REPAIR LOCAL" : "WAITING";
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_accent_bright);
                    textColor = 0xFFE2E8F0;
                    spinner.setVisibility(View.GONE);
                    dotView.setVisibility(View.VISIBLE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case NOT_AVAILABLE:
                default:
                    label = "NOT AVAILABLE";
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_warning);
                    textColor = 0xFFFDE68A;
                    spinner.setVisibility(View.GONE);
                    dotView.setVisibility(View.VISIBLE);
                    btnRetry.setVisibility(View.GONE);
                    break;
            }

            itemProgress.setProgress(rowPct);
            statusView.setText(label);
            statusView.setTextColor(textColor);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(dotColor);
            dotView.setBackground(dotBg);

            containerComponents.addView(row);
        }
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int resolveIconRes(String componentId) {
        if ("java_8".equals(componentId)
                || "java_17".equals(componentId)
                || "java_21".equals(componentId)
                || "java_25".equals(componentId)) {
            return R.drawable.ic_comp_java;
        }
        if ("caciocavallo".equals(componentId)) return R.drawable.ic_comp_cacio;
        if ("lwjgl".equals(componentId)) return R.drawable.ic_comp_lwjgl;
        if ("jna".equals(componentId)) return R.drawable.ic_comp_jna;
        if ("native_libs".equals(componentId)) return R.drawable.ic_comp_native;
        if ("launcher_components".equals(componentId)) return R.drawable.ic_comp_launcher;
        return R.drawable.ic_comp_cube;
    }
}
