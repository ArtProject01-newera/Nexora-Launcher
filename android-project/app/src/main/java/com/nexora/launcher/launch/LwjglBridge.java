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
import com.nexora.launcher.runtime.DeviceHardwareInspector;
import com.nexora.launcher.runtime.JavaRuntimeManager;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * Bridge contract for PojavLauncher/LWJGL3 native execution, OpenGL renderer selection,
 * automatic fallback resolution, OpenAL Soft audio initialization, and real environment/JVM arg construction.
 */
public class LwjglBridge {

    private final Context context;
    private final JavaRuntimeManager runtimeManager;

    public LwjglBridge(Context context, JavaRuntimeManager runtimeManager) {
        this.context = context;
        this.runtimeManager = runtimeManager;
    }

    public PreflightResult validateBeforeLaunch(LaunchConfig config) {
        DeviceHardwareInspector.HardwareSnapshot hw = DeviceHardwareInspector.inspect(context);
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(context);
        int effectiveJava = config.resolveEffectiveJavaMajor(config.versionId, caps.primaryAbi);
        if (!JavaRuntimeManager.isJavaSupportedOnAbi(effectiveJava, caps.primaryAbi)) {
            return PreflightResult.fail(
                    "Java " + effectiveJava + " is not supported on ABI " + caps.primaryAbi + "."
            );
        }

        RendererProfileManager.FallbackResolution resolution =
                RendererProfileManager.resolveEffectiveRenderer(
                        context, config.renderer, caps.primaryAbi, hw.glesMajor, hw.supportsVulkan11
                );
        if (resolution.effectiveReadiness == null || !resolution.effectiveReadiness.isReady()) {
            String reason = resolution.effectiveReadiness != null
                    ? (resolution.effectiveReadiness.renderer.name() + " (" + resolution.effectiveReadiness.libraryFile + "): " + resolution.effectiveReadiness.reason)
                    : "No compatible renderer available";
            return PreflightResult.fail("No ready renderer for " + caps.primaryAbi + " — " + reason);
        }

        MinecraftEngineProvider provider = EngineRegistry.findInstalledProvider();
        if (provider == null) {
            return PreflightResult.fail("No MinecraftEngineProvider registered via ServiceLoader.");
        }
        List<String> missing = provider.getMissingArtifacts(context, caps.primaryAbi, effectiveJava);
        if (!missing.isEmpty()) {
            EngineRegistry.MissingArtifactClassification classified =
                    EngineRegistry.classifyMissingArtifacts(missing);
            StringBuilder reason = new StringBuilder();
            reason.append(provider.getEngineName()).append(" missing required artifacts: ").append(missing);
            if (!classified.externalNdkRequired.isEmpty()) {
                reason.append("\nNDK build required (cannot be downloaded): ")
                        .append(classified.externalNdkRequired)
                        .append(" — compile from upstream PojavLauncher/Amethyst-Android C/JNI (b0c24f8b) with matching Java JNI bridge classes.");
            }
            return PreflightResult.fail(reason.toString(), classified);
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
        DeviceHardwareInspector.HardwareSnapshot hw = DeviceHardwareInspector.inspect(context);
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(context);
        RendererProfileManager.FallbackResolution resolution =
                RendererProfileManager.resolveEffectiveRenderer(
                        context, config.renderer, caps.primaryAbi, hw.glesMajor, hw.supportsVulkan11
                );
        File jreDir = runtimeManager.resolveRuntimeDir(config, config.versionId);
        File gameRoot = NexoraApplication.getInstance().getFileManager().getRootDir();
        File nativeDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File cacheDir = context.getCacheDir();
        try {
            GameEnvironmentBuilder.writeMinecraftOptionsOverrides(gameRoot, config);
        } catch (Exception ignored) {
            // Non-fatal: continue preparing launch environment even if options.txt cannot be updated
        }
        return GameEnvironmentBuilder.buildEnvironment(
                config, caps, profile, jreDir, gameRoot, nativeDir, cacheDir,
                resolution.effective, hw.glesMajor
        );
    }

    public List<String> prepareJvmArgs(LaunchConfig config) {
        DeviceHardwareInspector.HardwareSnapshot hw = DeviceHardwareInspector.inspect(context);
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(context);
        RendererProfileManager.FallbackResolution resolution =
                RendererProfileManager.resolveEffectiveRenderer(
                        context, config.renderer, caps.primaryAbi, hw.glesMajor, hw.supportsVulkan11
                );
        File gameRoot = NexoraApplication.getInstance().getFileManager().getRootDir();
        File nativeDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File cacheDir = context.getCacheDir();
        return GameEnvironmentBuilder.buildJvmArguments(
                config, caps, gameRoot, nativeDir, cacheDir, resolution.effective
        );
    }

    public static class PreflightResult {
        public final boolean ready;
        public final String reason;
        public final MinecraftEngineProvider provider;
        public final EngineRegistry.MissingArtifactClassification missingClassification;

        private PreflightResult(
                boolean ready,
                String reason,
                MinecraftEngineProvider provider,
                EngineRegistry.MissingArtifactClassification missingClassification
        ) {
            this.ready = ready;
            this.reason = reason;
            this.provider = provider;
            this.missingClassification = missingClassification;
        }

        public boolean canRepairViaInstaller() {
            return missingClassification != null && missingClassification.canRepairViaInstaller();
        }

        public static PreflightResult ok(MinecraftEngineProvider provider) {
            return new PreflightResult(true, "", provider, null);
        }

        public static PreflightResult fail(String reason) {
            return new PreflightResult(false, reason, null, null);
        }

        public static PreflightResult fail(
                String reason,
                EngineRegistry.MissingArtifactClassification missingClassification
        ) {
            return new PreflightResult(false, reason, null, missingClassification);
        }
    }
}
