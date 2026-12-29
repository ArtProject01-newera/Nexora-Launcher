package com.nexora.launcher.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.nexora.launcher.MainActivity;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.minecraft.InstalledVersionStore;

import java.util.Set;

/**
 * Displays real installed Minecraft versions and scoped download cache readiness.
 */
public class DownloadsFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_downloads, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        TextView txtSummary = view.findViewById(R.id.txt_downloads_summary);
        InstalledVersionStore store = new InstalledVersionStore(NexoraApplication.getInstance().getFileManager());
        Set<String> installed = store.getInstalledVersionIds();

        if (installed.isEmpty()) {
            txtSummary.setText("No Minecraft versions installed yet.\nOpen Versions to download an official Mojang build.");
        } else {
            StringBuilder sb = new StringBuilder("Installed Minecraft versions:\n");
            for (String id : installed) {
                sb.append("• Minecraft ").append(id).append(" (ready)\n");
            }
            txtSummary.setText(sb.toString().trim());
        }

        view.findViewById(R.id.btn_downloads_open_versions).setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(R.id.nav_versions);
            }
        });
        view.findViewById(R.id.btn_downloads_open_tasks).setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openTasksScreen();
            }
        });
    }
}
