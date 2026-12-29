package com.nexora.launcher.engine;

import com.nexora.launcher.auth.MicrosoftAuthManager;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.AbiDetector;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the exact process environment variables, JVM launch arguments, and options.txt
 * overrides passed to the OpenJDK Mobile Runtime + LWJGL3 process.
 */
public class GameEnvironmentBuilder {

    public static final String LWJGL_LICENSE_SPDX = "BSD-3-Clause";

    private GameEnvironmentBuilder() {}

    public static Map<String, String> buildEnvironment(
            LaunchConfig config,
            AbiDetector.DeviceCapabilities caps,
            MicrosoftAuthManager.MinecraftProfile profile,
            File javaHomeDir,
            File gameRootDir,
            File nativeLibDir,
            File cacheDir
    ) {
        return buildEnvironment(config, caps, profile, javaHomeDir, gameRootDir, nativeLibDir, cacheDir,
                config != null && config.renderer != null ? config.renderer : LaunchConfig.Renderer.GL4ES, 0);
    }

    public static Map<String, String> buildEnvironment(
            LaunchConfig config,
            AbiDetector.DeviceCapabilities caps,
            MicrosoftAuthManager.MinecraftProfile profile,
            File javaHomeDir,
            File gameRootDir,
            File nativeLibDir,
            File cacheDir,
            LaunchConfig.Renderer effectiveRenderer,
            int glesMajor
    ) {
        Map<String, String> env = new LinkedHashMap<>();
        String jrePath = javaHomeDir.getAbsolutePath();
        String gamePath = gameRootDir.getAbsolutePath();
        String nativePath = nativeLibDir.getAbsolutePath();
        String jreLibDir = jrePath + "/lib";
        String jreVmDir = jrePath + "/" + (caps.is64Bit ? "lib/server" : "lib/client");

        int effectiveJava = config.resolveEffectiveJavaMajor(config.versionId, caps.primaryAbi);
        int maxRamMb = clampRamForAbi(config.allocatedRamMb, caps.primaryAbi);
        int minRamMb = Math.max(LaunchConfig.MIN_HEAP_FLOOR_MB, Math.min(config.minRamMb, maxRamMb));

        env.put("JAVA_HOME", jrePath);
        env.put("HOME", gamePath);
        env.put("TMPDIR", cacheDir.getAbsolutePath());
        env.put("PATH", jrePath + "/bin:/system/bin");
        env.put("LD_LIBRARY_PATH", nativePath + ":" + jreLibDir + ":" + jreVmDir + ":/system/lib" + (caps.is64Bit ? "64" : ""));
        env.put("NEXORA_ABI", caps.primaryAbi);
        env.put("NEXORA_LWJGL_ARCH", caps.lwjglArch);
        env.put("NEXORA_JAVA_MAJOR", String.valueOf(effectiveJava));
        env.put("NEXORA_RAM_MB", String.valueOf(maxRamMb));
        env.put("NEXORA_MIN_RAM_MB", String.valueOf(minRamMb));
        env.put("NEXORA_RES_SCALE", String.valueOf(config.resolutionScale));
        env.put("NEXORA_FPS_LIMIT", String.valueOf(config.fpsLimit));
        env.put("NEXORA_VSYNC", String.valueOf(config.vsyncEnabled));
        env.put("NEXORA_GUI_SCALE", String.valueOf(config.guiScale));
        env.put("NEXORA_RENDER_DISTANCE", String.valueOf(config.renderDistance));
        env.put("NEXORA_SIMULATION_DISTANCE", String.valueOf(config.simulationDistance));
        env.put("NEXORA_FULLSCREEN", String.valueOf(config.fullscreenEnabled));
        env.put("NEXORA_LOW_RAM_MODE", String.valueOf(config.lowRamMode));
        env.put("NEXORA_LANGUAGE", config.language != null ? config.language : "system");

        // Controls & Gamepad flags
        env.put("NEXORA_TOUCH_CONTROLS", String.valueOf(config.touchControlsEnabled));
        env.put("NEXORA_PHYSICAL_KEYBOARD", String.valueOf(config.physicalKeyboardEnabled));
        env.put("NEXORA_PHYSICAL_MOUSE", String.valueOf(config.physicalMouseEnabled));
        env.put("NEXORA_HAPTICS", String.valueOf(config.hapticFeedbackEnabled));
        env.put("NEXORA_VERIFY_RUNTIME", String.valueOf(config.verifyRuntimeOnLaunch));
        env.put("NEXORA_RUNTIME_ID", config.selectedRuntimeId != null && !config.selectedRuntimeId.isEmpty()
                ? config.selectedRuntimeId
                : ("jre-" + effectiveJava + "-" + caps.primaryAbi));
        String apkBuildAbi = com.nexora.launcher.BuildConfig.TARGET_ABI;
        String effectiveAbi = (apkBuildAbi != null && !apkBuildAbi.isEmpty()) ? apkBuildAbi : caps.primaryAbi;
        env.put("NEXORA_DETECTED_ABI", caps.primaryAbi);
        env.put("NEXORA_APK_ABI", effectiveAbi);
        env.put("NEXORA_GAMEPAD_ENABLED", String.valueOf(config.gamepadEnabled));
        env.put("NEXORA_GAMEPAD_PRESET", config.gamepadButtonPreset != null ? config.gamepadButtonPreset : "standard");
        env.put("NEXORA_GAMEPAD_DEADZONE", String.valueOf(config.gamepadDeadzone));
        env.put("NEXORA_GAMEPAD_SENSITIVITY", String.valueOf(config.gamepadSensitivity));
        env.put("NEXORA_GAMEPAD_INVERT_Y", String.valueOf(config.gamepadInvertY));
        env.put("NEXORA_GAMEPAD_VIBRATION", String.valueOf(config.gamepadVibration));
        env.put("NEXORA_GRAPHICS_PRESET", config.graphicsPreset != null ? config.graphicsPreset : "fancy");
        env.put("NEXORA_MIPMAPS", String.valueOf(config.mipmapLevels));
        env.put("NEXORA_ENTITY_DISTANCE", String.valueOf(config.entityDistancePercent));
        env.put("NEXORA_GC_PRESET", config.gcPreset != null ? config.gcPreset : "balanced");
        env.put("NEXORA_UI_THEME", config.uiThemeMode != null ? config.uiThemeMode : "dark_navy");
        env.put("NEXORA_UI_ACCENT", config.uiAccentStyle != null ? config.uiAccentStyle : "purple_neon");

        // Diagnostics flags
        env.put("NEXORA_DEBUG_LOGS", String.valueOf(config.debugLoggingEnabled));
        env.put("NEXORA_PERF_OVERLAY", String.valueOf(config.showPerformanceOverlay));
        env.put("NEXORA_CRASH_REPORTS", String.valueOf(config.captureCrashReports));

        if (profile != null) {
            boolean isMicrosoftVerified = profile.entitlementVerified
                    && profile.accessToken != null
                    && !profile.accessToken.isEmpty();
            env.put("NEXORA_PLAYER_UUID", profile.uuid);
            env.put("NEXORA_PLAYER_NAME", profile.username);
            env.put("NEXORA_AUTH_MODE", isMicrosoftVerified ? "microsoft" : "offline");
        }

        // OpenGL renderer variables (applying effective fallback renderer & tuning)
        LaunchConfig.Renderer reqRenderer = config.renderer != null ? config.renderer : LaunchConfig.Renderer.GL4ES;
        LaunchConfig.Renderer effRenderer = effectiveRenderer != null ? effectiveRenderer : reqRenderer;
        boolean fallbackUsed = effRenderer != reqRenderer;
        env.put("NEXORA_REQUESTED_RENDERER", reqRenderer.name());
        env.put("NEXORA_EFFECTIVE_RENDERER", effRenderer.name());
        env.put("NEXORA_RENDERER_FALLBACK_USED", String.valueOf(fallbackUsed));
        env.put("NEXORA_VULKAN_SUPPORTED", String.valueOf(caps.supportsVulkan11));
        if (glesMajor > 0) {
            env.put("NEXORA_GLES_VERSION", String.valueOf(glesMajor));
        }

        RendererProfileManager.RendererSpec rendererSpec = RendererProfileManager.buildSpec(
                effRenderer,
                caps.primaryAbi,
                config.gl4esNoError,
                config.zinkLazyDescriptors
        );
        env.putAll(rendererSpec.envVars);

        // OpenAL Soft audio variables
        boolean useAAudio = caps.androidApiLevel >= 27;
        env.putAll(OpenAlAudioConfigurator.buildEnv(
                config.audioEnabled,
                config.audioBackend,
                config.audioBufferSize,
                useAAudio
        ));
        env.put("NEXORA_MASTER_VOLUME", String.valueOf(config.audioEnabled ? config.masterVolumePercent : 0));

        // Validated custom user environment variables (cannot overwrite protected system/auth vars)
        Map<String, String> customEnv = LaunchConfig.parseCustomEnvVars(config.customEnvVars);
        env.putAll(customEnv);

        return env;
    }

    public static List<String> buildJvmArguments(
            LaunchConfig config,
            AbiDetector.DeviceCapabilities caps,
            File gameRootDir,
            File nativeLibDir,
            File cacheDir
    ) {
        return buildJvmArguments(config, caps, gameRootDir, nativeLibDir, cacheDir,
                config != null && config.renderer != null ? config.renderer : LaunchConfig.Renderer.GL4ES);
    }

    public static List<String> buildJvmArguments(
            LaunchConfig config,
            AbiDetector.DeviceCapabilities caps,
            File gameRootDir,
            File nativeLibDir,
            File cacheDir,
            LaunchConfig.Renderer effectiveRenderer
    ) {
        int heapMb = clampRamForAbi(config.allocatedRamMb, caps.primaryAbi);
        int minHeapMb = Math.max(LaunchConfig.MIN_HEAP_FLOOR_MB, Math.min(config.minRamMb, heapMb));
        LaunchConfig.Renderer effRenderer = effectiveRenderer != null
                ? effectiveRenderer
                : (config.renderer != null ? config.renderer : LaunchConfig.Renderer.GL4ES);
        RendererProfileManager.RendererSpec rendererSpec = RendererProfileManager.buildSpec(
                effRenderer,
                caps.primaryAbi,
                config.gl4esNoError,
                config.zinkLazyDescriptors
        );

        List<String> args = new ArrayList<>();
        args.add("-Xms" + minHeapMb + "M");
        args.add("-Xmx" + heapMb + "M");
        args.add("-Duser.home=" + gameRootDir.getAbsolutePath());
        args.add("-Djava.io.tmpdir=" + cacheDir.getAbsolutePath());
        args.add("-Djava.library.path=" + nativeLibDir.getAbsolutePath());
        args.add("-Dorg.lwjgl.librarypath=" + nativeLibDir.getAbsolutePath());
        args.add("-Dorg.lwjgl.system.SharedLibraryExtractPath=" + cacheDir.getAbsolutePath());
        args.add("-Dorg.lwjgl.opengl.libname=" + rendererSpec.lwjglOpenGlLibName);
        args.add("-Dorg.lwjgl.openal.libname=" + OpenAlAudioConfigurator.NATIVE_LIB_FILE);
        args.add("-Dorg.lwjgl.util.NoChecks=" + (config.debugLoggingEnabled ? "false" : "true"));
        args.add("-Dos.name=Linux");
        args.add("-Dos.arch=" + caps.openJdkArch);
        args.add("-Dfile.encoding=UTF-8");

        String cleanedCustom = LaunchConfig.sanitizeJvmArgs(config.customJvmArgs);
        if (config.useRecommendedGcFlags && !cleanedCustom.contains("-XX:+UseG1GC")
                && !cleanedCustom.contains("-XX:+UseSerialGC")
                && !cleanedCustom.contains("-XX:+UseZGC")) {
            if ("minimal_serial".equals(config.gcPreset)) {
                args.add("-XX:+UseSerialGC");
            } else if ("low_ram".equals(config.gcPreset) || config.lowRamMode || heapMb <= 1408) {
                args.add("-XX:+UseG1GC");
                args.add("-XX:MaxGCPauseMillis=100");
                args.add("-XX:G1ReservePercent=15");
                args.add("-XX:InitiatingHeapOccupancyPercent=35");
            } else {
                args.add("-XX:+UseG1GC");
                args.add("-XX:MaxGCPauseMillis=50");
            }
        }

        if (!cleanedCustom.isEmpty()) {
            for (String token : cleanedCustom.split("\\s+")) {
                if (!token.isEmpty()) {
                    args.add(token);
                }
            }
        }
        return args;
    }

    /**
     * Merges video and audio settings directly into .minecraft/options.txt without erasing
     * unrelated keybinds or game options the player already customized in-game.
     */
    public static void writeMinecraftOptionsOverrides(File gameRootDir, LaunchConfig config) throws IOException {
        if (gameRootDir == null || config == null) return;
        if (!gameRootDir.exists() && !gameRootDir.mkdirs()) {
            throw new IOException("Cannot create game directory: " + gameRootDir.getAbsolutePath());
        }
        File optionsFile = new File(gameRootDir, "options.txt");
        Map<String, String> existing = new LinkedHashMap<>();

        if (optionsFile.exists() && optionsFile.isFile()) {
            try (BufferedReader reader = new BufferedReader(new FileReader(optionsFile))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    int colon = line.indexOf(':');
                    if (colon > 0) {
                        existing.put(line.substring(0, colon), line.substring(colon + 1));
                    }
                }
            }
        }

        existing.putAll(config.buildMinecraftOptionsOverrides());

        try (FileWriter writer = new FileWriter(optionsFile, false)) {
            for (Map.Entry<String, String> entry : existing.entrySet()) {
                writer.write(entry.getKey());
                writer.write(':');
                writer.write(entry.getValue());
                writer.write('\n');
            }
        }
    }

    public static int clampRamForAbi(int requestedMb, String abi) {
        int maxAllowed = "armeabi-v7a".equals(abi) ? LaunchConfig.ARMV7_MAX_HEAP_MB : LaunchConfig.ARM64_MAX_HEAP_MB;
        return Math.max(512, Math.min(requestedMb, maxAllowed));
    }
}
