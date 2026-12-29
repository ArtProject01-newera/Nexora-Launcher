package com.nexora.launcher.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.nexora.launcher.R;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.JavaRuntimeManager;

public class SettingsFragment extends Fragment {

    private static final int[] JAVA_OPTIONS = new int[]{8, 17, 21};

    private JavaRuntimeManager runtimeManager;
    private LaunchConfig config;

    private SeekBar seekRam;
    private SeekBar seekRes;
    private TextView txtRamValue;
    private TextView txtResValue;
    private Spinner spinnerRenderer;
    private Spinner spinnerJava;
    private EditText editJvmArgs;
    private SwitchMaterial switchAudio;
    private TextView txtFeedback;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        runtimeManager = new JavaRuntimeManager(requireContext());
        config = LaunchConfig.loadOrDefault(requireContext(), NexoraSessionState.get().getSelectedVersionId());

        TextView txtAbi = view.findViewById(R.id.txt_settings_abi);
        String abi = runtimeManager.getPrimaryAbi();
        txtAbi.setText("Device ABI: " + abi + (runtimeManager.isArmV7() ? " (32-bit limits applied)" : " (64-bit)"));

        seekRam = view.findViewById(R.id.seek_ram_mb);
        seekRes = view.findViewById(R.id.seek_resolution);
        txtRamValue = view.findViewById(R.id.txt_ram_value);
        txtResValue = view.findViewById(R.id.txt_res_value);
        spinnerRenderer = view.findViewById(R.id.spinner_renderer);
        spinnerJava = view.findViewById(R.id.spinner_java);
        editJvmArgs = view.findViewById(R.id.edit_jvm_args);
        switchAudio = view.findViewById(R.id.switch_audio);
        txtFeedback = view.findViewById(R.id.txt_settings_feedback);
        MaterialButton btnSave = view.findViewById(R.id.btn_save_settings);

        int maxRam = runtimeManager.isArmV7() ? 2048 : 8192;
        seekRam.setMax(maxRam);
        int currentRam = Math.max(512, Math.min(config.allocatedRamMb, maxRam));
        seekRam.setProgress(currentRam);
        txtRamValue.setText("Allocated RAM: " + currentRam + " MB");
        seekRam.setOnSeekBarChangeListener(new SimpleSeekListener(p -> {
            int clamped = Math.max(512, (p / 128) * 128);
            txtRamValue.setText("Allocated RAM: " + clamped + " MB");
        }));

        int resPercent = Math.max(50, Math.min(100, Math.round(config.resolutionScale * 100f)));
        seekRes.setProgress(resPercent);
        txtResValue.setText("Resolution Scale: " + resPercent + "%");
        seekRes.setOnSeekBarChangeListener(new SimpleSeekListener(p -> {
            int clamped = Math.max(50, p);
            txtResValue.setText("Resolution Scale: " + clamped + "%");
        }));

        String[] rendererNames = new String[LaunchConfig.Renderer.values().length];
        for (int i = 0; i < LaunchConfig.Renderer.values().length; i++) {
            rendererNames[i] = LaunchConfig.Renderer.values()[i].displayName;
        }
        ArrayAdapter<String> rendererAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_dropdown_item,
                rendererNames
        );
        spinnerRenderer.setAdapter(rendererAdapter);
        spinnerRenderer.setSelection(config.renderer.ordinal());

        String[] javaLabels = new String[]{
                "Java 8 (Minecraft ≤ 1.16.5)",
                "Java 17 (Minecraft 1.17 – 1.20.4)",
                "Java 21 (Minecraft 1.20.5+, ARM64)"
        };
        ArrayAdapter<String> javaAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_dropdown_item,
                javaLabels
        );
        spinnerJava.setAdapter(javaAdapter);
        int javaIdx = 2;
        for (int i = 0; i < JAVA_OPTIONS.length; i++) {
            if (JAVA_OPTIONS[i] == config.javaMajor) javaIdx = i;
        }
        spinnerJava.setSelection(javaIdx);

        editJvmArgs.setText(config.customJvmArgs);
        switchAudio.setChecked(config.audioEnabled);

        btnSave.setOnClickListener(v -> saveSettings());
    }

    private void saveSettings() {
        int maxRam = runtimeManager.isArmV7() ? 2048 : 8192;
        config.allocatedRamMb = Math.max(512, Math.min((seekRam.getProgress() / 128) * 128, maxRam));
        config.resolutionScale = Math.max(0.5f, Math.min(1.0f, seekRes.getProgress() / 100f));
        config.renderer = LaunchConfig.Renderer.values()[spinnerRenderer.getSelectedItemPosition()];
        config.javaMajor = JAVA_OPTIONS[spinnerJava.getSelectedItemPosition()];
        config.customJvmArgs = editJvmArgs.getText().toString().trim();
        config.audioEnabled = switchAudio.isChecked();

        String abi = runtimeManager.getPrimaryAbi();
        if (!JavaRuntimeManager.isJavaSupportedOnAbi(config.javaMajor, abi)) {
            txtFeedback.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_warning));
            txtFeedback.setText("Saved with warning: Java " + config.javaMajor + " is unsupported on " + abi + ".");
        } else if (config.renderer == LaunchConfig.Renderer.ZINK && !runtimeManager.isArm64()) {
            txtFeedback.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_warning));
            txtFeedback.setText("Saved with warning: Zink (Vulkan) requires arm64-v8a.");
        } else {
            txtFeedback.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_accent));
            txtFeedback.setText("Settings saved for " + abi + ".");
        }
        config.save(requireContext());
    }

    private static class SimpleSeekListener implements SeekBar.OnSeekBarChangeListener {
        interface Callback {
            void onChanged(int progress);
        }

        private final Callback cb;

        SimpleSeekListener(Callback cb) {
            this.cb = cb;
        }

        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            cb.onChanged(progress);
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {}

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {}
    }
}
