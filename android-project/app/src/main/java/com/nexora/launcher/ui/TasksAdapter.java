package com.nexora.launcher.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.R;
import com.nexora.launcher.tasks.TaskItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * RecyclerView adapter rendering NEXORA Task cards with live progress, speed,
 * file size, verification status, SHA-1 error details, and direct action controls.
 */
public class TasksAdapter extends RecyclerView.Adapter<TasksAdapter.TaskViewHolder> {

    public interface TaskActionListener {
        void onPause(TaskItem item);
        void onResume(TaskItem item);
        void onRetry(TaskItem item);
        void onCancel(TaskItem item);
        void onRemove(TaskItem item);
        void onDetails(TaskItem item);
    }

    private final List<TaskItem> items = new ArrayList<>();
    private final TaskActionListener listener;

    public TasksAdapter(TaskActionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<TaskItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public TaskViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_task_card, parent, false);
        return new TaskViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull TaskViewHolder holder, int position) {
        TaskItem item = items.get(position);
        Context ctx = holder.itemView.getContext();

        holder.txtType.setText(item.type.label.toUpperCase(Locale.US));
        holder.txtTitle.setText(item.title != null && !item.title.isEmpty() ? item.title : item.type.label);
        holder.txtFileName.setText(item.fileName != null && !item.fileName.isEmpty() ? item.fileName : "—");
        holder.txtStatus.setText(item.status.label);
        applyStatusBadgeStyle(ctx, holder.txtStatus, item.status);

        boolean indeterminate = item.status == TaskItem.TaskStatus.QUEUED && item.progressPercent <= 0;
        holder.progressBar.setIndeterminate(indeterminate);
        if (!indeterminate) {
            holder.progressBar.setProgress(TaskItem.clampPercent(item.progressPercent));
        }

        holder.txtPercent.setText(item.progressPercent + "%");

        String sizeText;
        if (item.totalBytes > 0L) {
            sizeText = TaskItem.formatBytes(item.bytesDownloaded) + " / " + TaskItem.formatBytes(item.totalBytes);
        } else if (item.bytesDownloaded > 0L) {
            sizeText = TaskItem.formatBytes(item.bytesDownloaded);
        } else {
            sizeText = "—";
        }
        String speedText = TaskItem.formatSpeed(item.speedBytesPerSec);
        holder.txtMetrics.setText(!speedText.isEmpty() ? (speedText + "  •  " + sizeText) : sizeText);

        String verify = item.verifyStatus != null ? item.verifyStatus : "";
        holder.txtVerify.setText(verify);
        int verifyColor;
        if (item.status == TaskItem.TaskStatus.COMPLETED) {
            verifyColor = R.color.nexora_ok;
        } else if (item.status == TaskItem.TaskStatus.FAILED) {
            verifyColor = R.color.nexora_danger;
        } else if (item.status == TaskItem.TaskStatus.PAUSED) {
            verifyColor = R.color.nexora_warning;
        } else {
            verifyColor = R.color.nexora_cyan_accent;
        }
        holder.txtVerify.setTextColor(ContextCompat.getColor(ctx, verifyColor));

        if (item.status == TaskItem.TaskStatus.FAILED && item.hasErrorOrSha1Details()) {
            holder.layoutError.setVisibility(View.VISIBLE);
            String errText = !item.errorMessage.isEmpty() ? item.errorMessage : "Task failed";
            if (!item.failedFileName.isEmpty() && !errText.contains(item.failedFileName)) {
                errText = item.failedFileName + ": " + errText;
            }
            holder.txtErrorMsg.setText(errText);

            if (!item.expectedHash.isEmpty() || !item.actualHash.isEmpty()) {
                StringBuilder hb = new StringBuilder();
                if (!item.expectedHash.isEmpty()) {
                    hb.append("Expected: ").append(shortenHash(item.expectedHash));
                }
                if (!item.actualHash.isEmpty()) {
                    if (hb.length() > 0) hb.append("\n");
                    hb.append("Actual:   ").append(shortenHash(item.actualHash));
                }
                holder.txtErrorHashes.setText(hb.toString());
                holder.txtErrorHashes.setVisibility(View.VISIBLE);
            } else {
                holder.txtErrorHashes.setVisibility(View.GONE);
            }
        } else {
            holder.layoutError.setVisibility(View.GONE);
        }

        holder.btnPause.setVisibility(item.canPause() ? View.VISIBLE : View.GONE);
        holder.btnResume.setVisibility(item.canResume() ? View.VISIBLE : View.GONE);
        holder.btnRetry.setVisibility(item.canRetry() ? View.VISIBLE : View.GONE);
        holder.btnCancel.setVisibility(item.canCancel() ? View.VISIBLE : View.GONE);
        holder.btnRemove.setVisibility(item.canRemove() ? View.VISIBLE : View.GONE);
        holder.btnDetails.setVisibility(item.hasErrorOrSha1Details() ? View.VISIBLE : View.GONE);

        holder.btnPause.setOnClickListener(v -> listener.onPause(item));
        holder.btnResume.setOnClickListener(v -> listener.onResume(item));
        holder.btnRetry.setOnClickListener(v -> listener.onRetry(item));
        holder.btnCancel.setOnClickListener(v -> listener.onCancel(item));
        holder.btnRemove.setOnClickListener(v -> listener.onRemove(item));
        holder.btnDetails.setOnClickListener(v -> listener.onDetails(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private void applyStatusBadgeStyle(Context ctx, TextView badge, TaskItem.TaskStatus status) {
        int textColorRes;
        int bgColor;
        switch (status) {
            case COMPLETED:
                textColorRes = R.color.nexora_ok;
                bgColor = ContextCompat.getColor(ctx, R.color.nexora_ok_soft);
                break;
            case FAILED:
                textColorRes = R.color.nexora_danger;
                bgColor = ContextCompat.getColor(ctx, R.color.nexora_danger_soft);
                break;
            case PAUSED:
                textColorRes = R.color.nexora_warning;
                bgColor = ContextCompat.getColor(ctx, R.color.nexora_warn_soft);
                break;
            case DOWNLOADING:
                textColorRes = R.color.nexora_accent_glow;
                bgColor = ContextCompat.getColor(ctx, R.color.nexora_accent_soft);
                break;
            case VERIFYING:
            case INSTALLING:
                textColorRes = R.color.nexora_cyan_accent;
                bgColor = 0x2206B6D4;
                break;
            case QUEUED:
            case CANCELLED:
            default:
                textColorRes = R.color.nexora_text_secondary;
                bgColor = 0x2294A3B8;
                break;
        }
        int textColor = ContextCompat.getColor(ctx, textColorRes);
        badge.setTextColor(textColor);
        GradientDrawable pill = new GradientDrawable();
        pill.setShape(GradientDrawable.RECTANGLE);
        pill.setCornerRadius(14f);
        pill.setColor(bgColor);
        pill.setStroke(1, (textColor & 0x00FFFFFF) | 0x66000000);
        badge.setBackground(pill);
    }

    private static String shortenHash(String hash) {
        if (hash == null || hash.length() <= 20) return hash != null ? hash : "";
        return hash.substring(0, 12) + "..." + hash.substring(hash.length() - 8);
    }

    static class TaskViewHolder extends RecyclerView.ViewHolder {
        final TextView txtType;
        final TextView txtTitle;
        final TextView txtStatus;
        final TextView txtFileName;
        final ProgressBar progressBar;
        final TextView txtPercent;
        final TextView txtMetrics;
        final TextView txtVerify;
        final View layoutError;
        final TextView txtErrorMsg;
        final TextView txtErrorHashes;
        final MaterialButton btnDetails;
        final MaterialButton btnPause;
        final MaterialButton btnResume;
        final MaterialButton btnRetry;
        final MaterialButton btnCancel;
        final MaterialButton btnRemove;

        TaskViewHolder(@NonNull View itemView) {
            super(itemView);
            txtType = itemView.findViewById(R.id.txt_task_type);
            txtTitle = itemView.findViewById(R.id.txt_task_title);
            txtStatus = itemView.findViewById(R.id.txt_task_status);
            txtFileName = itemView.findViewById(R.id.txt_task_filename);
            progressBar = itemView.findViewById(R.id.progress_task);
            txtPercent = itemView.findViewById(R.id.txt_task_percent);
            txtMetrics = itemView.findViewById(R.id.txt_task_metrics);
            txtVerify = itemView.findViewById(R.id.txt_task_verify);
            layoutError = itemView.findViewById(R.id.layout_task_error);
            txtErrorMsg = itemView.findViewById(R.id.txt_task_error_msg);
            txtErrorHashes = itemView.findViewById(R.id.txt_task_error_hashes);
            btnDetails = itemView.findViewById(R.id.btn_task_details);
            btnPause = itemView.findViewById(R.id.btn_task_pause);
            btnResume = itemView.findViewById(R.id.btn_task_resume);
            btnRetry = itemView.findViewById(R.id.btn_task_retry);
            btnCancel = itemView.findViewById(R.id.btn_task_cancel);
            btnRemove = itemView.findViewById(R.id.btn_task_remove);
        }
    }
}
