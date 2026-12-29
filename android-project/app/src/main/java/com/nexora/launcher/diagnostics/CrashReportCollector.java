package com.nexora.launcher.diagnostics;

import android.os.Build;
import android.util.Log;

import com.nexora.launcher.BuildConfig;
import com.nexora.launcher.files.MinecraftFileManager;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Captures launcher uncaught exceptions into crash-reports/ for user diagnostics.
 * Debug builds include extended architecture, memory, and logcat crash details.
 */
public class CrashReportCollector {

    private static final String TAG = "NEXORA_CRASH";

    private final MinecraftFileManager fileManager;
    private Thread.UncaughtExceptionHandler defaultHandler;
    private volatile boolean captureEnabled = true;

    public CrashReportCollector(MinecraftFileManager fileManager) {
        this.fileManager = fileManager;
    }

    public void setCaptureEnabled(boolean enabled) {
        this.captureEnabled = enabled;
    }

    public boolean isCaptureEnabled() {
        return captureEnabled;
    }

    public void installUncaughtHandler() {
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            if (captureEnabled) {
                writeCrashReport(thread, throwable);
            }
            if (defaultHandler != null) {
                defaultHandler.uncaughtException(thread, throwable);
            }
        });
    }

    public File writeCrashReport(Thread thread, Throwable throwable) {
        String ts = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date());
        File crashDir = fileManager.getCrashReportsDir();
        if (!crashDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            crashDir.mkdirs();
        }
        File out = new File(crashDir, "nexora-crash-" + ts + ".txt");
        StringWriter sw = new StringWriter();
        throwable.printStackTrace(new PrintWriter(sw));
        String stackTrace = sw.toString();

        if (BuildConfig.ENABLE_CRASH_DETAILS) {
            Log.e(TAG, "Uncaught exception on thread " + thread.getName()
                    + " [" + BuildConfig.TARGET_ABI + "/" + BuildConfig.BUILD_TYPE + "]", throwable);
        }

        try (FileWriter fw = new FileWriter(out)) {
            fw.write("NEXORA Launcher Crash Report\n");
            fw.write("Timestamp: " + ts + "\n");
            fw.write("Version: " + BuildConfig.VERSION_NAME + " (" + BuildConfig.BUILD_TYPE + ")\n");
            fw.write("Architecture: " + BuildConfig.TARGET_ARCH_LABEL + " [" + BuildConfig.TARGET_ABI + "]\n");
            fw.write("Thread: " + thread.getName() + "\n");
            if (BuildConfig.ENABLE_CRASH_DETAILS) {
                Runtime rt = Runtime.getRuntime();
                fw.write("Android SDK: " + Build.VERSION.SDK_INT + " (" + Build.VERSION.RELEASE + ")\n");
                fw.write("Device: " + Build.MANUFACTURER + " " + Build.MODEL + "\n");
                fw.write("Heap Used/Max: " + ((rt.totalMemory() - rt.freeMemory()) / (1024 * 1024))
                        + " MB / " + (rt.maxMemory() / (1024 * 1024)) + " MB\n");
            }
            fw.write("\n");
            fw.write(stackTrace);
        } catch (IOException ignored) {
            return null;
        }
        return out;
    }
}
