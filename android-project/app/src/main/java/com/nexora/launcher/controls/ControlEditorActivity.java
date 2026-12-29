package com.nexora.launcher.controls;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Fullscreen landscape Gamepad & Touch Control Editor for NEXORA Launcher.
 *
 * Connected directly to ControlLayoutManager (nexora_controls.json schema v2):
 * - Edits operate on an isolated working copy until the user explicitly taps Save.
 * - Preserves full compatibility with existing keyboard, mouse, scroll, and controller bindings.
 * - Supports Undo/Redo history, all 12 control types, live drag/resize/rotate, pinch zoom/pan,
 *   responsive phone bottom sheet / tablet side drawer Properties Panel, Presets,
 *   Import/Export JSON, and Live Preview mode.
 */
public class ControlEditorActivity extends AppCompatActivity implements ControlEditorCanvasView.EditorListener {

    private static final int MAX_UNDO_HISTORY = 40;
    private static final float TABLET_BREAKPOINT_DP = 720f;

    private static final String[][] PALETTE_ITEMS = new String[][]{
            {ControlLayoutManager.TYPE_KEY, "Key"},
            {ControlLayoutManager.TYPE_MOUSE_BUTTON, "Mouse Btn"},
            {ControlLayoutManager.TYPE_MOUSE_MOVE, "Mouse Move"},
            {ControlLayoutManager.TYPE_SCROLL_UP, "Scroll +"},
            {ControlLayoutManager.TYPE_SCROLL_DOWN, "Scroll -"},
            {ControlLayoutManager.TYPE_CROUCH, "Toggle Key"},
            {ControlLayoutManager.TYPE_JUMP, "Space"},
            {ControlLayoutManager.TYPE_CAMERA, "F5 Cam"},
            {ControlLayoutManager.TYPE_JOYSTICK, "Stick (Legacy)"}
    };

    private ControlLayoutManager layoutManager;
    private ControlLayoutManager.ControlLayout workingLayout;
    private final Deque<ControlLayoutManager.ControlLayout> undoStack = new ArrayDeque<>();
    private final Deque<ControlLayoutManager.ControlLayout> redoStack = new ArrayDeque<>();

    private boolean isDirty = false;
    private boolean isFullscreen = true;
    private boolean inspectorOpen = false;
    private boolean suppressPropertyCallbacks = false;

    private ControlEditorCanvasView canvasView;
    private View headerBar;
    private View paletteScroll;
    private LinearLayout paletteContainer;
    private View quickBar;
    private View btnExitPreview;
    private LinearLayout propertiesPanel;
    private LinearLayout propertiesBody;
    private TextView txtPropTitle;
    private View statusDot;
    private TextView txtStatus;
    private TextView txtToast;
    private TextView txtZoom;
    private ImageButton btnUndo;
    private ImageButton btnRedo;
    private ImageButton btnGrid;
    private ImageButton btnDuplicate;
    private ImageButton btnDelete;

    // Live-updated value labels & seekbars inside active Properties Panel
    private TextView valWidth, valHeight, valPosX, valPosY, valRot, valOpacity, valRadius;
    private SeekBar seekWidth, seekHeight, seekPosX, seekPosY, seekRot, seekOpacity, seekRadius;
    private TextView valJoySize, valJoyX, valJoyY, valJoyOpacity;
    private SeekBar seekJoySize, seekJoyX, seekJoyY, seekJoyOpacity;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable hideToastRunnable = () -> {
        if (txtToast != null) {
            txtToast.animate().alpha(0f).setDuration(180L)
                    .withEndAction(() -> txtToast.setVisibility(View.GONE)).start();
        }
    };

    private ActivityResultLauncher<String[]> importJsonLauncher;
    private ActivityResultLauncher<String> exportJsonLauncher;
    private float density;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        density = getResources().getDisplayMetrics().density;
        registerDocumentLaunchers();

        setContentView(R.layout.activity_control_editor);
        applyFullscreen(true);

        layoutManager = new ControlLayoutManager(NexoraApplication.getInstance().getFileManager());
        workingLayout = layoutManager.loadOrDefault().copy();

        bindViews();
        configureResponsivePropertiesPanel();
        buildPaletteToolbar();
        wireHeaderAndQuickActions();

        canvasView.setEditorListener(this);
        canvasView.setLayout(workingLayout);
        updateStatusUi();
        updateUndoRedoUi();
        updateGridButtonUi();
        refreshPropertiesPanel();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (canvasView.isLivePreviewMode()) {
                    setLivePreview(false);
                } else {
                    handleExitRequest();
                }
            }
        });
    }

    private void registerDocumentLaunchers() {
        importJsonLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                this::importLayoutFromUri
        );
        exportJsonLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/json"),
                this::exportLayoutToUri
        );
    }

    private void bindViews() {
        canvasView = findViewById(R.id.editor_canvas);
        headerBar = findViewById(R.id.editor_header);
        paletteScroll = findViewById(R.id.editor_palette_scroll);
        paletteContainer = findViewById(R.id.editor_palette_container);
        quickBar = findViewById(R.id.editor_quick_bar);
        btnExitPreview = findViewById(R.id.btn_exit_preview);
        propertiesPanel = findViewById(R.id.panel_properties);
        propertiesBody = findViewById(R.id.container_properties_body);
        txtPropTitle = findViewById(R.id.txt_prop_title);
        statusDot = findViewById(R.id.view_ed_status_dot);
        txtStatus = findViewById(R.id.txt_ed_status);
        txtToast = findViewById(R.id.txt_ed_toast);
        txtZoom = findViewById(R.id.txt_qa_zoom);
        btnUndo = findViewById(R.id.btn_ed_undo);
        btnRedo = findViewById(R.id.btn_ed_redo);
        btnGrid = findViewById(R.id.btn_qa_grid);
        btnDuplicate = findViewById(R.id.btn_qa_duplicate);
        btnDelete = findViewById(R.id.btn_qa_delete);
    }

    private boolean isTabletLayout() {
        float widthDp = getResources().getConfiguration().screenWidthDp;
        return widthDp >= TABLET_BREAKPOINT_DP;
    }

    private void configureResponsivePropertiesPanel() {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) propertiesPanel.getLayoutParams();
        if (isTabletLayout()) {
            lp.width = dp(284);
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.END;
            lp.leftMargin = 0;
            lp.rightMargin = dp(8);
            lp.topMargin = dp(58);
            lp.bottomMargin = dp(56);
        } else {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = dp(228);
            lp.gravity = Gravity.BOTTOM;
            lp.leftMargin = dp(8);
            lp.rightMargin = dp(8);
            lp.topMargin = 0;
            lp.bottomMargin = dp(54);
        }
        propertiesPanel.setLayoutParams(lp);
    }

    private void buildPaletteToolbar() {
        paletteContainer.removeAllViews();
        for (int i = 0; i < PALETTE_ITEMS.length; i++) {
            final String type = PALETTE_ITEMS[i][0];
            final String label = PALETTE_ITEMS[i][1];

            TextView chip = new TextView(this);
            chip.setText("+ " + label);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            chip.setTextColor(ContextCompat.getColor(this, R.color.nexora_text_primary));
            chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            chip.setBackgroundResource(R.drawable.bg_editor_chip);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(10), dp(5), dp(10), dp(5));
            chip.setClickable(true);
            chip.setFocusable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)
            );
            if (i > 0) lp.leftMargin = dp(4);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> addControlByType(type));
            paletteContainer.addView(chip);
        }
    }

    private void wireHeaderAndQuickActions() {
        findViewById(R.id.btn_ed_back).setOnClickListener(v -> handleExitRequest());
        btnUndo.setOnClickListener(v -> performUndo());
        btnRedo.setOnClickListener(v -> performRedo());
        findViewById(R.id.btn_ed_presets).setOnClickListener(v -> showPresetsDialog());
        findViewById(R.id.btn_ed_json).setOnClickListener(v -> showJsonMenuDialog());
        findViewById(R.id.btn_ed_reset).setOnClickListener(v -> confirmResetLayout());
        findViewById(R.id.btn_ed_fullscreen).setOnClickListener(v -> {
            isFullscreen = !isFullscreen;
            applyFullscreen(isFullscreen);
            showToast(isFullscreen ? "Fullscreen enabled" : "System bars shown");
        });
        findViewById(R.id.btn_ed_save).setOnClickListener(v -> saveLayoutToDisk());

        btnDuplicate.setOnClickListener(v -> duplicateSelectedControl());
        btnDelete.setOnClickListener(v -> deleteSelectedControl());
        findViewById(R.id.btn_qa_zoom_out).setOnClickListener(v -> canvasView.setZoom(canvasView.getZoom() - 0.15f));
        findViewById(R.id.btn_qa_zoom_in).setOnClickListener(v -> canvasView.setZoom(canvasView.getZoom() + 0.15f));
        txtZoom.setOnClickListener(v -> {
            canvasView.resetView();
            showToast("Canvas view reset (100%)");
        });
        btnGrid.setOnClickListener(v -> {
            boolean next = !canvasView.isShowGrid();
            canvasView.setShowGrid(next);
            canvasView.setSnapToGrid(next);
            updateGridButtonUi();
            showToast(next ? "Grid & snap ON" : "Grid & snap OFF");
        });
        findViewById(R.id.btn_qa_preview).setOnClickListener(v -> setLivePreview(true));
        btnExitPreview.setOnClickListener(v -> setLivePreview(false));
        findViewById(R.id.btn_qa_inspector).setOnClickListener(v -> toggleInspector(!inspectorOpen));
        findViewById(R.id.btn_prop_close).setOnClickListener(v -> toggleInspector(false));
    }

    private void toggleInspector(boolean open) {
        inspectorOpen = open;
        if (open) {
            refreshPropertiesPanel();
            propertiesPanel.setAlpha(0f);
            propertiesPanel.setVisibility(View.VISIBLE);
            propertiesPanel.animate().alpha(1f).setDuration(150L).start();
        } else {
            propertiesPanel.animate().alpha(0f).setDuration(130L)
                    .withEndAction(() -> propertiesPanel.setVisibility(View.GONE)).start();
        }
    }

    private void setLivePreview(boolean preview) {
        canvasView.setLivePreviewMode(preview);
        int vis = preview ? View.GONE : View.VISIBLE;
        headerBar.setVisibility(vis);
        paletteScroll.setVisibility(vis);
        quickBar.setVisibility(vis);
        if (preview) {
            propertiesPanel.setVisibility(View.GONE);
            btnExitPreview.setVisibility(View.VISIBLE);
            showToast("Live Preview — tap buttons or move joystick");
        } else {
            btnExitPreview.setVisibility(View.GONE);
            if (inspectorOpen) propertiesPanel.setVisibility(View.VISIBLE);
        }
    }

    // ------------------------------------------------------------------
    // Undo / Redo / Dirty State
    // ------------------------------------------------------------------

    private void pushUndoSnapshot() {
        undoStack.push(workingLayout.copy());
        while (undoStack.size() > MAX_UNDO_HISTORY) {
            undoStack.removeLast();
        }
        redoStack.clear();
        updateUndoRedoUi();
    }

    private void markDirty() {
        if (!isDirty) {
            isDirty = true;
            updateStatusUi();
        }
    }

    private void performUndo() {
        if (undoStack.isEmpty()) return;
        redoStack.push(workingLayout.copy());
        workingLayout = undoStack.pop();
        canvasView.setLayout(workingLayout);
        isDirty = true;
        updateStatusUi();
        updateUndoRedoUi();
        refreshPropertiesPanel();
        showToast("Undid last change");
    }

    private void performRedo() {
        if (redoStack.isEmpty()) return;
        undoStack.push(workingLayout.copy());
        workingLayout = redoStack.pop();
        canvasView.setLayout(workingLayout);
        isDirty = true;
        updateStatusUi();
        updateUndoRedoUi();
        refreshPropertiesPanel();
        showToast("Redid change");
    }

    private void updateUndoRedoUi() {
        btnUndo.setEnabled(!undoStack.isEmpty());
        btnUndo.setAlpha(undoStack.isEmpty() ? 0.36f : 1.0f);
        btnRedo.setEnabled(!redoStack.isEmpty());
        btnRedo.setAlpha(redoStack.isEmpty() ? 0.36f : 1.0f);
    }

    private void updateStatusUi() {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        if (isDirty) {
            dot.setColor(ContextCompat.getColor(this, R.color.nexora_warning));
            txtStatus.setText("Unsaved");
            txtStatus.setTextColor(ContextCompat.getColor(this, R.color.nexora_warning));
        } else {
            dot.setColor(ContextCompat.getColor(this, R.color.nexora_ok));
            txtStatus.setText("Saved");
            txtStatus.setTextColor(ContextCompat.getColor(this, R.color.nexora_ok));
        }
        statusDot.setBackground(dot);
    }

    private void updateGridButtonUi() {
        btnGrid.setAlpha(canvasView.isShowGrid() ? 1.0f : 0.48f);
    }

    private void updateSelectionQuickActions() {
        boolean hasSelection = canvasView.getSelectedButton() != null;
        boolean hasAny = hasSelection || canvasView.isJoystickSelected();
        btnDuplicate.setEnabled(hasSelection);
        btnDuplicate.setAlpha(hasSelection ? 1.0f : 0.35f);
        btnDelete.setEnabled(hasAny);
        btnDelete.setAlpha(hasAny ? 1.0f : 0.35f);
    }

    // ------------------------------------------------------------------
    // Add / Duplicate / Delete / Spacing Actions
    // ------------------------------------------------------------------

    private void addControlByType(String type) {
        if (ControlLayoutManager.TYPE_JOYSTICK.equals(type)) {
            pushUndoSnapshot();
            workingLayout.joystickEnabled = true;
            canvasView.setLayout(workingLayout);
            canvasView.selectJoystick();
            markDirty();
            showToast("Legacy Virtual Joystick enabled");
            return;
        }
        if (ControlLayoutManager.TYPE_KEY.equals(type)) {
            showBindingPicker("Add PC Keyboard Key", GlfwKeyCodes.PC_KEY_ONLY_OPTIONS, "KEY_F", picked ->
                    createAndSelectControl(ControlLayoutManager.TYPE_KEY, GlfwKeyCodes.shortDisplayLabel(picked), picked, "", 0.072f, 0.120f, 10f, false)
            );
            return;
        }
        if (ControlLayoutManager.TYPE_MOUSE_BUTTON.equals(type)) {
            showBindingPicker("Add Mouse Button / Scroll", GlfwKeyCodes.MOUSE_BINDING_OPTIONS, "MOUSE_LEFT", picked -> {
                if ("MOUSE_MOVE".equals(picked)) {
                    createAndSelectControl(ControlLayoutManager.TYPE_MOUSE_MOVE, "MOUSE", "MOUSE_MOVE", "RIGHT_STICK", 0.24f, 0.42f, 14f, false);
                } else {
                    String btnType = "MOUSE_LEFT".equals(picked) ? ControlLayoutManager.TYPE_FIRE
                            : ("MOUSE_RIGHT".equals(picked) ? ControlLayoutManager.TYPE_AIM
                            : ("MOUSE_SCROLL_UP".equals(picked) ? ControlLayoutManager.TYPE_SCROLL_UP
                            : ("MOUSE_SCROLL_DOWN".equals(picked) ? ControlLayoutManager.TYPE_SCROLL_DOWN
                            : ControlLayoutManager.TYPE_MOUSE_BUTTON)));
                    createAndSelectControl(btnType, GlfwKeyCodes.shortDisplayLabel(picked), picked, "", 0.095f, 0.135f, 14f, false);
                }
            });
            return;
        }
        if (ControlLayoutManager.TYPE_MOUSE_MOVE.equals(type)) {
            createAndSelectControl(ControlLayoutManager.TYPE_MOUSE_MOVE, "MOUSE", "MOUSE_MOVE", "RIGHT_STICK", 0.25f, 0.44f, 14f, false);
            return;
        }

        int n = workingLayout.buttons.size() + 1;
        String label = "BTN";
        String binding = "KEY_SPACE";
        String gpBinding = "";
        float bw = 0.09f;
        float bh = 0.13f;
        float rad = 14f;
        boolean toggle = false;

        switch (type) {
            case ControlLayoutManager.TYPE_SCROLL_UP:
                label = "S+";
                binding = "MOUSE_SCROLL_UP";
                bw = 0.072f;
                bh = 0.105f;
                rad = 10f;
                break;
            case ControlLayoutManager.TYPE_SCROLL_DOWN:
                label = "S-";
                binding = "MOUSE_SCROLL_DOWN";
                bw = 0.072f;
                bh = 0.105f;
                rad = 10f;
                break;
            case ControlLayoutManager.TYPE_CAMERA:
                label = "F5";
                binding = "KEY_F5";
                bw = 0.072f;
                bh = 0.110f;
                rad = 10f;
                break;
            case ControlLayoutManager.TYPE_JUMP:
                label = "SPACE";
                binding = "KEY_SPACE";
                gpBinding = "BUTTON_A";
                bw = 0.125f;
                bh = 0.145f;
                rad = 14f;
                break;
            case ControlLayoutManager.TYPE_CROUCH:
                label = "SHIFT";
                binding = "KEY_LEFT_SHIFT";
                gpBinding = "BUTTON_THUMBR";
                bw = 0.088f;
                bh = 0.115f;
                rad = 12f;
                toggle = true;
                break;
            default:
                label = "KEY " + n;
                binding = "KEY_E";
                break;
        }
        createAndSelectControl(type, label, binding, gpBinding, bw, bh, rad, toggle);
    }

    private void createAndSelectControl(
            String type,
            String label,
            String binding,
            String gpBinding,
            float bw,
            float bh,
            float rad,
            boolean toggle
    ) {
        pushUndoSnapshot();
        int n = workingLayout.buttons.size() + 1;
        String id = "btn_" + type + "_" + (System.currentTimeMillis() % 100000) + "_" + n;
        float offset = ((n % 5) - 2) * 0.025f;
        float x = clamp(0.45f + offset, 0.04f, Math.max(0.04f, 0.94f - bw));
        float y = clamp(0.40f + offset, 0.12f, Math.max(0.12f, 0.90f - bh));
        float opacity = ControlLayoutManager.TYPE_MOUSE_MOVE.equals(type) ? 0.42f : 0.78f;

        ControlLayoutManager.ControlButton added = ControlLayoutManager.makeBtn(
                id, label, binding, gpBinding, type, x, y, bw, bh, opacity, rad, toggle
        );
        workingLayout.buttons.add(added);
        canvasView.setLayout(workingLayout);
        canvasView.selectButton(added.id);
        markDirty();
        if (isTabletLayout() && !inspectorOpen) {
            toggleInspector(true);
        }
        showToast("Added " + label);
    }

    private void duplicateSelectedControl() {
        ControlLayoutManager.ControlButton sel = canvasView.getSelectedButton();
        if (sel == null) {
            showToast("Select a button to duplicate");
            return;
        }
        pushUndoSnapshot();
        ControlLayoutManager.ControlButton copy = sel.copy();
        copy.id = "btn_dup_" + (System.currentTimeMillis() % 100000) + "_" + (workingLayout.buttons.size() + 1);
        float gap = Math.max(0.02f, workingLayout.buttonSpacing);
        copy.x = clamp(sel.x + gap + 0.02f, 0f, Math.max(0f, 1f - copy.width));
        copy.y = clamp(sel.y + gap + 0.02f, 0f, Math.max(0f, 1f - copy.height));
        workingLayout.buttons.add(copy);
        canvasView.setLayout(workingLayout);
        canvasView.selectButton(copy.id);
        markDirty();
        showToast("Duplicated " + copy.label);
    }

    private void deleteSelectedControl() {
        if (canvasView.isJoystickSelected()) {
            pushUndoSnapshot();
            workingLayout.joystickEnabled = false;
            canvasView.setLayout(workingLayout);
            canvasView.clearSelection();
            markDirty();
            showToast("Virtual Joystick hidden");
            return;
        }
        ControlLayoutManager.ControlButton sel = canvasView.getSelectedButton();
        if (sel == null) {
            showToast("Select a control to delete");
            return;
        }
        pushUndoSnapshot();
        String name = sel.label;
        workingLayout.buttons.remove(sel);
        canvasView.setLayout(workingLayout);
        canvasView.clearSelection();
        markDirty();
        showToast("Removed " + name);
    }

    private void applyGlobalButtonSpacing() {
        if (workingLayout.buttons.size() < 2) return;
        pushUndoSnapshot();
        float gap = clamp(workingLayout.buttonSpacing, 0.005f, 0.08f);
        List<ControlLayoutManager.ControlButton> list = workingLayout.buttons;
        // Gently repel overlapping button pairs using configured spacing
        for (int iter = 0; iter < 4; iter++) {
            for (int i = 0; i < list.size(); i++) {
                ControlLayoutManager.ControlButton a = list.get(i);
                for (int j = i + 1; j < list.size(); j++) {
                    ControlLayoutManager.ControlButton b = list.get(j);
                    float ax2 = a.x + a.width + gap;
                    float ay2 = a.y + a.height + gap;
                    float bx2 = b.x + b.width + gap;
                    float by2 = b.y + b.height + gap;
                    boolean overlapX = a.x < bx2 && ax2 > b.x;
                    boolean overlapY = a.y < by2 && ay2 > b.y;
                    if (overlapX && overlapY) {
                        float dx = (b.x + b.width / 2f) - (a.x + a.width / 2f);
                        float dy = (b.y + b.height / 2f) - (a.y + a.height / 2f);
                        if (Math.abs(dx) >= Math.abs(dy)) {
                            float shift = Math.min(0.03f, (dx >= 0 ? ax2 - b.x : bx2 - a.x) * 0.5f);
                            if (dx >= 0) {
                                a.x = clamp(a.x - shift, 0f, 1f - a.width);
                                b.x = clamp(b.x + shift, 0f, 1f - b.width);
                            } else {
                                a.x = clamp(a.x + shift, 0f, 1f - a.width);
                                b.x = clamp(b.x - shift, 0f, 1f - b.width);
                            }
                        } else {
                            float shift = Math.min(0.03f, (dy >= 0 ? ay2 - b.y : by2 - a.y) * 0.5f);
                            if (dy >= 0) {
                                a.y = clamp(a.y - shift, 0f, 1f - a.height);
                                b.y = clamp(b.y + shift, 0f, 1f - b.height);
                            } else {
                                a.y = clamp(a.y + shift, 0f, 1f - a.height);
                                b.y = clamp(b.y - shift, 0f, 1f - b.height);
                            }
                        }
                    }
                }
            }
        }
        canvasView.setLayout(workingLayout);
        markDirty();
        showToast(String.format(Locale.US, "Applied %.1f%% spacing", gap * 100f));
    }

    // ------------------------------------------------------------------
    // Save / Reset / Presets / Import & Export JSON
    // ------------------------------------------------------------------

    private void saveLayoutToDisk() {
        try {
            layoutManager.save(workingLayout);
            isDirty = false;
            updateStatusUi();
            showToast("Saved to nexora_controls.json");
        } catch (IOException e) {
            showToast("Save failed: " + e.getMessage());
        }
    }

    private void handleExitRequest() {
        if (!isDirty) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Unsaved Changes")
                .setMessage("Save your gamepad layout changes to nexora_controls.json before exiting?")
                .setPositiveButton("Save & Exit", (d, w) -> {
                    saveLayoutToDisk();
                    if (!isDirty) finish();
                })
                .setNegativeButton("Discard", (d, w) -> finish())
                .setNeutralButton("Cancel", null)
                .show();
    }

    private void confirmResetLayout() {
        new AlertDialog.Builder(this)
                .setTitle("Reset Layout")
                .setMessage("Reset all controls to the default NEXORA layout? You can still Undo or cancel before saving.")
                .setPositiveButton("Reset", (d, w) -> {
                    pushUndoSnapshot();
                    workingLayout = ControlLayoutManager.createDefaultLayout();
                    canvasView.setLayout(workingLayout);
                    canvasView.clearSelection();
                    markDirty();
                    showToast("Reset to default layout (tap Save to apply)");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPresetsDialog() {
        final String[] labels = new String[]{
                "Default PC (Full WASD + 1–9 + Mouse Pad)",
                "Survival (Default PC + Chat T)",
                "Creative (Fly, Pick Block MMB, 1–9)",
                "PvP (Oversized LMB/RMB/Space, Fast Reach)",
                "Minimal (Clean Essential PC Keys)",
                "Custom (Editable PC Template)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Apply PC Control Preset")
                .setItems(labels, (d, which) -> applyPreset(ControlLayoutManager.PRESET_IDS[which], ControlLayoutManager.PRESET_LABELS[which]))
                .show();
    }

    private void applyPreset(String presetId, String displayName) {
        pushUndoSnapshot();
        workingLayout = ControlLayoutManager.createPresetLayout(presetId);
        canvasView.setLayout(workingLayout);
        canvasView.clearSelection();
        markDirty();
        refreshPropertiesPanel();
        showToast("Loaded " + displayName);
    }

    private void showJsonMenuDialog() {
        final String[] options = new String[]{
                "Export JSON File…",
                "Copy JSON to Clipboard",
                "Import JSON File…",
                "Paste JSON Configuration…"
        };
        new AlertDialog.Builder(this)
                .setTitle("Layout JSON (nexora_controls.json)")
                .setItems(options, (d, which) -> {
                    switch (which) {
                        case 0:
                            exportJsonLauncher.launch("nexora_controls.json");
                            break;
                        case 1:
                            copyJsonToClipboard();
                            break;
                        case 2:
                            importJsonLauncher.launch(new String[]{"application/json", "text/plain", "*/*"});
                            break;
                        case 3:
                            showPasteJsonDialog();
                            break;
                    }
                })
                .show();
    }

    private void copyJsonToClipboard() {
        String json = layoutManager.toJson(workingLayout);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("nexora_controls.json", json));
            showToast("Copied JSON to clipboard");
        }
    }

    private void showPasteJsonDialog() {
        EditText input = new EditText(this);
        input.setHint("Paste nexora_controls.json content here…");
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(ContextCompat.getColor(this, R.color.nexora_text_secondary));
        input.setBackgroundResource(R.drawable.bg_editor_input);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setMinLines(6);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setTypeface(Typeface.MONOSPACE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);

        new AlertDialog.Builder(this)
                .setTitle("Import JSON Configuration")
                .setView(input)
                .setPositiveButton("Import", (d, w) -> {
                    String raw = input.getText() != null ? input.getText().toString() : "";
                    applyImportedJson(raw);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void importLayoutFromUri(@Nullable Uri uri) {
        if (uri == null) return;
        try (InputStream is = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (is == null) {
                showToast("Unable to open selected file");
                return;
            }
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            applyImportedJson(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            showToast("Import error: " + e.getMessage());
        }
    }

    private void applyImportedJson(String rawJson) {
        try {
            ControlLayoutManager.ControlLayout imported = layoutManager.fromJson(rawJson);
            pushUndoSnapshot();
            workingLayout = imported;
            canvasView.setLayout(workingLayout);
            canvasView.clearSelection();
            markDirty();
            refreshPropertiesPanel();
            showToast("Imported " + workingLayout.buttons.size() + " buttons (tap Save)");
        } catch (IllegalArgumentException e) {
            new AlertDialog.Builder(this)
                    .setTitle("Invalid Layout JSON")
                    .setMessage(e.getMessage())
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    private void exportLayoutToUri(@Nullable Uri uri) {
        if (uri == null) return;
        String json = layoutManager.toJson(workingLayout);
        try (OutputStream os = getContentResolver().openOutputStream(uri)) {
            if (os == null) {
                showToast("Unable to write to selected file");
                return;
            }
            os.write(json.getBytes(StandardCharsets.UTF_8));
            os.flush();
            showToast("Exported nexora_controls.json");
        } catch (IOException e) {
            showToast("Export error: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Canvas Callbacks
    // ------------------------------------------------------------------

    @Override
    public void onSelectionChanged(@Nullable ControlLayoutManager.ControlButton selectedButton, boolean joystickSelected) {
        updateSelectionQuickActions();
        refreshPropertiesPanel();
        if ((selectedButton != null || joystickSelected) && isTabletLayout() && !inspectorOpen && !canvasView.isLivePreviewMode()) {
            toggleInspector(true);
        }
    }

    @Override
    public void onBeforeTransform() {
        pushUndoSnapshot();
    }

    @Override
    public void onLayoutMutated(boolean isContinuousDrag) {
        markDirty();
        if (isContinuousDrag) {
            syncLiveSlidersOnly();
        } else {
            refreshPropertiesPanel();
        }
    }

    @Override
    public void onZoomChanged(float zoom) {
        txtZoom.setText(Math.round(zoom * 100f) + "%");
    }

    // ------------------------------------------------------------------
    // Dynamic Properties Panel Builder
    // ------------------------------------------------------------------

    private void refreshPropertiesPanel() {
        if (propertiesBody == null) return;
        clearLiveRefs();
        propertiesBody.removeAllViews();
        updateSelectionQuickActions();

        ControlLayoutManager.ControlButton btn = canvasView.getSelectedButton();
        if (btn != null) {
            txtPropTitle.setText("BUTTON · " + (btn.label == null ? "BTN" : btn.label.toUpperCase(Locale.US)));
            buildButtonProperties(btn);
        } else if (canvasView.isJoystickSelected()) {
            txtPropTitle.setText("VIRTUAL JOYSTICK");
            buildJoystickProperties();
        } else {
            txtPropTitle.setText("CANVAS & LAYOUT");
            buildGlobalProperties();
        }
    }

    private void clearLiveRefs() {
        valWidth = valHeight = valPosX = valPosY = valRot = valOpacity = valRadius = null;
        seekWidth = seekHeight = seekPosX = seekPosY = seekRot = seekOpacity = seekRadius = null;
        valJoySize = valJoyX = valJoyY = valJoyOpacity = null;
        seekJoySize = seekJoyX = seekJoyY = seekJoyOpacity = null;
    }

    private void syncLiveSlidersOnly() {
        suppressPropertyCallbacks = true;
        try {
            ControlLayoutManager.ControlButton btn = canvasView.getSelectedButton();
            if (btn != null && seekPosX != null) {
                setSliderVal(seekPosX, valPosX, Math.round(btn.x * 100f), "%");
                setSliderVal(seekPosY, valPosY, Math.round(btn.y * 100f), "%");
                setSliderVal(seekWidth, valWidth, Math.round(btn.width * 100f), "%");
                setSliderVal(seekHeight, valHeight, Math.round(btn.height * 100f), "%");
                setSliderVal(seekRot, valRot, Math.round(btn.rotation) + 180, Math.round(btn.rotation) + "°");
            } else if (canvasView.isJoystickSelected() && seekJoyX != null) {
                setSliderVal(seekJoyX, valJoyX, Math.round(workingLayout.joystickX * 100f), "%");
                setSliderVal(seekJoyY, valJoyY, Math.round(workingLayout.joystickY * 100f), "%");
                setSliderVal(seekJoySize, valJoySize, Math.round(workingLayout.joystickSize * 100f), "%");
            }
        } finally {
            suppressPropertyCallbacks = false;
        }
    }

    private void setSliderVal(@Nullable SeekBar bar, @Nullable TextView tv, int progress, String suffixOrText) {
        if (bar != null) bar.setProgress(progress);
        if (tv != null) {
            tv.setText(suffixOrText.equals("%") ? (progress + "%") : suffixOrText);
        }
    }

    private void buildButtonProperties(ControlLayoutManager.ControlButton btn) {
        // Quick action row
        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.setPadding(0, 0, 0, dp(8));
        quick.addView(makeSmallActionBtn("Duplicate", false, this::duplicateSelectedControl), weightLp(1, 0));
        quick.addView(makeSmallActionBtn("Center", false, () -> {
            pushUndoSnapshot();
            btn.x = clamp(0.5f - btn.width / 2f, 0f, 1f - btn.width);
            btn.y = clamp(0.5f - btn.height / 2f, 0f, 1f - btn.height);
            markDirty();
            canvasView.invalidate();
            syncLiveSlidersOnly();
        }), weightLp(1, dp(5)));
        propertiesBody.addView(quick);

        // Button Label
        addFieldCaption("Button Label");
        EditText editLabel = new EditText(this);
        editLabel.setText(btn.label);
        editLabel.setSingleLine(true);
        editLabel.setTextColor(Color.WHITE);
        editLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        editLabel.setBackgroundResource(R.drawable.bg_editor_input);
        editLabel.setPadding(dp(10), dp(7), dp(10), dp(7));
        final boolean[] labelUndoPushed = new boolean[]{false};
        editLabel.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!labelUndoPushed[0]) {
                    labelUndoPushed[0] = true;
                    pushUndoSnapshot();
                }
                btn.label = s != null ? s.toString() : "";
                txtPropTitle.setText("BUTTON · " + btn.label.toUpperCase(Locale.US));
                markDirty();
                canvasView.invalidate();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
        propertiesBody.addView(editLabel, marginBottomLp(dp(8)));

        // Keyboard Binding
        addFieldCaption("Keyboard Binding");
        addPickerButton(
                btn.binding + " (" + GlfwKeyCodes.shortDisplayLabel(btn.binding) + ")",
                () -> showBindingPicker("Select Keyboard / Mouse Binding", GlfwKeyCodes.KEY_BINDING_OPTIONS, btn.binding, picked -> {
                    pushUndoSnapshot();
                    btn.binding = picked;
                    markDirty();
                    canvasView.invalidate();
                    refreshPropertiesPanel();
                })
        );

        // Controller Binding
        addFieldCaption("Controller Binding");
        String gpLabel = (btn.controllerBinding == null || btn.controllerBinding.isEmpty())
                ? "None (Unassigned)"
                : btn.controllerBinding;
        addPickerButton(
                gpLabel,
                () -> showBindingPicker("Select Gamepad Binding", GlfwKeyCodes.CONTROLLER_BINDING_OPTIONS, btn.controllerBinding, picked -> {
                    pushUndoSnapshot();
                    btn.controllerBinding = picked;
                    markDirty();
                    canvasView.invalidate();
                    refreshPropertiesPanel();
                })
        );

        // Width & Height
        int maxW = ControlLayoutManager.TYPE_MOUSE_MOVE.equals(btn.type) ? 65 : 45;
        int maxH = ControlLayoutManager.TYPE_MOUSE_MOVE.equals(btn.type) ? 65 : 45;
        int[] wh = addSlider("Width", 4, maxW, Math.round(btn.width * 100f), "%", v -> {
            btn.width = clamp(v / 100f, 0.04f, Math.min(maxW / 100f, 1f - btn.x));
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekWidth = s; valWidth = tv; });
        int[] hh = addSlider("Height", 5, maxH, Math.round(btn.height * 100f), "%", v -> {
            btn.height = clamp(v / 100f, 0.05f, Math.min(maxH / 100f, 1f - btn.y));
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekHeight = s; valHeight = tv; });

        // Position X & Y
        addSlider("Position X", 0, 96, Math.round(btn.x * 100f), "%", v -> {
            btn.x = clamp(v / 100f, 0f, Math.max(0f, 1f - btn.width));
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekPosX = s; valPosX = tv; });
        addSlider("Position Y", 0, 95, Math.round(btn.y * 100f), "%", v -> {
            btn.y = clamp(v / 100f, 0f, Math.max(0f, 1f - btn.height));
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekPosY = s; valPosY = tv; });

        // Opacity, Border Radius, Rotation
        addSlider("Opacity", 10, 100, Math.round(btn.opacity * 100f), "%", v -> {
            btn.opacity = clamp(v / 100f, 0.10f, 1.0f);
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekOpacity = s; valOpacity = tv; });
        addSlider("Border Radius", 0, 48, Math.round(btn.borderRadius), "dp", v -> {
            btn.borderRadius = v;
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekRadius = s; valRadius = tv; });
        addSlider("Rotation", -180, 180, Math.round(btn.rotation), "°", v -> {
            btn.rotation = v;
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekRot = s; valRot = tv; });

        // Hold Mode / Toggle Mode segmented selector
        addFieldCaption("Activation Mode");
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(0, 0, 0, dp(8));
        TextView btnHold = makeModeSegment("Hold Mode", !btn.toggleable);
        TextView btnToggle = makeModeSegment("Toggle Mode", btn.toggleable);
        btnHold.setOnClickListener(v -> {
            if (!btn.toggleable) return;
            pushUndoSnapshot();
            btn.toggleable = false;
            markDirty();
            canvasView.invalidate();
            refreshPropertiesPanel();
        });
        btnToggle.setOnClickListener(v -> {
            if (btn.toggleable) return;
            pushUndoSnapshot();
            btn.toggleable = true;
            markDirty();
            canvasView.invalidate();
            refreshPropertiesPanel();
        });
        modeRow.addView(btnHold, weightLp(1, 0));
        modeRow.addView(btnToggle, weightLp(1, dp(5)));
        propertiesBody.addView(modeRow);

        // Visibility switch
        addSwitch("Visible in Gameplay", btn.visible, checked -> {
            pushUndoSnapshot();
            btn.visible = checked;
            markDirty();
            canvasView.invalidate();
        });

        // Remove button
        TextView removeBtn = makeSmallActionBtn("Remove Button", true, this::deleteSelectedControl);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36)
        );
        rlp.topMargin = dp(8);
        propertiesBody.addView(removeBtn, rlp);
        // keep unused array warning quiet
        if (wh.length == 0 || hh.length == 0) {
            // no-op
        }
    }

    private void buildJoystickProperties() {
        addSwitch("Enable Virtual Joystick", workingLayout.joystickEnabled, checked -> {
            pushUndoSnapshot();
            workingLayout.joystickEnabled = checked;
            canvasView.setLayout(workingLayout);
            if (!checked) canvasView.clearSelection();
            markDirty();
        });

        addSlider("Joystick Size", 12, 42, Math.round(workingLayout.joystickSize * 100f), "%", v -> {
            workingLayout.joystickSize = clamp(v / 100f, 0.12f, 0.42f);
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekJoySize = s; valJoySize = tv; });

        addSlider("Joystick X", 0, 88, Math.round(workingLayout.joystickX * 100f), "%", v -> {
            workingLayout.joystickX = clamp(v / 100f, 0f, 0.88f);
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekJoyX = s; valJoyX = tv; });

        addSlider("Joystick Y", 0, 88, Math.round(workingLayout.joystickY * 100f), "%", v -> {
            workingLayout.joystickY = clamp(v / 100f, 0f, 0.88f);
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekJoyY = s; valJoyY = tv; });

        addSlider("Joystick Opacity", 15, 100, Math.round(workingLayout.joystickOpacity * 100f), "%", v -> {
            workingLayout.joystickOpacity = clamp(v / 100f, 0.15f, 1.0f);
            markDirty();
            canvasView.invalidate();
        }, (s, tv) -> { seekJoyOpacity = s; valJoyOpacity = tv; });

        buildGlobalSensitivityAndSpacing();
    }

    private void buildGlobalProperties() {
        TextView hint = new TextView(this);
        hint.setText("PojavLauncher-style PC keyboard & mouse editor. Tap any key or Mouse Pad to edit binding, size, opacity, rotation, or toggle mode.");
        hint.setTextColor(ContextCompat.getColor(this, R.color.nexora_text_secondary));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        hint.setPadding(0, 0, 0, dp(10));
        propertiesBody.addView(hint);

        addSwitch("Overlay Visible in Gameplay", workingLayout.controlsVisible, checked -> {
            pushUndoSnapshot();
            workingLayout.controlsVisible = checked;
            markDirty();
            canvasView.invalidate();
        });

        addSwitch("Mouse Captured by Default", workingLayout.mouseCaptureDefault, checked -> {
            pushUndoSnapshot();
            workingLayout.mouseCaptureDefault = checked;
            markDirty();
        });

        addSwitch("Portrait Stage Preview", canvasView.isPortraitPreview(), checked -> {
            canvasView.setPortraitPreview(checked);
            showToast(checked ? "Previewing Portrait Layout" : "Previewing Landscape Layout");
        });

        addSlider("Global Overlay Opacity", 15, 100, Math.round(workingLayout.overlayOpacity * 100f), "%", v -> {
            workingLayout.overlayOpacity = clamp(v / 100f, 0.15f, 1.0f);
            markDirty();
            canvasView.invalidate();
        }, null);

        addSwitch("Legacy Virtual Joystick (MCPE)", workingLayout.joystickEnabled, checked -> {
            pushUndoSnapshot();
            workingLayout.joystickEnabled = checked;
            canvasView.setLayout(workingLayout);
            markDirty();
        });

        buildGlobalSensitivityAndSpacing();

        addFieldCaption("Quick PC Control Presets");
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(makeSmallActionBtn("Default PC", false, () -> applyPreset(ControlLayoutManager.PRESET_DEFAULT_PC, "Default PC")), weightLp(1, 0));
        row1.addView(makeSmallActionBtn("Survival", false, () -> applyPreset(ControlLayoutManager.PRESET_SURVIVAL, "Survival")), weightLp(1, dp(5)));
        propertiesBody.addView(row1, marginBottomLp(dp(5)));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(makeSmallActionBtn("Creative", false, () -> applyPreset(ControlLayoutManager.PRESET_CREATIVE, "Creative")), weightLp(1, 0));
        row2.addView(makeSmallActionBtn("PvP", false, () -> applyPreset(ControlLayoutManager.PRESET_PVP, "PvP")), weightLp(1, dp(5)));
        propertiesBody.addView(row2, marginBottomLp(dp(5)));

        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.addView(makeSmallActionBtn("Minimal", false, () -> applyPreset(ControlLayoutManager.PRESET_MINIMAL, "Minimal")), weightLp(1, 0));
        row3.addView(makeSmallActionBtn("Custom", false, () -> applyPreset(ControlLayoutManager.PRESET_CUSTOM, "Custom")), weightLp(1, dp(5)));
        propertiesBody.addView(row3, marginBottomLp(dp(8)));

        TextView btnExport = makeSmallActionBtn("Export / Import JSON", false, this::showJsonMenuDialog);
        propertiesBody.addView(btnExport, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
    }

    private void buildGlobalSensitivityAndSpacing() {
        addSlider("Button Spacing", 1, 8, Math.max(1, Math.round(workingLayout.buttonSpacing * 100f)), "%", v -> {
            workingLayout.buttonSpacing = v / 100f;
            markDirty();
        }, null);

        TextView applySpacing = makeSmallActionBtn("Apply Spacing (Separate Overlaps)", false, this::applyGlobalButtonSpacing);
        propertiesBody.addView(applySpacing, marginBottomLp(dp(10)));

        addSlider("Mouse / Look Sensitivity", 2, 30, Math.round(workingLayout.mouseSensitivity * 10f), "×", v -> {
            workingLayout.mouseSensitivity = Math.max(0.2f, v / 10f);
            markDirty();
        }, null);

        addSlider("Scroll Sensitivity", 2, 30, Math.round(workingLayout.scrollSensitivity * 10f), "×", v -> {
            workingLayout.scrollSensitivity = Math.max(0.2f, v / 10f);
            markDirty();
        }, null);

        addSwitch("Invert Y Axis", workingLayout.invertY, checked -> {
            pushUndoSnapshot();
            workingLayout.invertY = checked;
            markDirty();
        });
    }

    // ------------------------------------------------------------------
    // Compact Glass UI Helpers
    // ------------------------------------------------------------------

    private void addFieldCaption(String text) {
        TextView tv = new TextView(this);
        tv.setText(text.toUpperCase(Locale.US));
        tv.setTextColor(ContextCompat.getColor(this, R.color.nexora_text_secondary));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        tv.setLetterSpacing(0.05f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setPadding(0, dp(2), 0, dp(4));
        propertiesBody.addView(tv);
    }

    private void addPickerButton(String value, Runnable onClick) {
        TextView tv = new TextView(this);
        tv.setText(value + "  ▾");
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setBackgroundResource(R.drawable.bg_editor_input);
        tv.setPadding(dp(10), dp(8), dp(10), dp(8));
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setOnClickListener(v -> onClick.run());
        propertiesBody.addView(tv, marginBottomLp(dp(8)));
    }

    private void showBindingPicker(String title, String[] options, String current, ValueCb<String> onPicked) {
        String[] labels = new String[options.length];
        int checked = 0;
        for (int i = 0; i < options.length; i++) {
            String opt = options[i];
            labels[i] = opt.isEmpty() ? "None (Unassigned)" : (opt + "  [" + GlfwKeyCodes.shortDisplayLabel(opt) + "]");
            if (opt.equals(current)) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    onPicked.onValue(options[which]);
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private interface SliderRefBinder {
        void bind(SeekBar seekBar, TextView valueText);
    }

    private interface ValueCb<T> {
        void onValue(T v);
    }

    private int[] addSlider(
            String label,
            int min,
            int max,
            int current,
            String unit,
            ValueCb<Integer> onChanged,
            @Nullable SliderRefBinder refBinder
    ) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(ContextCompat.getColor(this, R.color.nexora_text_secondary));
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        row.addView(lbl, weightLp(1, 0));

        TextView val = new TextView(this);
        val.setText(formatSliderValue(current, unit));
        val.setTextColor(ContextCompat.getColor(this, R.color.nexora_accent_glow));
        val.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        row.addView(val);
        propertiesBody.addView(row);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, Math.min(max - min, current - min)));
        sb.setThumbTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.nexora_accent_bright)));
        sb.setProgressTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.nexora_accent)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean snapshotTaken = false;

            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (suppressPropertyCallbacks) return;
                int actual = min + progress;
                val.setText(formatSliderValue(actual, unit));
                if (fromUser) {
                    if (!snapshotTaken) {
                        snapshotTaken = true;
                        pushUndoSnapshot();
                    }
                    onChanged.onValue(actual);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                snapshotTaken = false;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                snapshotTaken = false;
            }
        });
        propertiesBody.addView(sb, marginBottomLp(dp(6)));

        if (refBinder != null) {
            refBinder.bind(sb, val);
        }
        return new int[]{min, max};
    }

    private String formatSliderValue(int v, String unit) {
        if ("×".equals(unit)) {
            return String.format(Locale.US, "%.1fx", v / 10f);
        }
        return v + unit;
    }

    private void addSwitch(String label, boolean initial, ValueCb<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(2), 0, dp(6));

        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(ContextCompat.getColor(this, R.color.nexora_text_primary));
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        row.addView(lbl, weightLp(1, 0));

        SwitchCompat sw = new SwitchCompat(this);
        sw.setChecked(initial);
        sw.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        sw.setTrackTintList(ColorStateList.valueOf(ContextCompat.getColor(this,
                initial ? R.color.nexora_accent : R.color.nexora_border)));
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            sw.setTrackTintList(ColorStateList.valueOf(ContextCompat.getColor(this,
                    isChecked ? R.color.nexora_accent : R.color.nexora_border)));
            onToggle.onValue(isChecked);
        });
        row.addView(sw);
        propertiesBody.addView(row);
    }

    private TextView makeModeSegment(String text, boolean selected) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(Typeface.create("sans-serif-bold", Typeface.NORMAL));
        tv.setTextColor(selected ? Color.WHITE : ContextCompat.getColor(this, R.color.nexora_text_secondary));
        tv.setBackgroundResource(selected ? R.drawable.bg_editor_btn_purple : R.drawable.bg_editor_btn_ghost);
        tv.setPadding(dp(8), dp(7), dp(8), dp(7));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private TextView makeSmallActionBtn(String text, boolean danger, Runnable onClick) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(danger ? Color.parseColor("#FDA4AF") : Color.WHITE);
        tv.setBackgroundResource(danger ? R.drawable.bg_editor_btn_danger : R.drawable.bg_editor_btn_ghost);
        tv.setPadding(dp(8), dp(7), dp(8), dp(7));
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private LinearLayout.LayoutParams weightLp(float weight, int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.leftMargin = leftMargin;
        return lp;
    }

    private LinearLayout.LayoutParams marginBottomLp(int mb) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = mb;
        return lp;
    }

    private void showToast(String message) {
        if (txtToast == null) return;
        uiHandler.removeCallbacks(hideToastRunnable);
        txtToast.setText(message);
        txtToast.setAlpha(1f);
        txtToast.setVisibility(View.VISIBLE);
        uiHandler.postDelayed(hideToastRunnable, 2100L);
    }

    private void applyFullscreen(boolean enable) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(!enable);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                if (enable) {
                    controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    controller.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    );
                } else {
                    controller.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                }
            }
        } else {
            //noinspection deprecation
            int flags = enable
                    ? (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
                    : View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            //noinspection deprecation
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
        if (enable) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && isFullscreen) {
            applyFullscreen(true);
        }
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacks(hideToastRunnable);
        super.onDestroy();
    }

    private int dp(int val) {
        return Math.round(val * density);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
