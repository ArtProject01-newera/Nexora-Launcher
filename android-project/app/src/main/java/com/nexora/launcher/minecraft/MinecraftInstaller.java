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

    public interface DetailedProgressListener {
        void onDetailedProgress(
                String stage,
                String fileName,
                int completedSteps,
                int totalSteps,
                long fileBytesReceived,
                long fileBytesTotal,
                long speedBytesPerSec,
                String verifyStatus
        );
    }

    private final ResumableDownloader downloader;
    private final MinecraftFileManager fileManager;
    private final InstalledVersionStore installedStore;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public MinecraftInstaller(MinecraftFileManager fileManager) {
        this(fileManager, new ResumableDownloader());
    }

    public MinecraftInstaller(MinecraftFileManager fileManager, ResumableDownloader downloader) {
        this.fileManager = fileManager;
        this.downloader = downloader != null ? downloader : new ResumableDownloader();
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
        return installVersion(versionJson, cancelFlag, (stage, fileName, done, total, received, expected, speed, verify) -> {
            if (listener != null) {
                String label = expected > 0 && received > 0 && "Downloading".equals(stage)
                        ? (fileName + " (" + (received / 1024) + " / " + (Math.max(expected, received) / 1024) + " KB)")
                        : fileName;
                listener.onProgress(stage, label, done, total);
            }
        });
    }

    public InstallSummary installVersion(
            JsonObject versionJson,
            AtomicBoolean cancelFlag,
            DetailedProgressListener listener
    ) throws IOException {
        if (versionJson == null || !versionJson.has("id")) {
            throw new IOException("Invalid Minecraft version JSON: missing 'id'.");
        }
        if (!versionJson.has("downloads") || !versionJson.getAsJsonObject("downloads").has("client")) {
            throw new IOException("Invalid Minecraft version JSON: missing 'downloads.client'.");
        }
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
        JsonArray libraries = versionJson.has("libraries") ? versionJson.getAsJsonArray("libraries") : new JsonArray();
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
            String logSha1 = logFileObj.has("sha1") ? logFileObj.get("sha1").getAsString() : "";
            long logSize = logFileObj.has("size") ? logFileObj.get("size").getAsLong() : -1L;

            File logConfigsDir = new File(fileManager.getAssetsDir(), "log_configs");
            File logTarget = new File(logConfigsDir, logId);
            assertConfined(logConfigsDir, logTarget);

            downloadArtifactWithProgress(
                    logUrl, logTarget, logSha1, logSize, cancelFlag, listener, done, totalSteps, logId
            );
            summary.loggingConfigInstalled = true;
            done++;
        }

        // Step 3: Client JAR
        File clientJar = new File(versionDir, id + ".jar");
        String clientUrl = clientArtifact.get("url").getAsString();
        String clientSha1 = clientArtifact.has("sha1") ? clientArtifact.get("sha1").getAsString() : "";
        long clientSize = clientArtifact.has("size") ? clientArtifact.get("size").getAsLong() : -1L;
        recordOutcome(summary, downloadArtifactWithProgress(
                clientUrl, clientJar, clientSha1, clientSize, cancelFlag, listener, done, totalSteps, id + ".jar"
        ));
        done++;

        // Step 4: Libraries filtered for Android/Linux
        for (JsonElement el : libraries) {
            if (cancelFlag != null && cancelFlag.get()) {
                throw new ResumableDownloader.InterruptedIOExceptionWrapper("Download paused/cancelled.");
            }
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
                String libSha1 = art.has("sha1") ? art.get("sha1").getAsString() : "";
                long libSize = art.has("size") ? art.get("size").getAsLong() : -1L;
                File target = new File(fileManager.getLibrariesDir(), relPath);
                assertConfined(fileManager.getLibrariesDir(), target);

                recordOutcome(summary, downloadArtifactWithProgress(
                        libUrl, target, libSha1, libSize, cancelFlag, listener, done, totalSteps, target.getName()
                ));
                summary.librariesVerified++;
            }
            done++;
        }

        // Step 5 & 6: Asset Index JSON & Asset Objects
        if (hasAssetIndex) {
            JsonObject idx = versionJson.getAsJsonObject("assetIndex");
            String idxId = idx.get("id").getAsString();
            String idxUrl = idx.get("url").getAsString();
            String idxSha1 = idx.has("sha1") ? idx.get("sha1").getAsString() : "";
            long idxSize = idx.has("size") ? idx.get("size").getAsLong() : -1L;

            File indexesDir = new File(fileManager.getAssetsDir(), "indexes");
            File indexFile = new File(indexesDir, idxId + ".json");
            assertConfined(indexesDir, indexFile);

            recordOutcome(summary, downloadArtifactWithProgress(
                    idxUrl, indexFile, idxSha1, idxSize, cancelFlag, listener, done, totalSteps, idxId + ".json"
            ));
            done++;

            JsonObject indexJson;
            try (FileReader reader = new FileReader(indexFile)) {
                indexJson = gson.fromJson(reader, JsonObject.class);
            }
            if (indexJson != null && indexJson.has("objects")) {
                JsonObject objects = indexJson.getAsJsonObject("objects");
                totalSteps += objects.size();
                File objectsRoot = new File(fileManager.getAssetsDir(), "objects");
                long[] lastEmitMs = new long[]{0L};

                for (Map.Entry<String, JsonElement> entry : objects.entrySet()) {
                    if (cancelFlag != null && cancelFlag.get()) {
                        throw new ResumableDownloader.InterruptedIOExceptionWrapper("Download paused/cancelled.");
                    }
                    JsonObject obj = entry.getValue().getAsJsonObject();
                    String hash = obj.get("hash").getAsString();
                    long objSize = obj.has("size") ? obj.get("size").getAsLong() : -1L;
                    String relObj = computeAssetObjectRelativePath(hash);
                    String objUrl = "https://resources.download.minecraft.net/" + relObj;
                    File target = new File(objectsRoot, relObj);
                    assertConfined(objectsRoot, target);

                    final int doneSnapshot = done;
                    final int totalStepsSnapshot = totalSteps;
                    final long objSizeSnapshot = objSize;
                    final String entryKeySnapshot = entry.getKey();
                    final DetailedProgressListener listenerSnapshot = listener;

                    long now = System.currentTimeMillis();
                    boolean shouldEmit = summary.assetsVerified == 0 || (now - lastEmitMs[0]) >= 200L;
                    if (shouldEmit) {
                        lastEmitMs[0] = now;
                        emitDetailed(listenerSnapshot, "Downloading", entryKeySnapshot, doneSnapshot, totalStepsSnapshot, 0L, objSizeSnapshot, 0L, "Checking SHA-1");
                    }
                    ResumableDownloader.Outcome outcome = downloader.downloadVerified(
                            objUrl,
                            target,
                            hash,
                            objSizeSnapshot,
                            cancelFlag,
                            null,
                            shouldEmit
                                    ? name -> emitDetailed(
                                            listenerSnapshot,
                                            "Verifying",
                                            entryKeySnapshot,
                                            doneSnapshot,
                                            totalStepsSnapshot,
                                            objSizeSnapshot,
                                            objSizeSnapshot,
                                            0L,
                                            "Verifying SHA-1..."
                                    )
                                    : null
                    );
                    recordOutcome(summary, outcome);
                    summary.assetsVerified++;
                    done++;
                }
            }
        }

        // Step 7: Final integrity gate before marking version installed
        emitDetailed(listener, "Installing", id + ".jar", totalSteps, totalSteps, clientSize, clientSize, 0L, "Finalizing...");
        if (!versionJsonFile.exists() || !clientJar.exists() || clientJar.length() <= 0L) {
            throw new IOException("Installation incomplete for " + id + ": missing verified client files.");
        }
        String finalClientSha1 = computeSha1(clientJar);
        if (!clientSha1.equalsIgnoreCase(finalClientSha1)) {
            //noinspection ResultOfMethodCallIgnored
            clientJar.delete();
            throw new ResumableDownloader.Sha1MismatchException(
                    clientJar.getName(), clientSha1, finalClientSha1, clientUrl, 1
            );
        }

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

        emitDetailed(listener, "Completed", id + ".jar", totalSteps, totalSteps, clientSize, clientSize, 0L, "SHA-1 Verified");
        return summary;
    }

    private ResumableDownloader.Outcome downloadArtifactWithProgress(
            String url,
            File target,
            String sha1,
            long expectedSize,
            AtomicBoolean cancelFlag,
            DetailedProgressListener listener,
            final int doneSteps,
            final int totalSteps,
            final String displayFileName
    ) throws IOException {
        emitDetailed(listener, "Downloading", displayFileName, doneSteps, totalSteps, 0L, expectedSize, 0L, "Pending SHA-1");
        final long startMs = System.currentTimeMillis();
        final long[] lastEmitMs = new long[]{0L};
        final long[] lastBytes = new long[]{0L};
        final long[] lastSampleMs = new long[]{startMs};

        ResumableDownloader.Outcome outcome = downloader.downloadVerified(
                url,
                target,
                sha1,
                expectedSize,
                cancelFlag,
                (received, total) -> {
                    long now = System.currentTimeMillis();
                    if (now - lastEmitMs[0] < 180L && received < total) {
                        return;
                    }
                    long dt = Math.max(1L, now - lastSampleMs[0]);
                    long db = Math.max(0L, received - lastBytes[0]);
                    long speed = (db * 1000L) / dt;
                    lastEmitMs[0] = now;
                    lastSampleMs[0] = now;
                    lastBytes[0] = received;
                    emitDetailed(listener, "Downloading", displayFileName, doneSteps, totalSteps,
                            received, total, speed, "Pending SHA-1");
                },
                name -> emitDetailed(listener, "Verifying", displayFileName, doneSteps, totalSteps,
                        expectedSize > 0 ? expectedSize : target.length(), expectedSize, 0L, "Verifying SHA-1...")
        );

        String verifyMsg = outcome == ResumableDownloader.Outcome.SKIPPED_CACHED
                ? "SHA-1 Verified (cached)"
                : (outcome == ResumableDownloader.Outcome.RESUMED_AND_COMPLETED
                        ? "SHA-1 Verified (resumed)"
                        : "SHA-1 Verified");
        emitDetailed(listener, "Verifying", displayFileName, doneSteps + 1, totalSteps,
                Math.max(0L, target.length()), expectedSize, 0L, verifyMsg);
        return outcome;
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

    private void emitDetailed(
            DetailedProgressListener listener,
            String stage,
            String fileName,
            int done,
            int total,
            long received,
            long expected,
            long speedBps,
            String verifyStatus
    ) {
        if (listener != null) {
            listener.onDetailedProgress(
                    stage,
                    fileName != null ? fileName : "",
                    done,
                    Math.max(1, total),
                    Math.max(0L, received),
                    expected,
                    Math.max(0L, speedBps),
                    verifyStatus != null ? verifyStatus : ""
            );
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
