package com.nexora.launcher.controls;

import android.view.KeyEvent;

/**
 * Standard GLFW 3 key and mouse button codes used by Minecraft: Java Edition (LWJGL 3).
 * Maps PojavLauncher-style virtual PC keyboard keys, mouse buttons, scroll actions,
 * and physical Android hardware keyboard events directly to GLFW constants.
 */
public final class GlfwKeyCodes {

    public static final int KEY_UNKNOWN = -1;
    public static final int KEY_SPACE = 32;
    public static final int KEY_COMMA = 44;
    public static final int KEY_MINUS = 45;
    public static final int KEY_PERIOD = 46;
    public static final int KEY_SLASH = 47;
    public static final int KEY_0 = 48;
    public static final int KEY_1 = 49;
    public static final int KEY_2 = 50;
    public static final int KEY_3 = 51;
    public static final int KEY_4 = 52;
    public static final int KEY_5 = 53;
    public static final int KEY_6 = 54;
    public static final int KEY_7 = 55;
    public static final int KEY_8 = 56;
    public static final int KEY_9 = 57;
    public static final int KEY_EQUAL = 61;
    public static final int KEY_A = 65;
    public static final int KEY_B = 66;
    public static final int KEY_C = 67;
    public static final int KEY_D = 68;
    public static final int KEY_E = 69;
    public static final int KEY_F = 70;
    public static final int KEY_G = 71;
    public static final int KEY_H = 72;
    public static final int KEY_I = 73;
    public static final int KEY_J = 74;
    public static final int KEY_K = 75;
    public static final int KEY_L = 76;
    public static final int KEY_M = 77;
    public static final int KEY_N = 78;
    public static final int KEY_O = 79;
    public static final int KEY_P = 80;
    public static final int KEY_Q = 81;
    public static final int KEY_R = 82;
    public static final int KEY_S = 83;
    public static final int KEY_T = 84;
    public static final int KEY_U = 85;
    public static final int KEY_V = 86;
    public static final int KEY_W = 87;
    public static final int KEY_X = 88;
    public static final int KEY_Y = 89;
    public static final int KEY_Z = 90;
    public static final int KEY_GRAVE_ACCENT = 96;
    public static final int KEY_ESCAPE = 256;
    public static final int KEY_ENTER = 257;
    public static final int KEY_TAB = 258;
    public static final int KEY_BACKSPACE = 259;
    public static final int KEY_RIGHT = 262;
    public static final int KEY_LEFT = 263;
    public static final int KEY_DOWN = 264;
    public static final int KEY_UP = 265;
    public static final int KEY_F1 = 290;
    public static final int KEY_F2 = 291;
    public static final int KEY_F3 = 292;
    public static final int KEY_F4 = 293;
    public static final int KEY_F5 = 294;
    public static final int KEY_F6 = 295;
    public static final int KEY_F7 = 296;
    public static final int KEY_F8 = 297;
    public static final int KEY_F9 = 298;
    public static final int KEY_F10 = 299;
    public static final int KEY_F11 = 300;
    public static final int KEY_F12 = 301;
    public static final int KEY_LEFT_SHIFT = 340;
    public static final int KEY_LEFT_CONTROL = 341;
    public static final int KEY_LEFT_ALT = 342;
    public static final int KEY_RIGHT_SHIFT = 344;
    public static final int KEY_RIGHT_CONTROL = 345;
    public static final int KEY_RIGHT_ALT = 346;

    public static final int MOUSE_BUTTON_LEFT = 0;
    public static final int MOUSE_BUTTON_RIGHT = 1;
    public static final int MOUSE_BUTTON_MIDDLE = 2;

    public static final String[] PC_KEY_ONLY_OPTIONS = new String[]{
            "KEY_W", "KEY_A", "KEY_S", "KEY_D",
            "KEY_SPACE", "KEY_LEFT_SHIFT", "KEY_LEFT_CONTROL", "KEY_LEFT_ALT",
            "KEY_E", "KEY_Q", "KEY_F", "KEY_R", "KEY_T", "KEY_SLASH",
            "KEY_ESCAPE", "KEY_TAB", "KEY_ENTER", "KEY_BACKSPACE",
            "KEY_F1", "KEY_F2", "KEY_F3", "KEY_F4", "KEY_F5",
            "KEY_F6", "KEY_F7", "KEY_F8", "KEY_F9", "KEY_F10", "KEY_F11", "KEY_F12",
            "KEY_1", "KEY_2", "KEY_3", "KEY_4", "KEY_5", "KEY_6", "KEY_7", "KEY_8", "KEY_9", "KEY_0",
            "KEY_C", "KEY_V", "KEY_X", "KEY_Z", "KEY_G", "KEY_B",
            "KEY_UP", "KEY_DOWN", "KEY_LEFT", "KEY_RIGHT"
    };

    public static final String[] MOUSE_BINDING_OPTIONS = new String[]{
            "MOUSE_LEFT", "MOUSE_RIGHT", "MOUSE_MIDDLE",
            "MOUSE_SCROLL_UP", "MOUSE_SCROLL_DOWN",
            "MOUSE_MOVE"
    };

    public static final String[] KEY_BINDING_OPTIONS = new String[]{
            "KEY_W", "KEY_A", "KEY_S", "KEY_D",
            "KEY_SPACE", "KEY_LEFT_SHIFT", "KEY_LEFT_CONTROL", "KEY_LEFT_ALT",
            "KEY_E", "KEY_Q", "KEY_F", "KEY_R", "KEY_T", "KEY_SLASH",
            "KEY_C", "KEY_V", "KEY_X", "KEY_Z", "KEY_G", "KEY_B",
            "KEY_1", "KEY_2", "KEY_3", "KEY_4", "KEY_5", "KEY_6", "KEY_7", "KEY_8", "KEY_9", "KEY_0",
            "KEY_ESCAPE", "KEY_ENTER", "KEY_TAB", "KEY_BACKSPACE",
            "KEY_UP", "KEY_DOWN", "KEY_LEFT", "KEY_RIGHT",
            "KEY_F1", "KEY_F2", "KEY_F3", "KEY_F4", "KEY_F5", "KEY_F6",
            "KEY_F7", "KEY_F8", "KEY_F9", "KEY_F10", "KEY_F11", "KEY_F12",
            "MOUSE_LEFT", "MOUSE_RIGHT", "MOUSE_MIDDLE",
            "MOUSE_SCROLL_UP", "MOUSE_SCROLL_DOWN", "MOUSE_MOVE"
    };

    public static final String[] CONTROLLER_BINDING_OPTIONS = new String[]{
            "", "BUTTON_A", "BUTTON_B", "BUTTON_X", "BUTTON_Y",
            "BUTTON_L1", "BUTTON_R1", "BUTTON_L2", "BUTTON_R2",
            "BUTTON_THUMBL", "BUTTON_THUMBR",
            "DPAD_UP", "DPAD_DOWN", "DPAD_LEFT", "DPAD_RIGHT",
            "BUTTON_START", "BUTTON_SELECT",
            "LEFT_STICK", "RIGHT_STICK"
    };

    private GlfwKeyCodes() {}

    public static boolean isMouseBinding(String binding) {
        return "MOUSE_LEFT".equals(binding)
                || "MOUSE_RIGHT".equals(binding)
                || "MOUSE_MIDDLE".equals(binding);
    }

    public static boolean isScrollBinding(String binding) {
        return "MOUSE_SCROLL_UP".equals(binding)
                || "MOUSE_SCROLL_DOWN".equals(binding);
    }

    public static int resolveMouseButton(String binding) {
        if ("MOUSE_LEFT".equals(binding)) return MOUSE_BUTTON_LEFT;
        if ("MOUSE_RIGHT".equals(binding)) return MOUSE_BUTTON_RIGHT;
        if ("MOUSE_MIDDLE".equals(binding)) return MOUSE_BUTTON_MIDDLE;
        return -1;
    }

    public static int resolveKeyBinding(String binding) {
        if (binding == null) return KEY_UNKNOWN;
        switch (binding) {
            case "KEY_W": return KEY_W;
            case "KEY_A": return KEY_A;
            case "KEY_S": return KEY_S;
            case "KEY_D": return KEY_D;
            case "KEY_B": return KEY_B;
            case "KEY_C": return KEY_C;
            case "KEY_E": return KEY_E;
            case "KEY_F": return KEY_F;
            case "KEY_G": return KEY_G;
            case "KEY_H": return KEY_H;
            case "KEY_I": return KEY_I;
            case "KEY_J": return KEY_J;
            case "KEY_K": return KEY_K;
            case "KEY_L": return KEY_L;
            case "KEY_M": return KEY_M;
            case "KEY_N": return KEY_N;
            case "KEY_O": return KEY_O;
            case "KEY_P": return KEY_P;
            case "KEY_Q": return KEY_Q;
            case "KEY_R": return KEY_R;
            case "KEY_T": return KEY_T;
            case "KEY_U": return KEY_U;
            case "KEY_V": return KEY_V;
            case "KEY_X": return KEY_X;
            case "KEY_Y": return KEY_Y;
            case "KEY_Z": return KEY_Z;
            case "KEY_0": return KEY_0;
            case "KEY_1": return KEY_1;
            case "KEY_2": return KEY_2;
            case "KEY_3": return KEY_3;
            case "KEY_4": return KEY_4;
            case "KEY_5": return KEY_5;
            case "KEY_6": return KEY_6;
            case "KEY_7": return KEY_7;
            case "KEY_8": return KEY_8;
            case "KEY_9": return KEY_9;
            case "KEY_COMMA": return KEY_COMMA;
            case "KEY_MINUS": return KEY_MINUS;
            case "KEY_PERIOD": return KEY_PERIOD;
            case "KEY_SLASH": return KEY_SLASH;
            case "KEY_EQUAL": return KEY_EQUAL;
            case "KEY_GRAVE_ACCENT": return KEY_GRAVE_ACCENT;
            case "KEY_SPACE": return KEY_SPACE;
            case "KEY_LEFT_SHIFT": return KEY_LEFT_SHIFT;
            case "KEY_RIGHT_SHIFT": return KEY_RIGHT_SHIFT;
            case "KEY_LEFT_CONTROL": return KEY_LEFT_CONTROL;
            case "KEY_RIGHT_CONTROL": return KEY_RIGHT_CONTROL;
            case "KEY_LEFT_ALT": return KEY_LEFT_ALT;
            case "KEY_RIGHT_ALT": return KEY_RIGHT_ALT;
            case "KEY_ESCAPE": return KEY_ESCAPE;
            case "KEY_ENTER": return KEY_ENTER;
            case "KEY_TAB": return KEY_TAB;
            case "KEY_BACKSPACE": return KEY_BACKSPACE;
            case "KEY_UP": return KEY_UP;
            case "KEY_DOWN": return KEY_DOWN;
            case "KEY_LEFT": return KEY_LEFT;
            case "KEY_RIGHT": return KEY_RIGHT;
            case "KEY_F1": return KEY_F1;
            case "KEY_F2": return KEY_F2;
            case "KEY_F3": return KEY_F3;
            case "KEY_F4": return KEY_F4;
            case "KEY_F5": return KEY_F5;
            case "KEY_F6": return KEY_F6;
            case "KEY_F7": return KEY_F7;
            case "KEY_F8": return KEY_F8;
            case "KEY_F9": return KEY_F9;
            case "KEY_F10": return KEY_F10;
            case "KEY_F11": return KEY_F11;
            case "KEY_F12": return KEY_F12;
            default: return KEY_UNKNOWN;
        }
    }

    /**
     * Converts a physical Android KeyEvent code (USB/Bluetooth keyboard) into a GLFW key code.
     */
    public static int fromAndroidKeyCode(int androidKeyCode) {
        switch (androidKeyCode) {
            case KeyEvent.KEYCODE_W: return KEY_W;
            case KeyEvent.KEYCODE_A: return KEY_A;
            case KeyEvent.KEYCODE_S: return KEY_S;
            case KeyEvent.KEYCODE_D: return KEY_D;
            case KeyEvent.KEYCODE_B: return KEY_B;
            case KeyEvent.KEYCODE_C: return KEY_C;
            case KeyEvent.KEYCODE_E: return KEY_E;
            case KeyEvent.KEYCODE_F: return KEY_F;
            case KeyEvent.KEYCODE_G: return KEY_G;
            case KeyEvent.KEYCODE_H: return KEY_H;
            case KeyEvent.KEYCODE_I: return KEY_I;
            case KeyEvent.KEYCODE_J: return KEY_J;
            case KeyEvent.KEYCODE_K: return KEY_K;
            case KeyEvent.KEYCODE_L: return KEY_L;
            case KeyEvent.KEYCODE_M: return KEY_M;
            case KeyEvent.KEYCODE_N: return KEY_N;
            case KeyEvent.KEYCODE_O: return KEY_O;
            case KeyEvent.KEYCODE_P: return KEY_P;
            case KeyEvent.KEYCODE_Q: return KEY_Q;
            case KeyEvent.KEYCODE_R: return KEY_R;
            case KeyEvent.KEYCODE_T: return KEY_T;
            case KeyEvent.KEYCODE_U: return KEY_U;
            case KeyEvent.KEYCODE_V: return KEY_V;
            case KeyEvent.KEYCODE_X: return KEY_X;
            case KeyEvent.KEYCODE_Y: return KEY_Y;
            case KeyEvent.KEYCODE_Z: return KEY_Z;
            case KeyEvent.KEYCODE_0: return KEY_0;
            case KeyEvent.KEYCODE_1: return KEY_1;
            case KeyEvent.KEYCODE_2: return KEY_2;
            case KeyEvent.KEYCODE_3: return KEY_3;
            case KeyEvent.KEYCODE_4: return KEY_4;
            case KeyEvent.KEYCODE_5: return KEY_5;
            case KeyEvent.KEYCODE_6: return KEY_6;
            case KeyEvent.KEYCODE_7: return KEY_7;
            case KeyEvent.KEYCODE_8: return KEY_8;
            case KeyEvent.KEYCODE_9: return KEY_9;
            case KeyEvent.KEYCODE_SPACE: return KEY_SPACE;
            case KeyEvent.KEYCODE_SHIFT_LEFT: return KEY_LEFT_SHIFT;
            case KeyEvent.KEYCODE_SHIFT_RIGHT: return KEY_RIGHT_SHIFT;
            case KeyEvent.KEYCODE_CTRL_LEFT: return KEY_LEFT_CONTROL;
            case KeyEvent.KEYCODE_CTRL_RIGHT: return KEY_RIGHT_CONTROL;
            case KeyEvent.KEYCODE_ALT_LEFT: return KEY_LEFT_ALT;
            case KeyEvent.KEYCODE_ALT_RIGHT: return KEY_RIGHT_ALT;
            case KeyEvent.KEYCODE_ESCAPE: return KEY_ESCAPE;
            case KeyEvent.KEYCODE_ENTER: return KEY_ENTER;
            case KeyEvent.KEYCODE_TAB: return KEY_TAB;
            case KeyEvent.KEYCODE_DEL: return KEY_BACKSPACE;
            case KeyEvent.KEYCODE_SLASH: return KEY_SLASH;
            case KeyEvent.KEYCODE_COMMA: return KEY_COMMA;
            case KeyEvent.KEYCODE_PERIOD: return KEY_PERIOD;
            case KeyEvent.KEYCODE_MINUS: return KEY_MINUS;
            case KeyEvent.KEYCODE_EQUALS: return KEY_EQUAL;
            case KeyEvent.KEYCODE_GRAVE: return KEY_GRAVE_ACCENT;
            case KeyEvent.KEYCODE_DPAD_UP: return KEY_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return KEY_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return KEY_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return KEY_RIGHT;
            case KeyEvent.KEYCODE_F1: return KEY_F1;
            case KeyEvent.KEYCODE_F2: return KEY_F2;
            case KeyEvent.KEYCODE_F3: return KEY_F3;
            case KeyEvent.KEYCODE_F4: return KEY_F4;
            case KeyEvent.KEYCODE_F5: return KEY_F5;
            case KeyEvent.KEYCODE_F6: return KEY_F6;
            case KeyEvent.KEYCODE_F7: return KEY_F7;
            case KeyEvent.KEYCODE_F8: return KEY_F8;
            case KeyEvent.KEYCODE_F9: return KEY_F9;
            case KeyEvent.KEYCODE_F10: return KEY_F10;
            case KeyEvent.KEYCODE_F11: return KEY_F11;
            case KeyEvent.KEYCODE_F12: return KEY_F12;
            default: return KEY_UNKNOWN;
        }
    }

    public static String shortDisplayLabel(String binding) {
        if (binding == null || binding.isEmpty()) return "NONE";
        switch (binding) {
            case "KEY_LEFT_SHIFT": return "L-SHIFT";
            case "KEY_RIGHT_SHIFT": return "R-SHIFT";
            case "KEY_LEFT_CONTROL": return "L-CTRL";
            case "KEY_RIGHT_CONTROL": return "R-CTRL";
            case "KEY_LEFT_ALT": return "L-ALT";
            case "KEY_RIGHT_ALT": return "R-ALT";
            case "KEY_ESCAPE": return "ESC";
            case "KEY_BACKSPACE": return "BKSP";
            case "KEY_SLASH": return "/";
            case "KEY_GRAVE_ACCENT": return "`";
            case "MOUSE_LEFT": return "LMB";
            case "MOUSE_RIGHT": return "RMB";
            case "MOUSE_MIDDLE": return "MMB";
            case "MOUSE_SCROLL_UP": return "SCRL+";
            case "MOUSE_SCROLL_DOWN": return "SCRL-";
            case "MOUSE_MOVE": return "MOUSE PAD";
            default:
                return binding.startsWith("KEY_") ? binding.substring(4) : binding;
        }
    }
}
