package com.nexora.launcher.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.R;
import com.nexora.launcher.runtime.ComponentDownloadManager;
import com.nexora.launcher.runtime.ComponentInstallerManager;

import java.util.ArrayList;
import java.util.List;

/**
 * High-performance RecyclerView adapter for NEXORA First-Time Setup / Component Installer.
 *
 * Eliminates removeAllViews() layout thrashing by reusing ViewHolders with stable IDs,
 * cached GradientDrawable status dots, and payload-based partial row updates.
 */
public class ComponentInstallerAdapter extends RecyclerView.Adapter<ComponentInstallerAdapter.ViewHolder> {

    private static final Object PAYLOAD_PROGRESS = new Object();

    public interface OnRetryClickListener {
        void onRetry(String componentId);
    }

    private final List<ComponentInstallerManager.ComponentState> items = new ArrayList<>();
    private final String detectedAbi;
    private final OnRetryClickListener retryListener;
    private boolean installing = false;

    public ComponentInstallerAdapter(String detectedAbi, OnRetryClickListener retryListener) {
        this.detectedAbi = detectedAbi != null ? detectedAbi : "";
        this.retryListener = retryListener;
        setHasStableIds(true);
    }

    public void setInstalling(boolean installing) {
        if (this.installing == installing) return;
        this.installing = installing;
        if (!items.isEmpty()) {
            notifyItemRangeChanged(0, items.size(), PAYLOAD_PROGRESS);
        }
    }

    public void submitList(List<ComponentInstallerManager.ComponentState> nextList) {
        if (nextList == null || nextList.isEmpty()) {
            if (!items.isEmpty()) {
                int oldSize = items.size();
                items.clear();
                notifyItemRangeRemoved(0, oldSize);
            }
            return;
        }

        // Fast path: same component IDs in same order (true during all progress ticks) -> targeted payload updates
        if (items.size() == nextList.size()) {
            boolean sameOrder = true;
            for (int i = 0; i < items.size(); i++) {
                if (!items.get(i).spec.id.equals(nextList.get(i).spec.id)) {
                    sameOrder = false;
                    break;
                }
            }
            if (sameOrder) {
                for (int i = 0; i < items.size(); i++) {
                    ComponentInstallerManager.ComponentState prev = items.get(i);
                    ComponentInstallerManager.ComponentState next = nextList.get(i);
                    if (hasRowChanged(prev, next)) {
                        items.set(i, next.copy());
                        notifyItemChanged(i, PAYLOAD_PROGRESS);
                    }
                }
                return;
            }
        }

        items.clear();
        for (ComponentInstallerManager.ComponentState st : nextList) {
            items.add(st.copy());
        }
        notifyDataSetChanged();
    }

    private boolean hasRowChanged(
            ComponentInstallerManager.ComponentState a,
            ComponentInstallerManager.ComponentState b
    ) {
        if (a.status != b.status) return true;
        if (a.downloadPercent != b.downloadPercent) return true;
        if (a.progressPercent != b.progressPercent) return true;
        if (a.downloadedBytes != b.downloadedBytes) return true;
        if (a.speedBytesPerSec != b.speedBytesPerSec) return true;
        if (a.repairNeeded != b.repairNeeded) return true;
        if (a.hasResumablePart != b.hasResumablePart) return true;
        if (a.packageSizeBytes != b.packageSizeBytes) return true;
        if (!safeEquals(a.detail, b.detail)) return true;
        if (!safeEquals(a.repairReason, b.repairReason)) return true;
        if (!safeEquals(a.version, b.version)) return true;
        return false;
    }

    private static boolean safeEquals(String a, String b) {
        if (a == null) return b == null;
        return a.equals(b);
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).spec.id.hashCode();
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_installer_component, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        bindFull(holder, items.get(position));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty()) {
            bindDynamic(holder, items.get(position));
            return;
        }
        bindFull(holder, items.get(position));
    }

    private void bindFull(ViewHolder h, ComponentInstallerManager.ComponentState st) {
        h.iconView.setImageResource(resolveIconRes(st.spec.id));
        String badgeTag = st.spec.supportedOnAbi && !st.spec.mandatory ? " (Opsional)" : "";
        h.titleView.setText(st.spec.name + badgeTag);
        h.descView.setText(st.spec.description);
        bindDynamic(h, st);
    }

    private void bindDynamic(ViewHolder h, ComponentInstallerManager.ComponentState st) {
        Context ctx = h.itemView.getContext();
        String versionText = !st.version.isEmpty() ? st.version : "v-";
        String sizeText = st.packageSizeBytes > 0
                ? ComponentDownloadManager.formatBytes(st.packageSizeBytes)
                : (st.status == ComponentInstallerManager.Status.INSTALLED ? "verified" : "-");
        h.metaView.setText(versionText + " · " + detectedAbi + " · " + sizeText
                + (!st.archiveFormat.isEmpty() ? " · " + st.archiveFormat : ""));

        boolean showRepairPrefix = st.repairNeeded
                && (st.status == ComponentInstallerManager.Status.WAITING
                || st.status == ComponentInstallerManager.Status.READY_TO_DOWNLOAD
                || st.status == ComponentInstallerManager.Status.NOT_AVAILABLE)
                && st.repairReason != null && !st.repairReason.isEmpty();
        if (showRepairPrefix) {
            h.detailView.setText("Perbaikan: " + st.repairReason);
        } else {
            h.detailView.setText(st.detail);
        }
        h.detailView.setTextColor(st.status == ComponentInstallerManager.Status.FAILED ? 0xFFFCA5A5 : 0xFF94A3B8);

        int rowPct = 0;
        int dotColor;
        int textColor;
        String label;

        switch (st.status) {
            case INSTALLED:
                label = "INSTALLED";
                rowPct = 100;
                dotColor = ContextCompat.getColor(ctx, R.color.nexora_ok);
                textColor = dotColor;
                h.spinner.setVisibility(View.GONE);
                h.dotView.setVisibility(View.VISIBLE);
                h.btnRetry.setVisibility(View.GONE);
                break;
            case DOWNLOADING:
                label = (st.repairNeeded ? "REDOWNLOADING " : "DOWNLOADING ") + st.downloadPercent + "%";
                rowPct = Math.max(0, Math.min(100, st.downloadPercent));
                if (st.packageSizeBytes > 0 && st.downloadedBytes > 0) {
                    String verb = st.repairNeeded ? "Mengunduh ulang " : "Mengunduh ";
                    h.detailView.setText(verb + st.downloadPercent + "% ("
                            + ComponentDownloadManager.formatBytes(st.downloadedBytes)
                            + " / " + ComponentDownloadManager.formatBytes(st.packageSizeBytes)
                            + " · " + ComponentDownloadManager.formatSpeed(st.speedBytesPerSec) + ")");
                }
                dotColor = ContextCompat.getColor(ctx, R.color.nexora_accent_bright);
                textColor = dotColor;
                h.spinner.setVisibility(View.VISIBLE);
                h.dotView.setVisibility(View.GONE);
                h.btnRetry.setVisibility(View.GONE);
                break;
            case VERIFYING:
                label = "VERIFYING";
                rowPct = 88;
                dotColor = 0xFF38BDF8;
                textColor = dotColor;
                h.spinner.setVisibility(View.VISIBLE);
                h.dotView.setVisibility(View.GONE);
                h.btnRetry.setVisibility(View.GONE);
                break;
            case INSTALLING:
                label = "EXTRACTING " + st.progressPercent + "%";
                rowPct = Math.max(0, Math.min(100, st.progressPercent));
                dotColor = ContextCompat.getColor(ctx, R.color.nexora_accent_bright);
                textColor = dotColor;
                h.spinner.setVisibility(View.VISIBLE);
                h.dotView.setVisibility(View.GONE);
                h.btnRetry.setVisibility(View.GONE);
                break;
            case FAILED:
                label = "ERROR";
                rowPct = Math.max(0, Math.min(100, st.downloadPercent));
                dotColor = ContextCompat.getColor(ctx, R.color.nexora_danger);
                textColor = dotColor;
                h.spinner.setVisibility(View.GONE);
                h.dotView.setVisibility(View.VISIBLE);
                h.btnRetry.setText("Retry");
                h.btnRetry.setVisibility(View.VISIBLE);
                h.btnRetry.setEnabled(!installing && st.isPackageAvailable());
                final String retryId = st.spec.id;
                h.btnRetry.setOnClickListener(v -> {
                    if (retryListener != null && !installing) {
                        retryListener.onRetry(retryId);
                    }
                });
                break;
            case READY_TO_DOWNLOAD:
                label = st.repairNeeded ? "REPAIR NEEDED" : "READY TO DOWNLOAD";
                rowPct = st.hasResumablePart ? Math.max(5, st.downloadPercent) : 0;
                dotColor = st.repairNeeded
                        ? ContextCompat.getColor(ctx, R.color.nexora_warning)
                        : 0xFF38BDF8;
                textColor = st.repairNeeded ? 0xFFFDE68A : 0xFFE0F2FE;
                h.spinner.setVisibility(View.GONE);
                h.dotView.setVisibility(View.VISIBLE);
                h.btnRetry.setVisibility(View.GONE);
                break;
            case WAITING:
                label = st.repairNeeded ? "REPAIR LOCAL" : "WAITING";
                dotColor = ContextCompat.getColor(ctx, R.color.nexora_accent_bright);
                textColor = 0xFFE2E8F0;
                h.spinner.setVisibility(View.GONE);
                h.dotView.setVisibility(View.VISIBLE);
                h.btnRetry.setVisibility(View.GONE);
                break;
            case NOT_AVAILABLE:
            default:
                label = "NOT AVAILABLE";
                dotColor = ContextCompat.getColor(ctx, R.color.nexora_warning);
                textColor = 0xFFFDE68A;
                h.spinner.setVisibility(View.GONE);
                h.dotView.setVisibility(View.VISIBLE);
                h.btnRetry.setVisibility(View.GONE);
                break;
        }

        h.itemProgress.setProgress(rowPct);
        h.statusView.setText(label);
        h.statusView.setTextColor(textColor);
        h.dotDrawable.setColor(dotColor);
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView iconView;
        final TextView titleView;
        final TextView descView;
        final TextView metaView;
        final TextView detailView;
        final TextView statusView;
        final View dotView;
        final GradientDrawable dotDrawable;
        final ProgressBar spinner;
        final ProgressBar itemProgress;
        final MaterialButton btnRetry;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            iconView = itemView.findViewById(R.id.img_component_icon);
            titleView = itemView.findViewById(R.id.txt_component_title);
            descView = itemView.findViewById(R.id.txt_component_desc);
            metaView = itemView.findViewById(R.id.txt_component_meta);
            detailView = itemView.findViewById(R.id.txt_component_detail);
            statusView = itemView.findViewById(R.id.txt_component_status);
            dotView = itemView.findViewById(R.id.dot_component_status);
            spinner = itemView.findViewById(R.id.spinner_component);
            itemProgress = itemView.findViewById(R.id.progress_component_item);
            btnRetry = itemView.findViewById(R.id.btn_component_retry);
            // Reuse a single GradientDrawable instance per ViewHolder to prevent GC thrashing
            dotDrawable = new GradientDrawable();
            dotDrawable.setShape(GradientDrawable.OVAL);
            dotView.setBackground(dotDrawable);
        }
    }

    private static int resolveIconRes(String componentId) {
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
