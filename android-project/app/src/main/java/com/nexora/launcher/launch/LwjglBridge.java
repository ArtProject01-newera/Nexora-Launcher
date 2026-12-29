package com.nexora.launcher.launch;

import android.content.Context;

import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.auth.MicrosoftAuthManager;
import com.nexora.launcher.engine.EngineRegistry;
import com.nexora.launcher.engine.GameEnvironmentBuilder;
import com.nexora.launcher.engine.MinecraftEngineProvider;
import com.nexora.launcher.engine.PojavCompatibleEngineProvider;
import com.nexora.launcher.engine.RendererProfileManager;
import com.nexora.launcher.runtime.AbiDetector;
import com.nexora.launcher.runtime.JavaRuntimeManager;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * Bridge contract for PojavLauncher/LWJGL3 native execution, OpenGL renderer selection,
 * OpenAL Soft audio initialization, and real environment/JVM arg construction.
 */
public class LwjglBridge {

    private final Context context;
    private final JavaRuntimeManager runtimeManager;

    public LwjglBridge(Context context, JavaRuntimeManager runtimeManager) {
        this.context = context;
        this.runtimeManager = runtimeManager;
    }

    public PreflightResult validateBeforeLaunch(LaunchConfig config) {
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(context);
        int effectiveJava = config.resolveEffectiveJavaMajor(config.versionId, caps.primaryAbi);
        if (!JavaRuntimeManager.isJavaSupportedOnAbi(effectiveJava, caps.primaryAbi)) {
            return PreflightResult.fail(
                    "Java " + effectiveJava + " is not supported on ABI " + caps.primaryAbi + "."
            );
        }
        if (!RendererProfileManager.isRendererCompatible(config.renderer, caps.primaryAbi, caps.supportsVulkan11)) {
            return PreflightResult.fail(
                    config.renderer.name() + " is incompatible with " + caps.primaryAbi
                            + " (Vulkan 1.1: " + caps.supportsVulkan11 + ")."
            );
        }

        MinecraftEngineProvider provider = EngineRegistry.findInstalledProvider();
        if (provider == null) {
            return PreflightResult.fail("No MinecraftEngineProvider registered via ServiceLoader.");
        }
        List<String> missing = provider.getMissingArtifacts(context, caps.primaryAbi, effectiveJava);
        if (!missing.isEmpty()) {
            return PreflightResult.fail(
                    provider.getEngineName() + " missing artifacts: " + missing.toString()
            );
        }
        return PreflightResult.ok(provider);
    }

    public PojavCompatibleEngineProvider.InitCheckReport runInitializationDiagnostics(LaunchConfig config) {
        return new PojavCompatibleEngineProvider().runInitializationDiagnostics(context, config);
    }

    public Map<String, String> prepareEnvironment(
            LaunchConfig config,
            MicrosoftAuthManager.MinecraftProfile profile
    ) {
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(context);
        File jreDir = runtimeManager.resolveRuntimeDir(config, config.versionId);
        File gameRoot = NexoraApplication.getInstance().getFileManager().getRootDir();
        File nativeDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File cacheDir = context.getCacheDir();
        try {
            GameEnvironmentBuilder.writeMinecraftOptionsOverrides(gameRoot, config);
        } catch (Exception ignored) {
            // Non-fatal: continue preparing launch environment even if options.txt cannot be updated
        }
        return GameEnvironmentBuilder.buildEnvironment(config, caps, profile, jreDir, gameRoot, nativeDir, cacheDir);
    }

    public List<String> prepareJvmArgs(LaunchConfig config) {
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(context);
        File gameRoot = NexoraApplication.getInstance().getFileManager().getRootDir();
        File nativeDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File cacheDir = context.getCacheDir();
        return GameEnvironmentBuilder.buildJvmArguments(config, caps, gameRoot, nativeDir, cacheDir);
    }

    public static class PreflightResult {
        public final boolean ready;
        public final String reason;
        public final MinecraftEngineProvider provider;

        private PreflightResult(boolean ready, String reason, MinecraftEngineProvider provider) {
            this.ready = ready;
            this.reason = reason;
            this.provider = provider;
        }

        public static PreflightResult ok(MinecraftEngineProvider provider) {
            return new PreflightResult(true, "", provider);
        }

        public static PreflightResult fail(String reason) {
            return new PreflightResult(false, reason, null);
        }
    }
}
