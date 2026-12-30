package com.nexora.launcher.controls;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dispatches PojavLauncher-style PC virtual keyboard, virtual mouse movement/click/scroll,
 * physical keyboard, and physical gamepad events into the LWJGL3/GLFW NativeInputSink.
 *
 * Guarantees:
 * - Source-tracked (ref-counted) key & mouse button ownership so simultaneous multi-touch
 *   buttons and physical gamepad inputs never prematurely release each other or emit duplicates.
 * - Explicit mouse capture vs virtual cursor release state with clamped cursor coordinates.
 * - Toggle state support for modifiers like Shift/Ctrl.
 * - Sensitivity & invert-Y scaling for camera look and mouse cursor deltas.
 * - releaseAll() clears every held key, mouse button, and toggle state across all sources.
 */
public class VirtualInputController {

    public interface NativeInputSink {
        void onKeyEvent(int glfwKeyCode, boolean pressed);
        void onCharEvent(int codepoint);
        void onMouseButton(int button, boolean pressed);
        void onMouseDelta(float dx, float dy);
        void onMouseScroll(float xOffset, float yOffset);
    }

    public interface CaptureStateListener {
        void onMouseCaptureChanged(boolean captured, boolean virtualCursorVisible);
    }

    public static final String SOURCE_DIRECT = "direct";
    public static final String SOURCE_JOYSTICK = "joystick";
    public static final String SOURCE_GAMEPAD = "gamepad";
    public static final String SOURCE_HARDWARE_KB = "hw_kb";

    private float joystickDeadzone = 0.18f;
    private float joystickSensitivity = 1.0f;
    private boolean joystickDiagonalEnabled = true;
    private boolean joystickAutoSprint = true;
    private float joystickSprintThreshold = 0.92f;

    private NativeInputSink sink;
    private CaptureStateListener captureListener;
    private float mouseSensitivity = 1.0f;
    private float scrollSensitivity = 1.0f;
    private boolean invertY = false;

    private boolean mouseCaptured = true;
    private boolean virtualMouseVisible = false;
    private float cursorX = 0.5f;
    private float cursorY = 0.5f;

    private final Map<Integer, Set<String>> keySources = new HashMap<>();
    private final Map<Integer, Set<String>> mouseButtonSources = new HashMap<>();
    private final Map<String, Boolean> toggleStates = new HashMap<>();

    public void attachSink(NativeInputSink sink) {
        this.sink = sink;
    }

    public void setCaptureStateListener(CaptureStateListener listener) {
        this.captureListener = listener;
    }

    public void applySensitivity(float mouseSensitivity, float scrollSensitivity, boolean invertY) {
        this.mouseSensitivity = clamp(mouseSensitivity, 0.2f, 3.0f);
        this.scrollSensitivity = clamp(scrollSensitivity, 0.2f, 3.0f);
        this.invertY = invertY;
    }

    public void setJoystickConfig(
            float deadzone,
            float sensitivity,
            boolean diagonalEnabled,
            boolean autoSprint,
            float sprintThreshold
    ) {
        this.joystickDeadzone = clamp(deadzone, 0.0f, 0.50f);
        this.joystickSensitivity = clamp(sensitivity, 0.4f, 2.5f);
        this.joystickDiagonalEnabled = diagonalEnabled;
        this.joystickAutoSprint = autoSprint;
        this.joystickSprintThreshold = clamp(sprintThreshold, 0.5f, 1.0f);
    }

    public boolean isToggleActive(String id) {
        return Boolean.TRUE.equals(toggleStates.get(id));
    }

    public boolean isKeyHeld(int glfwKeyCode) {
        Set<String> sources = keySources.get(glfwKeyCode);
        return sources != null && !sources.isEmpty();
    }

    public boolean isMouseButtonHeld(int button) {
        Set<String> sources = mouseButtonSources.get(button);
        return sources != null && !sources.isEmpty();
    }

    public void dispatchButtonTouch(ControlLayoutManager.ControlButton button, boolean down) {
        if (button == null || button.binding == null) return;
        if (ControlLayoutManager.TYPE_MOUSE_MOVE.equals(button.type) || "MOUSE_MOVE".equals(button.binding)) {
            return;
        }
        String sourceId = "btn:" + (button.id != null ? button.id : button.binding);
        if (button.toggleable) {
            if (!down) return;
            boolean next = !isToggleActive(button.id);
            toggleStates.put(button.id, next);
            dispatchBinding(sourceId, button.binding, next);
        } else {
            dispatchBinding(sourceId, button.binding, down);
        }
    }

    public void dispatchBinding(String binding, boolean pressed) {
        dispatchBinding(SOURCE_DIRECT, binding, pressed);
    }

    public void dispatchBinding(String sourceId, String binding, boolean pressed) {
        if (binding == null) return;
        String src = (sourceId == null || sourceId.isEmpty()) ? SOURCE_DIRECT : sourceId;
        switch (binding) {
            case "MOUSE_LEFT":
                pressMouseButton(src, GlfwKeyCodes.MOUSE_BUTTON_LEFT, pressed);
                break;
            case "MOUSE_RIGHT":
                pressMouseButton(src, GlfwKeyCodes.MOUSE_BUTTON_RIGHT, pressed);
                break;
            case "MOUSE_MIDDLE":
                pressMouseButton(src, GlfwKeyCodes.MOUSE_BUTTON_MIDDLE, pressed);
                break;
            case "MOUSE_SCROLL_UP":
                if (pressed) scrollWheel(0f, 1.0f);
                break;
            case "MOUSE_SCROLL_DOWN":
                if (pressed) scrollWheel(0f, -1.0f);
                break;
            case "MOUSE_MOVE":
                // Handled by continuous touch delta events on the trackpad surface
                break;
            default:
                int key = GlfwKeyCodes.resolveKeyBinding(binding);
                if (key != GlfwKeyCodes.KEY_UNKNOWN) {
                    pressKey(src, key, pressed);
                }
                break;
        }
    }

    public void dispatchLongPress(ControlLayoutManager.ControlButton button, boolean down) {
        if (button == null || !button.longPressEnabled || button.longPressBinding == null || button.longPressBinding.trim().isEmpty()) {
            return;
        }
        String lpSource = "lp:" + (button.id != null ? button.id : button.longPressBinding);
        dispatchBinding(lpSource, button.longPressBinding, down);
    }

    public void setJoystickVector(float nx, float ny) {
        float sx = nx * joystickSensitivity;
        float sy = ny * joystickSensitivity;
        float mag = (float) Math.sqrt(sx * sx + sy * sy);

        boolean forward = false;
        boolean backward = false;
        boolean left = false;
        boolean right = false;

        if (mag > joystickDeadzone) {
            if (joystickDiagonalEnabled) {
                forward = sy < -joystickDeadzone;
                backward = sy > joystickDeadzone;
                left = sx < -joystickDeadzone;
                right = sx > joystickDeadzone;
            } else {
                if (Math.abs(sy) >= Math.abs(sx)) {
                    forward = sy < -joystickDeadzone;
                    backward = sy > joystickDeadzone;
                } else {
                    left = sx < -joystickDeadzone;
                    right = sx > joystickDeadzone;
                }
            }
        }

        boolean autoSprint = joystickAutoSprint && forward && mag >= joystickSprintThreshold;

        pressKey(SOURCE_JOYSTICK, GlfwKeyCodes.KEY_W, forward);
        pressKey(SOURCE_JOYSTICK, GlfwKeyCodes.KEY_S, backward);
        pressKey(SOURCE_JOYSTICK, GlfwKeyCodes.KEY_A, left);
        pressKey(SOURCE_JOYSTICK, GlfwKeyCodes.KEY_D, right);
        pressKey(SOURCE_JOYSTICK, GlfwKeyCodes.KEY_LEFT_CONTROL, autoSprint);
    }

    public void sendRawKey(int glfwKeyCode, boolean pressed) {
        pressKey(SOURCE_DIRECT, glfwKeyCode, pressed);
    }

    public void sendRawKey(String sourceId, int glfwKeyCode, boolean pressed) {
        pressKey(sourceId, glfwKeyCode, pressed);
    }

    public void sendText(CharSequence text) {
        if (sink == null || text == null) return;
        for (int i = 0; i < text.length(); i++) {
            int cp = Character.codePointAt(text, i);
            sink.onCharEvent(cp);
            if (Character.isSupplementaryCodePoint(cp)) i++;
        }
    }

    public void movePointer(float dx, float dy) {
        float scaledDx = dx * mouseSensitivity;
        float scaledDy = dy * mouseSensitivity * (invertY ? -1.0f : 1.0f);
        if (sink != null) {
            sink.onMouseDelta(scaledDx, scaledDy);
        }
    }

    public void moveCamera(float dx, float dy) {
        movePointer(dx, dy);
    }

    public void moveVirtualCursor(float dx, float dy, float stageWidth, float stageHeight) {
        float scaledDx = dx * mouseSensitivity;
        float scaledDy = dy * mouseSensitivity * (invertY ? -1.0f : 1.0f);
        cursorX = clamp(cursorX + scaledDx / Math.max(1f, stageWidth), 0f, 1f);
        cursorY = clamp(cursorY + scaledDy / Math.max(1f, stageHeight), 0f, 1f);
        if (sink != null) {
            sink.onMouseDelta(scaledDx, scaledDy);
        }
    }

    public float getCursorX() {
        return cursorX;
    }

    public float getCursorY() {
        return cursorY;
    }

    public void setCursorPosition(float normX, float normY) {
        this.cursorX = clamp(normX, 0f, 1f);
        this.cursorY = clamp(normY, 0f, 1f);
    }

    public void scrollWheel(float xOffset, float yOffset) {
        if (sink == null) return;
        sink.onMouseScroll(xOffset * scrollSensitivity, yOffset * scrollSensitivity);
    }

    public void sendKey(int glfwKeyCode, boolean pressed) {
        pressKey(SOURCE_DIRECT, glfwKeyCode, pressed);
    }

    public void pressKey(String sourceId, int glfwKeyCode, boolean pressed) {
        if (glfwKeyCode == GlfwKeyCodes.KEY_UNKNOWN) return;
        String src = (sourceId == null || sourceId.isEmpty()) ? SOURCE_DIRECT : sourceId;
        Set<String> sources = keySources.get(glfwKeyCode);
        if (pressed) {
            boolean wasHeld = sources != null && !sources.isEmpty();
            if (sources == null) {
                sources = new HashSet<>();
                keySources.put(glfwKeyCode, sources);
            }
            sources.add(src);
            if (!wasHeld && sink != null) {
                sink.onKeyEvent(glfwKeyCode, true);
            }
        } else {
            if (sources == null || !sources.remove(src)) return;
            if (sources.isEmpty()) {
                keySources.remove(glfwKeyCode);
                if (sink != null) {
                    sink.onKeyEvent(glfwKeyCode, false);
                }
            }
        }
    }

    public void sendMouseButton(int button, boolean pressed) {
        pressMouseButton(SOURCE_DIRECT, button, pressed);
    }

    public void pressMouseButton(String sourceId, int button, boolean pressed) {
        if (button < 0) return;
        String src = (sourceId == null || sourceId.isEmpty()) ? SOURCE_DIRECT : sourceId;
        Set<String> sources = mouseButtonSources.get(button);
        if (pressed) {
            boolean wasHeld = sources != null && !sources.isEmpty();
            if (sources == null) {
                sources = new HashSet<>();
                mouseButtonSources.put(button, sources);
            }
            sources.add(src);
            if (!wasHeld && sink != null) {
                sink.onMouseButton(button, true);
            }
        } else {
            if (sources == null || !sources.remove(src)) return;
            if (sources.isEmpty()) {
                mouseButtonSources.remove(button);
                if (sink != null) {
                    sink.onMouseButton(button, false);
                }
            }
        }
    }

    public void releaseSource(String sourceId) {
        if (sourceId == null || sourceId.isEmpty()) return;
        List<Integer> keysToRelease = new ArrayList<>();
        for (Map.Entry<Integer, Set<String>> entry : keySources.entrySet()) {
            if (entry.getValue().contains(sourceId)) {
                keysToRelease.add(entry.getKey());
            }
        }
        for (int key : keysToRelease) {
            pressKey(sourceId, key, false);
        }
        List<Integer> mouseToRelease = new ArrayList<>();
        for (Map.Entry<Integer, Set<String>> entry : mouseButtonSources.entrySet()) {
            if (entry.getValue().contains(sourceId)) {
                mouseToRelease.add(entry.getKey());
            }
        }
        for (int btn : mouseToRelease) {
            pressMouseButton(sourceId, btn, false);
        }
    }

    public void releaseAll() {
        List<Integer> keysCopy = new ArrayList<>(keySources.keySet());
        keySources.clear();
        if (sink != null) {
            for (int k : keysCopy) {
                sink.onKeyEvent(k, false);
            }
        }
        List<Integer> mouseCopy = new ArrayList<>(mouseButtonSources.keySet());
        mouseButtonSources.clear();
        if (sink != null) {
            for (int b : mouseCopy) {
                sink.onMouseButton(b, false);
            }
        }
        toggleStates.clear();
    }

    public boolean isMouseCaptured() {
        return mouseCaptured;
    }

    public void setMouseCaptured(boolean captured) {
        this.mouseCaptured = captured;
        this.virtualMouseVisible = !captured;
        if (captureListener != null) {
            captureListener.onMouseCaptureChanged(mouseCaptured, virtualMouseVisible);
        }
    }

    public void toggleMouseCapture() {
        setMouseCaptured(!mouseCaptured);
    }

    public boolean isVirtualMouseVisible() {
        return virtualMouseVisible;
    }

    public void toggleVirtualMouse() {
        setMouseCaptured(virtualMouseVisible);
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
