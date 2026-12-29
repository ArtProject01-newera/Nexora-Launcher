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
    public static final int KEY_D = 68;
    public static final int KEY_E = 69;
    public static final int KEY_F = 70;
    public static final int KEY_Q = 81;
    public static final int KEY_S = 83;
    public static final int KEY_T = 84;
    public static final int KEY_W = 87;
    public static final int KEY_ESCAPE = 256;
    public static final int KEY_ENTER = 257;
    public static final int KEY_TAB = 258;
    public static final int KEY_BACKSPACE = 259;
    public static final int KEY_F3 = 292;
    public static final int KEY_F5 = 294;
    public static final int KEY_LEFT_SHIFT = 340;
    public static final int KEY_LEFT_CONTROL = 341;

    public static final int MOUSE_BUTTON_LEFT = 0;
    public static final int MOUSE_BUTTON_RIGHT = 1;
    public static final int MOUSE_BUTTON_MIDDLE = 2;

    private GlfwKeyCodes() {}

    public static int resolveKeyBinding(String binding) {
        if (binding == null) return KEY_UNKNOWN;
        switch (binding) {
            case "KEY_W": return KEY_W;
            case "KEY_A": return KEY_A;
            case "KEY_S": return KEY_S;
            case "KEY_D": return KEY_D;
            case "KEY_SPACE": return KEY_SPACE;
            case "KEY_LEFT_SHIFT": return KEY_LEFT_SHIFT;
            case "KEY_LEFT_CONTROL": return KEY_LEFT_CONTROL;
            case "KEY_E": return KEY_E;
            case "KEY_F": return KEY_F;
            case "KEY_Q": return KEY_Q;
            case "KEY_T": return KEY_T;
            case "KEY_ESCAPE": return KEY_ESCAPE;
            case "KEY_ENTER": return KEY_ENTER;
            case "KEY_TAB": return KEY_TAB;
            case "KEY_BACKSPACE": return KEY_BACKSPACE;
            case "KEY_F3": return KEY_F3;
            case "KEY_F5": return KEY_F5;
            default: return KEY_UNKNOWN;
        }
    }
}
