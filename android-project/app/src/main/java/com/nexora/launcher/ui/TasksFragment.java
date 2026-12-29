package com.nexora.launcher.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.R;
import com.nexora.launcher.tasks.TaskItem;
import com.nexora.launcher.tasks.TaskManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Central NEXORA Tasks hub displaying and controlling:
 * - Minecraft Version Installations
 * - Java Runtime Downloads
 * - Mod, Resource Pack & Shader Downloads
 * - File Imports
 */
public class TasksFragment extends Fragment implements TaskManager.TasksListener, TasksAdapter.TaskActionListener {

    private static final String FILTER_ALL = "all";
    private static final String FILTER_ACTIVE = "active";
    private static final String FILTER_FAILED = "failed";
    private static final String FILTER_COMPLETED = "completed";

    private TaskManager taskManager;
    private TasksAdapter adapter;
    private List<TaskItem> latestTasks = new ArrayList<>();
    private String activeFilter = FILTER_ALL;

    private TextView txtSummary;
    private View layoutEmpty;
    private TextView txtEmptyHint;
    private MaterialButton btnRetryAll;
    private MaterialButton btnClearCompleted;
    private MaterialButton btnFilterAll;
    private MaterialButton btnFilterActive;
    private MaterialButton btnFilterFailed;
    private MaterialButton btnFilterCompleted;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_tasks, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        taskManager = TaskManager.getInstance(requireContext());

        txtSummary = view.findViewById(R.id.txt_tasks_summary);
        layoutEmpty = view.findViewById(R.id.layout_tasks_empty);
        txtEmptyHint = view.findViewById(R.id.txt_tasks_empty_hint);
        btnRetryAll = view.findViewById(R.id.btn_tasks_retry_all);
        btnClearCompleted = view.findViewById(R.id.btn_tasks_clear_completed);
        btnFilterAll = view.findViewById(R.id.btn_tasks_filter_all);
        btnFilterActive = view.findViewById(R.id.btn_tasks_filter_active);
        btnFilterFailed = view.findViewById(R.id.btn_tasks_filter_failed);
        btnFilterCompleted = view.findViewById(R.id.btn_tasks_filter_completed);

        RecyclerView recycler = view.findViewById(R.id.recycler_tasks);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recycler.setItemAnimator(null);
        adapter = new TasksAdapter(this);
        recycler.setAdapter(adapter);

        btnFilterAll.setOnClickListener(v -> setFilter(FILTER_ALL));
        btnFilterActive.setOnClickListener(v -> setFilter(FILTER_ACTIVE));
        btnFilterFailed.setOnClickListener(v -> setFilter(FILTER_FAILED));
        btnFilterCompleted.setOnClickListener(v -> setFilter(FILTER_COMPLETED));

        btnRetryAll.setOnClickListener(v -> {
            int count = taskManager.retryAllFailed();
            if (count > 0 && isAdded()) {
                Toast.makeText(requireContext(), "Retrying " + count + " failed task(s)", Toast.LENGTH_SHORT).show();
            }
        });
        btnClearCompleted.setOnClickListener(v -> {
            int removed = taskManager.clearCompleted();
            if (removed > 0 && isAdded()) {
                Toast.makeText(requireContext(), "Cleared " + removed + " completed task(s)", Toast.LENGTH_SHORT).show();
            }
        });

        updateFilterStyles();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (taskManager != null) {
            taskManager.addListener(this);
        }
    }

    @Override
    public void onStop() {
        if (taskManager != null) {
            taskManager.removeListener(this);
        }
        super.onStop();
    }

    @Override
    public void onTasksUpdated(List<TaskItem> tasks) {
        if (!isAdded()) return;
        this.latestTasks = tasks != null ? tasks : new ArrayList<>();
        renderFiltered();
    }

    private void setFilter(String filter) {
        activeFilter = filter;
        updateFilterStyles();
        renderFiltered();
    }

    private void updateFilterStyles() {
        if (!isAdded()) return;
        styleFilterButton(btnFilterAll, FILTER_ALL.equals(activeFilter));
        styleFilterButton(btnFilterActive, FILTER_ACTIVE.equals(activeFilter));
        styleFilterButton(btnFilterFailed, FILTER_FAILED.equals(activeFilter));
        styleFilterButton(btnFilterCompleted, FILTER_COMPLETED.equals(activeFilter));
    }

    private void styleFilterButton(MaterialButton button, boolean active) {
        int textColor = ContextCompat.getColor(
                requireContext(),
                active ? R.color.nexora_accent_glow : R.color.nexora_text_secondary
        );
        int strokeColor = ContextCompat.getColor(
                requireContext(),
                active ? R.color.nexora_accent : R.color.nexora_border
        );
        int bgColor = ContextCompat.getColor(
                requireContext(),
                active ? R.color.nexora_accent_soft : android.R.color.transparent
        );
        button.setTextColor(textColor);
        button.setStrokeColor(ColorStateList.valueOf(strokeColor));
        button.setBackgroundTintList(ColorStateList.valueOf(bgColor));
    }

    private void renderFiltered() {
        int activeCount = 0;
        int pausedCount = 0;
        int failedCount = 0;
        int completedCount = 0;
        List<TaskItem> filtered = new ArrayList<>();

        for (TaskItem item : latestTasks) {
            if (item.isActive()) activeCount++;
            else if (item.status == TaskItem.TaskStatus.PAUSED) pausedCount++;
            else if (item.status == TaskItem.TaskStatus.FAILED) failedCount++;
            else if (item.status == TaskItem.TaskStatus.COMPLETED) completedCount++;

            if (matchesFilter(item)) {
                filtered.add(item);
            }
        }

        txtSummary.setText(
                activeCount + " active · " + pausedCount + " paused · "
                        + failedCount + " failed · " + completedCount + " completed"
        );
        btnRetryAll.setVisibility(failedCount > 0 ? View.VISIBLE : View.GONE);
        btnClearCompleted.setVisibility(completedCount > 0 ? View.VISIBLE : View.GONE);

        adapter.submitList(filtered);
        if (filtered.isEmpty()) {
            layoutEmpty.setVisibility(View.VISIBLE);
            if (FILTER_ACTIVE.equals(activeFilter)) {
                txtEmptyHint.setText("No active or paused downloads right now.");
            } else if (FILTER_FAILED.equals(activeFilter)) {
                txtEmptyHint.setText("No failed tasks. Every completed file passed verification.");
            } else if (FILTER_COMPLETED.equals(activeFilter)) {
                txtEmptyHint.setText("Completed tasks will be listed here until cleared.");
            } else {
                txtEmptyHint.setText("Minecraft installs, Java runtimes, mods, resource packs, shaders, and file imports will appear here.");
            }
        } else {
            layoutEmpty.setVisibility(View.GONE);
        }
    }

    private boolean matchesFilter(TaskItem item) {
        if (FILTER_ACTIVE.equals(activeFilter)) {
            return item.isActive() || item.status == TaskItem.TaskStatus.PAUSED;
        }
        if (FILTER_FAILED.equals(activeFilter)) {
            return item.status == TaskItem.TaskStatus.FAILED || item.status == TaskItem.TaskStatus.CANCELLED;
        }
        if (FILTER_COMPLETED.equals(activeFilter)) {
            return item.status == TaskItem.TaskStatus.COMPLETED;
        }
        return true;
    }

    @Override
    public void onPause(TaskItem item) {
        taskManager.pauseTask(item.id);
    }

    @Override
    public void onResume(TaskItem item) {
        taskManager.resumeTask(item.id);
    }

    @Override
    public void onRetry(TaskItem item) {
        taskManager.retryTask(item.id);
    }

    @Override
    public void onCancel(TaskItem item) {
        taskManager.cancelTask(item.id);
    }

    @Override
    public void onRemove(TaskItem item) {
        taskManager.removeTask(item.id);
    }

    @Override
    public void onDetails(TaskItem item) {
        if (!isAdded()) return;
        StringBuilder sb = new StringBuilder();
        sb.append("Task: ").append(item.title).append("\n");
        sb.append("Type: ").append(item.type.label).append("\n");
        sb.append("Status: ").append(item.status.label).append("\n");
        sb.append("Attempts: ").append(item.attempts).append("\n");
        if (!item.failedFileName.isEmpty()) {
            sb.append("Failing File: ").append(item.failedFileName).append("\n");
        } else if (!item.fileName.isEmpty()) {
            sb.append("File: ").append(item.fileName).append("\n");
        }
        if (!item.errorMessage.isEmpty()) {
            sb.append("\nError:\n").append(item.errorMessage).append("\n");
        }
        if (!item.expectedHash.isEmpty()) {
            sb.append("\nExpected Hash:\n").append(item.expectedHash).append("\n");
        }
        if (!item.actualHash.isEmpty()) {
            sb.append("\nActual Hash:\n").append(item.actualHash).append("\n");
        }
        if (!item.technicalDetail.isEmpty()) {
            sb.append("\nTechnical Details:\n").append(item.technicalDetail);
        }
        final String fullText = sb.toString().trim();

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle("Task Details")
                .setMessage(fullText)
                .setPositiveButton("Close", null)
                .setNeutralButton("Copy", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) requireContext()
                            .getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("NEXORA Task Details", fullText));
                        Toast.makeText(requireContext(), "Copied details", Toast.LENGTH_SHORT).show();
                    }
                });
        if (item.canRetry()) {
            builder.setNegativeButton("Retry", (d, w) -> taskManager.retryTask(item.id));
        }
        builder.show();
    }
}
