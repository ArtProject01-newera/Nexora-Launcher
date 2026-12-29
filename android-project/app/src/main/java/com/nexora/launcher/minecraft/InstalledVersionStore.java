package com.nexora.launcher.minecraft;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.nexora.launcher.files.MinecraftFileManager;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Tracks genuinely installed Minecraft versions and Fabric/Quilt/Forge loader profiles
 * on disk using completion markers paired with required JAR/JSON presence.
 */
public class InstalledVersionStore {

    public static final String MARKER_FILENAME = "installed.marker.json";

    public static class InstallRecord {
        public String versionId;
        public String clientSha1;
        public String loaderType;
        public String baseMcVersion;
        public int javaMajor;
        public int librariesVerified;
        public int assetsVerified;
        public boolean loggingConfigInstalled;
        public long installedAtEpochMs;
    }

    public static class LoaderProfileInfo {
        public final String profileId;
        public final String loaderType; // "FABRIC", "QUILT", "FORGE"
        public final String baseMcVersion;
        public final File profileDir;
        public final boolean fullyReady;

        public LoaderProfileInfo(
                String profileId,
                String loaderType,
                String baseMcVersion,
                File profileDir,
                boolean fullyReady
        ) {
            this.profileId = profileId;
            this.loaderType = loaderType;
            this.baseMcVersion = baseMcVersion;
            this.profileDir = profileDir;
            this.fullyReady = fullyReady;
        }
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

    public boolean isLoaderProfileInstalled(String profileId) {
        if (profileId == null || profileId.trim().isEmpty()) return false;
        File dir = new File(fileManager.getVersionsDir(), profileId);
        if (!dir.isDirectory()) return false;
        String lower = profileId.toLowerCase(Locale.US);
        if (lower.startsWith("fabric-loader-") || lower.startsWith("quilt-loader-")) {
            return new File(dir, profileId + ".json").isFile();
        }
        if (lower.startsWith("forge-")) {
            File vJson = new File(dir, "version.json");
            File ipJson = new File(dir, "install_profile.json");
            return vJson.isFile() || ipJson.isFile();
        }
        return false;
    }

    public List<LoaderProfileInfo> getInstalledLoaderProfiles() {
        File versionsDir = fileManager.getVersionsDir();
        File[] dirs = versionsDir.listFiles();
        if (dirs == null) return Collections.emptyList();

        List<LoaderProfileInfo> out = new ArrayList<>();
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            String name = d.getName();
            if (!isLoaderProfileInstalled(name)) continue;
            String lower = name.toLowerCase(Locale.US);
            String type;
            if (lower.startsWith("fabric-loader-")) {
                type = "FABRIC";
            } else if (lower.startsWith("quilt-loader-")) {
                type = "QUILT";
            } else if (lower.startsWith("forge-")) {
                type = "FORGE";
            } else {
                continue;
            }
            InstallRecord rec = readRecord(name);
            String baseMc = (rec != null && rec.baseMcVersion != null && !rec.baseMcVersion.isEmpty())
                    ? rec.baseMcVersion
                    : com.nexora.launcher.content.ContentManager.extractBaseMcVersion(name);
            boolean ready = !"FORGE".equals(type) || new File(d, "version.json").isFile();
            out.add(new LoaderProfileInfo(name, type, baseMc, d, ready));
        }
        Collections.sort(out, Comparator.comparing(a -> a.profileId.toLowerCase(Locale.US)));
        return out;
    }

    public List<LoaderProfileInfo> getInstalledLoaderProfilesForVersion(String mcVersion) {
        String base = com.nexora.launcher.content.ContentManager.extractBaseMcVersion(mcVersion);
        if (base == null || base.isEmpty()) return Collections.emptyList();
        List<LoaderProfileInfo> all = getInstalledLoaderProfiles();
        List<LoaderProfileInfo> matched = new ArrayList<>();
        for (LoaderProfileInfo info : all) {
            if (base.equals(info.baseMcVersion)) {
                matched.add(info);
            }
        }
        return matched;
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
