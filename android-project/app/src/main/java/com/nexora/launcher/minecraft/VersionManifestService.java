package com.nexora.launcher.minecraft;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.nexora.launcher.BuildConfig;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Fetches official Minecraft: Java Edition version manifests directly from Mojang.
 */
public class VersionManifestService {

    private final OkHttpClient client;
    private final Gson gson = new Gson();

    public VersionManifestService() {
        this.client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .build();
    }

    public VersionManifest fetchManifest() throws IOException {
        Request request = new Request.Builder()
                .url(BuildConfig.MOJANG_MANIFEST_URL)
                .get()
                .build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("Mojang manifest error: HTTP " + response.code());
            }
            JsonObject root = gson.fromJson(response.body().string(), JsonObject.class);
            VersionManifest manifest = new VersionManifest();
            JsonObject latest = root.getAsJsonObject("latest");
            manifest.latestRelease = latest.get("release").getAsString();
            manifest.latestSnapshot = latest.get("snapshot").getAsString();

            JsonArray arr = root.getAsJsonArray("versions");
            for (JsonElement el : arr) {
                JsonObject obj = el.getAsJsonObject();
                VersionEntry entry = new VersionEntry();
                entry.id = obj.get("id").getAsString();
                entry.type = obj.get("type").getAsString();
                entry.url = obj.get("url").getAsString();
                entry.sha1 = obj.has("sha1") ? obj.get("sha1").getAsString() : "";
                entry.releaseTime = obj.get("releaseTime").getAsString();
                manifest.versions.add(entry);
            }
            return manifest;
        }
    }

    public JsonObject fetchVersionJson(String versionUrl) throws IOException {
        if (!versionUrl.startsWith("https://piston-meta.mojang.com/")
                && !versionUrl.startsWith("https://launchermeta.mojang.com/")) {
            throw new SecurityException("Blocked non-official version metadata URL: " + versionUrl);
        }
        Request request = new Request.Builder().url(versionUrl).get().build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("Version metadata error: HTTP " + response.code());
            }
            return gson.fromJson(response.body().string(), JsonObject.class);
        }
    }

    public static class VersionManifest {
        public String latestRelease;
        public String latestSnapshot;
        public List<VersionEntry> versions = new ArrayList<>();
    }

    public static class VersionEntry {
        public String id;
        public String type;
        public String url;
        public String sha1;
        public String releaseTime;
    }
}
