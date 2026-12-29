package com.nexora.launcher.launch;

import android.content.Context;
import android.content.SharedPreferences;

import com.nexora.launcher.runtime.AbiDetector;
import com.nexora.launcher.runtime.JavaRuntimeManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Persistent unified launch & launcher configuration store backed by SharedPreferences.
 * Preserves full backward compatibility with legacy keys in "nexora_launch_config"
 * while powering all 12 Settings categories, backup/restore JSON, and 3 GB RAM tuning.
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

    public static final int SETTINGS_SCHEMA_VERSION = 3;
    public static final String PREFS_NAME = "nexora_launch_config";

    public static final int MIN_HEAP_FLOOR_MB = 256;
    public static final int ARM64_MAX_HEAP_MB = 8192;
    public static final int ARMV7_MAX_HEAP_MB = 2048;
    public static final int LOW_RAM_DEVICE_THRESHOLD_MB = 3584; // ~3.5 GB covers nominal 3 GB devices

    private static final Pattern ENV_KEY_PATTERN = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
    private static final Set<String> PROTECTED_ENV_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "PATH",
            "LD_LIBRARY_PATH",
            "LD_PRELOAD",
            "HOME",
            "JAVA_HOME",
            "TMPDIR",
            "NEXORA_AUTH_MODE",
            "NEXORA_PLAYER_UUID",
            "NEXORA_PLAYER_NAME"
    )));

    public static class RamRecommendation {
        public final int minMb;
        public final int maxMb;
        public final int deviceCeilingMb;
        public final boolean isLowRamProfile;

        public RamRecommendation(int minMb, int maxMb, int deviceCeilingMb, boolean isLowRamProfile) {
            this.minMb = minMb;
            this.maxMb = maxMb;
            this.deviceCeilingMb = deviceCeilingMb;
            this.isLowRamProfile = isLowRamProfile;
        }
    }

    // Legacy core fields (preserved verbatim for full compatibility)
    public String versionId;
    public int allocatedRamMb = 2048;
    public float resolutionScale = 0.85f;
    public Renderer renderer = Renderer.GL4ES;
    public int javaMajor = 21;
    public String customJvmArgs = "-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions";
    public boolean audioEnabled = true;

    // 1. General Settings
    public String language = "system"; // "system", "id", "en"
    public boolean autoCheckUpdates = true;
    public boolean keepLauncherOpen = false;
    public boolean confirmBeforeLaunch = false;
    public boolean lowRamMode = false;

    // 2. Java & Runtime
    public boolean autoSelectJava = true;
    public boolean enforceJavaCompatCheck = true;
    public boolean verifyRuntimeOnLaunch = true;
    public String selectedRuntimeId = ""; // "" = managed runtime matching javaMajor
    public String preferredRuntimeAbi = "auto"; // "auto", "armeabi-v7a", "arm64-v8a", "x86", "x86_64"

    // 3. Memory Settings
    public int minRamMb = 512;
    public boolean autoRamRecommendation = true;
    public boolean useRecommendedGcFlags = true;
    public String gcPreset = "balanced"; // "balanced", "low_ram", "minimal_serial"
    public boolean autoTrimCacheLowRam = true;

    // 4. Video & Graphics
    public int fpsLimit = 60; // 0 = Unlimited
    public boolean vsyncEnabled = true;
    public int guiScale = 0; // 0 = Auto, 1..4
    public int renderDistance = 8; // chunks (2..32)
    public int simulationDistance = 6; // chunks (5..32)
    public boolean fullscreenEnabled = true;
    public String graphicsPreset = "fancy"; // "fast", "fancy", "fabulous"
    public int mipmapLevels = 2; // 0..4
    public int entityDistancePercent = 100; // 50..200

    // 5. Renderer Settings
    public boolean disableIncompatibleRenderers = true;
    public boolean gl4esNoError = true;
    public boolean zinkLazyDescriptors = true;

    // 6. Controls Settings (touch layout stored in ControlLayoutManager / nexora_controls.json)
    public boolean touchControlsEnabled = true;
    public boolean physicalKeyboardEnabled = true;
    public boolean physicalMouseEnabled = true;
    public boolean hapticFeedbackEnabled = true;

    // 7. Gamepad Settings
    public boolean gamepadEnabled = true;
    public String gamepadButtonPreset = "standard"; // "standard", "xbox", "playstation", "nintendo"
    public float gamepadDeadzone = 0.15f; // 0.05..0.40
    public float gamepadSensitivity = 1.0f; // 0.2..3.0
    public boolean gamepadInvertY = false;
    public boolean gamepadVibration = true;

    // 8. Audio Settings
    public String audioBackend = "auto"; // "auto", "opensl", "oboe", "null"
    public int audioBufferSize = 1024; // 512, 1024, 2048
    public int masterVolumePercent = 100; // 0..100

    // 9. Storage & Content Settings
    public boolean useExternalScopedStorage = true;
    public int maxCacheMb = 512;
    public boolean autoVerifyModHash = true;
    public boolean preferReleaseMods = true;

    // 10. Advanced Settings
    public String customEnvVars = "";
    public boolean skipLibraryHashVerify = false;
    public boolean debugLoggingEnabled = false;
    public boolean showPerformanceOverlay = false;
    public boolean captureCrashReports = true;

    // 11. Appearance Settings
    public String uiThemeMode = "dark_navy"; // "dark_navy", "midnight_amoled"
    public String uiAccentStyle = "purple_neon"; // "purple_neon", "violet_soft", "cyan_pulse"
    public boolean uiCompactMode = false;
    public boolean uiAnimationsEnabled = true;
    public float uiFontScale = 1.0f; // 0.90..1.15

    public static LaunchConfig loadOrDefault(Context context, String versionId) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        LaunchConfig cfg = new LaunchConfig();
        cfg.versionId = versionId;
        cfg.allocatedRamMb = prefs.getInt("ram_mb", 2048);
        cfg.resolutionScale = clampFloat(prefs.getFloat("res_scale", 0.85f), 0.5f, 1.0f);
        cfg.javaMajor = prefs.getInt("java_major", 21);
        cfg.customJvmArgs = prefs.getString("jvm_args", cfg.customJvmArgs);
        cfg.audioEnabled = prefs.getBoolean("audio_enabled", true);
        String rName = prefs.getString("renderer", Renderer.GL4ES.name());
        try {
            cfg.renderer = Renderer.valueOf(rName);
        } catch (IllegalArgumentException ignored) {
            cfg.renderer = Renderer.GL4ES;
        }

        // General
        cfg.language = sanitizeChoice(prefs.getString("language", "system"), "system", "id", "en");
        cfg.autoCheckUpdates = prefs.getBoolean("auto_check_updates", true);
        cfg.keepLauncherOpen = prefs.getBoolean("keep_launcher_open", false);
        cfg.confirmBeforeLaunch = prefs.getBoolean("confirm_before_launch", false);
        cfg.lowRamMode = prefs.getBoolean("low_ram_mode", false);

        // Java & Runtime
        cfg.autoSelectJava = prefs.getBoolean("auto_select_java", true);
        cfg.enforceJavaCompatCheck = prefs.getBoolean("enforce_java_compat", true);
        cfg.verifyRuntimeOnLaunch = prefs.getBoolean("verify_runtime_on_launch", true);
        cfg.selectedRuntimeId = prefs.getString("selected_runtime_id", "");
        cfg.preferredRuntimeAbi = sanitizeChoice(prefs.getString("preferred_runtime_abi", "auto"),
                "auto", "armeabi-v7a", "arm64-v8a", "x86", "x86_64");

        // Memory
        cfg.minRamMb = prefs.getInt("min_ram_mb", Math.min(512, cfg.allocatedRamMb));
        cfg.autoRamRecommendation = prefs.getBoolean("auto_ram_rec", true);
        cfg.useRecommendedGcFlags = prefs.getBoolean("use_recommended_gc", true);
        cfg.gcPreset = sanitizeChoice(prefs.getString("gc_preset", "balanced"), "balanced", "low_ram", "minimal_serial");
        cfg.autoTrimCacheLowRam = prefs.getBoolean("auto_trim_cache_low_ram", true);

        // Video & Graphics
        cfg.fpsLimit = clampInt(prefs.getInt("fps_limit", 60), 0, 240);
        cfg.vsyncEnabled = prefs.getBoolean("vsync_enabled", true);
        cfg.guiScale = clampInt(prefs.getInt("gui_scale", 0), 0, 4);
        cfg.renderDistance = clampInt(prefs.getInt("render_distance", 8), 2, 32);
        cfg.simulationDistance = clampInt(prefs.getInt("simulation_distance", 6), 5, 32);
        cfg.fullscreenEnabled = prefs.getBoolean("fullscreen_enabled", true);
        cfg.graphicsPreset = sanitizeChoice(prefs.getString("graphics_preset", "fancy"), "fast", "fancy", "fabulous");
        cfg.mipmapLevels = clampInt(prefs.getInt("mipmap_levels", 2), 0, 4);
        cfg.entityDistancePercent = clampInt(prefs.getInt("entity_distance_pct", 100), 50, 200);

        // Renderer
        cfg.disableIncompatibleRenderers = prefs.getBoolean("disable_incompat_renderers", true);
        cfg.gl4esNoError = prefs.getBoolean("gl4es_no_error", true);
        cfg.zinkLazyDescriptors = prefs.getBoolean("zink_lazy_descriptors", true);

        // Controls
        cfg.touchControlsEnabled = prefs.getBoolean("touch_controls_enabled", true);
        cfg.physicalKeyboardEnabled = prefs.getBoolean("physical_keyboard_enabled", true);
        cfg.physicalMouseEnabled = prefs.getBoolean("physical_mouse_enabled", true);
        cfg.hapticFeedbackEnabled = prefs.getBoolean("haptic_feedback_enabled", true);

        // Gamepad
        cfg.gamepadEnabled = prefs.getBoolean("gamepad_enabled", true);
        cfg.gamepadButtonPreset = sanitizeChoice(prefs.getString("gamepad_button_preset", "standard"), "standard", "xbox", "playstation", "nintendo");
        cfg.gamepadDeadzone = clampFloat(prefs.getFloat("gamepad_deadzone", 0.15f), 0.05f, 0.40f);
        cfg.gamepadSensitivity = clampFloat(prefs.getFloat("gamepad_sensitivity", 1.0f), 0.2f, 3.0f);
        cfg.gamepadInvertY = prefs.getBoolean("gamepad_invert_y", false);
        cfg.gamepadVibration = prefs.getBoolean("gamepad_vibration", true);

        // Audio
        cfg.audioBackend = sanitizeChoice(prefs.getString("audio_backend", "auto"), "auto", "opensl", "oboe", "null");
        cfg.audioBufferSize = sanitizeBufferSize(prefs.getInt("audio_buffer_size", 1024));
        cfg.masterVolumePercent = clampInt(prefs.getInt("master_volume_pct", 100), 0, 100);

        // Storage & Content
        cfg.useExternalScopedStorage = prefs.getBoolean("use_external_scoped_storage", true);
        cfg.maxCacheMb = clampInt(prefs.getInt("max_cache_mb", 512), 128, 4096);
        cfg.autoVerifyModHash = prefs.getBoolean("auto_verify_mod_hash", true);
        cfg.preferReleaseMods = prefs.getBoolean("prefer_release_mods", true);

        // Advanced & Diagnostics
        cfg.customEnvVars = prefs.getString("custom_env_vars", "");
        cfg.skipLibraryHashVerify = prefs.getBoolean("skip_lib_hash_verify", false);
        cfg.debugLoggingEnabled = prefs.getBoolean("debug_logging_enabled", false);
        cfg.showPerformanceOverlay = prefs.getBoolean("show_perf_overlay", false);
        cfg.captureCrashReports = prefs.getBoolean("capture_crash_reports", true);

        // Appearance
        cfg.uiThemeMode = sanitizeChoice(prefs.getString("ui_theme_mode", "dark_navy"), "dark_navy", "midnight_amoled");
        cfg.uiAccentStyle = sanitizeChoice(prefs.getString("ui_accent_style", "purple_neon"), "purple_neon", "violet_soft", "cyan_pulse");
        cfg.uiCompactMode = prefs.getBoolean("ui_compact_mode", false);
        cfg.uiAnimationsEnabled = prefs.getBoolean("ui_animations_enabled", true);
        cfg.uiFontScale = clampFloat(prefs.getFloat("ui_font_scale", 1.0f), 0.90f, 1.15f);

        if (cfg.minRamMb > cfg.allocatedRamMb) {
            cfg.minRamMb = Math.max(MIN_HEAP_FLOOR_MB, cfg.allocatedRamMb);
        }
        return cfg;
    }

    public void save(Context context) {
        if (minRamMb > allocatedRamMb) {
            minRamMb = Math.max(MIN_HEAP_FLOOR_MB, allocatedRamMb);
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putInt("ram_mb", allocatedRamMb)
                .putFloat("res_scale", clampFloat(resolutionScale, 0.5f, 1.0f))
                .putInt("java_major", javaMajor)
                .putString("jvm_args", sanitizeJvmArgs(customJvmArgs))
                .putBoolean("audio_enabled", audioEnabled)
                .putString("renderer", renderer != null ? renderer.name() : Renderer.GL4ES.name())
                // General
                .putString("language", sanitizeChoice(language, "system", "id", "en"))
                .putBoolean("auto_check_updates", autoCheckUpdates)
                .putBoolean("keep_launcher_open", keepLauncherOpen)
                .putBoolean("confirm_before_launch", confirmBeforeLaunch)
                .putBoolean("low_ram_mode", lowRamMode)
                // Java
                .putBoolean("auto_select_java", autoSelectJava)
                .putBoolean("enforce_java_compat", enforceJavaCompatCheck)
                .putBoolean("verify_runtime_on_launch", verifyRuntimeOnLaunch)
                .putString("selected_runtime_id", selectedRuntimeId != null ? selectedRuntimeId : "")
                .putString("preferred_runtime_abi", sanitizeChoice(preferredRuntimeAbi,
                        "auto", "armeabi-v7a", "arm64-v8a", "x86", "x86_64"))
                // Memory
                .putInt("min_ram_mb", Math.max(MIN_HEAP_FLOOR_MB, minRamMb))
                .putBoolean("auto_ram_rec", autoRamRecommendation)
                .putBoolean("use_recommended_gc", useRecommendedGcFlags)
                .putString("gc_preset", sanitizeChoice(gcPreset, "balanced", "low_ram", "minimal_serial"))
                .putBoolean("auto_trim_cache_low_ram", autoTrimCacheLowRam)
                // Video
                .putInt("fps_limit", clampInt(fpsLimit, 0, 240))
                .putBoolean("vsync_enabled", vsyncEnabled)
                .putInt("gui_scale", clampInt(guiScale, 0, 4))
                .putInt("render_distance", clampInt(renderDistance, 2, 32))
                .putInt("simulation_distance", clampInt(simulationDistance, 5, 32))
                .putBoolean("fullscreen_enabled", fullscreenEnabled)
                .putString("graphics_preset", sanitizeChoice(graphicsPreset, "fast", "fancy", "fabulous"))
                .putInt("mipmap_levels", clampInt(mipmapLevels, 0, 4))
                .putInt("entity_distance_pct", clampInt(entityDistancePercent, 50, 200))
                // Renderer
                .putBoolean("disable_incompat_renderers", disableIncompatibleRenderers)
                .putBoolean("gl4es_no_error", gl4esNoError)
                .putBoolean("zink_lazy_descriptors", zinkLazyDescriptors)
                // Controls
                .putBoolean("touch_controls_enabled", touchControlsEnabled)
                .putBoolean("physical_keyboard_enabled", physicalKeyboardEnabled)
                .putBoolean("physical_mouse_enabled", physicalMouseEnabled)
                .putBoolean("haptic_feedback_enabled", hapticFeedbackEnabled)
                // Gamepad
                .putBoolean("gamepad_enabled", gamepadEnabled)
                .putString("gamepad_button_preset", sanitizeChoice(gamepadButtonPreset, "standard", "xbox", "playstation", "nintendo"))
                .putFloat("gamepad_deadzone", clampFloat(gamepadDeadzone, 0.05f, 0.40f))
                .putFloat("gamepad_sensitivity", clampFloat(gamepadSensitivity, 0.2f, 3.0f))
                .putBoolean("gamepad_invert_y", gamepadInvertY)
                .putBoolean("gamepad_vibration", gamepadVibration)
                // Audio
                .putString("audio_backend", sanitizeChoice(audioBackend, "auto", "opensl", "oboe", "null"))
                .putInt("audio_buffer_size", sanitizeBufferSize(audioBufferSize))
                .putInt("master_volume_pct", clampInt(masterVolumePercent, 0, 100))
                // Storage & Content
                .putBoolean("use_external_scoped_storage", useExternalScopedStorage)
                .putInt("max_cache_mb", clampInt(maxCacheMb, 128, 4096))
                .putBoolean("auto_verify_mod_hash", autoVerifyModHash)
                .putBoolean("prefer_release_mods", preferReleaseMods)
                // Advanced & Diagnostics
                .putString("custom_env_vars", customEnvVars != null ? customEnvVars.trim() : "")
                .putBoolean("skip_lib_hash_verify", skipLibraryHashVerify)
                .putBoolean("debug_logging_enabled", debugLoggingEnabled)
                .putBoolean("show_perf_overlay", showPerformanceOverlay)
                .putBoolean("capture_crash_reports", captureCrashReports)
                // Appearance
                .putString("ui_theme_mode", sanitizeChoice(uiThemeMode, "dark_navy", "midnight_amoled"))
                .putString("ui_accent_style", sanitizeChoice(uiAccentStyle, "purple_neon", "violet_soft", "cyan_pulse"))
                .putBoolean("ui_compact_mode", uiCompactMode)
                .putBoolean("ui_animations_enabled", uiAnimationsEnabled)
                .putFloat("ui_font_scale", clampFloat(uiFontScale, 0.90f, 1.15f))
                .apply();
    }

    /**
     * Computes safe JVM min/max RAM recommendation for the detected device memory and ABI.
     * Tuned specifically so 3 GB RAM Android phones stay below the LMK / OOM kill threshold.
     */
    public static RamRecommendation recommendRamForDevice(int totalDeviceRamMb, String abi, boolean forceLowRam) {
        int abiCap = "armeabi-v7a".equals(abi) ? ARMV7_MAX_HEAP_MB : ARM64_MAX_HEAP_MB;
        int safeTotal = totalDeviceRamMb > 0 ? totalDeviceRamMb : 3072;
        boolean lowRam = forceLowRam || safeTotal <= LOW_RAM_DEVICE_THRESHOLD_MB;

        int ceiling;
        int recMax;
        int recMin;

        if (safeTotal <= 2304) {
            ceiling = Math.min(abiCap, 1024);
            recMax = 768;
            recMin = 256;
        } else if (safeTotal <= LOW_RAM_DEVICE_THRESHOLD_MB) {
            // 3 GB class device: leave >= 1.5 GB for Android OS, GPU driver & ART heap
            ceiling = Math.min(abiCap, 1664);
            recMax = 1152;
            recMin = 384;
        } else if (safeTotal <= 4608) {
            // 4 GB class device
            ceiling = Math.min(abiCap, 2560);
            recMax = lowRam ? 1280 : 1792;
            recMin = 512;
        } else if (safeTotal <= 6656) {
            // 6 GB class device
            ceiling = Math.min(abiCap, 4096);
            recMax = lowRam ? 1536 : 2560;
            recMin = 512;
        } else {
            // 8 GB+ class device
            ceiling = Math.min(abiCap, 6144);
            recMax = lowRam ? 2048 : 3584;
            recMin = 512;
        }

        recMax = roundDownStep(Math.min(recMax, ceiling), 128);
        recMin = roundDownStep(Math.min(recMin, recMax), 128);
        recMax = Math.max(512, recMax);
        recMin = Math.max(MIN_HEAP_FLOOR_MB, Math.min(recMin, recMax));
        return new RamRecommendation(recMin, recMax, Math.max(512, ceiling), lowRam);
    }

    public static int[] clampRamBounds(int requestedMinMb, int requestedMaxMb, String abi, int deviceTotalRamMb) {
        int abiCap = "armeabi-v7a".equals(abi) ? ARMV7_MAX_HEAP_MB : ARM64_MAX_HEAP_MB;
        int hardCap = abiCap;
        if (deviceTotalRamMb > 0) {
            // Keep at least 1024 MB (or 30%) for Android system on real devices
            int sysReserve = Math.max(768, Math.round(deviceTotalRamMb * 0.30f));
            hardCap = Math.min(abiCap, Math.max(768, deviceTotalRamMb - sysReserve));
        }
        int maxMb = clampInt(roundDownStep(requestedMaxMb, 128), 512, Math.max(512, hardCap));
        int minMb = clampInt(roundDownStep(requestedMinMb, 128), MIN_HEAP_FLOOR_MB, maxMb);
        return new int[]{minMb, maxMb};
    }

    public int resolveEffectiveJavaMajor(String mcVersionId, String abi) {
        int chosen = javaMajor;
        if (autoSelectJava) {
            int recommended = JavaRuntimeManager.recommendJavaMajor(mcVersionId != null ? mcVersionId : versionId);
            if (JavaRuntimeManager.isJavaSupportedOnAbi(recommended, abi)) {
                return recommended;
            }
            return "armeabi-v7a".equals(abi) ? 17 : recommended;
        }
        if (!JavaRuntimeManager.isJavaSupportedOnAbi(chosen, abi)) {
            return "armeabi-v7a".equals(abi) ? 17 : 21;
        }
        return chosen;
    }

    public void applyResetDefaults(int totalDeviceRamMb, String abi) {
        RamRecommendation rec = recommendRamForDevice(totalDeviceRamMb, abi, false);
        this.allocatedRamMb = rec.maxMb;
        this.minRamMb = rec.minMb;
        this.autoRamRecommendation = true;
        this.useRecommendedGcFlags = true;
        this.lowRamMode = rec.isLowRamProfile;
        this.resolutionScale = rec.isLowRamProfile ? 0.70f : 0.85f;
        this.renderer = Renderer.GL4ES;
        this.autoSelectJava = true;
        this.enforceJavaCompatCheck = true;
        this.verifyRuntimeOnLaunch = true;
        this.selectedRuntimeId = "";
        this.preferredRuntimeAbi = "auto";
        this.javaMajor = "armeabi-v7a".equals(abi) ? 17 : 21;
        this.gcPreset = rec.isLowRamProfile ? "low_ram" : "balanced";
        this.autoTrimCacheLowRam = true;
        this.customJvmArgs = rec.isLowRamProfile
                ? "-XX:+UseG1GC -XX:MaxGCPauseMillis=100 -XX:G1ReservePercent=15"
                : "-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions";
        this.language = "system";
        this.autoCheckUpdates = true;
        this.keepLauncherOpen = false;
        this.confirmBeforeLaunch = false;
        this.fpsLimit = rec.isLowRamProfile ? 45 : 60;
        this.vsyncEnabled = true;
        this.guiScale = 0;
        this.renderDistance = rec.isLowRamProfile ? 6 : 8;
        this.simulationDistance = rec.isLowRamProfile ? 5 : 6;
        this.fullscreenEnabled = true;
        this.graphicsPreset = rec.isLowRamProfile ? "fast" : "fancy";
        this.mipmapLevels = rec.isLowRamProfile ? 0 : 2;
        this.entityDistancePercent = rec.isLowRamProfile ? 75 : 100;
        this.disableIncompatibleRenderers = true;
        this.gl4esNoError = true;
        this.zinkLazyDescriptors = true;
        this.touchControlsEnabled = true;
        this.physicalKeyboardEnabled = true;
        this.physicalMouseEnabled = true;
        this.hapticFeedbackEnabled = true;
        this.gamepadEnabled = true;
        this.gamepadButtonPreset = "standard";
        this.gamepadDeadzone = 0.15f;
        this.gamepadSensitivity = 1.0f;
        this.gamepadInvertY = false;
        this.gamepadVibration = true;
        this.audioEnabled = true;
        this.audioBackend = "auto";
        this.audioBufferSize = rec.isLowRamProfile ? 2048 : 1024;
        this.masterVolumePercent = 100;
        this.useExternalScopedStorage = true;
        this.maxCacheMb = rec.isLowRamProfile ? 256 : 512;
        this.autoVerifyModHash = true;
        this.preferReleaseMods = true;
        this.customEnvVars = "";
        this.skipLibraryHashVerify = false;
        this.debugLoggingEnabled = false;
        this.showPerformanceOverlay = false;
        this.captureCrashReports = true;
        this.uiThemeMode = "dark_navy";
        this.uiAccentStyle = "purple_neon";
        this.uiCompactMode = rec.isLowRamProfile;
        this.uiAnimationsEnabled = !rec.isLowRamProfile;
        this.uiFontScale = 1.0f;
    }

    /**
     * Parses validated user-supplied environment variables ("KEY=VALUE" per line).
     * Rejects malformed entries and protects critical launcher/OS variables from override.
     */
    public static Map<String, String> parseCustomEnvVars(String raw) {
        Map<String, String> parsed = new LinkedHashMap<>();
        if (raw == null || raw.trim().isEmpty()) {
            return parsed;
        }
        String[] lines = raw.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = trimmed.substring(0, eq).trim();
            String value = trimmed.substring(eq + 1).trim();
            if (!ENV_KEY_PATTERN.matcher(key).matches()) {
                continue;
            }
            if (PROTECTED_ENV_KEYS.contains(key)) {
                continue;
            }
            parsed.put(key, value);
        }
        return parsed;
    }

    public static String sanitizeJvmArgs(String raw) {
        if (raw == null) return "";
        return raw.replace('\n', ' ').replace('\r', ' ').replace('\0', ' ').trim();
    }

    /**
     * Returns real Minecraft options.txt keys synchronized with Video & Audio Settings.
     */
    public Map<String, String> buildMinecraftOptionsOverrides() {
        Map<String, String> opts = new LinkedHashMap<>();
        opts.put("renderDistance", String.valueOf(clampInt(renderDistance, 2, 32)));
        opts.put("simulationDistance", String.valueOf(clampInt(simulationDistance, 5, 32)));
        opts.put("guiScale", String.valueOf(clampInt(guiScale, 0, 4)));
        // Minecraft uses 260 in options.txt to represent "Unlimited"
        opts.put("maxFps", String.valueOf(fpsLimit <= 0 ? 260 : clampInt(fpsLimit, 10, 240)));
        opts.put("enableVsync", String.valueOf(vsyncEnabled));
        opts.put("fullscreen", String.valueOf(fullscreenEnabled));
        int mcGraphics = "fast".equals(graphicsPreset) ? 0 : ("fabulous".equals(graphicsPreset) ? 2 : 1);
        opts.put("graphicsMode", String.valueOf(mcGraphics));
        opts.put("mipmapLevels", String.valueOf(clampInt(mipmapLevels, 0, 4)));
        float entityScale = clampInt(entityDistancePercent, 50, 200) / 100f;
        opts.put("entityDistanceScaling", String.format(java.util.Locale.US, "%.2f", entityScale));
        float masterVol = audioEnabled ? (clampInt(masterVolumePercent, 0, 100) / 100f) : 0f;
        opts.put("soundCategory_master", String.format(java.util.Locale.US, "%.2f", masterVol));
        return opts;
    }

    public String toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("schemaVersion", SETTINGS_SCHEMA_VERSION);
        obj.put("allocatedRamMb", allocatedRamMb);
        obj.put("minRamMb", minRamMb);
        obj.put("resolutionScale", (double) clampFloat(resolutionScale, 0.5f, 1.0f));
        obj.put("renderer", renderer != null ? renderer.name() : Renderer.GL4ES.name());
        obj.put("javaMajor", javaMajor);
        obj.put("autoSelectJava", autoSelectJava);
        obj.put("enforceJavaCompatCheck", enforceJavaCompatCheck);
        obj.put("verifyRuntimeOnLaunch", verifyRuntimeOnLaunch);
        obj.put("selectedRuntimeId", selectedRuntimeId != null ? selectedRuntimeId : "");
        obj.put("preferredRuntimeAbi", preferredRuntimeAbi != null ? preferredRuntimeAbi : "auto");
        obj.put("customJvmArgs", sanitizeJvmArgs(customJvmArgs));
        obj.put("customEnvVars", customEnvVars != null ? customEnvVars : "");
        obj.put("audioEnabled", audioEnabled);
        obj.put("audioBackend", audioBackend);
        obj.put("audioBufferSize", audioBufferSize);
        obj.put("masterVolumePercent", masterVolumePercent);
        obj.put("language", language);
        obj.put("autoCheckUpdates", autoCheckUpdates);
        obj.put("keepLauncherOpen", keepLauncherOpen);
        obj.put("confirmBeforeLaunch", confirmBeforeLaunch);
        obj.put("lowRamMode", lowRamMode);
        obj.put("autoRamRecommendation", autoRamRecommendation);
        obj.put("useRecommendedGcFlags", useRecommendedGcFlags);
        obj.put("gcPreset", gcPreset);
        obj.put("autoTrimCacheLowRam", autoTrimCacheLowRam);
        obj.put("fpsLimit", fpsLimit);
        obj.put("vsyncEnabled", vsyncEnabled);
        obj.put("guiScale", guiScale);
        obj.put("renderDistance", renderDistance);
        obj.put("simulationDistance", simulationDistance);
        obj.put("fullscreenEnabled", fullscreenEnabled);
        obj.put("graphicsPreset", graphicsPreset);
        obj.put("mipmapLevels", mipmapLevels);
        obj.put("entityDistancePercent", entityDistancePercent);
        obj.put("disableIncompatibleRenderers", disableIncompatibleRenderers);
        obj.put("gl4esNoError", gl4esNoError);
        obj.put("zinkLazyDescriptors", zinkLazyDescriptors);
        obj.put("touchControlsEnabled", touchControlsEnabled);
        obj.put("physicalKeyboardEnabled", physicalKeyboardEnabled);
        obj.put("physicalMouseEnabled", physicalMouseEnabled);
        obj.put("hapticFeedbackEnabled", hapticFeedbackEnabled);
        obj.put("gamepadEnabled", gamepadEnabled);
        obj.put("gamepadButtonPreset", gamepadButtonPreset);
        obj.put("gamepadDeadzone", (double) clampFloat(gamepadDeadzone, 0.05f, 0.40f));
        obj.put("gamepadSensitivity", (double) clampFloat(gamepadSensitivity, 0.2f, 3.0f));
        obj.put("gamepadInvertY", gamepadInvertY);
        obj.put("gamepadVibration", gamepadVibration);
        obj.put("useExternalScopedStorage", useExternalScopedStorage);
        obj.put("maxCacheMb", maxCacheMb);
        obj.put("autoVerifyModHash", autoVerifyModHash);
        obj.put("preferReleaseMods", preferReleaseMods);
        obj.put("skipLibraryHashVerify", skipLibraryHashVerify);
        obj.put("debugLoggingEnabled", debugLoggingEnabled);
        obj.put("showPerformanceOverlay", showPerformanceOverlay);
        obj.put("captureCrashReports", captureCrashReports);
        obj.put("uiThemeMode", uiThemeMode);
        obj.put("uiAccentStyle", uiAccentStyle);
        obj.put("uiCompactMode", uiCompactMode);
        obj.put("uiAnimationsEnabled", uiAnimationsEnabled);
        obj.put("uiFontScale", (double) clampFloat(uiFontScale, 0.90f, 1.15f));
        return obj.toString(2);
    }

    public static LaunchConfig fromJson(String json, String versionId, String abi) throws JSONException {
        if (json == null || json.trim().isEmpty()) {
            throw new JSONException("Backup JSON kosong.");
        }
        JSONObject obj = new JSONObject(json);
        int schema = obj.optInt("schemaVersion", 0);
        if (schema < 1 || schema > SETTINGS_SCHEMA_VERSION) {
            throw new JSONException("Versi schema backup tidak didukung: " + schema);
        }

        LaunchConfig cfg = new LaunchConfig();
        cfg.versionId = versionId;
        int abiCap = "armeabi-v7a".equals(abi) ? ARMV7_MAX_HEAP_MB : ARM64_MAX_HEAP_MB;
        cfg.allocatedRamMb = clampInt(obj.optInt("allocatedRamMb", 2048), 512, abiCap);
        cfg.minRamMb = clampInt(obj.optInt("minRamMb", 512), MIN_HEAP_FLOOR_MB, cfg.allocatedRamMb);
        cfg.resolutionScale = clampFloat((float) obj.optDouble("resolutionScale", 0.85), 0.5f, 1.0f);

        String rName = obj.optString("renderer", Renderer.GL4ES.name());
        try {
            cfg.renderer = Renderer.valueOf(rName);
        } catch (IllegalArgumentException ignored) {
            cfg.renderer = Renderer.GL4ES;
        }

        int jMajor = obj.optInt("javaMajor", "armeabi-v7a".equals(abi) ? 17 : 21);
        if (AbiDetector.isSupportedAndroidAbi(abi) && !JavaRuntimeManager.isJavaSupportedOnAbi(jMajor, abi)) {
            jMajor = "armeabi-v7a".equals(abi) ? 17 : 21;
        }
        cfg.javaMajor = jMajor;
        cfg.autoSelectJava = obj.optBoolean("autoSelectJava", true);
        cfg.enforceJavaCompatCheck = obj.optBoolean("enforceJavaCompatCheck", true);
        cfg.verifyRuntimeOnLaunch = obj.optBoolean("verifyRuntimeOnLaunch", true);
        cfg.selectedRuntimeId = obj.optString("selectedRuntimeId", "");
        cfg.preferredRuntimeAbi = sanitizeChoice(obj.optString("preferredRuntimeAbi", "auto"),
                "auto", "armeabi-v7a", "arm64-v8a", "x86", "x86_64");
        cfg.customJvmArgs = sanitizeJvmArgs(obj.optString("customJvmArgs", cfg.customJvmArgs));
        cfg.customEnvVars = obj.optString("customEnvVars", "");
        cfg.audioEnabled = obj.optBoolean("audioEnabled", true);
        cfg.audioBackend = sanitizeChoice(obj.optString("audioBackend", "auto"), "auto", "opensl", "oboe", "null");
        cfg.audioBufferSize = sanitizeBufferSize(obj.optInt("audioBufferSize", 1024));
        cfg.masterVolumePercent = clampInt(obj.optInt("masterVolumePercent", 100), 0, 100);
        cfg.language = sanitizeChoice(obj.optString("language", "system"), "system", "id", "en");
        cfg.autoCheckUpdates = obj.optBoolean("autoCheckUpdates", true);
        cfg.keepLauncherOpen = obj.optBoolean("keepLauncherOpen", false);
        cfg.confirmBeforeLaunch = obj.optBoolean("confirmBeforeLaunch", false);
        cfg.lowRamMode = obj.optBoolean("lowRamMode", false);
        cfg.autoRamRecommendation = obj.optBoolean("autoRamRecommendation", true);
        cfg.useRecommendedGcFlags = obj.optBoolean("useRecommendedGcFlags", true);
        cfg.gcPreset = sanitizeChoice(obj.optString("gcPreset", "balanced"), "balanced", "low_ram", "minimal_serial");
        cfg.autoTrimCacheLowRam = obj.optBoolean("autoTrimCacheLowRam", true);
        cfg.fpsLimit = clampInt(obj.optInt("fpsLimit", 60), 0, 240);
        cfg.vsyncEnabled = obj.optBoolean("vsyncEnabled", true);
        cfg.guiScale = clampInt(obj.optInt("guiScale", 0), 0, 4);
        cfg.renderDistance = clampInt(obj.optInt("renderDistance", 8), 2, 32);
        cfg.simulationDistance = clampInt(obj.optInt("simulationDistance", 6), 5, 32);
        cfg.fullscreenEnabled = obj.optBoolean("fullscreenEnabled", true);
        cfg.graphicsPreset = sanitizeChoice(obj.optString("graphicsPreset", "fancy"), "fast", "fancy", "fabulous");
        cfg.mipmapLevels = clampInt(obj.optInt("mipmapLevels", 2), 0, 4);
        cfg.entityDistancePercent = clampInt(obj.optInt("entityDistancePercent", 100), 50, 200);
        cfg.disableIncompatibleRenderers = obj.optBoolean("disableIncompatibleRenderers", true);
        cfg.gl4esNoError = obj.optBoolean("gl4esNoError", true);
        cfg.zinkLazyDescriptors = obj.optBoolean("zinkLazyDescriptors", true);
        cfg.touchControlsEnabled = obj.optBoolean("touchControlsEnabled", true);
        cfg.physicalKeyboardEnabled = obj.optBoolean("physicalKeyboardEnabled", true);
        cfg.physicalMouseEnabled = obj.optBoolean("physicalMouseEnabled", true);
        cfg.hapticFeedbackEnabled = obj.optBoolean("hapticFeedbackEnabled", true);
        cfg.gamepadEnabled = obj.optBoolean("gamepadEnabled", true);
        cfg.gamepadButtonPreset = sanitizeChoice(obj.optString("gamepadButtonPreset", "standard"), "standard", "xbox", "playstation", "nintendo");
        cfg.gamepadDeadzone = clampFloat((float) obj.optDouble("gamepadDeadzone", 0.15), 0.05f, 0.40f);
        cfg.gamepadSensitivity = clampFloat((float) obj.optDouble("gamepadSensitivity", 1.0), 0.2f, 3.0f);
        cfg.gamepadInvertY = obj.optBoolean("gamepadInvertY", false);
        cfg.gamepadVibration = obj.optBoolean("gamepadVibration", true);
        cfg.useExternalScopedStorage = obj.optBoolean("useExternalScopedStorage", true);
        cfg.maxCacheMb = clampInt(obj.optInt("maxCacheMb", 512), 128, 4096);
        cfg.autoVerifyModHash = obj.optBoolean("autoVerifyModHash", true);
        cfg.preferReleaseMods = obj.optBoolean("preferReleaseMods", true);
        cfg.skipLibraryHashVerify = obj.optBoolean("skipLibraryHashVerify", false);
        cfg.debugLoggingEnabled = obj.optBoolean("debugLoggingEnabled", false);
        cfg.showPerformanceOverlay = obj.optBoolean("showPerformanceOverlay", false);
        cfg.captureCrashReports = obj.optBoolean("captureCrashReports", true);
        cfg.uiThemeMode = sanitizeChoice(obj.optString("uiThemeMode", "dark_navy"), "dark_navy", "midnight_amoled");
        cfg.uiAccentStyle = sanitizeChoice(obj.optString("uiAccentStyle", "purple_neon"), "purple_neon", "violet_soft", "cyan_pulse");
        cfg.uiCompactMode = obj.optBoolean("uiCompactMode", false);
        cfg.uiAnimationsEnabled = obj.optBoolean("uiAnimationsEnabled", true);
        cfg.uiFontScale = clampFloat((float) obj.optDouble("uiFontScale", 1.0), 0.90f, 1.15f);
        return cfg;
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clampFloat(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int roundDownStep(int value, int step) {
        if (step <= 1) return value;
        return (value / step) * step;
    }

    private static int sanitizeBufferSize(int size) {
        if (size == 512 || size == 1024 || size == 2048) return size;
        return 1024;
    }

    private static String sanitizeChoice(String value, String fallback, String... allowed) {
        if (value == null) return fallback;
        for (String a : allowed) {
            if (a.equals(value)) return value;
        }
        return fallback;
    }
}
