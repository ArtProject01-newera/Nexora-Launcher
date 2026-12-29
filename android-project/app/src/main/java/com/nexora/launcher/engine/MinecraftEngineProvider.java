package com.nexora.launcher.engine;

import android.content.Context;

import com.nexora.launcher.auth.MicrosoftAuthManager;
import com.nexora.launcher.launch.LaunchConfig;

import java.util.List;
import java.util.Map;

/**
 * Contract for plugging a real open-source Minecraft Java Edition native engine
 * (e.g., audited PojavLauncher / AngelAuraAmethyst + LWJGL3 runtime module) into
 * NEXORA Launcher without coupling the launcher UI to unverified binaries.
 */
public interface MinecraftEngineProvider {

    interface LaunchCallback {
        void onLog(String line);
        void onExited(int exitCode);
        void onError(String message);
    }

    String getEngineName();

    String getEngineLicenseSpdx();

    boolean supportsAbi(String abi);

    boolean isNativeRuntimeReady(Context context, String abi, int javaMajor);

    List<String> getMissingArtifacts(Context context, String abi, int javaMajor);

    void launch(
            Context context,
            LaunchConfig config,
            MicrosoftAuthManager.MinecraftProfile profile,
            Map<String, String> environment,
            LaunchCallback callback
    );
}
