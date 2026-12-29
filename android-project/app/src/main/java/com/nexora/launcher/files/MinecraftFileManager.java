package com.nexora.launcher.files;

import android.content.Context;

import java.io.File;

/**
 * Scoped app-internal Minecraft directory manager (no broad legacy external storage required).
 * Manages versions, libraries, assets, mods, resourcepacks, shaderpacks, screenshots, logs, and crash-reports.
 */
public class MinecraftFileManager {

    private final File rootDir;

    public MinecraftFileManager(Context context) {
        File external = context.getExternalFilesDir(null);
        this.rootDir = new File(external != null ? external : context.getFilesDir(), ".minecraft");
    }

    public void ensureDirectoryStructure() {
        File[] dirs = new File[]{
                rootDir,
                getVersionsDir(),
                getLibrariesDir(),
                getAssetsDir(),
                getModsDir(),
                getResourcePacksDir(),
                getShaderPacksDir(),
                getScreenshotsDir(),
                getLogsDir(),
                getCrashReportsDir(),
                getControlsDir(),
                getBackupsDir()
        };
        for (File dir : dirs) {
            if (!dir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
        }
    }

    public File getRootDir() { return rootDir; }
    public File getVersionsDir() { return new File(rootDir, "versions"); }
    public File getLibrariesDir() { return new File(rootDir, "libraries"); }
    public File getAssetsDir() { return new File(rootDir, "assets"); }
    public File getModsDir() { return new File(rootDir, "mods"); }
    public File getResourcePacksDir() { return new File(rootDir, "resourcepacks"); }
    public File getShaderPacksDir() { return new File(rootDir, "shaderpacks"); }
    public File getScreenshotsDir() { return new File(rootDir, "screenshots"); }
    public File getLogsDir() { return new File(rootDir, "logs"); }
    public File getCrashReportsDir() { return new File(rootDir, "crash-reports"); }
    public File getControlsDir() { return new File(rootDir, "nexora_controls"); }
    public File getBackupsDir() { return new File(rootDir, "backups"); }
}
