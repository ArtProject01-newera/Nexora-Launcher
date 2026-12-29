package com.nexora.launcher.engine;

import com.nexora.launcher.auth.MicrosoftAuthManager;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.AbiDetector;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the exact process environment variables and JVM launch arguments passed to
 * the OpenJDK Mobile Runtime + LWJGL3 process.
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
        Map<String, String> env = new LinkedHashMap<>();
        String jrePath = javaHomeDir.getAbsolutePath();
        String gamePath = gameRootDir.getAbsolutePath();
        String nativePath = nativeLibDir.getAbsolutePath();
        String jreLibDir = jrePath + "/lib";
        String jreVmDir = jrePath + "/" + (caps.is64Bit ? "lib/server" : "lib/client");

        env.put("JAVA_HOME", jrePath);
        env.put("HOME", gamePath);
        env.put("TMPDIR", cacheDir.getAbsolutePath());
        env.put("PATH", jrePath + "/bin:/system/bin");
        env.put("LD_LIBRARY_PATH", nativePath + ":" + jreLibDir + ":" + jreVmDir + ":/system/lib" + (caps.is64Bit ? "64" : ""));
        env.put("NEXORA_ABI", caps.primaryAbi);
        env.put("NEXORA_LWJGL_ARCH", caps.lwjglArch);
        env.put("NEXORA_JAVA_MAJOR", String.valueOf(config.javaMajor));
        env.put("NEXORA_RAM_MB", String.valueOf(clampRamForAbi(config.allocatedRamMb, caps.primaryAbi)));
        env.put("NEXORA_RES_SCALE", String.valueOf(config.resolutionScale));
        if (profile != null) {
            boolean isMicrosoftVerified = profile.entitlementVerified
                    && profile.accessToken != null
                    && !profile.accessToken.isEmpty();
            env.put("NEXORA_PLAYER_UUID", profile.uuid);
            env.put("NEXORA_PLAYER_NAME", profile.username);
            env.put("NEXORA_AUTH_MODE", isMicrosoftVerified ? "microsoft" : "offline");
        }

        // OpenGL renderer variables
        RendererProfileManager.RendererSpec rendererSpec =
                RendererProfileManager.buildSpec(config.renderer, caps.primaryAbi);
        env.putAll(rendererSpec.envVars);

        // OpenAL Soft audio variables
        boolean useAAudio = caps.androidApiLevel >= 27;
        env.putAll(OpenAlAudioConfigurator.buildEnv(config.audioEnabled, useAAudio));

        return env;
    }

    public static List<String> buildJvmArguments(
            LaunchConfig config,
            AbiDetector.DeviceCapabilities caps,
            File gameRootDir,
            File nativeLibDir,
            File cacheDir
    ) {
        int heapMb = clampRamForAbi(config.allocatedRamMb, caps.primaryAbi);
        RendererProfileManager.RendererSpec rendererSpec =
                RendererProfileManager.buildSpec(config.renderer, caps.primaryAbi);

        List<String> args = new ArrayList<>();
        args.add("-Xms" + Math.min(512, heapMb) + "M");
        args.add("-Xmx" + heapMb + "M");
        args.add("-Duser.home=" + gameRootDir.getAbsolutePath());
        args.add("-Djava.io.tmpdir=" + cacheDir.getAbsolutePath());
        args.add("-Djava.library.path=" + nativeLibDir.getAbsolutePath());
        args.add("-Dorg.lwjgl.librarypath=" + nativeLibDir.getAbsolutePath());
        args.add("-Dorg.lwjgl.system.SharedLibraryExtractPath=" + cacheDir.getAbsolutePath());
        args.add("-Dorg.lwjgl.opengl.libname=" + rendererSpec.lwjglOpenGlLibName);
        args.add("-Dorg.lwjgl.openal.libname=" + OpenAlAudioConfigurator.NATIVE_LIB_FILE);
        args.add("-Dorg.lwjgl.util.NoChecks=false");
        args.add("-Dos.name=Linux");
        args.add("-Dos.arch=" + caps.openJdkArch);
        args.add("-Dfile.encoding=UTF-8");

        if (config.customJvmArgs != null && !config.customJvmArgs.trim().isEmpty()) {
            for (String token : config.customJvmArgs.trim().split("\\s+")) {
                if (!token.isEmpty()) {
                    args.add(token);
                }
            }
        }
        return args;
    }

    public static int clampRamForAbi(int requestedMb, String abi) {
        int maxAllowed = "armeabi-v7a".equals(abi) ? 2048 : 8192;
        return Math.max(512, Math.min(requestedMb, maxAllowed));
    }
}
