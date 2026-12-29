package com.nexora.launcher.controls;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;

import java.util.Locale;

/**
 * Dedicated landscape, immersive fullscreen gameplay & control editor Activity.
 * Dispatches real GLFW keyboard, char, mouse button, mouse delta, and scroll events
 * to NativeInputSink and persists customized layouts into nexora_controls.json.
 */
public class GameplayActivity extends AppCompatActivity {

    private ControlLayoutManager layoutManager;
    private ControlLayoutManager.ControlLayout layout;
    private VirtualInputController inputController;
    private GameplayOverlayView overlayView;
    private EditText virtualKeyboardInput;
    private LinearLayout editPanel;
    private TextView txtTelemetry;
    private MaterialButton btnEdit;

    private boolean editMode = false;
    private boolean keyboardVisible = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_gameplay);
        enterFullscreenMode();

        layoutManager = new ControlLayoutManager(NexoraApplication.getInstance().getFileManager());
        layout = layoutManager.loadOrDefault();
        inputController = new VirtualInputController();
        inputController.applySensitivity(layout.mouseSensitivity, layout.scrollSensitivity, layout.invertY);

        overlayView = findViewById(R.id.gameplay_overlay);
        virtualKeyboardInput = findViewById(R.id.virtual_keyboard_input);
        editPanel = findViewById(R.id.panel_edit_sensitivity);
        txtTelemetry = findViewById(R.id.txt_input_telemetry);
        btnEdit = findViewById(R.id.btn_edit_layout);

        // Wire diagnostic sink until native libpojavexec.so attaches its JNI sink
        inputController.attachSink(new VirtualInputController.NativeInputSink() {
            @Override
            public void onKeyEvent(int glfwKeyCode, boolean pressed) {
                txtTelemetry.setText("KEY " + glfwKeyCode + (pressed ? " DOWN" : " UP"));
            }

            @Override
            public void onCharEvent(int codepoint) {
                txtTelemetry.setText("CHAR U+" + Integer.toHexString(codepoint).toUpperCase(Locale.US));
            }

            @Override
            public void onMouseButton(int button, boolean pressed) {
                txtTelemetry.setText("MOUSE BTN " + button + (pressed ? " DOWN" : " UP"));
            }

            @Override
            public void onMouseDelta(float dx, float dy) {
                txtTelemetry.setText(String.format(Locale.US, "LOOK dx=%.1f dy=%.1f", dx, dy));
            }

            @Override
            public void onMouseScroll(float xOffset, float yOffset) {
                txtTelemetry.setText(String.format(Locale.US, "SCROLL y=%.2f", yOffset));
            }
        });

        overlayView.bind(layout, inputController);
        setupToolbar();
        setupSensitivityPanel();
        setupVirtualKeyboardBridge();
    }

    private void setupToolbar() {
        findViewById(R.id.btn_toggle_keyboard).setOnClickListener(v -> toggleVirtualKeyboard());
        findViewById(R.id.btn_toggle_mouse).setOnClickListener(v -> {
            inputController.toggleVirtualMouse();
            overlayView.updateCursorVisibility();
        });
        btnEdit.setOnClickListener(v -> {
            editMode = !editMode;
            overlayView.setEditMode(editMode);
            editPanel.setVisibility(editMode ? View.VISIBLE : View.GONE);
            btnEdit.setText(editMode ? "DONE" : "EDIT");
        });
        findViewById(R.id.btn_exit_gameplay).setOnClickListener(v -> {
            inputController.releaseAll();
            finish();
        });
    }

    private void setupSensitivityPanel() {
        TextView txtMouse = findViewById(R.id.txt_sens_mouse);
        TextView txtScroll = findViewById(R.id.txt_sens_scroll);
        SeekBar seekMouse = findViewById(R.id.seek_mouse_sens);
        SeekBar seekScroll = findViewById(R.id.seek_scroll_sens);

        seekMouse.setProgress(Math.round(layout.mouseSensitivity * 10f));
        seekScroll.setProgress(Math.round(layout.scrollSensitivity * 10f));
        txtMouse.setText(String.format(Locale.US, "Mouse sensitivity: %.1fx", layout.mouseSensitivity));
        txtScroll.setText(String.format(Locale.US, "Scroll sensitivity: %.1fx", layout.scrollSensitivity));

        seekMouse.setOnSeekBarChangeListener(new SimpleSeek(p -> {
            layout.mouseSensitivity = Math.max(0.2f, p / 10f);
            txtMouse.setText(String.format(Locale.US, "Mouse sensitivity: %.1fx", layout.mouseSensitivity));
            inputController.applySensitivity(layout.mouseSensitivity, layout.scrollSensitivity, layout.invertY);
        }));
        seekScroll.setOnSeekBarChangeListener(new SimpleSeek(p -> {
            layout.scrollSensitivity = Math.max(0.2f, p / 10f);
            txtScroll.setText(String.format(Locale.US, "Scroll sensitivity: %.1fx", layout.scrollSensitivity));
            inputController.applySensitivity(layout.mouseSensitivity, layout.scrollSensitivity, layout.invertY);
        }));

        findViewById(R.id.btn_save_layout).setOnClickListener(v -> {
            try {
                layoutManager.save(layout);
                txtTelemetry.setText("Saved layout to nexora_controls.json");
                editMode = false;
                overlayView.setEditMode(false);
                editPanel.setVisibility(View.GONE);
                btnEdit.setText("EDIT");
            } catch (Exception ex) {
                txtTelemetry.setText("Save failed: " + ex.getMessage());
            }
        });
    }

    private void setupVirtualKeyboardBridge() {
        virtualKeyboardInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (count > 0 && s.length() >= start + count) {
                    inputController.sendText(s.subSequence(start, start + count));
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s.length() > 0) {
                    s.clear();
                }
            }
        });
        virtualKeyboardInput.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_ENTER) {
                inputController.sendRawKey(GlfwKeyCodes.KEY_ENTER, event.getAction() == KeyEvent.ACTION_DOWN);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DEL) {
                inputController.sendRawKey(GlfwKeyCodes.KEY_BACKSPACE, event.getAction() == KeyEvent.ACTION_DOWN);
                return true;
            }
            return false;
        });
    }

    private void toggleVirtualKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm == null) return;
        if (keyboardVisible) {
            imm.hideSoftInputFromWindow(virtualKeyboardInput.getWindowToken(), 0);
            keyboardVisible = false;
        } else {
            virtualKeyboardInput.requestFocus();
            imm.showSoftInput(virtualKeyboardInput, InputMethodManager.SHOW_IMPLICIT);
            keyboardVisible = true;
        }
    }

    private void enterFullscreenMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                );
            }
        } else {
            //noinspection deprecation
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            );
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (virtualKeyboardInput != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(virtualKeyboardInput.getWindowToken(), 0);
            }
            keyboardVisible = false;
        }
        if (inputController != null) {
            inputController.releaseAll();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enterFullscreenMode();
        }
    }

    private static class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        interface Cb {
            void onChanged(int progress);
        }

        private final Cb cb;

        SimpleSeek(Cb cb) {
            this.cb = cb;
        }

        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            cb.onChanged(progress);
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {}

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {}
    }
}
