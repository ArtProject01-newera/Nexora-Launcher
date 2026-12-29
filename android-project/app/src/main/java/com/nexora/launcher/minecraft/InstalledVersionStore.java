package com.nexora.launcher.minecraft;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.nexora.launcher.files.MinecraftFileManager;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/**
 * Tracks genuinely installed Minecraft versions on disk using completion markers
 * paired with client JAR presence.
 */
public class InstalledVersionStore {

    public static final String MARKER_FILENAME = "installed.marker.json";

    public static class InstallRecord {
        public String versionId;
        public String clientSha1;
        public int javaMajor;
        public int librariesVerified;
        public int assetsVerified;
        public boolean loggingConfigInstalled;
        public long installedAtEpochMs;
    }

    private final MinecraftFileManager fileManager;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public InstalledVersionStore(MinecraftFileManager fileManager) {
        this.fileManager = fileManager;
    }

    public void markInstalled(InstallRecord record) throws IOException {
        File versionDir = new File(fileManager.getVersionsDir(), record.versionId);
        if (!versionDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            versionDir.mkdirs();
        }
        File marker = new File(versionDir, MARKER_FILENAME);
        try (FileWriter fw = new FileWriter(marker)) {
            gson.toJson(record, fw);
        }
    }

    public boolean isInstalled(String versionId) {
        File versionDir = new File(fileManager.getVersionsDir(), versionId);
        File jar = new File(versionDir, versionId + ".jar");
        File marker = new File(versionDir, MARKER_FILENAME);
        File json = new File(versionDir, versionId + ".json");
        return jar.exists() && json.exists() && marker.exists();
    }

    public Set<String> getInstalledVersionIds() {
        Set<String> ids = new HashSet<>();
        File versionsDir = fileManager.getVersionsDir();
        File[] dirs = versionsDir.listFiles();
        if (dirs == null) return ids;
        for (File d : dirs) {
            if (d.isDirectory() && isInstalled(d.getName())) {
                ids.add(d.getName());
            }
        }
        return ids;
    }

    public InstallRecord readRecord(String versionId) {
        File marker = new File(new File(fileManager.getVersionsDir(), versionId), MARKER_FILENAME);
        if (!marker.exists()) return null;
        try (FileReader reader = new FileReader(marker)) {
            return gson.fromJson(reader, InstallRecord.class);
        } catch (IOException ignored) {
            return null;
        }
    }
}
