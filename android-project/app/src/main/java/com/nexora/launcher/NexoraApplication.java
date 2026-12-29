package com.nexora.launcher;

import android.app.Application;
import android.util.Log;

import com.nexora.launcher.diagnostics.CrashReportCollector;
import com.nexora.launcher.files.MinecraftFileManager;
import com.nexora.launcher.runtime.AbiDetector;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NexoraApplication extends Application {

    private static final String TAG = "NEXORA_DEBUG";

    private static NexoraApplication instance;
    private ExecutorService ioExecutor;
    private MinecraftFileManager fileManager;
    private CrashReportCollector crashCollector;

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
}
