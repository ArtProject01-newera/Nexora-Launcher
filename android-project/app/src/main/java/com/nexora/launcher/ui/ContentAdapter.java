package com.nexora.launcher.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.R;
import com.nexora.launcher.content.ContentManager;

import java.util.ArrayList;
import java.util.List;

public class ContentAdapter extends RecyclerView.Adapter<ContentAdapter.Holder> {

    public interface ActionListener {
        void onToggle(ContentManager.ContentItem item);
        void onDelete(ContentManager.ContentItem item);
    }

    private final List<ContentManager.ContentItem> items = new ArrayList<>();
    private final ActionListener listener;
    private String targetMcVersion = "";

    public ContentAdapter(ActionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<ContentManager.ContentItem> list) {
        submitList(list, "");
    }

    public void submitList(List<ContentManager.ContentItem> list, String targetMcVersion) {
        this.targetMcVersion = targetMcVersion != null ? targetMcVersion : "";
        items.clear();
        if (list != null) {
            items.addAll(list);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_content_entry, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Context ctx = holder.itemView.getContext();
        ContentManager.ContentItem item = items.get(position);

        holder.txtName.setText(item.displayName);
        holder.txtName.setAlpha(item.enabled ? 1.0f : 0.6f);

        StringBuilder badge = new StringBuilder();
        if (!item.detectedLoader.isEmpty()) {
            badge.append(item.detectedLoader);
        }
        if (!item.detectedMcVersion.isEmpty()) {
            if (badge.length() > 0) badge.append(" · ");
            badge.append(item.detectedMcVersion);
        }
        if (badge.length() > 0) {
            holder.txtBadge.setVisibility(View.VISIBLE);
            holder.txtBadge.setText(badge.toString());
            int badgeColor = !item.validArchive
                    ? R.color.nexora_danger
                    : (item.compatibleWithTarget ? R.color.nexora_accent_glow : R.color.nexora_warning);
            holder.txtBadge.setTextColor(ContextCompat.getColor(ctx, badgeColor));
        } else {
            holder.txtBadge.setVisibility(View.GONE);
        }

        String sizeLabel = ContentManager.formatFileSize(item.sizeBytes);
        String statusLabel = item.enabled ? "Enabled" : "Disabled";
        holder.txtMeta.setText(sizeLabel + " · " + statusLabel);
        holder.txtMeta.setTextColor(ContextCompat.getColor(
                ctx,
                item.enabled ? R.color.nexora_ok : R.color.nexora_text_secondary
        ));

        String warning = "";
        int warnColor = R.color.nexora_warning;
        if (!item.validArchive) {
            warning = item.validationMessage.isEmpty()
                    ? "Invalid or corrupted archive"
                    : item.validationMessage;
            warnColor = R.color.nexora_danger;
        } else if (!item.compatibleWithTarget && !targetMcVersion.isEmpty()) {
            warning = "Version hint (" + item.detectedMcVersion + ") may not match MC " + targetMcVersion;
        } else if (!item.validationMessage.isEmpty()) {
            warning = item.validationMessage;
        }
        if (!warning.isEmpty()) {
            holder.txtWarning.setVisibility(View.VISIBLE);
            holder.txtWarning.setText(warning);
            holder.txtWarning.setTextColor(ContextCompat.getColor(ctx, warnColor));
        } else {
            holder.txtWarning.setVisibility(View.GONE);
        }

        holder.btnToggle.setText(item.enabled ? "Disable" : "Enable");
        holder.btnToggle.setTextColor(ContextCompat.getColor(
                ctx,
                item.enabled ? R.color.nexora_text_primary : R.color.nexora_ok
        ));
        holder.btnToggle.setOnClickListener(v -> listener.onToggle(item));
        holder.btnDelete.setOnClickListener(v -> listener.onDelete(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView txtName;
        final TextView txtBadge;
        final TextView txtMeta;
        final TextView txtWarning;
        final MaterialButton btnToggle;
        final MaterialButton btnDelete;

        Holder(@NonNull View itemView) {
            super(itemView);
            txtName = itemView.findViewById(R.id.txt_content_name);
            txtBadge = itemView.findViewById(R.id.txt_content_badge);
            txtMeta = itemView.findViewById(R.id.txt_content_meta);
            txtWarning = itemView.findViewById(R.id.txt_content_warning);
            btnToggle = itemView.findViewById(R.id.btn_content_toggle);
            btnDelete = itemView.findViewById(R.id.btn_content_delete);
        }
    }
}
