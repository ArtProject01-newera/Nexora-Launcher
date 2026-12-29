package com.nexora.launcher.launch;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent launch configuration matching the web Launch Configurator schema.
 */
public class LaunchConfig {

    public enum Renderer {
        GL4ES("GL4ES (OpenGL ES 2.0/3.0)"),
        ANGLE("ANGLE (Vulkan/GLES)"),
        ZINK("Zink (Mesa Vulkan — ARM64 only)"),
        VIRGL("VirGL (Experimental)");

        public final String displayName;

        Renderer(String displayName) {
            this.displayName = displayName;
        }
    }

    private static final String PREFS = "nexora_launch_config";

    public String versionId;
    public int allocatedRamMb = 2048;
    public float resolutionScale = 0.85f;
    public Renderer renderer = Renderer.GL4ES;
    public int javaMajor = 21;
    public String customJvmArgs = "-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions";
    public boolean audioEnabled = true;

    public static LaunchConfig loadOrDefault(Context context, String versionId) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        LaunchConfig cfg = new LaunchConfig();
        cfg.versionId = versionId;
        cfg.allocatedRamMb = prefs.getInt("ram_mb", 2048);
        cfg.resolutionScale = prefs.getFloat("res_scale", 0.85f);
        cfg.javaMajor = prefs.getInt("java_major", 21);
        cfg.customJvmArgs = prefs.getString("jvm_args", cfg.customJvmArgs);
        cfg.audioEnabled = prefs.getBoolean("audio_enabled", true);
        String rName = prefs.getString("renderer", Renderer.GL4ES.name());
        try {
            cfg.renderer = Renderer.valueOf(rName);
        } catch (IllegalArgumentException ignored) {
            cfg.renderer = Renderer.GL4ES;
        }
        return cfg;
    }

    public void save(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("ram_mb", allocatedRamMb)
                .putFloat("res_scale", resolutionScale)
                .putInt("java_major", javaMajor)
                .putString("jvm_args", customJvmArgs)
                .putBoolean("audio_enabled", audioEnabled)
                .putString("renderer", renderer.name())
                .apply();
    }
}
