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
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.runtime.ComponentInstallerManager;

import java.util.List;

/**
 * Native landscape NEXORA Component Installer screen.
 * Installs strictly from local bundled APK assets or app-scoped component_packages/.
 * Never performs automatic downloads and never simulates progress.
 */
public class ComponentInstallerFragment extends Fragment {

    private ComponentInstallerManager installerManager;
    private List<ComponentInstallerManager.ComponentState> currentStates;
    private boolean isInstalling = false;

    private LinearLayout containerComponents;
    private TextView txtInfoArch;
    private TextView txtInfoPkgPath;
    private TextView txtInstallStatusDesc;
    private TextView txtInstallPercent;
    private ProgressBar progressInstaller;
    private LinearLayout btnInstallAll;
    private TextView txtBtnInstallTitle;
    private TextView txtBtnInstallSub;
    private MaterialButton btnRescan;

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
        txtInstallStatusDesc = view.findViewById(R.id.txt_install_status_desc);
        txtInstallPercent = view.findViewById(R.id.txt_install_percent);
        progressInstaller = view.findViewById(R.id.progress_installer);
        btnInstallAll = view.findViewById(R.id.btn_install_all);
        txtBtnInstallTitle = view.findViewById(R.id.txt_btn_install_title);
        txtBtnInstallSub = view.findViewById(R.id.txt_btn_install_sub);
        btnRescan = view.findViewById(R.id.btn_rescan_components);

        txtInfoArch.setText("Arsitektur: " + installerManager.getAbiDisplayLabel());
        txtInfoPkgPath.setText("Paket lokal: assets/components/ atau "
                + installerManager.getLocalPackageDirectory().getAbsolutePath());

        btnRescan.setOnClickListener(v -> {
            if (!isInstalling) {
                refreshStates();
            }
        });

        btnInstallAll.setOnClickListener(v -> {
            if (!isInstalling && ComponentInstallerManager.canStartInstall(currentStates)) {
                startInstallation(null);
            }
        });

        refreshStates();
    }

    private void refreshStates() {
        currentStates = installerManager.inspectAll();
        int overall = ComponentInstallerManager.computeOverallPercent(currentStates);
        List<String> missingMandatory = installerManager.getMissingMandatoryArchives(currentStates);
        boolean canInstall = ComponentInstallerManager.canStartInstall(currentStates);
        boolean allInstalled = overall == 100 && missingMandatory.isEmpty();

        String statusMsg;
        if (allInstalled) {
            statusMsg = "Semua komponen wajib sudah terpasang & terverifikasi.";
        } else if (!missingMandatory.isEmpty()) {
            statusMsg = "Paket lokal belum lengkap (" + missingMandatory.size()
                    + " file wajib belum tersedia).";
        } else if (canInstall) {
            statusMsg = "Tekan tombol PASANG untuk mengekstrak & memverifikasi komponen.";
        } else {
            statusMsg = "Siap.";
        }

        render(currentStates, overall, statusMsg);
    }

    private void startInstallation(@Nullable String onlyComponentId) {
        if (isInstalling || currentStates == null) return;
        isInstalling = true;
        btnRescan.setEnabled(false);
        btnInstallAll.setEnabled(false);
        txtBtnInstallTitle.setText("MEMASANG");
        txtBtnInstallSub.setText("Mohon tunggu...");

        NexoraApplication.getInstance().getIoExecutor().execute(() ->
                installerManager.installPending(currentStates, onlyComponentId, new ComponentInstallerManager.InstallListener() {
                    @Override
                    public void onStateUpdated(List<ComponentInstallerManager.ComponentState> states, int overallPercent, String message) {
                        if (!isAdded()) return;
                        requireActivity().runOnUiThread(() -> render(states, overallPercent, message));
                    }

                    @Override
                    public void onFinished(List<ComponentInstallerManager.ComponentState> states, boolean allSucceeded, String message) {
                        if (!isAdded()) return;
                        requireActivity().runOnUiThread(() -> {
                            isInstalling = false;
                            btnRescan.setEnabled(true);
                            currentStates = states;
                            render(states, ComponentInstallerManager.computeOverallPercent(states), message);
                        });
                    }
                })
        );
    }

    private void render(List<ComponentInstallerManager.ComponentState> states, int overallPercent, String message) {
        if (!isAdded()) return;

        txtInstallStatusDesc.setText(message);
        txtInstallPercent.setText(overallPercent + "%");
        progressInstaller.setProgress(overallPercent);

        boolean canInstall = !isInstalling && ComponentInstallerManager.canStartInstall(states);
        List<String> missingMandatory = installerManager.getMissingMandatoryArchives(states);
        boolean allInstalled = overallPercent == 100 && missingMandatory.isEmpty();

        btnInstallAll.setEnabled(canInstall);
        if (isInstalling) {
            txtBtnInstallTitle.setText("MEMASANG");
            txtBtnInstallSub.setText("Mohon tunggu...");
        } else if (allInstalled) {
            txtBtnInstallTitle.setText("TERPASANG");
            txtBtnInstallSub.setText("Semua komponen siap");
        } else if (!missingMandatory.isEmpty()) {
            txtBtnInstallTitle.setText("PASANG");
            txtBtnInstallSub.setText("File wajib belum lengkap");
        } else {
            txtBtnInstallTitle.setText("PASANG");
            txtBtnInstallSub.setText("Mulai Instalasi");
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
            titleView.setText(st.spec.name);
            descView.setText(st.spec.description);
            detailView.setText(st.detail);

            int dotColor;
            int textColor;
            String label;

            switch (st.status) {
                case INSTALLED:
                    label = "Installed";
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_ok);
                    textColor = dotColor;
                    spinner.setVisibility(View.GONE);
                    dotView.setVisibility(View.VISIBLE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case INSTALLING:
                    label = "Installing " + st.progressPercent + "%";
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_accent_bright);
                    textColor = dotColor;
                    spinner.setVisibility(View.VISIBLE);
                    dotView.setVisibility(View.GONE);
                    btnRetry.setVisibility(View.GONE);
                    break;
                case FAILED:
                    label = "Failed";
                    dotColor = ContextCompat.getColor(requireContext(), R.color.nexora_danger);
                    textColor = dotColor;
                    spinner.setVisibility(View.GONE);
                    dotView.setVisibility(View.VISIBLE);
                    btnRetry.setVisibility(View.VISIBLE);
                    btnRetry.setEnabled(!isInstalling && st.isPackageAvailable());
                    final String retryId = st.spec.id;
                    btnRetry.setOnClickListener(v -> startInstallation(retryId));
                    break;
                case WAITING:
                default:
                    label = "Waiting";
                    dotColor = st.isPackageAvailable()
                            ? ContextCompat.getColor(requireContext(), R.color.nexora_accent_bright)
                            : ContextCompat.getColor(requireContext(), R.color.nexora_warning);
                    textColor = 0xFFCBD5E1;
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
