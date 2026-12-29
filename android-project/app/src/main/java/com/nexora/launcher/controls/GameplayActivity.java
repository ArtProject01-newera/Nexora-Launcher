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
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.GameRuntimeService;
import com.nexora.launcher.runtime.GameSessionManager;
import com.nexora.launcher.runtime.GameSurfaceLifecycleController;

import java.util.Locale;

/**
 * Fullscreen (landscape & portrait) gameplay Activity using PojavLauncher-style PC
 * keyboard & mouse simulation. Dispatches real GLFW keyboard, char, mouse button,
 * mouse delta, and scroll events to NativeInputSink and retains isolated physical
 * gamepad support (PlayStation, Xbox, Bluetooth, USB) and hardware keyboard input.
 */
public class GameplayActivity extends AppCompatActivity {

    private static final String SOURCE_GAMEPAD_HAT = "gamepad_hat";
    private static final String SOURCE_GAMEPAD_TRIGGER = "gamepad_trigger";

    private ControlLayoutManager layoutManager;
    private ControlLayoutManager.ControlLayout layout;
    private VirtualInputController inputController;
    private GameplayOverlayView overlayView;
    private EditText virtualKeyboardInput;
    private LinearLayout quickPanel;
    private TextView txtTelemetry;
    private MaterialButton btnMouse;
    private MaterialButton btnToggleOverlay;
    private MaterialButton btnQuickPreset;
    private MaterialButton btnEdit;

    private boolean keyboardVisible = false;
    private boolean quickPanelOpen = false;
    private boolean lTriggerDown = false;
    private boolean rTriggerDown = false;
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
        inputController.setMouseCaptured(layout.mouseCaptureDefault);

        overlayView = findViewById(R.id.gameplay_overlay);
        gameSurfaceView = findViewById(R.id.game_surface_view);
        virtualKeyboardInput = findViewById(R.id.virtual_keyboard_input);
        quickPanel = findViewById(R.id.panel_edit_sensitivity);
        txtTelemetry = findViewById(R.id.txt_input_telemetry);
        btnMouse = findViewById(R.id.btn_toggle_mouse);
        btnToggleOverlay = findViewById(R.id.btn_toggle_overlay);
        btnQuickPreset = findViewById(R.id.btn_quick_preset);
        btnEdit = findViewById(R.id.btn_edit_layout);

        NexoraApplication app = NexoraApplication.getInstance();
        if (app != null) {
            sessionManager = app.getGameSessionManager();
            surfaceController = app.getSurfaceLifecycleController();
            if (gameSurfaceView != null && surfaceController != null) {
                surfaceController.attachTo(gameSurfaceView);
            }
        }

        inputController.setCaptureStateListener((captured, cursorVisible) -> {
            updateMouseButtonLabel();
            overlayView.updateCursorVisibility();
            txtTelemetry.setText(captured ? "MOUSE CAPTURED (Camera Mode)" : "MOUSE RELEASED (Cursor Mode)");
        });

        // Wire diagnostic sink until native libpojavexec.so attaches its JNI sink
        inputController.attachSink(new VirtualInputController.NativeInputSink() {
            @Override
            public void onKeyEvent(int glfwKeyCode, boolean pressed) {
                String mode = inputController.isMouseCaptured() ? "CAP" : "CUR";
                txtTelemetry.setText("[" + mode + "] KEY " + glfwKeyCode + (pressed ? " DOWN" : " UP"));
            }

            @Override
            public void onCharEvent(int codepoint) {
                txtTelemetry.setText("CHAR U+" + Integer.toHexString(codepoint).toUpperCase(Locale.US));
            }

            @Override
            public void onMouseButton(int button, boolean pressed) {
                String mode = inputController.isMouseCaptured() ? "CAP" : "CUR";
                txtTelemetry.setText("[" + mode + "] MOUSE BTN " + button + (pressed ? " DOWN" : " UP"));
            }

            @Override
            public void onMouseDelta(float dx, float dy) {
                String mode = inputController.isMouseCaptured() ? "CAM" : "CUR";
                txtTelemetry.setText(String.format(Locale.US, "[%s] dx=%.1f dy=%.1f", mode, dx, dy));
            }

            @Override
            public void onMouseScroll(float xOffset, float yOffset) {
                txtTelemetry.setText(String.format(Locale.US, "SCROLL y=%.2f", yOffset));
            }
        });

        overlayView.bind(layout, inputController);
        overlayView.setHapticFeedbackEnabled(launchConfig.hapticFeedbackEnabled);
        overlayView.setVisibility(launchConfig.touchControlsEnabled ? View.VISIBLE : View.INVISIBLE);
        if (!launchConfig.physicalMouseEnabled && btnMouse != null) {
            btnMouse.setAlpha(0.75f);
        }

        setupToolbar();
        setupQuickControlsPanel();
        setupVirtualKeyboardBridge();
        updateMouseButtonLabel();
        updateOverlayToggleLabel();
    }

    private void setupToolbar() {
        findViewById(R.id.btn_toggle_keyboard).setOnClickListener(v -> toggleVirtualKeyboard());
        btnMouse.setOnClickListener(v -> inputController.toggleMouseCapture());
        btnToggleOverlay.setOnClickListener(v -> {
            boolean nextHidden = !overlayView.isControlsHidden();
            overlayView.setControlsHidden(nextHidden);
            updateOverlayToggleLabel();
            txtTelemetry.setText(nextHidden ? "Controls hidden (camera drag active)" : "Controls visible");
        });
        findViewById(R.id.btn_quick_controls).setOnClickListener(v -> {
            quickPanelOpen = !quickPanelOpen;
            quickPanel.setVisibility(quickPanelOpen ? View.VISIBLE : View.GONE);
            if (quickPanelOpen) {
                syncQuickControlsUi();
            }
        });
        btnEdit.setOnClickListener(v -> {
            inputController.releaseAll();
            startActivity(new Intent(this, ControlEditorActivity.class));
        });
        findViewById(R.id.btn_exit_gameplay).setOnClickListener(v -> handleExitGameplay());
    }

    private void updateMouseButtonLabel() {
        if (btnMouse == null || inputController == null) return;
        btnMouse.setText(inputController.isMouseCaptured() ? "MOUSE:CAP" : "MOUSE:CUR");
    }

    private void updateOverlayToggleLabel() {
        if (btnToggleOverlay == null || overlayView == null) return;
        btnToggleOverlay.setText(overlayView.isControlsHidden() ? "SHOW" : "HIDE");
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

    private void setupQuickControlsPanel() {
        btnQuickPreset.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Select PC Control Preset")
                .setItems(ControlLayoutManager.PRESET_LABELS, (d, which) -> {
                    String id = ControlLayoutManager.PRESET_IDS[which];
                    inputController.releaseAll();
                    layout = ControlLayoutManager.createPresetLayout(id);
                    overlayView.bind(layout, inputController);
                    inputController.setMouseCaptured(layout.mouseCaptureDefault);
                    syncQuickControlsUi();
                    updateOverlayToggleLabel();
                    txtTelemetry.setText("Loaded preset: " + ControlLayoutManager.PRESET_LABELS[which]);
                })
                .setNegativeButton("Cancel", null)
                .show());

        SeekBar seekOpacity = findViewById(R.id.seek_overlay_opacity);
        TextView txtOpacity = findViewById(R.id.txt_overlay_opacity);
        SeekBar seekMouse = findViewById(R.id.seek_mouse_sens);
        TextView txtMouse = findViewById(R.id.txt_sens_mouse);
        SeekBar seekScroll = findViewById(R.id.seek_scroll_sens);
        TextView txtScroll = findViewById(R.id.txt_sens_scroll);
        SwitchCompat switchInvertY = findViewById(R.id.switch_invert_y);

        seekOpacity.setOnSeekBarChangeListener(new SimpleSeek(p -> {
            layout.overlayOpacity = Math.max(0.15f, p / 100f);
            txtOpacity.setText(String.format(Locale.US, "Overlay opacity: %d%%", Math.round(layout.overlayOpacity * 100f)));
            overlayView.rebuildControls();
        }));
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
        switchInvertY.setOnCheckedChangeListener((buttonView, isChecked) -> {
            layout.invertY = isChecked;
            inputController.applySensitivity(layout.mouseSensitivity, layout.scrollSensitivity, layout.invertY);
        });

        findViewById(R.id.btn_save_layout).setOnClickListener(v -> {
            try {
                layoutManager.save(layout);
                txtTelemetry.setText("Saved layout to nexora_controls.json");
                quickPanelOpen = false;
                quickPanel.setVisibility(View.GONE);
            } catch (Exception ex) {
                txtTelemetry.setText("Save failed: " + ex.getMessage());
            }
        });

        syncQuickControlsUi();
    }

    private void syncQuickControlsUi() {
        if (layout == null) return;
        String presetLabel = "Custom";
        String canonical = ControlLayoutManager.canonicalPresetId(layout.presetId);
        for (int i = 0; i < ControlLayoutManager.PRESET_IDS.length; i++) {
            if (ControlLayoutManager.PRESET_IDS[i].equals(canonical)) {
                presetLabel = ControlLayoutManager.PRESET_LABELS[i];
                break;
            }
        }
        btnQuickPreset.setText("Preset: " + presetLabel);

        SeekBar seekOpacity = findViewById(R.id.seek_overlay_opacity);
        TextView txtOpacity = findViewById(R.id.txt_overlay_opacity);
        int opPct = Math.round(Math.max(0.15f, Math.min(1f, layout.overlayOpacity)) * 100f);
        seekOpacity.setProgress(opPct);
        txtOpacity.setText(String.format(Locale.US, "Overlay opacity: %d%%", opPct));

        SeekBar seekMouse = findViewById(R.id.seek_mouse_sens);
        TextView txtMouse = findViewById(R.id.txt_sens_mouse);
        seekMouse.setProgress(Math.round(layout.mouseSensitivity * 10f));
        txtMouse.setText(String.format(Locale.US, "Mouse sensitivity: %.1fx", layout.mouseSensitivity));

        SeekBar seekScroll = findViewById(R.id.seek_scroll_sens);
        TextView txtScroll = findViewById(R.id.txt_sens_scroll);
        seekScroll.setProgress(Math.round(layout.scrollSensitivity * 10f));
        txtScroll.setText(String.format(Locale.US, "Scroll sensitivity: %.1fx", layout.scrollSensitivity));

        SwitchCompat switchInvertY = findViewById(R.id.switch_invert_y);
        switchInvertY.setChecked(layout.invertY);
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
                if (event.getRepeatCount() == 0) {
                    inputController.sendRawKey(
                            VirtualInputController.SOURCE_DIRECT,
                            GlfwKeyCodes.KEY_ENTER,
                            event.getAction() == KeyEvent.ACTION_DOWN
                    );
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DEL) {
                if (event.getRepeatCount() == 0) {
                    inputController.sendRawKey(
                            VirtualInputController.SOURCE_DIRECT,
                            GlfwKeyCodes.KEY_BACKSPACE,
                            event.getAction() == KeyEvent.ACTION_DOWN
                    );
                }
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
            virtualKeyboardInput.clearFocus();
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
            syncQuickControlsUi();
            updateOverlayToggleLabel();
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
        lTriggerDown = false;
        rTriggerDown = false;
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
        if (sessionManager != null && sessionManager.isSessionActive()) {
            sessionManager.markRunningBackground("Activity stopped — runtime preserved in background");
        }
    }

    @Override
    protected void onDestroy() {
        if (surfaceController != null) {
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

            // Right analog stick -> camera / mouse delta (PlayStation / Xbox / BT / USB)
            float rx = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_Z), deadzone);
            float ry = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_RZ), deadzone);
            if (rx == 0f && ry == 0f) {
                rx = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_RX), deadzone);
                ry = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_RY), deadzone);
            }
            if (rx != 0f || ry != 0f) {
                float touchSens = (layout != null && layout.mouseSensitivity >= 0.2f) ? layout.mouseSensitivity : 1.0f;
                float touchInvert = (layout != null && layout.invertY) ? -1.0f : 1.0f;
                float gamepadInvert = launchConfig.gamepadInvertY ? -1.0f : 1.0f;
                inputController.movePointer(
                        rx * 18f * (sens / touchSens),
                        ry * 18f * (sens / touchSens) * (gamepadInvert * touchInvert)
                );
            }

            // Left analog stick -> isolated gamepad source (never releases virtual WASD buttons)
            float lx = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_X), deadzone);
            float ly = applyDeadzone(event.getAxisValue(MotionEvent.AXIS_Y), deadzone);
            inputController.pressKey(VirtualInputController.SOURCE_GAMEPAD, GlfwKeyCodes.KEY_W, ly < -0.35f);
            inputController.pressKey(VirtualInputController.SOURCE_GAMEPAD, GlfwKeyCodes.KEY_S, ly > 0.35f);
            inputController.pressKey(VirtualInputController.SOURCE_GAMEPAD, GlfwKeyCodes.KEY_A, lx < -0.35f);
            inputController.pressKey(VirtualInputController.SOURCE_GAMEPAD, GlfwKeyCodes.KEY_D, lx > 0.35f);

            // D-Pad HAT axes -> isolated hat source
            float hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X);
            float hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
            inputController.pressKey(SOURCE_GAMEPAD_HAT, GlfwKeyCodes.KEY_W, hatY < -0.5f);
            inputController.pressKey(SOURCE_GAMEPAD_HAT, GlfwKeyCodes.KEY_S, hatY > 0.5f);
            inputController.pressKey(SOURCE_GAMEPAD_HAT, GlfwKeyCodes.KEY_A, hatX < -0.5f);
            inputController.pressKey(SOURCE_GAMEPAD_HAT, GlfwKeyCodes.KEY_D, hatX > 0.5f);

            // Analog triggers L2/R2 (supports both standard LTRIGGER/RTRIGGER and BRAKE/GAS)
            float lt = Math.max(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE));
            float rt = Math.max(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS));
            boolean nextLt = lt > 0.45f;
            boolean nextRt = rt > 0.45f;
            if (nextLt != lTriggerDown) {
                lTriggerDown = nextLt;
                inputController.pressMouseButton(SOURCE_GAMEPAD_TRIGGER, GlfwKeyCodes.MOUSE_BUTTON_RIGHT, lTriggerDown);
            }
            if (nextRt != rTriggerDown) {
                rTriggerDown = nextRt;
                inputController.pressMouseButton(SOURCE_GAMEPAD_TRIGGER, GlfwKeyCodes.MOUSE_BUTTON_LEFT, rTriggerDown);
            }
            return true;
        }
        return super.onGenericMotionEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (event.getRepeatCount() > 0 && isGameInputKey(event)) {
            return true; // Prevent duplicate key-down repeats into LWJGL
        }
        if (handleGamepadKey(keyCode, true, event)) return true;
        if (handleHardwareKeyboardKey(keyCode, true, event)) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (handleGamepadKey(keyCode, false, event)) return true;
        if (handleHardwareKeyboardKey(keyCode, false, event)) return true;
        return super.onKeyUp(keyCode, event);
    }

    private boolean isGameInputKey(KeyEvent event) {
        int src = event.getSource();
        return (src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                || ((src & InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD && !keyboardVisible);
    }

    private boolean handleHardwareKeyboardKey(int keyCode, boolean pressed, KeyEvent event) {
        if (keyboardVisible || inputController == null) return false;
        int src = event.getSource();
        boolean isKb = (src & InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD;
        boolean isGamepad = (src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
        if (!isKb || isGamepad) return false;
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_BACK) {
            return false;
        }
        int glfw = GlfwKeyCodes.fromAndroidKeyCode(keyCode);
        if (glfw == GlfwKeyCodes.KEY_UNKNOWN) return false;
        inputController.pressKey(VirtualInputController.SOURCE_HARDWARE_KB, glfw, pressed);
        return true;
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
        String gpSrc = VirtualInputController.SOURCE_GAMEPAD;
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A:
                inputController.pressKey(gpSrc, nintendo ? GlfwKeyCodes.KEY_Q : GlfwKeyCodes.KEY_SPACE, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
                inputController.pressKey(gpSrc, nintendo ? GlfwKeyCodes.KEY_SPACE : GlfwKeyCodes.KEY_Q, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_X:
                inputController.pressKey(gpSrc, GlfwKeyCodes.KEY_E, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_Y:
                inputController.pressKey(gpSrc, GlfwKeyCodes.KEY_T, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_R1:
                inputController.pressMouseButton(gpSrc, GlfwKeyCodes.MOUSE_BUTTON_LEFT, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_L1:
                inputController.pressMouseButton(gpSrc, GlfwKeyCodes.MOUSE_BUTTON_RIGHT, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_R2:
                inputController.pressMouseButton(gpSrc, GlfwKeyCodes.MOUSE_BUTTON_LEFT, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_L2:
                inputController.pressMouseButton(gpSrc, GlfwKeyCodes.MOUSE_BUTTON_RIGHT, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
                inputController.pressKey(gpSrc, GlfwKeyCodes.KEY_LEFT_CONTROL, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
                inputController.pressKey(gpSrc, GlfwKeyCodes.KEY_LEFT_SHIFT, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_START:
                inputController.pressKey(gpSrc, GlfwKeyCodes.KEY_ESCAPE, pressed);
                return true;
            case KeyEvent.KEYCODE_BUTTON_SELECT:
                inputController.pressKey(gpSrc, GlfwKeyCodes.KEY_TAB, pressed);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                inputController.pressKey(SOURCE_GAMEPAD_HAT, GlfwKeyCodes.KEY_F5, pressed);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                inputController.pressKey(SOURCE_GAMEPAD_HAT, GlfwKeyCodes.KEY_Q, pressed);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (pressed) inputController.scrollWheel(0f, -1.0f);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (pressed) inputController.scrollWheel(0f, 1.0f);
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
        if (!hasFocus) {
            if (inputController != null) {
                inputController.releaseAll();
            }
            return;
        }
        if (launchConfig == null || launchConfig.fullscreenEnabled) {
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
            if (fromUser) {
                cb.onChanged(progress);
            }
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {}

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {}
    }
}
