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

import java.util.List;

/**
 * Native landscape NEXORA Hybrid Component Installer screen.
 * Supports online verified HTTPS downloads (resumable + SHA-256) and offline local archives.
 * Never simulates progress and transparently surfaces blocked standalone components.
 */
public class ComponentInstallerFragment extends Fragment {

    private ComponentInstallerManager installerManager;
    private List<ComponentInstallerManager.ComponentState> currentStates;
    private boolean isInstalling = false;

    private LinearLayout containerComponents;
    private TextView txtInfoArch;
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

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_installer, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        installerManager = new ComponentInstallerManager(requireContext());

        containerComponents = view.findViewById(R.id.container_components);
        txtInfoArch = view.findViewById(R.id.txt_info_arch);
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

        txtInfoArch.setText("Arsitektur: " + installerManager.getAbiDisplayLabel());
        txtInfoPkgPath.setText("Cache permanen: " + installerManager.getDownloadsDirectory().getAbsolutePath()
                + "\nPaket lokal: " + installerManager.getLocalPackageDirectory().getAbsolutePath());

        btnRescan.setOnClickListener(v -> {
            if (!isInstalling) {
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
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToTab(R.id.nav_dashboard);
                }
                return;
            }
            if (ComponentInstallerManager.hasAnyActionableComponent(currentStates)) {
                startInstallation(null);
            }
        });

        refreshStates();
    }

    private void refreshStates() {
        currentStates = installerManager.inspectAll();
        int downloadPct = ComponentInstallerManager.computeDownloadPercent(currentStates);
        int overall = ComponentInstallerManager.computeOverallPercent(currentStates);
        boolean allMandatoryInstalled = ComponentInstallerManager.areAllMandatoryInstalled(currentStates);
        boolean actionable = ComponentInstallerManager.hasAnyActionableComponent(currentStates);
        boolean online = installerManager.isNetworkAvailable();
        List<String> blocked = installerManager.getBlockedMandatoryComponents(currentStates);

        String statusMsg;
        if (allMandatoryInstalled) {
            statusMsg = "Semua komponen wajib sudah terpasang & terverifikasi.";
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
            txtBtnInstallTitle.setText("JALANKAN NEXORA");
            txtBtnInstallSub.setText("Semua komponen wajib siap");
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
            TextView detailView = row.findViewById(R.id.txt_component_detail);
            TextView statusView = row.findViewById(R.id.txt_component_status);
            View dotView = row.findViewById(R.id.dot_component_status);
            ProgressBar spinner = row.findViewById(R.id.spinner_component);
            MaterialButton btnRetry = row.findViewById(R.id.btn_component_retry);

            iconView.setImageResource(resolveIconRes(st.spec.id));
            String badgeTag = st.spec.supportedOnAbi && !st.spec.mandatory ? " (Opsional)" : "";
            titleView.setText(st.spec.name + badgeTag);
            descView.setText(st.spec.description);
            detailView.setText(st.detail);

            int dotColor;
            int textColor;
            String label;

            switch (st.status) {
                case INSTALLED:
                    label = "INSTALLED";
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_ok);
                    textColor = dotColor;
                    spinner.setVisibility(View.GONE);
                    dotView.setVisibility(View.VISIBLE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case DOWNLOADING:
                    label = "DOWNLOADING " + st.downloadPercent + "%";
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
                    dotColor = 0xFF38BDF8;
                    textColor = dotColor;
                    spinner.setVisibility(View.VISIBLE);
                    dotView.setVisibility(View.GONE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case INSTALLING:
                    label = "INSTALLING " + st.progressPercent + "%";
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_accent_bright);
                    textColor = dotColor;
                    spinner.setVisibility(View.VISIBLE);
                    dotView.setVisibility(View.GONE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case FAILED:
                    label = "ERROR";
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
                    label = "READY TO DOWNLOAD";
                    dotColor = 0xFF38BDF8;
                    textColor = 0xFFE0F2FE;
                    spinner.setVisibility(View.GONE);
                    dotView.setVisibility(View.VISIBLE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case WAITING:
                    label = "WAITING";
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
