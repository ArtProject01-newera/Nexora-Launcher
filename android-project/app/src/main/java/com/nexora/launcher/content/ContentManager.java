package com.nexora.launcher.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nexora.launcher.files.MinecraftFileManager;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Manages Mods (.jar), Resource Packs (.zip), and Shader Packs (.zip) inside the
 * exact .minecraft directory used by the NEXORA Minecraft Java runtime.
 * Supports automatic folder scanning, SAF/file import with archive validation and
 * duplicate avoidance, metadata & version compatibility detection, enable/disable
 * (.disabled suffix), deletion, and official Modrinth HTTPS downloads verified by SHA-512.
 */
public class ContentManager {

    public enum Category {
        MOD("mods", ".jar", "Mods"),
        RESOURCE_PACK("resourcepacks", ".zip", "Resource Packs"),
        SHADER_PACK("shaderpacks", ".zip", "Shaders");

        public final String folderName;
        public final String extension;
        public final String label;

        Category(String folderName, String extension, String label) {
            this.folderName = folderName;
            this.extension = extension;
            this.label = label;
        }
    }

    public interface DownloadProgressListener {
        void onProgress(long bytesRead, long totalBytes);
    }

    public static class ContentItem {
        public final File file;
        public final String displayName;
        public final long sizeBytes;
        public final boolean enabled;
        public final String detectedLoader;
        public final String detectedMcVersion;
        public final boolean validArchive;
        public final String validationMessage;
        public final boolean compatibleWithTarget;

        public ContentItem(File file, String displayName, long sizeBytes, boolean enabled) {
            this(file, displayName, sizeBytes, enabled, "", "", true, "", true);
        }

        public ContentItem(
                File file,
                String displayName,
                long sizeBytes,
                boolean enabled,
                String detectedLoader,
                String detectedMcVersion,
                boolean validArchive,
                String validationMessage,
                boolean compatibleWithTarget
        ) {
            this.file = file;
            this.displayName = displayName;
            this.sizeBytes = sizeBytes;
            this.enabled = enabled;
            this.detectedLoader = detectedLoader != null ? detectedLoader : "";
            this.detectedMcVersion = detectedMcVersion != null ? detectedMcVersion : "";
            this.validArchive = validArchive;
            this.validationMessage = validationMessage != null ? validationMessage : "";
            this.compatibleWithTarget = compatibleWithTarget;
        }
    }

    public static class ArchiveInfo {
        public final boolean validZip;
        public final boolean categoryStructureValid;
        public final String detectedLoader;
        public final String detectedMcVersion;
        public final String message;

        public ArchiveInfo(
                boolean validZip,
                boolean categoryStructureValid,
                String detectedLoader,
                String detectedMcVersion,
                String message
        ) {
            this.validZip = validZip;
            this.categoryStructureValid = categoryStructureValid;
            this.detectedLoader = detectedLoader != null ? detectedLoader : "";
            this.detectedMcVersion = detectedMcVersion != null ? detectedMcVersion : "";
            this.message = message != null ? message : "";
        }
    }

    private static final String DISABLED_SUFFIX = ".disabled";
    private static final long MAX_IMPORT_BYTES = 512L * 1024L * 1024L; // 512 MB safety cap
    private static final int MAX_METADATA_READ_BYTES = 128 * 1024; // 128 KB max metadata read
    private static final Pattern MC_SEMVER_PATTERN = Pattern.compile("(\\d+\\.\\d+(?:\\.\\d+)?)");

    private static final Set<String> ALLOWED_MODRINTH_HOSTS = new HashSet<>(Arrays.asList(
            "api.modrinth.com",
            "cdn.modrinth.com"
    ));

    private final File modsDir;
    private final File resourcePacksDir;
    private final File shaderPacksDir;
    private final OkHttpClient client;

    public ContentManager(MinecraftFileManager fileManager) {
        this(
                fileManager.getModsDir(),
                fileManager.getResourcePacksDir(),
                fileManager.getShaderPacksDir()
        );
    }

    public ContentManager(File modsDir, File resourcePacksDir, File shaderPacksDir) {
        this.modsDir = modsDir;
        this.resourcePacksDir = resourcePacksDir;
        this.shaderPacksDir = shaderPacksDir;
        this.client = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .addNetworkInterceptor(chain -> {
                    Request req = chain.request();
                    if (!isOfficialModrinthUrl(req.url().toString())) {
                        throw new SecurityException("Blocked redirect to non-Modrinth host: " + req.url());
                    }
                    return chain.proceed(req);
                })
                .build();
    }

    public static boolean isOfficialModrinthUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            URI uri = URI.create(rawUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            return host != null && ALLOWED_MODRINTH_HOSTS.contains(host.toLowerCase(Locale.US));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public File getCategoryDir(Category category) {
        if (category == Category.MOD) return modsDir;
        if (category == Category.RESOURCE_PACK) return resourcePacksDir;
        return shaderPacksDir;
    }

    public void ensureCategoryDir(Category category) throws IOException {
        File dir = getCategoryDir(category);
        if (!dir.exists() && !dir.mkdirs() && !dir.exists()) {
            throw new IOException("Cannot create folder: " + dir.getAbsolutePath());
        }
    }

    public List<ContentItem> list(Category category) {
        return list(category, null);
    }

    public List<ContentItem> list(Category category, String targetMcVersion) {
        File dir = getCategoryDir(category);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File[] files = dir.listFiles();
        if (files == null) return Collections.emptyList();

        String baseTargetMc = extractBaseMcVersion(targetMcVersion);
        List<ContentItem> items = new ArrayList<>();
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName();
            if (name.startsWith(".") || name.toLowerCase(Locale.US).endsWith(".part")
                    || name.toLowerCase(Locale.US).endsWith(".tmp")) {
                continue;
            }
            String lowerName = name.toLowerCase(Locale.US);
            boolean disabled = lowerName.endsWith(DISABLED_SUFFIX);
            String activeName = disabled ? name.substring(0, name.length() - DISABLED_SUFFIX.length()) : name;
            if (!activeName.toLowerCase(Locale.US).endsWith(category.extension)) continue;

            ArchiveInfo info = inspectArchive(category, f);
            boolean compat = isVersionCompatible(info.detectedMcVersion, baseTargetMc);
            items.add(new ContentItem(
                    f,
                    activeName,
                    f.length(),
                    !disabled,
                    info.detectedLoader,
                    info.detectedMcVersion,
                    info.validZip,
                    info.message,
                    compat
            ));
        }
        Collections.sort(items, Comparator.comparing(a -> a.displayName.toLowerCase(Locale.US)));
        return items;
    }

    public boolean hasInstalledFile(Category category, String filename) {
        if (filename == null || filename.trim().isEmpty()) return false;
        String safe = sanitizeFilename(filename);
        File dir = getCategoryDir(category);
        File[] files = dir.listFiles();
        if (files == null) return false;
        String targetLower = safe.toLowerCase(Locale.US);
        for (File f : files) {
            if (!f.isFile()) continue;
            String n = f.getName().toLowerCase(Locale.US);
            if (n.equals(targetLower) || n.equals(targetLower + DISABLED_SUFFIX)) {
                return true;
            }
        }
        return false;
    }

    public boolean toggleEnabled(Category category, ContentItem item) throws IOException {
        if (item == null || item.file == null) return false;
        File dir = getCategoryDir(category);
        ensureCategoryDir(category);
        assertConfined(dir, item.file);
        if (!item.file.exists()) {
            throw new IOException("File no longer exists: " + item.displayName);
        }
        String targetName = item.enabled ? item.displayName + DISABLED_SUFFIX : item.displayName;
        File target = new File(dir, targetName);
        assertConfined(dir, target);
        if (target.exists() && !target.getCanonicalPath().equals(item.file.getCanonicalPath())) {
            throw new IOException("A file named \"" + targetName + "\" already exists.");
        }
        if (item.file.renameTo(target)) {
            return true;
        }
        throw new IOException("Could not rename " + item.file.getName() + " to " + targetName);
    }

    public boolean delete(Category category, ContentItem item) throws IOException {
        if (item == null || item.file == null) return false;
        File dir = getCategoryDir(category);
        assertConfined(dir, item.file);
        if (!item.file.exists()) {
            return true;
        }
        return item.file.delete();
    }

    /**
     * Imports a local file into the category's Minecraft directory with full validation
     * and automatic duplicate filename resolution.
     */
    public ContentItem importFromFile(Category category, File sourceFile) throws IOException {
        if (sourceFile == null || !sourceFile.isFile()) {
            throw new IOException("Selected file does not exist or is unreadable.");
        }
        try (InputStream in = new BufferedInputStream(new FileInputStream(sourceFile))) {
            return importFromStream(category, sourceFile.getName(), in);
        }
    }

    /**
     * Imports a content archive from a ContentResolver / InputStream (Android SAF) into the
     * target Minecraft directory. Validates extension, non-empty size, ZIP integrity, and
     * category structure (mods/resourcepacks/shaderpacks), avoiding filename collisions.
     */
    public ContentItem importFromStream(
            Category category,
            String originalFilename,
            InputStream inputStream
    ) throws IOException {
        return importFromStream(category, originalFilename, inputStream, null);
    }

    public ContentItem importFromStream(
            Category category,
            String originalFilename,
            InputStream inputStream,
            String targetMcVersion
    ) throws IOException {
        if (inputStream == null) {
            throw new IOException("Cannot read selected file stream.");
        }
        String sanitized = sanitizeFilename(originalFilename);
        // Strip accidental trailing .disabled if user imports a disabled backup
        if (sanitized.toLowerCase(Locale.US).endsWith(DISABLED_SUFFIX)) {
            sanitized = sanitized.substring(0, sanitized.length() - DISABLED_SUFFIX.length());
        }
        if (!sanitized.toLowerCase(Locale.US).endsWith(category.extension)) {
            throw new IOException(
                    "Invalid file type for " + category.label
                            + ". Expected a " + category.extension + " file, got: " + sanitized
            );
        }

        ensureCategoryDir(category);
        File dir = getCategoryDir(category);
        File tempPart = new File(dir, ".import_" + System.nanoTime() + ".part");
        assertConfined(dir, tempPart);

        try {
            long totalRead = 0L;
            try (FileOutputStream out = new FileOutputStream(tempPart)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = inputStream.read(buf)) != -1) {
                    totalRead += n;
                    if (totalRead > MAX_IMPORT_BYTES) {
                        throw new IOException("File exceeds maximum allowed size (512 MB).");
                    }
                    out.write(buf, 0, n);
                }
                out.flush();
            }

            if (totalRead <= 0L) {
                throw new IOException("Selected file is empty (0 bytes): " + sanitized);
            }

            ArchiveInfo info = inspectArchive(category, tempPart);
            if (!info.validZip) {
                throw new IOException("Invalid or corrupted archive (" + sanitized + "): " + info.message);
            }
            if (!info.categoryStructureValid) {
                throw new IOException(info.message);
            }

            File target = resolveUniqueFile(dir, sanitized);
            assertConfined(dir, target);
            moveTempToTarget(tempPart, target);

            String baseTargetMc = extractBaseMcVersion(targetMcVersion);
            boolean compat = isVersionCompatible(info.detectedMcVersion, baseTargetMc);
            return new ContentItem(
                    target,
                    target.getName(),
                    target.length(),
                    true,
                    info.detectedLoader,
                    info.detectedMcVersion,
                    true,
                    info.message,
                    compat
            );
        } finally {
            if (tempPart.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempPart.delete();
            }
        }
    }

    public File installFromModrinth(
            Category category,
            String filename,
            String httpsCdnUrl,
            String expectedSha512
    ) throws IOException {
        return installFromModrinth(category, filename, httpsCdnUrl, expectedSha512, null);
    }

    public File installFromModrinth(
            Category category,
            String filename,
            String httpsCdnUrl,
            String expectedSha512,
            DownloadProgressListener progressListener
    ) throws IOException {
        if (!isOfficialModrinthUrl(httpsCdnUrl)) {
            throw new SecurityException("Blocked non-Modrinth download URL: " + httpsCdnUrl);
        }
        String safeName = sanitizeFilename(filename);
        if (!safeName.toLowerCase(Locale.US).endsWith(category.extension)) {
            throw new IOException("Downloaded file does not match " + category.extension + ": " + safeName);
        }
        ensureCategoryDir(category);
        File dir = getCategoryDir(category);
        File target = new File(dir, safeName);
        assertConfined(dir, target);
        File tempPart = new File(dir, ".dl_" + System.nanoTime() + ".part");
        assertConfined(dir, tempPart);

        try {
            Request req = new Request.Builder()
                    .url(httpsCdnUrl)
                    .header("User-Agent", ModrinthClient.USER_AGENT)
                    .get()
                    .build();
            try (Response res = client.newCall(req).execute()) {
                if (!res.isSuccessful() || res.body() == null) {
                    throw new IOException("Modrinth download failed: HTTP " + res.code());
                }
                long contentLength = res.body().contentLength();
                long totalRead = 0L;
                try (InputStream in = res.body().byteStream();
                     FileOutputStream out = new FileOutputStream(tempPart)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        totalRead += n;
                        if (totalRead > MAX_IMPORT_BYTES) {
                            throw new IOException("Downloaded file exceeds 512 MB safety limit.");
                        }
                        out.write(buf, 0, n);
                        if (progressListener != null) {
                            progressListener.onProgress(totalRead, contentLength);
                        }
                    }
                    out.flush();
                }
                if (totalRead <= 0L) {
                    throw new IOException("Modrinth returned an empty file for " + safeName);
                }
            }
            if (expectedSha512 != null && !expectedSha512.isEmpty()) {
                String actual = computeSha512(tempPart);
                if (!expectedSha512.equalsIgnoreCase(actual)) {
                    throw new IOException("SHA-512 verification failed for " + safeName);
                }
            }
            ArchiveInfo info = inspectArchive(category, tempPart);
            if (!info.validZip) {
                throw new IOException("Downloaded archive is invalid or corrupted: " + safeName);
            }
            // If a disabled copy with the same name exists, remove it so the fresh install is enabled
            File disabledPeer = new File(dir, safeName + DISABLED_SUFFIX);
            if (disabledPeer.exists()) {
                //noinspection ResultOfMethodCallIgnored
                disabledPeer.delete();
            }
            if (target.exists() && !target.delete()) {
                throw new IOException("Unable to overwrite existing file: " + safeName);
            }
            moveTempToTarget(tempPart, target);
            return target;
        } finally {
            if (tempPart.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempPart.delete();
            }
        }
    }

    /**
     * Inspects a .jar or .zip archive to verify ZIP integrity and extract loader / MC version hints.
     */
    public static ArchiveInfo inspectArchive(Category category, File file) {
        if (file == null || !file.isFile() || file.length() < 22) {
            return new ArchiveInfo(false, false, "", "", "File is empty or truncated");
        }
        if (!hasZipSignature(file)) {
            return new ArchiveInfo(false, false, "", "", "Not a valid ZIP/JAR archive");
        }
        try (ZipFile zip = new ZipFile(file)) {
            if (category == Category.MOD) {
                return inspectModJar(zip);
            } else if (category == Category.RESOURCE_PACK) {
                return inspectResourcePackZip(zip);
            } else {
                return inspectShaderPackZip(zip);
            }
        } catch (IOException e) {
            return new ArchiveInfo(false, false, "", "", "Corrupted archive: " + e.getMessage());
        }
    }

    private static ArchiveInfo inspectModJar(ZipFile zip) {
        ZipEntry fabricEntry = zip.getEntry("fabric.mod.json");
        ZipEntry quiltEntry = zip.getEntry("quilt.mod.json");
        ZipEntry neoforgeEntry = zip.getEntry("META-INF/neoforge.mods.toml");
        ZipEntry forgeEntry = zip.getEntry("META-INF/mods.toml");
        ZipEntry legacyForgeEntry = zip.getEntry("mcmod.info");

        if (quiltEntry != null) {
            String mcVer = parseQuiltMcVersion(readEntryText(zip, quiltEntry));
            return new ArchiveInfo(true, true, "Quilt", mcVer, "");
        }
        if (fabricEntry != null) {
            String mcVer = parseFabricMcVersion(readEntryText(zip, fabricEntry));
            return new ArchiveInfo(true, true, "Fabric", mcVer, "");
        }
        if (neoforgeEntry != null) {
            String mcVer = parseModsTomlMcVersion(readEntryText(zip, neoforgeEntry));
            return new ArchiveInfo(true, true, "NeoForge", mcVer, "");
        }
        if (forgeEntry != null) {
            String mcVer = parseModsTomlMcVersion(readEntryText(zip, forgeEntry));
            return new ArchiveInfo(true, true, "Forge", mcVer, "");
        }
        if (legacyForgeEntry != null) {
            String mcVer = parseLegacyMcModInfoVersion(readEntryText(zip, legacyForgeEntry));
            return new ArchiveInfo(true, true, "Forge", mcVer, "");
        }
        // Valid JAR without a standard mod descriptor (e.g., library/coremod/Java agent)
        ZipEntry manifest = zip.getEntry("META-INF/MANIFEST.MF");
        if (manifest != null) {
            return new ArchiveInfo(true, true, "JAR Mod", "", "No fabric/quilt/forge metadata found");
        }
        return new ArchiveInfo(true, true, "JAR", "", "Warning: no mod descriptor inside .jar");
    }

    private static ArchiveInfo inspectResourcePackZip(ZipFile zip) {
        ZipEntry mcmeta = findEntryCaseInsensitive(zip, "pack.mcmeta");
        if (mcmeta != null) {
            String mcVer = parsePackMcMetaVersion(readEntryText(zip, mcmeta));
            return new ArchiveInfo(true, true, "Resource Pack", mcVer, "");
        }
        if (hasNestedEntry(zip, "pack.mcmeta")) {
            return new ArchiveInfo(
                    true,
                    false,
                    "Resource Pack",
                    "",
                    "pack.mcmeta is inside a subfolder. Re-zip the pack contents directly."
            );
        }
        return new ArchiveInfo(
                true,
                false,
                "",
                "",
                "Invalid resource pack: missing pack.mcmeta at archive root."
        );
    }

    private static ArchiveInfo inspectShaderPackZip(ZipFile zip) {
        boolean hasShadersDir = false;
        boolean hasShadersProps = false;
        boolean hasNestedShaders = false;
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            String n = entries.nextElement().getName().replace('\\', '/');
            String lower = n.toLowerCase(Locale.US);
            if (lower.startsWith("shaders/") || lower.equals("shaders")) {
                hasShadersDir = true;
                break;
            }
            if (lower.equals("shaders.properties") || lower.endsWith("/shaders.properties")) {
                if (!lower.contains("/")) {
                    hasShadersProps = true;
                } else {
                    hasNestedShaders = true;
                }
            }
            if (lower.contains("/shaders/")) {
                hasNestedShaders = true;
            }
        }
        if (hasShadersDir || hasShadersProps) {
            return new ArchiveInfo(true, true, "Shader Pack", "", "");
        }
        if (hasNestedShaders) {
            return new ArchiveInfo(
                    true,
                    true,
                    "Shader Pack",
                    "",
                    "Note: shaders folder is nested inside a subfolder."
            );
        }
        return new ArchiveInfo(
                true,
                false,
                "",
                "",
                "Invalid shader pack: missing shaders/ folder inside .zip archive."
        );
    }

    private static String parseFabricMcVersion(String json) {
        if (json == null || json.isEmpty()) return "";
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("depends") && root.get("depends").isJsonObject()) {
                JsonObject depends = root.getAsJsonObject("depends");
                if (depends.has("minecraft")) {
                    JsonElement mc = depends.get("minecraft");
                    if (mc.isJsonPrimitive()) return mc.getAsString();
                    if (mc.isJsonArray() && mc.getAsJsonArray().size() > 0) {
                        return mc.getAsJsonArray().get(0).getAsString();
                    }
                }
            }
        } catch (Exception ignored) {
            // Best-effort metadata parse
        }
        return "";
    }

    private static String parseQuiltMcVersion(String json) {
        if (json == null || json.isEmpty()) return "";
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("quilt_loader") && root.get("quilt_loader").isJsonObject()) {
                JsonObject ql = root.getAsJsonObject("quilt_loader");
                if (ql.has("depends") && ql.get("depends").isJsonArray()) {
                    for (JsonElement el : ql.getAsJsonArray("depends")) {
                        if (!el.isJsonObject()) continue;
                        JsonObject dep = el.getAsJsonObject();
                        if (dep.has("id") && "minecraft".equals(dep.get("id").getAsString())
                                && dep.has("versions")) {
                            JsonElement v = dep.get("versions");
                            if (v.isJsonPrimitive()) return v.getAsString();
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Best-effort metadata parse
        }
        return "";
    }

    private static String parseModsTomlMcVersion(String toml) {
        if (toml == null || toml.isEmpty()) return "";
        Pattern p = Pattern.compile(
                "modId\\s*=\\s*[\"']minecraft[\"'][\\s\\S]{0,240}?versionRange\\s*=\\s*[\"']([^\"']+)[\"']",
                Pattern.CASE_INSENSITIVE
        );
        Matcher m = p.matcher(toml);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String parseLegacyMcModInfoVersion(String json) {
        if (json == null || json.isEmpty()) return "";
        try {
            JsonElement el = JsonParser.parseString(json);
            JsonObject obj = null;
            if (el.isJsonArray() && el.getAsJsonArray().size() > 0 && el.getAsJsonArray().get(0).isJsonObject()) {
                obj = el.getAsJsonArray().get(0).getAsJsonObject();
            } else if (el.isJsonObject()) {
                JsonObject root = el.getAsJsonObject();
                if (root.has("modList") && root.get("modList").isJsonArray()
                        && root.getAsJsonArray("modList").size() > 0) {
                    obj = root.getAsJsonArray("modList").get(0).getAsJsonObject();
                } else {
                    obj = root;
                }
            }
            if (obj != null && obj.has("mcversion") && obj.get("mcversion").isJsonPrimitive()) {
                return obj.get("mcversion").getAsString();
            }
        } catch (Exception ignored) {
            // Best-effort metadata parse
        }
        return "";
    }

    private static String parsePackMcMetaVersion(String json) {
        if (json == null || json.isEmpty()) return "";
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("pack") && root.get("pack").isJsonObject()) {
                JsonObject pack = root.getAsJsonObject("pack");
                if (pack.has("pack_format") && pack.get("pack_format").isJsonPrimitive()) {
                    int fmt = pack.get("pack_format").getAsInt();
                    return mapPackFormatToMcVersion(fmt);
                }
            }
        } catch (Exception ignored) {
            // Best-effort metadata parse
        }
        return "";
    }

    public static String mapPackFormatToMcVersion(int packFormat) {
        switch (packFormat) {
            case 1: return "1.6–1.8";
            case 2: return "1.9–1.10";
            case 3: return "1.11–1.12";
            case 4: return "1.13–1.14";
            case 5: return "1.15–1.16.1";
            case 6: return "1.16.2–1.16.5";
            case 7: return "1.17–1.17.1";
            case 8: return "1.18–1.18.2";
            case 9: return "1.19–1.19.2";
            case 12: return "1.19.3";
            case 13: return "1.19.4";
            case 15: return "1.20–1.20.1";
            case 18: return "1.20.2";
            case 22: return "1.20.3–1.20.4";
            case 32: return "1.20.5–1.20.6";
            case 34: return "1.21–1.21.1";
            case 42: return "1.21.2–1.21.3";
            case 46: return "1.21.4";
            case 55: return "1.21.5";
            default: return "fmt " + packFormat;
        }
    }

    /**
     * Strips loader profile prefixes/suffixes (e.g., fabric-loader-0.16.9-1.21.4 -> 1.21.4)
     * so Modrinth API filters and compatibility badges match the base Minecraft version.
     */
    public static String extractBaseMcVersion(String versionId) {
        if (versionId == null) return "";
        String trimmed = versionId.trim();
        if (trimmed.isEmpty()) return "";
        // Match the last Minecraft version token if prefixed by fabric/quilt/forge
        String lower = trimmed.toLowerCase(Locale.US);
        if (lower.startsWith("fabric-loader-") || lower.startsWith("quilt-loader-")) {
            int dash = trimmed.lastIndexOf('-');
            if (dash > 0 && dash < trimmed.length() - 1) {
                return trimmed.substring(dash + 1);
            }
        }
        if (lower.startsWith("forge-")) {
            Matcher m = MC_SEMVER_PATTERN.matcher(trimmed);
            if (m.find()) {
                return m.group(1);
            }
        }
        Matcher m = MC_SEMVER_PATTERN.matcher(trimmed);
        return m.find() ? m.group(1) : trimmed;
    }

    /**
     * Lightweight compatibility check between a detected mod/pack version constraint
     * and the currently selected Minecraft version. Returns true when unknown/wildcard.
     */
    public static boolean isVersionCompatible(String detectedConstraint, String targetMcVersion) {
        if (detectedConstraint == null || detectedConstraint.trim().isEmpty()) return true;
        if (targetMcVersion == null || targetMcVersion.trim().isEmpty()) return true;
        String c = detectedConstraint.trim();
        if ("*".equals(c) || c.startsWith("fmt ")) return true;
        String target = extractBaseMcVersion(targetMcVersion);
        if (target.isEmpty() || !Character.isDigit(target.charAt(0))) return true;
        if (c.contains(target)) return true;

        // Handle "1.21–1.21.1" or ">=1.21" or "~1.21.4" or "[1.20.1,1.21)"
        String[] targetParts = target.split("\\.");
        if (targetParts.length >= 2) {
            String targetMinor = targetParts[0] + "." + targetParts[1];
            if (c.startsWith(">=")) {
                String minVer = firstVersionToken(c.substring(2));
                return minVer.isEmpty() || compareVersions(target, minVer) >= 0;
            }
            if (c.startsWith("~") || c.endsWith(".x")) {
                return c.contains(targetMinor);
            }
            if (c.contains("–") || c.contains("-")) {
                String[] range = c.split("[–-]");
                if (range.length == 2) {
                    String lo = firstVersionToken(range[0]);
                    String hi = firstVersionToken(range[1]);
                    if (!lo.isEmpty() && !hi.isEmpty()) {
                        return compareVersions(target, lo) >= 0 && compareVersions(target, hi) <= 0;
                    }
                }
            }
            if (c.startsWith("[") || c.startsWith("(")) {
                String inner = c.replace("[", "").replace("]", "").replace("(", "").replace(")", "");
                String[] bounds = inner.split(",");
                String lo = bounds.length > 0 ? firstVersionToken(bounds[0]) : "";
                String hi = bounds.length > 1 ? firstVersionToken(bounds[1]) : "";
                boolean okLo = lo.isEmpty() || compareVersions(target, lo) >= 0;
                boolean okHi = hi.isEmpty() || compareVersions(target, hi) <= 0;
                return okLo && okHi;
            }
            return c.contains(targetMinor);
        }
        return true;
    }

    private static String firstVersionToken(String s) {
        if (s == null) return "";
        Matcher m = MC_SEMVER_PATTERN.matcher(s);
        return m.find() ? m.group(1) : "";
    }

    private static int compareVersions(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length ? safeParseInt(pa[i]) : 0;
            int vb = i < pb.length ? safeParseInt(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    private static int safeParseInt(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static ZipEntry findEntryCaseInsensitive(ZipFile zip, String exactPath) {
        ZipEntry direct = zip.getEntry(exactPath);
        if (direct != null) return direct;
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            if (entry.getName().equalsIgnoreCase(exactPath)) {
                return entry;
            }
        }
        return null;
    }

    private static boolean hasNestedEntry(ZipFile zip, String filename) {
        String suffix = "/" + filename.toLowerCase(Locale.US);
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            String n = entries.nextElement().getName().replace('\\', '/').toLowerCase(Locale.US);
            if (n.endsWith(suffix)) return true;
        }
        return false;
    }

    private static String readEntryText(ZipFile zip, ZipEntry entry) {
        try (InputStream in = zip.getInputStream(entry);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > MAX_METADATA_READ_BYTES) break;
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static boolean hasZipSignature(File file) {
        byte[] header = new byte[4];
        try (FileInputStream fis = new FileInputStream(file)) {
            int read = fis.read(header);
            if (read < 4) return false;
            return header[0] == 'P' && header[1] == 'K'
                    && ((header[2] == 3 && header[3] == 4)
                    || (header[2] == 5 && header[3] == 6)
                    || (header[2] == 7 && header[3] == 8));
        } catch (IOException e) {
            return false;
        }
    }

    public static String sanitizeFilename(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "imported_file";
        }
        String normalized = raw.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        String base = slash >= 0 ? normalized.substring(slash + 1) : normalized;
        base = base.replace("..", "_").replaceAll("[\\p{Cntrl}:*?\"<>|]", "_").trim();
        if (base.isEmpty() || ".".equals(base)) {
            return "imported_file";
        }
        return base;
    }

    public static File resolveUniqueFile(File dir, String desiredName) {
        File candidate = new File(dir, desiredName);
        File disabledCandidate = new File(dir, desiredName + DISABLED_SUFFIX);
        if (!candidate.exists() && !disabledCandidate.exists()) {
            return candidate;
        }
        int dot = desiredName.lastIndexOf('.');
        String stem = dot > 0 ? desiredName.substring(0, dot) : desiredName;
        String ext = dot > 0 ? desiredName.substring(dot) : "";
        int index = 1;
        while (index < 1000) {
            String nextName = stem + " (" + index + ")" + ext;
            File next = new File(dir, nextName);
            File nextDisabled = new File(dir, nextName + DISABLED_SUFFIX);
            if (!next.exists() && !nextDisabled.exists()) {
                return next;
            }
            index++;
        }
        return new File(dir, stem + "_" + System.currentTimeMillis() + ext);
    }

    private static void moveTempToTarget(File tempPart, File target) throws IOException {
        if (tempPart.renameTo(target)) {
            return;
        }
        try (FileInputStream in = new FileInputStream(tempPart);
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
        }
    }

    public static String formatFileSize(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024f);
        }
        return String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f));
    }

    private void assertConfined(File baseDir, File candidate) throws IOException {
        String basePath = baseDir.getCanonicalPath() + File.separator;
        String targetPath = candidate.getCanonicalPath();
        if (!targetPath.startsWith(basePath)) {
            throw new SecurityException("Path traversal blocked: " + candidate.getName());
        }
    }

    public static String computeSha512(File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-512");
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = fis.read(buf)) != -1) {
                    md.update(buf, 0, n);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-512 unavailable on platform", e);
        }
    }
}
