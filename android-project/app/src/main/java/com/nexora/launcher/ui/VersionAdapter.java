package com.nexora.launcher.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.nexora.launcher.R;
import com.nexora.launcher.minecraft.VersionManifestService;
import com.nexora.launcher.runtime.JavaRuntimeManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class VersionAdapter extends RecyclerView.Adapter<VersionAdapter.Holder> {

    public interface OnVersionClickListener {
        void onVersionClicked(VersionManifestService.VersionEntry entry);
    }

    private final List<VersionManifestService.VersionEntry> items = new ArrayList<>();
    private final Set<String> installedIds = new HashSet<>();
    private final OnVersionClickListener listener;
    private String selectedId;

    public VersionAdapter(OnVersionClickListener listener) {
        this.listener = listener;
    }

    public void submitList(
            List<VersionManifestService.VersionEntry> entries,
            String selectedId,
            Set<String> installedVersionIds
    ) {
        this.items.clear();
        this.items.addAll(entries);
        this.selectedId = selectedId;
        this.installedIds.clear();
        if (installedVersionIds != null) {
            this.installedIds.addAll(installedVersionIds);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_minecraft_version, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        VersionManifestService.VersionEntry entry = items.get(position);
        int javaMajor = JavaRuntimeManager.recommendJavaMajor(entry.id);
        boolean isInstalled = installedIds.contains(entry.id);
        holder.txtId.setText(entry.id);
        String date = entry.releaseTime != null && entry.releaseTime.length() >= 10
                ? entry.releaseTime.substring(0, 10)
                : "";
        holder.txtMeta.setText(entry.type + " · " + date + (isInstalled ? " · Installed" : ""));
        holder.txtJava.setText("Java " + javaMajor);

        boolean active = entry.id.equals(selectedId);
        int idColor = ContextCompat.getColor(
                holder.itemView.getContext(),
                active ? R.color.nexora_accent : R.color.nexora_text_primary
        );
        holder.txtId.setTextColor(idColor);

        holder.itemView.setOnClickListener(v -> {
            selectedId = entry.id;
            notifyDataSetChanged();
            listener.onVersionClicked(entry);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView txtId;
        final TextView txtMeta;
        final TextView txtJava;

        Holder(@NonNull View itemView) {
            super(itemView);
            txtId = itemView.findViewById(R.id.txt_version_id);
            txtMeta = itemView.findViewById(R.id.txt_version_meta);
            txtJava = itemView.findViewById(R.id.txt_version_java);
        }
    }
}
