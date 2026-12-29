package com.nexora.launcher.controls;

/**
 * Standard GLFW 3 key and mouse button codes used by Minecraft: Java Edition (LWJGL 3).
 */
public final class GlfwKeyCodes {

    public static final int KEY_UNKNOWN = -1;
    public static final int KEY_SPACE = 32;
    public static final int KEY_1 = 49;
    public static final int KEY_2 = 50;
    public static final int KEY_3 = 51;
    public static final int KEY_4 = 52;
    public static final int KEY_5 = 53;
    public static final int KEY_6 = 54;
    public static final int KEY_7 = 55;
    public static final int KEY_8 = 56;
    public static final int KEY_9 = 57;
    public static final int KEY_A = 65;
    public static final int KEY_B = 66;
    public static final int KEY_C = 67;
    public static final int KEY_D = 68;
    public static final int KEY_E = 69;
    public static final int KEY_F = 70;
    public static final int KEY_G = 71;
    public static final int KEY_Q = 81;
    public static final int KEY_R = 82;
    public static final int KEY_S = 83;
    public static final int KEY_T = 84;
    public static final int KEY_V = 86;
    public static final int KEY_W = 87;
    public static final int KEY_X = 88;
    public static final int KEY_Z = 90;
    public static final int KEY_ESCAPE = 256;
    public static final int KEY_ENTER = 257;
    public static final int KEY_TAB = 258;
    public static final int KEY_BACKSPACE = 259;
    public static final int KEY_RIGHT = 262;
    public static final int KEY_LEFT = 263;
    public static final int KEY_DOWN = 264;
    public static final int KEY_UP = 265;
    public static final int KEY_F3 = 292;
    public static final int KEY_F5 = 294;
    public static final int KEY_LEFT_SHIFT = 340;
    public static final int KEY_LEFT_CONTROL = 341;

    public static final int MOUSE_BUTTON_LEFT = 0;
    public static final int MOUSE_BUTTON_RIGHT = 1;
    public static final int MOUSE_BUTTON_MIDDLE = 2;

    public static final String[] KEY_BINDING_OPTIONS = new String[]{
            "KEY_SPACE", "KEY_LEFT_SHIFT", "KEY_LEFT_CONTROL",
            "KEY_W", "KEY_A", "KEY_S", "KEY_D",
            "KEY_E", "KEY_F", "KEY_Q", "KEY_R", "KEY_T",
            "KEY_C", "KEY_V", "KEY_X", "KEY_Z", "KEY_G", "KEY_B",
            "KEY_1", "KEY_2", "KEY_3", "KEY_4", "KEY_5", "KEY_6", "KEY_7", "KEY_8", "KEY_9",
            "KEY_ESCAPE", "KEY_ENTER", "KEY_TAB", "KEY_BACKSPACE",
            "KEY_UP", "KEY_DOWN", "KEY_LEFT", "KEY_RIGHT",
            "KEY_F3", "KEY_F5",
            "MOUSE_LEFT", "MOUSE_RIGHT", "MOUSE_MIDDLE",
            "MOUSE_SCROLL_UP", "MOUSE_SCROLL_DOWN"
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
            case "KEY_Q": return KEY_Q;
            case "KEY_R": return KEY_R;
            case "KEY_T": return KEY_T;
            case "KEY_V": return KEY_V;
            case "KEY_X": return KEY_X;
            case "KEY_Z": return KEY_Z;
            case "KEY_1": return KEY_1;
            case "KEY_2": return KEY_2;
            case "KEY_3": return KEY_3;
            case "KEY_4": return KEY_4;
            case "KEY_5": return KEY_5;
            case "KEY_6": return KEY_6;
            case "KEY_7": return KEY_7;
            case "KEY_8": return KEY_8;
            case "KEY_9": return KEY_9;
            case "KEY_SPACE": return KEY_SPACE;
            case "KEY_LEFT_SHIFT": return KEY_LEFT_SHIFT;
            case "KEY_LEFT_CONTROL": return KEY_LEFT_CONTROL;
            case "KEY_ESCAPE": return KEY_ESCAPE;
            case "KEY_ENTER": return KEY_ENTER;
            case "KEY_TAB": return KEY_TAB;
            case "KEY_BACKSPACE": return KEY_BACKSPACE;
            case "KEY_UP": return KEY_UP;
            case "KEY_DOWN": return KEY_DOWN;
            case "KEY_LEFT": return KEY_LEFT;
            case "KEY_RIGHT": return KEY_RIGHT;
            case "KEY_F3": return KEY_F3;
            case "KEY_F5": return KEY_F5;
            default: return KEY_UNKNOWN;
        }
    }

    public static String shortDisplayLabel(String binding) {
        if (binding == null || binding.isEmpty()) return "NONE";
        switch (binding) {
            case "KEY_LEFT_SHIFT": return "L-SHIFT";
            case "KEY_LEFT_CONTROL": return "L-CTRL";
            case "KEY_ESCAPE": return "ESC";
            case "KEY_BACKSPACE": return "BKSP";
            case "MOUSE_LEFT": return "LMB";
            case "MOUSE_RIGHT": return "RMB";
            case "MOUSE_MIDDLE": return "MMB";
            case "MOUSE_SCROLL_UP": return "SCRL+";
            case "MOUSE_SCROLL_DOWN": return "SCRL-";
            default:
                return binding.startsWith("KEY_") ? binding.substring(4) : binding;
        }
    }
}
