package com.nexora.launcher.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nexora.launcher.BuildConfig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Official Modrinth API v2 client for searching and downloading Mods, Resource Packs,
 * and Shader Packs. Strictly restricted to official HTTPS Modrinth origins
 * (api.modrinth.com and cdn.modrinth.com).
 */
public class ModrinthClient {

    public static final String USER_AGENT = "NEXORA-Launcher/0.1.0-alpha (Android; com.nexora.launcher)";
    private static final String DEFAULT_API_BASE = "https://api.modrinth.com/v2";
    private static final int MAX_ICON_BYTES = 2 * 1024 * 1024; // 2 MB cap per project icon

    private static final Set<String> KNOWN_LOADERS = new HashSet<>(Arrays.asList(
            "fabric", "quilt", "forge", "neoforge", "iris", "optifine", "canvas", "liteloader"
    ));

    public static class ProjectSummary {
        public final String projectId;
        public final String slug;
        public final String title;
        public final String description;
        public final String author;
        public final String iconUrl;
        public final long downloads;
        public final String projectType;
        public final List<String> loaders;
        public final List<String> gameVersions;

        public ProjectSummary(
                String projectId,
                String slug,
                String title,
                String description,
                String author,
                String iconUrl,
                long downloads,
                String projectType,
                List<String> loaders,
                List<String> gameVersions
        ) {
            this.projectId = projectId;
            this.slug = slug;
            this.title = title;
            this.description = description;
            this.author = author;
            this.iconUrl = iconUrl;
            this.downloads = downloads;
            this.projectType = projectType;
            this.loaders = loaders != null ? loaders : Collections.emptyList();
            this.gameVersions = gameVersions != null ? gameVersions : Collections.emptyList();
        }

        public String getLatestVersionRange() {
            if (gameVersions.isEmpty()) return "Any";
            if (gameVersions.size() == 1) return gameVersions.get(0);
            return gameVersions.get(gameVersions.size() - 1) + " … " + gameVersions.get(0);
        }

        public String getLoadersLabel() {
            if (loaders.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < loaders.size(); i++) {
                if (i > 0) sb.append(", ");
                String l = loaders.get(i);
                if (!l.isEmpty()) {
                    sb.append(Character.toUpperCase(l.charAt(0)))
                            .append(l.substring(1).toLowerCase(Locale.US));
                }
            }
            return sb.toString();
        }
    }

    public static class ProjectVersionFile {
        public final String versionId;
        public final String versionNumber;
        public final String versionType;
        public final String filename;
        public final String downloadUrl;
        public final long sizeBytes;
        public final String sha512;
        public final List<String> gameVersions;
        public final List<String> loaders;

        public ProjectVersionFile(
                String versionId,
                String versionNumber,
                String versionType,
                String filename,
                String downloadUrl,
                long sizeBytes,
                String sha512,
                List<String> gameVersions,
                List<String> loaders
        ) {
            this.versionId = versionId;
            this.versionNumber = versionNumber;
            this.versionType = versionType;
            this.filename = filename;
            this.downloadUrl = downloadUrl;
            this.sizeBytes = sizeBytes;
            this.sha512 = sha512;
            this.gameVersions = gameVersions != null ? gameVersions : Collections.emptyList();
            this.loaders = loaders != null ? loaders : Collections.emptyList();
        }

        public String getDisplayLabel() {
            StringBuilder sb = new StringBuilder();
            sb.append(versionNumber != null && !versionNumber.isEmpty() ? versionNumber : filename);
            if (!loaders.isEmpty()) {
                sb.append(" · ").append(loaders.get(0));
            }
            if (!gameVersions.isEmpty()) {
                sb.append(" · MC ").append(gameVersions.get(0));
            }
            if (sizeBytes > 0) {
                sb.append(" (").append(ContentManager.formatFileSize(sizeBytes)).append(")");
            }
            return sb.toString();
        }
    }

    private final OkHttpClient client;
    private final String apiBase;

    public ModrinthClient() {
        this(resolveApiBase());
    }

    public ModrinthClient(String apiBase) {
        this.apiBase = (apiBase != null && !apiBase.isEmpty()) ? stripTrailingSlash(apiBase) : DEFAULT_API_BASE;
        this.client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .addNetworkInterceptor(chain -> {
                    Request req = chain.request();
                    if (!ContentManager.isOfficialModrinthUrl(req.url().toString())) {
                        throw new SecurityException("Blocked redirect to non-Modrinth host: " + req.url());
                    }
                    return chain.proceed(req);
                })
                .build();
    }

    private static String resolveApiBase() {
        try {
            String configured = BuildConfig.MODRINTH_API_URL;
            if (configured != null && !configured.trim().isEmpty()) {
                return stripTrailingSlash(configured.trim());
            }
        } catch (Throwable ignored) {
            // Pure JVM unit test fallback
        }
        return DEFAULT_API_BASE;
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public static String projectTypeForCategory(ContentManager.Category category) {
        if (category == ContentManager.Category.MOD) return "mod";
        if (category == ContentManager.Category.RESOURCE_PACK) return "resourcepack";
        return "shader";
    }

    public static String buildFacetsJson(ContentManager.Category category, String mcVersion, String loader) {
        JsonArray outer = new JsonArray();

        JsonArray typeGroup = new JsonArray();
        typeGroup.add("project_type:" + projectTypeForCategory(category));
        outer.add(typeGroup);

        String baseMc = ContentManager.extractBaseMcVersion(mcVersion);
        if (baseMc != null && !baseMc.isEmpty() && Character.isDigit(baseMc.charAt(0))) {
            JsonArray versionGroup = new JsonArray();
            versionGroup.add("versions:" + baseMc);
            outer.add(versionGroup);
        }

        if (category == ContentManager.Category.MOD && loader != null && !loader.trim().isEmpty()
                && !"all".equalsIgnoreCase(loader.trim())) {
            JsonArray loaderGroup = new JsonArray();
            loaderGroup.add("categories:" + loader.trim().toLowerCase(Locale.US));
            outer.add(loaderGroup);
        }

        return outer.toString();
    }

    public List<ProjectSummary> search(
            ContentManager.Category category,
            String query,
            String mcVersion,
            String loader,
            int limit,
            int offset
    ) throws IOException {
        HttpUrl baseUrl = HttpUrl.parse(apiBase + "/search");
        if (baseUrl == null) {
            throw new IOException("Invalid Modrinth API URL.");
        }
        HttpUrl.Builder ub = baseUrl.newBuilder()
                .addQueryParameter("facets", buildFacetsJson(category, mcVersion, loader))
                .addQueryParameter("limit", String.valueOf(Math.max(1, Math.min(limit, 50))))
                .addQueryParameter("offset", String.valueOf(Math.max(0, offset)))
                .addQueryParameter("index", "relevance");
        if (query != null && !query.trim().isEmpty()) {
            ub.addQueryParameter("query", query.trim());
        } else {
            ub.setQueryParameter("index", "downloads");
        }
        HttpUrl url = ub.build();
        if (!ContentManager.isOfficialModrinthUrl(url.toString())) {
            throw new SecurityException("Blocked non-Modrinth search URL: " + url);
        }
        Request req = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build();
        try (Response res = client.newCall(req).execute()) {
            if (!res.isSuccessful() || res.body() == null) {
                throw new IOException("Modrinth search failed: HTTP " + res.code());
            }
            return parseSearchResponse(res.body().string());
        }
    }

    public List<ProjectVersionFile> fetchVersions(
            String projectId,
            ContentManager.Category category,
            String mcVersion,
            String loader
    ) throws IOException {
        if (projectId == null || projectId.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing Modrinth project ID.");
        }
        String sanitizedId = projectId.trim().replaceAll("[^a-zA-Z0-9_-]", "");
        HttpUrl baseUrl = HttpUrl.parse(apiBase + "/project/" + sanitizedId + "/version");
        if (baseUrl == null) {
            throw new IOException("Invalid Modrinth version URL.");
        }

        List<ProjectVersionFile> filtered = executeVersionsQuery(baseUrl, category, mcVersion, loader);
        if (!filtered.isEmpty()) {
            return filtered;
        }
        // Fallback: return all available versions if strict filter had no exact match
        return executeVersionsQuery(baseUrl, category, null, null);
    }

    private List<ProjectVersionFile> executeVersionsQuery(
            HttpUrl baseUrl,
            ContentManager.Category category,
            String mcVersion,
            String loader
    ) throws IOException {
        HttpUrl.Builder ub = baseUrl.newBuilder();
        String baseMc = ContentManager.extractBaseMcVersion(mcVersion);
        if (baseMc != null && !baseMc.isEmpty() && Character.isDigit(baseMc.charAt(0))) {
            JsonArray gv = new JsonArray();
            gv.add(baseMc);
            ub.addQueryParameter("game_versions", gv.toString());
        }
        if (category == ContentManager.Category.MOD && loader != null && !loader.trim().isEmpty()
                && !"all".equalsIgnoreCase(loader.trim())) {
            JsonArray ld = new JsonArray();
            ld.add(loader.trim().toLowerCase(Locale.US));
            ub.addQueryParameter("loaders", ld.toString());
        }
        HttpUrl url = ub.build();
        if (!ContentManager.isOfficialModrinthUrl(url.toString())) {
            throw new SecurityException("Blocked non-Modrinth versions URL: " + url);
        }
        Request req = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build();
        try (Response res = client.newCall(req).execute()) {
            if (!res.isSuccessful() || res.body() == null) {
                throw new IOException("Modrinth versions lookup failed: HTTP " + res.code());
            }
            return parseVersionsResponse(res.body().string(), category.extension);
        }
    }

    public byte[] downloadIconBytes(String httpsIconUrl) throws IOException {
        if (!ContentManager.isOfficialModrinthUrl(httpsIconUrl)) {
            return null;
        }
        Request req = new Request.Builder()
                .url(httpsIconUrl)
                .header("User-Agent", USER_AGENT)
                .get()
                .build();
        try (Response res = client.newCall(req).execute()) {
            if (!res.isSuccessful() || res.body() == null) return null;
            try (InputStream in = res.body().byteStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int total = 0;
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_ICON_BYTES) {
                        return null;
                    }
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        }
    }

    public static List<ProjectSummary> parseSearchResponse(String rawJson) throws IOException {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            JsonObject root = JsonParser.parseString(rawJson).getAsJsonObject();
            JsonArray hits = root.has("hits") && root.get("hits").isJsonArray()
                    ? root.getAsJsonArray("hits")
                    : null;
            if (hits == null) return Collections.emptyList();

            List<ProjectSummary> list = new ArrayList<>();
            for (JsonElement el : hits) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                String id = getString(obj, "project_id", "");
                String slug = getString(obj, "slug", "");
                String title = getString(obj, "title", slug);
                String desc = getString(obj, "description", "");
                String author = getString(obj, "author", "");
                String iconUrl = getString(obj, "icon_url", "");
                String projectType = getString(obj, "project_type", "");
                long downloads = obj.has("downloads") && obj.get("downloads").isJsonPrimitive()
                        ? obj.get("downloads").getAsLong()
                        : 0L;

                Set<String> loaders = new LinkedHashSet<>();
                if (obj.has("categories") && obj.get("categories").isJsonArray()) {
                    for (JsonElement c : obj.getAsJsonArray("categories")) {
                        if (c.isJsonPrimitive()) {
                            String cat = c.getAsString().toLowerCase(Locale.US);
                            if (KNOWN_LOADERS.contains(cat)) {
                                loaders.add(cat);
                            }
                        }
                    }
                }
                if (obj.has("display_categories") && obj.get("display_categories").isJsonArray()) {
                    for (JsonElement c : obj.getAsJsonArray("display_categories")) {
                        if (c.isJsonPrimitive()) {
                            String cat = c.getAsString().toLowerCase(Locale.US);
                            if (KNOWN_LOADERS.contains(cat)) {
                                loaders.add(cat);
                            }
                        }
                    }
                }

                List<String> versions = readStringArray(obj, "versions");
                if (!id.isEmpty()) {
                    list.add(new ProjectSummary(
                            id,
                            slug,
                            title,
                            desc,
                            author,
                            ContentManager.isOfficialModrinthUrl(iconUrl) ? iconUrl : "",
                            downloads,
                            projectType,
                            new ArrayList<>(loaders),
                            versions
                    ));
                }
            }
            return list;
        } catch (RuntimeException e) {
            throw new IOException("Malformed Modrinth search response: " + e.getMessage(), e);
        }
    }

    public static List<ProjectVersionFile> parseVersionsResponse(String rawJson, String requiredExtension) throws IOException {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String extLower = requiredExtension != null ? requiredExtension.toLowerCase(Locale.US) : "";
        try {
            JsonArray arr = JsonParser.parseString(rawJson).getAsJsonArray();
            List<ProjectVersionFile> out = new ArrayList<>();
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject v = el.getAsJsonObject();
                JsonArray files = v.has("files") && v.get("files").isJsonArray()
                        ? v.getAsJsonArray("files")
                        : null;
                if (files == null || files.size() == 0) continue;

                JsonObject chosen = null;
                for (JsonElement fe : files) {
                    if (!fe.isJsonObject()) continue;
                    JsonObject f = fe.getAsJsonObject();
                    String fname = getString(f, "filename", "").toLowerCase(Locale.US);
                    if (!extLower.isEmpty() && !fname.endsWith(extLower)) continue;
                    boolean primary = f.has("primary") && f.get("primary").isJsonPrimitive()
                            && f.get("primary").getAsBoolean();
                    if (primary) {
                        chosen = f;
                        break;
                    }
                    if (chosen == null) {
                        chosen = f;
                    }
                }
                if (chosen == null) continue;

                String downloadUrl = getString(chosen, "url", "");
                if (!ContentManager.isOfficialModrinthUrl(downloadUrl)) continue;
                String filename = getString(chosen, "filename", "");
                long size = chosen.has("size") && chosen.get("size").isJsonPrimitive()
                        ? chosen.get("size").getAsLong()
                        : 0L;
                String sha512 = "";
                if (chosen.has("hashes") && chosen.get("hashes").isJsonObject()) {
                    sha512 = getString(chosen.getAsJsonObject("hashes"), "sha512", "");
                }

                out.add(new ProjectVersionFile(
                        getString(v, "id", ""),
                        getString(v, "version_number", ""),
                        getString(v, "version_type", "release"),
                        filename,
                        downloadUrl,
                        size,
                        sha512,
                        readStringArray(v, "game_versions"),
                        readStringArray(v, "loaders")
                ));
            }
            return out;
        } catch (RuntimeException e) {
            throw new IOException("Malformed Modrinth versions response: " + e.getMessage(), e);
        }
    }

    public static String formatDownloads(long downloads) {
        if (downloads >= 1_000_000L) {
            return String.format(Locale.US, "%.1fM", downloads / 1_000_000f);
        }
        if (downloads >= 1_000L) {
            return String.format(Locale.US, "%.1fK", downloads / 1_000f);
        }
        return String.valueOf(downloads);
    }

    private static String getString(JsonObject obj, String key, String fallback) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return fallback;
        JsonElement el = obj.get(key);
        return el.isJsonPrimitive() ? el.getAsString() : fallback;
    }

    private static List<String> readStringArray(JsonObject obj, String key) {
        List<String> list = new ArrayList<>();
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) return list;
        for (JsonElement el : obj.getAsJsonArray(key)) {
            if (el.isJsonPrimitive()) {
                list.add(el.getAsString());
            }
        }
        return list;
    }
}
