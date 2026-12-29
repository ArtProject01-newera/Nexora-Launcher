package com.nexora.launcher.runtime;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Parser and validator for the centralized component_sources.json download manifest.
 * Strictly enforces HTTPS, official upstream host allowlists, and valid 64-char SHA-256 digests.
 * Pure Java 8 (testable on JVM without Android Context).
 */
public class ComponentDownloadManifest {

    public static final String MANIFEST_FILE = "component_sources.json";
    public static final String MANIFEST_ARM64_FILE = "arm64-v8a.json";
    public static final String MANIFEST_ARMV7_FILE = "armeabi-v7a.json";
    public static final Pattern SHA256_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");

    public static String manifestFileForAbi(String abi) {
        if ("arm64-v8a".equalsIgnoreCase(abi)) return MANIFEST_ARM64_FILE;
        if ("armeabi-v7a".equalsIgnoreCase(abi)) return MANIFEST_ARMV7_FILE;
        return MANIFEST_FILE;
    }

    private static final Set<String> ALLOWED_HOSTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "github.com",
            "release-assets.githubusercontent.com",
            "objects.githubusercontent.com",
            "raw.githubusercontent.com",
            "repo1.maven.org"
    )));

    public static class ArtifactEntry {
        @SerializedName("fileName")
        public String fileName;
        @SerializedName("downloadUrl")
        public String downloadUrl;
        @SerializedName("sha256")
        public String sha256;
        @SerializedName("sizeBytes")
        public long sizeBytes;
    }

    public static class ManifestComponent {
        @SerializedName("id")
        public String id;
        @SerializedName("name")
        public String name;
        @SerializedName("version")
        public String version;
        @SerializedName("supportedAbi")
        public String supportedAbi;
        @SerializedName("archiveFormat")
        public String archiveFormat;
        @SerializedName("archiveName")
        public String archiveName;
        @SerializedName("downloadUrl")
        public String downloadUrl;
        @SerializedName("sha256")
        public String sha256;
        @SerializedName("sizeBytes")
        public long sizeBytes;
        @SerializedName("mandatory")
        public boolean mandatory;
        @SerializedName("minAndroidApi")
        public int minAndroidApi = 21;
        @SerializedName("requiredFiles")
        public List<String> requiredFiles = new ArrayList<>();
        @SerializedName("dependencies")
        public List<String> dependencies = new ArrayList<>();
        @SerializedName("artifacts")
        public List<ArtifactEntry> artifacts = new ArrayList<>();
        @SerializedName("status")
        public String status;
        @SerializedName("sourceNote")
        public String sourceNote;

        public boolean isBlocked() {
            return "blocked".equalsIgnoreCase(status);
        }

        public long getTotalDownloadSizeBytes() {
            if (isBlocked()) return 0L;
            if (artifacts != null && !artifacts.isEmpty()) {
                long total = 0L;
                for (ArtifactEntry a : artifacts) {
                    if (a != null && a.sizeBytes > 0) {
                        total += a.sizeBytes;
                    }
                }
                return total;
            }
            return Math.max(0L, sizeBytes);
        }

        /**
         * Returns the normalized list of download artifacts if this entry is fully verified
         * (non-blocked, valid HTTPS allowlisted URLs, valid 64-hex SHA-256 digests).
         */
        public List<ArtifactEntry> getVerifiedArtifacts() {
            if (isBlocked()) {
                return Collections.emptyList();
            }
            List<ArtifactEntry> result = new ArrayList<>();
            if (artifacts != null && !artifacts.isEmpty()) {
                for (ArtifactEntry a : artifacts) {
                    if (!isValidArtifact(a)) {
                        return Collections.emptyList();
                    }
                    result.add(a);
                }
                return result;
            }
            if (archiveName != null && !archiveName.trim().isEmpty()
                    && isAllowedHttpsUrl(downloadUrl)
                    && isValidSha256(sha256)) {
                ArtifactEntry single = new ArtifactEntry();
                single.fileName = archiveName.trim();
                single.downloadUrl = downloadUrl.trim();
                single.sha256 = sha256.trim().toLowerCase(Locale.US);
                single.sizeBytes = sizeBytes;
                result.add(single);
            }
            return result;
        }

        public boolean hasVerifiedDownload() {
            return !getVerifiedArtifacts().isEmpty();
        }
    }

    public static class RootDocument {
        @SerializedName("schemaVersion")
        public int schemaVersion;
        @SerializedName("targetAbi")
        public String targetAbi;
        @SerializedName("architectureLabel")
        public String architectureLabel;
        @SerializedName("updatedAt")
        public String updatedAt;
        @SerializedName("notes")
        public String notes;
        @SerializedName("components")
        public List<ManifestComponent> components = new ArrayList<>();
    }

    private final RootDocument root;

    private ComponentDownloadManifest(RootDocument root) {
        this.root = root != null ? root : new RootDocument();
    }

    public static ComponentDownloadManifest parse(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new ComponentDownloadManifest(new RootDocument());
        }
        RootDocument doc = new Gson().fromJson(json, RootDocument.class);
        return new ComponentDownloadManifest(doc);
    }

    public String getTargetAbi() {
        return root.targetAbi != null ? root.targetAbi : "";
    }

    public int getSchemaVersion() {
        return root.schemaVersion;
    }

    public String getUpdatedAt() {
        return root.updatedAt != null ? root.updatedAt : "";
    }

    public String getNotes() {
        return root.notes != null ? root.notes : "";
    }

    /**
     * Resolves component entries applicable to the target ABI (exact ABI match preferred over "all").
     */
    public Map<String, ManifestComponent> resolveForAbi(String abi, int androidApiLevel) {
        Map<String, ManifestComponent> resolved = new HashMap<>();
        if (root.components == null) return resolved;

        // First pass: entries with supportedAbi == "all"
        for (ManifestComponent comp : root.components) {
            if (comp == null || comp.id == null || comp.id.trim().isEmpty()) continue;
            if (androidApiLevel > 0 && comp.minAndroidApi > androidApiLevel) continue;
            if ("all".equalsIgnoreCase(comp.supportedAbi)) {
                resolved.put(comp.id, comp);
            }
        }
        // Second pass: exact ABI match overrides "all"
        for (ManifestComponent comp : root.components) {
            if (comp == null || comp.id == null || comp.id.trim().isEmpty()) continue;
            if (androidApiLevel > 0 && comp.minAndroidApi > androidApiLevel) continue;
            if (abi != null && abi.equalsIgnoreCase(comp.supportedAbi)) {
                resolved.put(comp.id, comp);
            }
        }
        return resolved;
    }

    public static boolean isAllowedHttpsUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return false;
        try {
            java.net.URI uri = java.net.URI.create(rawUrl.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null) return false;
            return ALLOWED_HOSTS.contains(host.toLowerCase(Locale.US));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    public static boolean isValidSha256(String sha256) {
        return sha256 != null && SHA256_PATTERN.matcher(sha256.trim()).matches();
    }

    public static boolean isSafeRelativeFileName(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) return false;
        String clean = fileName.trim();
        if (clean.startsWith("/") || clean.startsWith("\\") || clean.contains("\\")) return false;
        String[] parts = clean.split("/");
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part)) return false;
        }
        return true;
    }

    private static boolean isValidArtifact(ArtifactEntry a) {
        return a != null
                && isSafeRelativeFileName(a.fileName)
                && isAllowedHttpsUrl(a.downloadUrl)
                && isValidSha256(a.sha256);
    }
}
