package com.nexora.launcher.controls;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.GameRuntimeService;
import com.nexora.launcher.runtime.GameSessionManager;
import com.nexora.launcher.runtime.GameSurfaceLifecycleController;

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
    private LaunchConfig launchConfig;
    private GameSessionManager sessionManager;
    private GameSurfaceLifecycleController surfaceController;
    private SurfaceView gameSurfaceView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_gameplay);
        launchConfig = LaunchConfig.loadOrDefault(this, null);
        if (launchConfig.fullscreenEnabled) {
            enterFullscreenMode();
        }

        layoutManager = new ControlLayoutManager(NexoraApplication.getInstance().getFileManager());
        layout = layoutManager.loadOrDefault();
        inputController = new VirtualInputController();
        inputController.applySensitivity(layout.mouseSensitivity, layout.scrollSensitivity, layout.invertY);

        overlayView = findViewById(R.id.gameplay_overlay);
        gameSurfaceView = findViewById(R.id.game_surface_view);
        virtualKeyboardInput = findViewById(R.id.virtual_keyboard_input);
        editPanel = findViewById(R.id.panel_edit_sensitivity);
        txtTelemetry = findViewById(R.id.txt_input_telemetry);
        btnEdit = findViewById(R.id.btn_edit_layout);

        NexoraApplication app = NexoraApplication.getInstance();
        if (app != null) {
            sessionManager = app.getGameSessionManager();
            surfaceController = app.getSurfaceLifecycleController();
            if (gameSurfaceView != null && surfaceController != null) {
                surfaceController.attachTo(gameSurfaceView);
            }
        }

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
        overlayView.setHapticFeedbackEnabled(launchConfig.hapticFeedbackEnabled);
        overlayView.setVisibility(launchConfig.touchControlsEnabled ? View.VISIBLE : View.INVISIBLE);
        if (!launchConfig.physicalMouseEnabled) {
            findViewById(R.id.btn_toggle_mouse).setAlpha(0.55f);
        }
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
            inputController.releaseAll();
            startActivity(new Intent(this, ControlEditorActivity.class));
        });
        findViewById(R.id.btn_exit_gameplay).setOnClickListener(v -> handleExitGameplay());
    }

    private void handleExitGameplay() {
        inputController.releaseAll();
        if (sessionManager != null && sessionManager.isSessionActive()) {
            new AlertDialog.Builder(this)
                    .setTitle("Game Session Active")
                    .setMessage("Keep Minecraft running in the background or stop the session completely?")
                    .setPositiveButton("Keep Running", (d, w) -> {
                        sessionManager.markRunningBackground("Paused to launcher — session preserved");
                        finish();
                    })
                    .setNegativeButton("Stop Game", (d, w) -> {
                        GameRuntimeService.stopSession(this);
                        sessionManager.requestStop("Stopped from GameplayActivity");
                        sessionManager.markStopped("Minecraft session stopped by user");
                        finish();
                    })
                    .setNeutralButton("Cancel", null)
                    .show();
            return;
        }
        finish();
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
    protected void onResume() {
        super.onResume();
        if (layoutManager != null && overlayView != null && inputController != null) {
            layout = layoutManager.loadOrDefault();
            overlayView.bind(layout, inputController);
        }
        if (sessionManager != null && sessionManager.isSessionActive()) {
            sessionManager.markRunningForeground("Minecraft running");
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
        // Decoupled lifecycle: NEVER stop the JVM or GameRuntimeService on onPause!
        if (sessionManager != null && sessionManager.isSessionActive()) {
            sessionManager.markRunningBackground("In background — session preserved");
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Keep persistent game runtime alive when user presses Home, opens Discord/Browser, or turns screen off.
        if (sessionManager != null && sessionManager.isSessionActive()) {
            sessionManager.markRunningBackground("Activity stopped — runtime preserved in background");
        }
    }

    @Override
    protected void onDestroy() {
        if (surfaceController != null) {
            // Only detach the SurfaceHolder callback from this destroyed Activity window.
            // Never release the active JVM or renderer context here.
            surfaceController.detachViewOnly();
        }
        super.onDestroy();
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (launchConfig != null && launchConfig.gamepadEnabled && inputController != null
                && (event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && event.getAction() == MotionEvent.ACTION_MOVE) {
            float deadzone = launchConfig.gamepadDeadzone;
            float sens = launchConfig.gamepadSensitivity;
            float rx = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_Z), deadzone);
            float ry = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_RZ), deadzone);
            if (rx != 0f || ry != 0f) {
                float touchSens = (layout != null && layout.mouseSensitivity >= 0.2f) ? layout.mouseSensitivity : 1.0f;
                float touchInvert = (layout != null && layout.invertY) ? -1.0f : 1.0f;
                float gamepadInvert = launchConfig.gamepadInvertY ? -1.0f : 1.0f;
                inputController.movePointer(
                        rx * 18f * (sens / touchSens),
                        ry * 18f * (sens / touchSens) * (gamepadInvert * touchInvert)
                );
            }
            float lx = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_X), deadzone);
            float ly = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_Y), deadzone);
            inputController.sendRawKey(GlfwKeyCodes.KEY_W, ly < -0.35f);
            inputController.sendRawKey(GlfwKeyCodes.KEY_S, ly > 0.35f);
            inputController.sendRawKey(GlfwKeyCodes.KEY_A, lx < -0.35f);
            inputController.sendRawKey(GlfwKeyCodes.KEY_D, lx > 0.35f);
            return true;
        }
        return super.onGenericMotionEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (handleGamepadKey(keyCode, true, event)) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (handleGamepadKey(keyCode, false, event)) return true;
        return super.onKeyUp(keyCode, event);
    }

    private boolean handleGamepadKey(int keyCode, boolean pressed, KeyEvent event) {
        if (launchConfig == null || !launchConfig.gamepadEnabled || inputController == null) {
            return false;
        }
        int src = event.getSource();
        boolean fromGamepad = (src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
        if (!fromGamepad) return false;

        boolean nintendo = "nintendo".equals(launchConfig.gamepadButtonPreset);
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A:
                inputController.sendRawKey(nintendo ? GlfwKeyCodes.KEY_Q : GlfwKeyCodes.KEY_SPACE, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
                inputController.sendRawKey(nintendo ? GlfwKeyCodes.KEY_SPACE : GlfwKeyCodes.KEY_Q, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_X:
                inputController.sendRawKey(GlfwKeyCodes.KEY_E, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_Y:
                inputController.sendRawKey(GlfwKeyCodes.KEY_T, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_R1:
                inputController.sendMouseButton(0, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_L1:
                inputController.sendMouseButton(1, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
                inputController.sendRawKey(GlfwKeyCodes.KEY_LEFT_CONTROL, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
                inputController.sendRawKey(GlfwKeyCodes.KEY_LEFT_SHIFT, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_START:
                inputController.sendRawKey(GlfwKeyCodes.KEY_ESCAPE, pressed);
                return true;
            default:
                return false;
        }
    }

    private static float applyDeadzone(float value, float deadzone) {
        return Math.abs(value) < deadzone ? 0f : value;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && (launchConfig == null || launchConfig.fullscreenEnabled)) {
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
