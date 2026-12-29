package com.nexora.launcher.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.content.ModrinthClient;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ModrinthAdapter extends RecyclerView.Adapter<ModrinthAdapter.Holder> {

    public interface DownloadListener {
        void onDownloadClicked(ModrinthClient.ProjectSummary project);
    }

    private final List<ModrinthClient.ProjectSummary> items = new ArrayList<>();
    private final Set<String> activeDownloads = new HashSet<>();
    private final LruCache<String, Bitmap> iconCache = new LruCache<>(32);
    private final Set<String> pendingIconUrls = new HashSet<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ModrinthClient client;
    private final DownloadListener listener;

    public ModrinthAdapter(ModrinthClient client, DownloadListener listener) {
        this.client = client;
        this.listener = listener;
    }

    public void submitList(List<ModrinthClient.ProjectSummary> list) {
        items.clear();
        if (list != null) {
            items.addAll(list);
        }
        notifyDataSetChanged();
    }

    public void setDownloading(String projectId, boolean downloading) {
        if (projectId == null) return;
        if (downloading) {
            activeDownloads.add(projectId);
        } else {
            activeDownloads.remove(projectId);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_modrinth_project, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        ModrinthClient.ProjectSummary item = items.get(position);
        holder.txtTitle.setText(item.title);
        holder.txtDownloads.setText(ModrinthClient.formatDownloads(item.downloads) + " DL");
        holder.txtDesc.setText(item.description.isEmpty() ? "No description provided." : item.description);

        StringBuilder meta = new StringBuilder();
        String loadersLabel = item.getLoadersLabel();
        if (!loadersLabel.isEmpty()) {
            meta.append(loadersLabel).append(" · ");
        }
        meta.append("MC ").append(item.getLatestVersionRange());
        if (!item.author.isEmpty()) {
            meta.append(" · by ").append(item.author);
        }
        holder.txtMeta.setText(meta.toString());

        boolean busy = activeDownloads.contains(item.projectId);
        holder.btnDownload.setEnabled(!busy);
        holder.btnDownload.setText(busy ? "Loading..." : "Download");
        holder.btnDownload.setOnClickListener(v -> listener.onDownloadClicked(item));

        bindIcon(holder.imgIcon, item.iconUrl);
    }

    private void bindIcon(ImageView view, String url) {
        view.setTag(url);
        if (url == null || url.isEmpty()) {
            view.setImageResource(R.drawable.ic_comp_cube);
            return;
        }
        Bitmap cached = iconCache.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageResource(R.drawable.ic_comp_cube);
        synchronized (pendingIconUrls) {
            if (pendingIconUrls.contains(url)) return;
            pendingIconUrls.add(url);
        }
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            Bitmap decoded = null;
            try {
                byte[] bytes = client.downloadIconBytes(url);
                if (bytes != null && bytes.length > 0) {
                    decoded = decodeSampledBitmap(bytes, 128, 128);
                    if (decoded != null) {
                        iconCache.put(url, decoded);
                    }
                }
            } catch (Exception ignored) {
                // Keep placeholder icon on failure
            } finally {
                synchronized (pendingIconUrls) {
                    pendingIconUrls.remove(url);
                }
            }
            final Bitmap finalBmp = decoded;
            if (finalBmp != null) {
                mainHandler.post(() -> {
                    if (url.equals(view.getTag())) {
                        view.setImageBitmap(finalBmp);
                    }
                });
            }
        });
    }

    private static Bitmap decodeSampledBitmap(byte[] bytes, int reqW, int reqH) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        int sample = 1;
        while ((bounds.outHeight / sample) > reqH * 2 || (bounds.outWidth / sample) > reqW * 2) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView imgIcon;
        final TextView txtTitle;
        final TextView txtDownloads;
        final TextView txtDesc;
        final TextView txtMeta;
        final MaterialButton btnDownload;

        Holder(@NonNull View itemView) {
            super(itemView);
            imgIcon = itemView.findViewById(R.id.img_modrinth_icon);
            txtTitle = itemView.findViewById(R.id.txt_modrinth_title);
            txtDownloads = itemView.findViewById(R.id.txt_modrinth_downloads);
            txtDesc = itemView.findViewById(R.id.txt_modrinth_desc);
            txtMeta = itemView.findViewById(R.id.txt_modrinth_meta);
            btnDownload = itemView.findViewById(R.id.btn_modrinth_download);
        }
    }
}
