package com.nexora.launcher.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.R;
import com.nexora.launcher.content.ContentManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ContentAdapter extends RecyclerView.Adapter<ContentAdapter.Holder> {

    public interface ActionListener {
        void onToggle(ContentManager.ContentItem item);
        void onDelete(ContentManager.ContentItem item);
    }

    private final List<ContentManager.ContentItem> items = new ArrayList<>();
    private final ActionListener listener;

    public ContentAdapter(ActionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<ContentManager.ContentItem> list) {
        items.clear();
        items.addAll(list);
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
        ContentManager.ContentItem item = items.get(position);
        holder.txtName.setText(item.displayName);
        String sizeKb = String.format(Locale.US, "%.1f KB", item.sizeBytes / 1024f);
        holder.txtMeta.setText(sizeKb + " · " + (item.enabled ? "Enabled" : "Disabled"));
        holder.btnToggle.setText(item.enabled ? "Disable" : "Enable");
        holder.btnToggle.setOnClickListener(v -> listener.onToggle(item));
        holder.btnDelete.setOnClickListener(v -> listener.onDelete(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView txtName;
        final TextView txtMeta;
        final MaterialButton btnToggle;
        final MaterialButton btnDelete;

        Holder(@NonNull View itemView) {
            super(itemView);
            txtName = itemView.findViewById(R.id.txt_content_name);
            txtMeta = itemView.findViewById(R.id.txt_content_meta);
            btnToggle = itemView.findViewById(R.id.btn_content_toggle);
            btnDelete = itemView.findViewById(R.id.btn_content_delete);
        }
    }
}
