package com.nexora.launcher.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.nexora.launcher.BuildConfig;
import com.nexora.launcher.R;
import com.nexora.launcher.runtime.AbiDetector;
import com.nexora.launcher.runtime.JavaRuntimeManager;

/**
 * Displays real build version, flavor architecture (ARM64 vs ARMv7),
 * auto-detected device ABI capabilities, license notice, and OAuth setup summary.
 */
public class AboutFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_about, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        JavaRuntimeManager rm = new JavaRuntimeManager(requireContext());
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(requireContext());
        TextView txtMeta = view.findViewById(R.id.txt_about_meta);
        txtMeta.setText(
                "Package: " + BuildConfig.APPLICATION_ID
                        + "\nVersion: " + BuildConfig.VERSION_NAME
                        + "\nAPK Build Architecture: " + BuildConfig.TARGET_ARCH_LABEL + " [" + BuildConfig.TARGET_ABI + "]"
                        + "\nDetected Device ABI: " + caps.primaryAbi + (caps.is64Bit ? " (64-bit)" : " (32-bit)")
                        + "\nSupported Device ABIs: " + caps.supportedAbis.toString()
                        + "\nOpenJDK / LWJGL Arch: " + caps.openJdkArch + " / " + caps.lwjglArch
                        + "\nVulkan 1.1 Support: " + (caps.supportsVulkan11 ? "Yes" : "No")
                        + "\nMax RAM Limit: " + BuildConfig.MAX_RAM_MB + " MB"
                        + "\nInstalled Java Runtimes: "
                        + (rm.getInstalledJavaMajors().isEmpty() ? "None installed yet" : rm.getInstalledJavaMajors().toString())
        );
    }
}
