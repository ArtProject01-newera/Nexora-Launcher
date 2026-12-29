package com.nexora.launcher;

import android.app.Application;

import com.nexora.launcher.diagnostics.CrashReportCollector;
import com.nexora.launcher.files.MinecraftFileManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NexoraApplication extends Application {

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
        crashCollector.installUncaughtHandler();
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
