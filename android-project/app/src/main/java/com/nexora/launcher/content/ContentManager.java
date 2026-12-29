package com.nexora.launcher.content;

import com.nexora.launcher.files.MinecraftFileManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Manages Mods (.jar), Resource Packs (.zip), and Shader Packs (.zip) inside scoped storage.
 * Supports listing, enabling/disabling (.disabled suffix), safe deletion, and official
 * Modrinth HTTPS downloads verified by SHA-512.
 */
public class ContentManager {

    public enum Category {
        MOD("mods", ".jar"),
        RESOURCE_PACK("resourcepacks", ".zip"),
        SHADER_PACK("shaderpacks", ".zip");

        public final String folderName;
        public final String extension;

        Category(String folderName, String extension) {
            this.folderName = folderName;
            this.extension = extension;
        }
    }

    public static class ContentItem {
        public final File file;
        public final String displayName;
        public final long sizeBytes;
        public final boolean enabled;

        public ContentItem(File file, String displayName, long sizeBytes, boolean enabled) {
            this.file = file;
            this.displayName = displayName;
            this.sizeBytes = sizeBytes;
            this.enabled = enabled;
        }
    }

    private static final Set<String> ALLOWED_MODRINTH_HOSTS = new HashSet<>(Arrays.asList(
            "api.modrinth.com",
            "cdn.modrinth.com"
    ));

    private final MinecraftFileManager fileManager;
    private final OkHttpClient client;

    public ContentManager(MinecraftFileManager fileManager) {
        this.fileManager = fileManager;
        this.client = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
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
            return host != null && ALLOWED_MODRINTH_HOSTS.contains(host.toLowerCase());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public File getCategoryDir(Category category) {
        if (category == Category.MOD) return fileManager.getModsDir();
        if (category == Category.RESOURCE_PACK) return fileManager.getResourcePacksDir();
        return fileManager.getShaderPacksDir();
    }

    public List<ContentItem> list(Category category) {
        File dir = getCategoryDir(category);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File[] files = dir.listFiles();
        if (files == null) return Collections.emptyList();

        List<ContentItem> items = new ArrayList<>();
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName();
            boolean disabled = name.endsWith(".disabled");
            String activeName = disabled ? name.substring(0, name.length() - ".disabled".length()) : name;
            if (!activeName.endsWith(category.extension)) continue;
            items.add(new ContentItem(f, activeName, f.length(), !disabled));
        }
        Collections.sort(items, Comparator.comparing(a -> a.displayName.toLowerCase()));
        return items;
    }

    public boolean toggleEnabled(Category category, ContentItem item) throws IOException {
        File dir = getCategoryDir(category);
        assertConfined(dir, item.file);
        String targetName = item.enabled ? item.displayName + ".disabled" : item.displayName;
        File target = new File(dir, targetName);
        assertConfined(dir, target);
        return item.file.renameTo(target);
    }

    public boolean delete(Category category, ContentItem item) throws IOException {
        File dir = getCategoryDir(category);
        assertConfined(dir, item.file);
        return item.file.delete();
    }

    public File installFromModrinth(
            Category category,
            String filename,
            String httpsCdnUrl,
            String expectedSha512
    ) throws IOException {
        if (!isOfficialModrinthUrl(httpsCdnUrl)) {
            throw new SecurityException("Blocked non-Modrinth download URL: " + httpsCdnUrl);
        }
        String safeName = new File(filename).getName();
        File dir = getCategoryDir(category);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File target = new File(dir, safeName);
        assertConfined(dir, target);
        File tempPart = new File(dir, safeName + ".part");
        assertConfined(dir, tempPart);

        try {
            Request req = new Request.Builder().url(httpsCdnUrl).get().build();
            try (Response res = client.newCall(req).execute()) {
                if (!res.isSuccessful() || res.body() == null) {
                    throw new IOException("Modrinth download failed: HTTP " + res.code());
                }
                try (InputStream in = res.body().byteStream();
                     FileOutputStream out = new FileOutputStream(tempPart)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                    }
                }
            }
            if (expectedSha512 != null && !expectedSha512.isEmpty()) {
                String actual = computeSha512(tempPart);
                if (!expectedSha512.equalsIgnoreCase(actual)) {
                    throw new IOException("SHA-512 verification failed for " + safeName);
                }
            }
            if (target.exists() && !target.delete()) {
                throw new IOException("Unable to overwrite existing file: " + safeName);
            }
            if (!tempPart.renameTo(target)) {
                throw new IOException("Failed to finalize downloaded file: " + safeName);
            }
            return target;
        } finally {
            if (tempPart.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempPart.delete();
            }
        }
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
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-512 unavailable on platform", e);
        }
    }
}
