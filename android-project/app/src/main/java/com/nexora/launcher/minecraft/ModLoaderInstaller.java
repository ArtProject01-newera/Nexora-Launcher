package com.nexora.launcher.minecraft;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.nexora.launcher.BuildConfig;
import com.nexora.launcher.files.MinecraftFileManager;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Official Fabric, Quilt, and Forge mod loader installers.
 * Uses only official HTTPS origins and enforces zip-slip / host allowlist validation.
 */
public class ModLoaderInstaller {

    public enum LoaderType {
        FABRIC,
        QUILT,
        FORGE
    }

    public interface InstallProgress {
        void onStatus(String message);
    }

    private static final Set<String> ALLOWED_HOSTS = new HashSet<>(Arrays.asList(
            "meta.fabricmc.net",
            "maven.fabricmc.net",
            "meta.quiltmc.org",
            "maven.quiltmc.org",
            "files.minecraftforge.net",
            "maven.minecraftforge.net",
            "libraries.minecraft.net"
    ));

    private final OkHttpClient client;
    private final MinecraftFileManager fileManager;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public ModLoaderInstaller() {
        this(null);
    }

    public ModLoaderInstaller(MinecraftFileManager fileManager) {
        this.fileManager = fileManager;
        this.client = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .addNetworkInterceptor(chain -> {
                    Request req = chain.request();
                    if (!isOfficialLoaderUrl(req.url().toString())) {
                        throw new SecurityException("Blocked redirect to unofficial mod loader host: " + req.url());
                    }
                    return chain.proceed(req);
                })
                .build();
    }

    public static boolean isOfficialLoaderUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            URI uri = URI.create(rawUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            return host != null && ALLOWED_HOSTS.contains(host.toLowerCase());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Converts Maven coordinates (group:artifact:version[:classifier]) into repository relative path.
     */
    public static String mavenCoordToPath(String coord) {
        String[] parts = coord.split(":");
        if (parts.length < 3) {
            throw new IllegalArgumentException("Invalid Maven coordinate: " + coord);
        }
        String groupPath = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version = parts[2];
        String classifier = parts.length >= 4 ? "-" + parts[3] : "";
        return groupPath + "/" + artifact + "/" + version + "/" + artifact + "-" + version + classifier + ".jar";
    }

    public String fetchLatestFabricLoaderVersion(String mcVersion) throws IOException {
        String raw = getString(BuildConfig.FABRIC_META_URL + "/versions/loader/" + mcVersion);
        JsonArray arr = gson.fromJson(raw, JsonArray.class);
        if (arr == null || arr.size() == 0) {
            throw new IOException("No Fabric loader found for Minecraft " + mcVersion);
        }
        return arr.get(0).getAsJsonObject().getAsJsonObject("loader").get("version").getAsString();
    }

    public String fetchLatestQuiltLoaderVersion(String mcVersion) throws IOException {
        String raw = getString(BuildConfig.QUILT_META_URL + "/versions/loader/" + mcVersion);
        JsonArray arr = gson.fromJson(raw, JsonArray.class);
        if (arr == null || arr.size() == 0) {
            throw new IOException("No Quilt loader found for Minecraft " + mcVersion);
        }
        return arr.get(0).getAsJsonObject().getAsJsonObject("loader").get("version").getAsString();
    }

    public String fetchFabricProfileJson(String mcVersion, String loaderVersion) throws IOException {
        return getString(BuildConfig.FABRIC_META_URL + "/versions/loader/" + mcVersion + "/" + loaderVersion + "/profile/json");
    }

    public String fetchQuiltProfileJson(String mcVersion, String loaderVersion) throws IOException {
        return getString(BuildConfig.QUILT_META_URL + "/versions/loader/" + mcVersion + "/" + loaderVersion + "/profile/json");
    }

    public String resolveForgeVersion(String mcVersion) throws IOException {
        JsonObject root = gson.fromJson(getString(BuildConfig.FORGE_PROMO_URL), JsonObject.class);
        if (root == null || !root.has("promos") || root.get("promos").isJsonNull()) {
            throw new IOException("Malformed Forge promotions metadata.");
        }
        JsonObject promos = root.getAsJsonObject("promos");
        String recKey = mcVersion + "-recommended";
        String latestKey = mcVersion + "-latest";
        if (promos.has(recKey)) return promos.get(recKey).getAsString();
        if (promos.has(latestKey)) return promos.get(latestKey).getAsString();
        throw new IOException("No official Forge build listed for Minecraft " + mcVersion);
    }

    public String buildForgeInstallerUrl(String mcVersion, String forgeVersion) {
        return "https://maven.minecraftforge.net/net/minecraftforge/forge/"
                + mcVersion + "-" + forgeVersion + "/forge-" + mcVersion + "-" + forgeVersion + "-installer.jar";
    }

    public File installFabric(String mcVersion, InstallProgress progress) throws IOException {
        requireFileManager();
        String baseMc = com.nexora.launcher.content.ContentManager.extractBaseMcVersion(mcVersion);
        String loaderVer = fetchLatestFabricLoaderVersion(baseMc);
        if (progress != null) progress.onStatus("Resolved Fabric " + loaderVer + " for MC " + baseMc);
        JsonObject profile = gson.fromJson(fetchFabricProfileJson(baseMc, loaderVer), JsonObject.class);
        return saveProfileAndDownloadLibraries(profile, "https://maven.fabricmc.net/", "FABRIC", baseMc, progress);
    }

    public File installQuilt(String mcVersion, InstallProgress progress) throws IOException {
        requireFileManager();
        String baseMc = com.nexora.launcher.content.ContentManager.extractBaseMcVersion(mcVersion);
        String loaderVer = fetchLatestQuiltLoaderVersion(baseMc);
        if (progress != null) progress.onStatus("Resolved Quilt " + loaderVer + " for MC " + baseMc);
        JsonObject profile = gson.fromJson(fetchQuiltProfileJson(baseMc, loaderVer), JsonObject.class);
        return saveProfileAndDownloadLibraries(profile, "https://maven.quiltmc.org/", "QUILT", baseMc, progress);
    }

    /**
     * Downloads the official Forge installer JAR and safely extracts version.json & install_profile.json.
     * Processor execution (--installClient) runs via the configured OpenJDK Mobile Runtime once present.
     */
    public File installForgePackage(String mcVersion, InstallProgress progress) throws IOException {
        requireFileManager();
        String baseMc = com.nexora.launcher.content.ContentManager.extractBaseMcVersion(mcVersion);
        String forgeVer = resolveForgeVersion(baseMc);
        String profileId = "forge-" + baseMc + "-" + forgeVer;
        String installerUrl = buildForgeInstallerUrl(baseMc, forgeVer);
        if (progress != null) progress.onStatus("Downloading official Forge installer " + forgeVer + "...");

        File versionDir = new File(fileManager.getVersionsDir(), profileId);
        if (!versionDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            versionDir.mkdirs();
        }
        File installerJar = new File(versionDir, profileId + "-installer.jar");
        downloadFile(installerUrl, installerJar);

        extractForgeMetadataSafely(installerJar, versionDir);

        InstalledVersionStore.InstallRecord rec = new InstalledVersionStore.InstallRecord();
        rec.versionId = profileId;
        rec.loaderType = "FORGE";
        rec.baseMcVersion = baseMc;
        rec.javaMajor = com.nexora.launcher.runtime.JavaRuntimeManager.recommendJavaMajor(baseMc);
        rec.installedAtEpochMs = System.currentTimeMillis();
        new InstalledVersionStore(fileManager).markInstalled(rec);

        if (progress != null) progress.onStatus("Installed Forge profile " + profileId + " (ready for Java installer execution).");
        return versionDir;
    }

    private File saveProfileAndDownloadLibraries(
            JsonObject profile,
            String defaultMavenBase,
            String loaderType,
            String baseMcVersion,
            InstallProgress progress
    ) throws IOException {
        String id = profile.get("id").getAsString();
        File versionDir = new File(fileManager.getVersionsDir(), id);
        assertConfined(fileManager.getVersionsDir(), versionDir);
        if (!versionDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            versionDir.mkdirs();
        }
        File profileFile = new File(versionDir, id + ".json");
        assertConfined(versionDir, profileFile);
        try (FileWriter fw = new FileWriter(profileFile)) {
            gson.toJson(profile, fw);
        }

        int libCount = 0;
        if (profile.has("libraries")) {
            JsonArray libs = profile.getAsJsonArray("libraries");
            for (JsonElement el : libs) {
                JsonObject lib = el.getAsJsonObject();
                String coord = lib.get("name").getAsString();
                String base = lib.has("url") ? lib.get("url").getAsString() : defaultMavenBase;
                if (!base.endsWith("/")) base = base + "/";
                String relPath = mavenCoordToPath(coord);
                File target = new File(fileManager.getLibrariesDir(), relPath);
                assertConfined(fileManager.getLibrariesDir(), target);
                if (!target.exists()) {
                    if (progress != null) progress.onStatus("Downloading " + target.getName() + "...");
                    downloadFile(base + relPath, target);
                }
                libCount++;
            }
        }
        InstalledVersionStore.InstallRecord rec = new InstalledVersionStore.InstallRecord();
        rec.versionId = id;
        rec.loaderType = loaderType;
        rec.baseMcVersion = baseMcVersion;
        rec.javaMajor = com.nexora.launcher.runtime.JavaRuntimeManager.recommendJavaMajor(baseMcVersion);
        rec.librariesVerified = libCount;
        rec.installedAtEpochMs = System.currentTimeMillis();
        new InstalledVersionStore(fileManager).markInstalled(rec);

        if (progress != null) progress.onStatus("Installed loader profile " + id + " (" + libCount + " libraries).");
        return profileFile;
    }

    private void extractForgeMetadataSafely(File jarFile, File destDir) throws IOException {
        String canonicalDest = destDir.getCanonicalPath() + File.separator;
        byte[] buf = new byte[16384];
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(jarFile)))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if ("version.json".equals(name) || "install_profile.json".equals(name)) {
                    File out = new File(destDir, name);
                    if (!out.getCanonicalPath().startsWith(canonicalDest)) {
                        throw new SecurityException("Blocked zip-slip entry in Forge installer: " + name);
                    }
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int n;
                        while ((n = zis.read(buf)) != -1) {
                            fos.write(buf, 0, n);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }

    private void downloadFile(String url, File target) throws IOException {
        if (!isOfficialLoaderUrl(url)) {
            throw new SecurityException("Blocked unofficial mod loader URL: " + url);
        }
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        Request req = new Request.Builder().url(url).get().build();
        try (Response res = client.newCall(req).execute()) {
            if (!res.isSuccessful() || res.body() == null) {
                throw new IOException("Loader download failed (" + url + "): HTTP " + res.code());
            }
            try (InputStream in = res.body().byteStream();
                 FileOutputStream out = new FileOutputStream(target)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
            }
        }
    }

    private String getString(String url) throws IOException {
        if (!isOfficialLoaderUrl(url)) {
            throw new SecurityException("Blocked unofficial mod loader metadata URL: " + url);
        }
        Request req = new Request.Builder().url(url).get().build();
        try (Response res = client.newCall(req).execute()) {
            if (!res.isSuccessful() || res.body() == null) {
                throw new IOException("Loader metadata request failed (" + url + "): HTTP " + res.code());
            }
            return res.body().string();
        }
    }

    private void assertConfined(File baseDir, File candidate) throws IOException {
        String basePath = baseDir.getCanonicalPath() + File.separator;
        String targetPath = candidate.getCanonicalPath();
        if (!targetPath.startsWith(basePath)) {
            throw new SecurityException("Blocked path traversal in mod loader metadata: " + candidate.getName());
        }
    }

    private void requireFileManager() {
        if (fileManager == null) {
            throw new IllegalStateException("MinecraftFileManager is required to install mod loaders.");
        }
    }
}
