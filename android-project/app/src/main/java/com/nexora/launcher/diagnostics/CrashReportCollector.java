package com.nexora.launcher.diagnostics;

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
 */
public class CrashReportCollector {

    private final MinecraftFileManager fileManager;
    private Thread.UncaughtExceptionHandler defaultHandler;

    public CrashReportCollector(MinecraftFileManager fileManager) {
        this.fileManager = fileManager;
    }

    public void installUncaughtHandler() {
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            writeCrashReport(thread, throwable);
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
        try (FileWriter fw = new FileWriter(out)) {
            fw.write("NEXORA Launcher Crash Report\n");
            fw.write("Timestamp: " + ts + "\n");
            fw.write("Thread: " + thread.getName() + "\n\n");
            fw.write(sw.toString());
        } catch (IOException ignored) {
            return null;
        }
        return out;
    }
}
