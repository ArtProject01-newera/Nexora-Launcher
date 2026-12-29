package com.nexora.launcher;

import android.app.Application;
import android.util.Log;

import com.nexora.launcher.diagnostics.CrashReportCollector;
import com.nexora.launcher.engine.EngineRegistry;
import com.nexora.launcher.engine.MinecraftEngineProvider;
import com.nexora.launcher.files.MinecraftFileManager;
import com.nexora.launcher.runtime.AbiDetector;
import com.nexora.launcher.runtime.GameSessionManager;
import com.nexora.launcher.runtime.GameSurfaceLifecycleController;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NexoraApplication extends Application {

    private static final String TAG = "NEXORA_DEBUG";

    private static NexoraApplication instance;
    private ExecutorService ioExecutor;
    private MinecraftFileManager fileManager;
    private CrashReportCollector crashCollector;
    private GameSessionManager gameSessionManager;
    private GameSurfaceLifecycleController surfaceLifecycleController;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        ioExecutor = Executors.newFixedThreadPool(4);
        fileManager = new MinecraftFileManager(this);
        fileManager.ensureDirectoryStructure();
        crashCollector = new CrashReportCollector(fileManager);
        crashCollector.setCaptureEnabled(
                com.nexora.launcher.launch.LaunchConfig.loadOrDefault(this, null).captureCrashReports
        );
        crashCollector.installUncaughtHandler();

        gameSessionManager = new GameSessionManager(this);
        surfaceLifecycleController = new GameSurfaceLifecycleController(gameSessionManager);
        gameSessionManager.setStopDelegate(reason -> {
            MinecraftEngineProvider provider = EngineRegistry.findInstalledProvider();
            if (provider != null) {
                try {
                    provider.requestStop();
                } catch (Exception ignored) {
                    // Safe shutdown hook
                }
            }
        });

        if (BuildConfig.ENABLE_VERBOSE_LOGS) {
            AbiDetector.DeviceCapabilities caps = AbiDetector.detect(this);
            Log.d(TAG, "NEXORA started [build=" + BuildConfig.BUILD_TYPE
                    + ", version=" + BuildConfig.VERSION_NAME
                    + ", targetAbi=" + BuildConfig.TARGET_ABI
                    + ", deviceAbi=" + caps.primaryAbi
                    + ", supported=" + caps.supportedAbis
                    + ", api=" + caps.androidApiLevel + "]");
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (gameSessionManager != null && gameSessionManager.isSessionActive()) {
            // Never kill or restart the active JVM solely because the launcher UI was hidden
            gameSessionManager.onSystemMemoryTrim(level);
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (gameSessionManager != null && gameSessionManager.isSessionActive()) {
            gameSessionManager.onSystemMemoryTrim(TRIM_MEMORY_COMPLETE);
        }
    }

    public static NexoraApplication getInstance() {
        return instance;
    }

    public ExecutorService getIoExecutor() {
        return ioExecutor;
    }

    public MinecraftFileManager getFileManager() {
        return fileManager;
    }

    public CrashReportCollector getCrashCollector() {
        return crashCollector;
    }

    public GameSessionManager getGameSessionManager() {
        return gameSessionManager;
    }

    public GameSurfaceLifecycleController getSurfaceLifecycleController() {
        return surfaceLifecycleController;
    }
}
