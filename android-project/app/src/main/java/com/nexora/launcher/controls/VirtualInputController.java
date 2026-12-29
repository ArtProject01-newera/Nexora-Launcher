package com.nexora.launcher.controls;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Dispatches real virtual joystick, keyboard, mouse move/click, scroll wheel, and text
 * input events into the LWJGL3/GLFW NativeInputSink.
 *
 * Guarantees:
 * - State-diffed joystick WASD dispatch (no repeated spam or stuck movement keys).
 * - Toggle state support for Sneak and Sprint.
 * - Sensitivity & invert-Y scaling for look/cursor deltas.
 * - releaseAll() clears every held key/mouse button on pause/focus loss.
 */
public class VirtualInputController {

    public interface NativeInputSink {
        void onKeyEvent(int glfwKeyCode, boolean pressed);
        void onCharEvent(int codepoint);
        void onMouseButton(int button, boolean pressed);
        void onMouseDelta(float dx, float dy);
        void onMouseScroll(float xOffset, float yOffset);
    }

    private static final float JOYSTICK_DEADZONE = 0.25f;

    private NativeInputSink sink;
    private float mouseSensitivity = 1.0f;
    private float scrollSensitivity = 1.0f;
    private boolean invertY = false;
    private boolean virtualMouseVisible = false;

    private final Set<Integer> activeKeys = new HashSet<>();
    private final Set<Integer> activeMouseButtons = new HashSet<>();
    private final Map<String, Boolean> toggleStates = new HashMap<>();

    public void attachSink(NativeInputSink sink) {
        this.sink = sink;
    }

    public void applySensitivity(float mouseSensitivity, float scrollSensitivity, boolean invertY) {
        this.mouseSensitivity = Math.max(0.2f, Math.min(3.0f, mouseSensitivity));
        this.scrollSensitivity = Math.max(0.2f, Math.min(3.0f, scrollSensitivity));
        this.invertY = invertY;
    }

    public boolean isToggleActive(String id) {
        return Boolean.TRUE.equals(toggleStates.get(id));
    }

    public void dispatchButtonTouch(ControlLayoutManager.ControlButton button, boolean down) {
        if (button == null || button.binding == null) return;
        if (button.toggleable) {
            if (!down) return;
            boolean next = !isToggleActive(button.id);
            toggleStates.put(button.id, next);
            dispatchBinding(button.binding, next);
        } else {
            dispatchBinding(button.binding, down);
        }
    }

    public void dispatchBinding(String binding, boolean pressed) {
        if (binding == null) return;
        switch (binding) {
            case "MOUSE_LEFT":
                sendMouseButton(GlfwKeyCodes.MOUSE_BUTTON_LEFT, pressed);
                break;
            case "MOUSE_RIGHT":
                sendMouseButton(GlfwKeyCodes.MOUSE_BUTTON_RIGHT, pressed);
                break;
            case "MOUSE_MIDDLE":
                sendMouseButton(GlfwKeyCodes.MOUSE_BUTTON_MIDDLE, pressed);
                break;
            case "MOUSE_SCROLL_UP":
                if (pressed) scrollWheel(0f, 1.0f);
                break;
            case "MOUSE_SCROLL_DOWN":
                if (pressed) scrollWheel(0f, -1.0f);
                break;
            default:
                int key = GlfwKeyCodes.resolveKeyBinding(binding);
                if (key != GlfwKeyCodes.KEY_UNKNOWN) {
                    sendKey(key, pressed);
                }
                break;
        }
    }

    public void setJoystickVector(float nx, float ny) {
        boolean forward = ny < -JOYSTICK_DEADZONE;
        boolean backward = ny > JOYSTICK_DEADZONE;
        boolean left = nx < -JOYSTICK_DEADZONE;
        boolean right = nx > JOYSTICK_DEADZONE;

        sendKey(GlfwKeyCodes.KEY_W, forward);
        sendKey(GlfwKeyCodes.KEY_S, backward);
        sendKey(GlfwKeyCodes.KEY_A, left);
        sendKey(GlfwKeyCodes.KEY_D, right);
    }

    public void sendRawKey(int glfwKeyCode, boolean pressed) {
        sendKey(glfwKeyCode, pressed);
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
        if (sink == null) return;
        float scaledDx = dx * mouseSensitivity;
        float scaledDy = dy * mouseSensitivity * (invertY ? -1.0f : 1.0f);
        sink.onMouseDelta(scaledDx, scaledDy);
    }

    public void scrollWheel(float xOffset, float yOffset) {
        if (sink == null) return;
        sink.onMouseScroll(xOffset * scrollSensitivity, yOffset * scrollSensitivity);
    }

    public void sendKey(int glfwKeyCode, boolean pressed) {
        if (pressed) {
            if (!activeKeys.add(glfwKeyCode)) return;
        } else {
            if (!activeKeys.remove(glfwKeyCode)) return;
        }
        if (sink != null) {
            sink.onKeyEvent(glfwKeyCode, pressed);
        }
    }

    public void sendMouseButton(int button, boolean pressed) {
        if (pressed) {
            if (!activeMouseButtons.add(button)) return;
        } else {
            if (!activeMouseButtons.remove(button)) return;
        }
        if (sink != null) {
            sink.onMouseButton(button, pressed);
        }
    }

    public void releaseAll() {
        Set<Integer> keysCopy = new HashSet<>(activeKeys);
        for (int k : keysCopy) {
            sendKey(k, false);
        }
        Set<Integer> mouseCopy = new HashSet<>(activeMouseButtons);
        for (int b : mouseCopy) {
            sendMouseButton(b, false);
        }
        toggleStates.clear();
    }

    public boolean isVirtualMouseVisible() {
        return virtualMouseVisible;
    }

    public void toggleVirtualMouse() {
        virtualMouseVisible = !virtualMouseVisible;
    }
}
