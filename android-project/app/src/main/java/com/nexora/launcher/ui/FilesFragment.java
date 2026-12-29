package com.nexora.launcher.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.files.MinecraftFileManager;

import java.io.File;

public class FilesFragment extends Fragment {

    private MinecraftFileManager fileManager;
    private TextView txtRoot;
    private TextView txtSummary;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_files, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        fileManager = NexoraApplication.getInstance().getFileManager();
        txtRoot = view.findViewById(R.id.txt_files_root);
        txtSummary = view.findViewById(R.id.txt_files_summary);
        MaterialButton btnRefresh = view.findViewById(R.id.btn_refresh_files);

        btnRefresh.setOnClickListener(v -> renderFolders());
        renderFolders();
    }

    private void renderFolders() {
        fileManager.ensureDirectoryStructure();
        txtRoot.setText("Scoped root: " + fileManager.getRootDir().getAbsolutePath());
        StringBuilder sb = new StringBuilder();
        appendRow(sb, "versions", fileManager.getVersionsDir());
        appendRow(sb, "libraries", fileManager.getLibrariesDir());
        appendRow(sb, "assets", fileManager.getAssetsDir());
        appendRow(sb, "mods", fileManager.getModsDir());
        appendRow(sb, "resourcepacks", fileManager.getResourcePacksDir());
        appendRow(sb, "shaderpacks", fileManager.getShaderPacksDir());
        appendRow(sb, "screenshots", fileManager.getScreenshotsDir());
        appendRow(sb, "logs", fileManager.getLogsDir());
        appendRow(sb, "crash-reports", fileManager.getCrashReportsDir());
        appendRow(sb, "nexora_controls", fileManager.getControlsDir());
        txtSummary.setText(sb.toString().trim());
    }

    private void appendRow(StringBuilder sb, String label, File dir) {
        String[] children = dir.list();
        int count = children == null ? 0 : children.length;
        sb.append(label).append(" — ").append(count).append(count == 1 ? " item\n" : " items\n");
    }
}
