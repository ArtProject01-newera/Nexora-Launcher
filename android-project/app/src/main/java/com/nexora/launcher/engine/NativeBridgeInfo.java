package com.nexora.launcher.engine;

/**
 * Optional JNI wrapper for libnexora_bridge.so when built with -Pnexora.enableNdk=true.
 * Falls back cleanly when NDK bridge library is not packaged.
 */
public class NativeBridgeInfo {

    private static final boolean LOADED;

    static {
        boolean ok = false;
        try {
            System.loadLibrary("nexora_bridge");
            ok = true;
        } catch (UnsatisfiedLinkError ignored) {
            ok = false;
        }
        LOADED = ok;
    }

    private NativeBridgeInfo() {}

    public static boolean isBridgeLoaded() {
        return LOADED;
    }

    public static native String nativeDetectedArch();

    public static native int nativeSetEnv(String key, String value);
}
