package com.nexora.launcher.minecraft;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.nexora.launcher.files.MinecraftFileManager;
import com.nexora.launcher.runtime.JavaRuntimeManager;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Full official Minecraft: Java Edition automatic installer pipeline:
 *   1. Persist version JSON (versions/<id>/<id>.json)
 *   2. Download logging configuration (assets/log_configs/<file.id>)
 *   3. Download client JAR with SHA-1 & Range resume (versions/<id>/<id>.jar)
 *   4. Filter libraries via Mojang OS rules and download to libraries/<path>
 *   5. Download asset index JSON (assets/indexes/<id>.json)
 *   6. Download every asset object (assets/objects/<hh>/<hash>)
 *   7. Persist InstalledVersionStore completion marker
 *
 * Already-present SHA-1-verified files are skipped immediately (zero redundant downloads).
 */
public class MinecraftInstaller {

    public static class InstallSummary {
        public String versionId;
        public int downloaded;
        public int resumed;
        public int skippedCached;
        public int librariesVerified;
        public int assetsVerified;
        public boolean loggingConfigInstalled;
    }

    public interface ProgressListener {
        void onProgress(String phase, String currentItem, int completedSteps, int totalSteps);
    }

    private final ResumableDownloader downloader;
    private final MinecraftFileManager fileManager;
    private final InstalledVersionStore installedStore;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public MinecraftInstaller(MinecraftFileManager fileManager) {
        this.fileManager = fileManager;
        this.downloader = new ResumableDownloader();
        this.installedStore = new InstalledVersionStore(fileManager);
    }

    public static String computeAssetObjectRelativePath(String sha1Hash) {
        if (sha1Hash == null || sha1Hash.length() < 2) {
            throw new IllegalArgumentException("Invalid asset SHA-1 hash: " + sha1Hash);
        }
        return sha1Hash.substring(0, 2) + "/" + sha1Hash;
    }

    public InstallSummary installVersion(
            JsonObject versionJson,
            AtomicBoolean cancelFlag,
            ProgressListener listener
    ) throws IOException {
        fileManager.ensureDirectoryStructure();

        String id = versionJson.get("id").getAsString();
        InstallSummary summary = new InstallSummary();
        summary.versionId = id;

        File versionDir = new File(fileManager.getVersionsDir(), id);
        assertConfined(fileManager.getVersionsDir(), versionDir);
        if (!versionDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            versionDir.mkdirs();
        }

        // Step 1: Save official version JSON
        File versionJsonFile = new File(versionDir, id + ".json");
        try (FileWriter fw = new FileWriter(versionJsonFile)) {
            gson.toJson(versionJson, fw);
        }

        JsonObject clientArtifact = versionJson.getAsJsonObject("downloads").getAsJsonObject("client");
        JsonArray libraries = versionJson.getAsJsonArray("libraries");
        boolean hasLogging = versionJson.has("logging")
                && versionJson.getAsJsonObject("logging").has("client")
                && versionJson.getAsJsonObject("logging").getAsJsonObject("client").has("file");
        boolean hasAssetIndex = versionJson.has("assetIndex");

        // Initial total steps (expanded once asset index JSON is parsed)
        int totalSteps = 1 + libraries.size() + (hasLogging ? 1 : 0) + (hasAssetIndex ? 1 : 0);
        int done = 0;

        // Step 2: Logging configuration
        if (hasLogging) {
            JsonObject logFileObj = versionJson.getAsJsonObject("logging")
                    .getAsJsonObject("client").getAsJsonObject("file");
            String logId = logFileObj.get("id").getAsString();
            String logUrl = logFileObj.get("url").getAsString();
            String logSha1 = logFileObj.get("sha1").getAsString();
            long logSize = logFileObj.has("size") ? logFileObj.get("size").getAsLong() : -1L;

            File logConfigsDir = new File(fileManager.getAssetsDir(), "log_configs");
            File logTarget = new File(logConfigsDir, logId);
            assertConfined(logConfigsDir, logTarget);
            emit(listener, "Logging Config", logId, done, totalSteps);
            recordOutcome(summary, downloader.downloadVerified(logUrl, logTarget, logSha1, logSize, cancelFlag, null));
            summary.loggingConfigInstalled = true;
            done++;
        }

        // Step 3: Client JAR
        File clientJar = new File(versionDir, id + ".jar");
        String clientSha1 = clientArtifact.get("sha1").getAsString();
        long clientSize = clientArtifact.has("size") ? clientArtifact.get("size").getAsLong() : -1L;
        final int stepDoneBeforeJar = done;
        final int stepTotalForJar = totalSteps;
        emit(listener, "Client JAR", id + ".jar", done, totalSteps);
        recordOutcome(
                summary,
                downloader.downloadVerified(
                        clientArtifact.get("url").getAsString(),
                        clientJar,
                        clientSha1,
                        clientSize,
                        cancelFlag,
                        (received, total) -> emit(
                                listener,
                                "Client JAR",
                                id + ".jar (" + (received / 1024) + " / " + (Math.max(total, received) / 1024) + " KB)",
                                stepDoneBeforeJar,
                                stepTotalForJar
                        )
                )
        );
        done++;

        // Step 4: Libraries filtered for Android/Linux
        for (JsonElement el : libraries) {
            JsonObject lib = el.getAsJsonObject();
            if (!MinecraftRuleEvaluator.isLibraryAllowedForAndroid(lib) || !lib.has("downloads")) {
                done++;
                continue;
            }
            JsonObject downloads = lib.getAsJsonObject("downloads");
            if (downloads.has("artifact")) {
                JsonObject art = downloads.getAsJsonObject("artifact");
                String relPath = art.get("path").getAsString();
                String libUrl = art.get("url").getAsString();
                String libSha1 = art.get("sha1").getAsString();
                long libSize = art.has("size") ? art.get("size").getAsLong() : -1L;
                File target = new File(fileManager.getLibrariesDir(), relPath);
                assertConfined(fileManager.getLibrariesDir(), target);

                emit(listener, "Libraries", target.getName(), done, totalSteps);
                recordOutcome(summary, downloader.downloadVerified(libUrl, target, libSha1, libSize, cancelFlag, null));
                summary.librariesVerified++;
            }
            done++;
        }

        // Step 5 & 6: Asset Index JSON & Asset Objects
        if (hasAssetIndex) {
            JsonObject idx = versionJson.getAsJsonObject("assetIndex");
            String idxId = idx.get("id").getAsString();
            String idxUrl = idx.get("url").getAsString();
            String idxSha1 = idx.get("sha1").getAsString();
            long idxSize = idx.has("size") ? idx.get("size").getAsLong() : -1L;

            File indexesDir = new File(fileManager.getAssetsDir(), "indexes");
            File indexFile = new File(indexesDir, idxId + ".json");
            assertConfined(indexesDir, indexFile);
            emit(listener, "Asset Index", idxId + ".json", done, totalSteps);
            recordOutcome(summary, downloader.downloadVerified(idxUrl, indexFile, idxSha1, idxSize, cancelFlag, null));
            done++;

            JsonObject indexJson;
            try (FileReader reader = new FileReader(indexFile)) {
                indexJson = gson.fromJson(reader, JsonObject.class);
            }
            if (indexJson != null && indexJson.has("objects")) {
                JsonObject objects = indexJson.getAsJsonObject("objects");
                totalSteps += objects.size();
                File objectsRoot = new File(fileManager.getAssetsDir(), "objects");

                for (Map.Entry<String, JsonElement> entry : objects.entrySet()) {
                    JsonObject obj = entry.getValue().getAsJsonObject();
                    String hash = obj.get("hash").getAsString();
                    long objSize = obj.has("size") ? obj.get("size").getAsLong() : -1L;
                    String relObj = computeAssetObjectRelativePath(hash);
                    String objUrl = "https://resources.download.minecraft.net/" + relObj;
                    File target = new File(objectsRoot, relObj);
                    assertConfined(objectsRoot, target);

                    if (summary.assetsVerified % 25 == 0) {
                        emit(listener, "Assets", entry.getKey(), done, totalSteps);
                    }
                    recordOutcome(summary, downloader.downloadVerified(objUrl, target, hash, objSize, cancelFlag, null));
                    summary.assetsVerified++;
                    done++;
                }
            }
        }

        // Step 7: Mark installed
        InstalledVersionStore.InstallRecord rec = new InstalledVersionStore.InstallRecord();
        rec.versionId = id;
        rec.clientSha1 = clientSha1;
        rec.javaMajor = versionJson.has("javaVersion")
                ? versionJson.getAsJsonObject("javaVersion").get("majorVersion").getAsInt()
                : JavaRuntimeManager.recommendJavaMajor(id);
        rec.librariesVerified = summary.librariesVerified;
        rec.assetsVerified = summary.assetsVerified;
        rec.loggingConfigInstalled = summary.loggingConfigInstalled;
        rec.installedAtEpochMs = System.currentTimeMillis();
        installedStore.markInstalled(rec);

        emit(listener, "Completed", id + " installed and SHA-1 verified", totalSteps, totalSteps);
        return summary;
    }

    private void recordOutcome(InstallSummary summary, ResumableDownloader.Outcome outcome) {
        if (outcome == ResumableDownloader.Outcome.SKIPPED_CACHED) {
            summary.skippedCached++;
        } else if (outcome == ResumableDownloader.Outcome.RESUMED_AND_COMPLETED) {
            summary.resumed++;
        } else {
            summary.downloaded++;
        }
    }

    private void emit(ProgressListener listener, String phase, String item, int done, int total) {
        if (listener != null) {
            listener.onProgress(phase, item, done, Math.max(1, total));
        }
    }

    private void assertConfined(File baseDir, File candidate) throws IOException {
        String basePath = baseDir.getCanonicalPath() + File.separator;
        String targetPath = candidate.getCanonicalPath();
        if (!targetPath.startsWith(basePath)) {
            throw new SecurityException("Blocked path traversal in Minecraft manifest: " + candidate.getName());
        }
    }

    public static String computeSha1(File file) throws IOException {
        return ResumableDownloader.computeSha1(file);
    }
}
