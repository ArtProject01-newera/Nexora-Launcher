package com.nexora.launcher.runtime;

import android.content.Context;
import android.content.res.AssetManager;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Local-only offline Component Installer engine for NEXORA Launcher.
 *
 * Guarantees:
 * - Zero automatic network downloads.
 * - Discovers bundled packages strictly inside APK assets/components/ or local
 *   app-scoped component_packages/ directories.
 * - Extracts ZIP archives safely into internal storage with Zip-Slip path validation.
 * - Verifies integrity (optional SHA-256 from components_manifest.json + required files).
 * - Never reinstalls components that are already installed and pass integrity verification.
 * - Auto-detects ARM64 (arm64-v8a) and ARMv7 (armeabi-v7a) via AbiDetector.
 */
public class ComponentInstallerManager {

    public static final String ASSET_DIR = "components";
    public static final String MANIFEST_FILE = "components_manifest.json";
    public static final String RECEIPT_FILE = ".nexora_installed.json";

    public enum Status {
        WAITING,
        INSTALLING,
        INSTALLED,
        FAILED
    }

    public enum SourceKind {
        NONE,
        APK_ASSET,
        EXTERNAL_LOCAL,
        INTERNAL_LOCAL
    }

    public static class ComponentSpec {
        public final String id;
        public final String name;
        public final String description;
        public final String archiveName;
        public final String installSubdir;
        public final boolean mandatory;
        public final boolean supportedOnAbi;
        public final int javaMajor; // 0 if not a Java runtime
        public final List<String> requiredFiles;

        public ComponentSpec(
                String id,
                String name,
                String description,
                String archiveName,
                String installSubdir,
                boolean mandatory,
                boolean supportedOnAbi,
                int javaMajor,
                List<String> requiredFiles
        ) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.archiveName = archiveName;
            this.installSubdir = installSubdir;
            this.mandatory = mandatory;
            this.supportedOnAbi = supportedOnAbi;
            this.javaMajor = javaMajor;
            this.requiredFiles = requiredFiles;
        }
    }

    public static class ComponentState {
        public final ComponentSpec spec;
        public Status status;
        public SourceKind sourceKind;
        public String detail;
        public int progressPercent;
        public long packageSizeBytes;
        public String expectedSha256;

        public ComponentState(ComponentSpec spec) {
            this.spec = spec;
            this.status = Status.WAITING;
            this.sourceKind = SourceKind.NONE;
            this.detail = "Menunggu pemasangan";
            this.progressPercent = 0;
            this.packageSizeBytes = -1L;
            this.expectedSha256 = null;
        }

        public boolean isPackageAvailable() {
            return sourceKind != SourceKind.NONE;
        }
    }

    public interface InstallListener {
        void onStateUpdated(List<ComponentState> states, int overallPercent, String message);
        void onFinished(List<ComponentState> states, boolean allSucceeded, String message);
    }

    private static class ManifestEntry {
        String sha256;
        List<String> requiredFiles = new ArrayList<>();
    }

    private static class InstallReceipt {
        String componentId;
        String archiveName;
        String abi;
        String sha256;
        int entryCount;
        long totalBytes;
        long installedAtEpochMs;
    }

    private final Context context;
    private final String detectedAbi;
    private final File filesDir;
    private final File componentsRoot;
    private final File runtimesRoot;
    private final File internalPkgDir;
    private final File externalPkgDir;
    private final Gson gson = new Gson();
    private final Map<String, ManifestEntry> manifestEntries = new HashMap<>();

    public ComponentInstallerManager(Context context) {
        this.context = context.getApplicationContext();
        String flavorAbi = com.nexora.launcher.BuildConfig.TARGET_ABI;
        String deviceAbi = AbiDetector.detect(this.context).primaryAbi;
        this.detectedAbi = (flavorAbi != null && !flavorAbi.isEmpty()) ? flavorAbi : deviceAbi;
        this.filesDir = this.context.getFilesDir();
        this.componentsRoot = new File(this.filesDir, "components");
        this.runtimesRoot = new File(this.filesDir, "runtimes");
        this.internalPkgDir = new File(this.filesDir, "component_packages");
        File ext = this.context.getExternalFilesDir("component_packages");
        this.externalPkgDir = ext != null ? ext : this.internalPkgDir;
        loadManifest();
    }

    public String getDetectedAbi() {
        return detectedAbi;
    }

    public String getAbiDisplayLabel() {
        if ("arm64-v8a".equals(detectedAbi)) return "ARM64 (arm64-v8a)";
        if ("armeabi-v7a".equals(detectedAbi)) return "ARMv7 (armeabi-v7a)";
        return detectedAbi;
    }

    public File getLocalPackageDirectory() {
        return externalPkgDir;
    }

    /**
     * Pure static catalog helper (testable on JVM without Android Context).
     */
    public static List<ComponentSpec> buildCatalogForAbi(String abi) {
        boolean isArm64 = "arm64-v8a".equals(abi);
        boolean isArmV7 = "armeabi-v7a".equals(abi);
        boolean supportedAbi = isArm64 || isArmV7;
        String jvmSub = AbiDetector.getJvmLibSubpath(abi);

        List<ComponentSpec> list = new ArrayList<>();
        list.add(new ComponentSpec(
                "java_8",
                "Java Runtime 8",
                "Runtime Java 8 untuk Minecraft",
                "jre-8-" + abi + ".zip",
                "runtimes/jre-8-" + abi,
                supportedAbi,
                JavaRuntimeManager.isJavaSupportedOnAbi(8, abi),
                8,
                Arrays.asList("bin/java", "lib/libjli.so", jvmSub)
        ));
        list.add(new ComponentSpec(
                "java_17",
                "Java Runtime 17",
                "Runtime Java 17 untuk Minecraft",
                "jre-17-" + abi + ".zip",
                "runtimes/jre-17-" + abi,
                supportedAbi,
                JavaRuntimeManager.isJavaSupportedOnAbi(17, abi),
                17,
                Arrays.asList("bin/java", "lib/libjli.so", jvmSub)
        ));
        list.add(new ComponentSpec(
                "java_21",
                "Java Runtime 21",
                "Runtime Java 21 untuk Minecraft",
                "jre-21-" + abi + ".zip",
                "runtimes/jre-21-" + abi,
                isArm64,
                JavaRuntimeManager.isJavaSupportedOnAbi(21, abi),
                21,
                Arrays.asList("bin/java", "lib/libjli.so", jvmSub)
        ));
        list.add(new ComponentSpec(
                "java_25",
                "Java Runtime 25",
                "Runtime Java 25 untuk Minecraft",
                "jre-25-" + abi + ".zip",
                "runtimes/jre-25-" + abi,
                false, // Optional modern runtime when bundled for ARM64
                JavaRuntimeManager.isJavaSupportedOnAbi(25, abi),
                25,
                Arrays.asList("bin/java", "lib/libjli.so", jvmSub)
        ));
        list.add(new ComponentSpec(
                "caciocavallo",
                "CacioCavallo",
                "Backend GUI untuk Java",
                "caciocavallo.zip",
                "components/caciocavallo",
                true,
                true,
                0,
                Collections.<String>emptyList()
        ));
        list.add(new ComponentSpec(
                "lwjgl",
                "LWJGL",
                "Library grafis dan input",
                "lwjgl.zip",
                "components/lwjgl",
                true,
                true,
                0,
                Collections.<String>emptyList()
        ));
        list.add(new ComponentSpec(
                "jna",
                "JNA",
                "Akses fungsi sistem Android",
                "jna.zip",
                "components/jna",
                true,
                true,
                0,
                Collections.<String>emptyList()
        ));
        list.add(new ComponentSpec(
                "native_libs",
                "Native Libraries (ARM64 & ARMv7)",
                "Library native untuk perangkat Anda",
                "native-libs-" + abi + ".zip",
                "components/native-libs-" + abi,
                supportedAbi,
                supportedAbi,
                0,
                Collections.<String>emptyList()
        ));
        list.add(new ComponentSpec(
                "launcher_components",
                "Launcher Components",
                "Komponen utama NEXORA Launcher",
                "launcher-components.zip",
                "components/launcher-components",
                true,
                true,
                0,
                Collections.<String>emptyList()
        ));
        return list;
    }

    /**
     * Pure static guard: PASANG button is ONLY enabled when every mandatory component
     * is either already validly installed OR has its local archive available, and at least
     * one available component still needs installation.
     */
    public static boolean canStartInstall(List<ComponentState> states) {
        if (states == null || states.isEmpty()) return false;
        boolean hasPendingInstall = false;
        for (ComponentState st : states) {
            if (st.status == Status.INSTALLING) {
                return false;
            }
            if (st.status == Status.INSTALLED) {
                continue;
            }
            if (st.spec.mandatory && st.spec.supportedOnAbi && !st.isPackageAvailable()) {
                return false;
            }
            if (st.spec.supportedOnAbi && st.isPackageAvailable()) {
                hasPendingInstall = true;
            }
        }
        return hasPendingInstall;
    }

    /**
     * Pure static Zip-Slip protection check used before creating any extracted file.
     */
    public static boolean isSafeZipTarget(File targetRoot, File destFile) throws IOException {
        String rootCanonical = targetRoot.getCanonicalPath();
        String destCanonical = destFile.getCanonicalPath();
        return destCanonical.equals(rootCanonical)
                || destCanonical.startsWith(rootCanonical + File.separator);
    }

    public static String toHexSha256(byte[] digest) {
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    public List<ComponentState> inspectAll() {
        List<ComponentSpec> specs = buildCatalogForAbi(detectedAbi);
        List<ComponentState> states = new ArrayList<>();
        for (ComponentSpec spec : specs) {
            ComponentState state = new ComponentState(spec);
            ManifestEntry me = manifestEntries.get(spec.archiveName);
            if (me != null) {
                state.expectedSha256 = me.sha256;
            }
            File targetDir = new File(filesDir, spec.installSubdir);
            if (!spec.supportedOnAbi) {
                state.status = Status.WAITING;
                state.detail = "Tidak tersedia untuk " + detectedAbi;
                states.add(state);
                continue;
            }
            if (isInstalledAndValid(spec, targetDir)) {
                state.status = Status.INSTALLED;
                state.progressPercent = 100;
                state.detail = "Terpasang & terverifikasi";
                states.add(state);
                continue;
            }
            SourceInfo src = findLocalSource(spec.archiveName);
            state.sourceKind = src.kind;
            state.packageSizeBytes = src.sizeBytes;
            if (src.kind == SourceKind.NONE) {
                state.status = Status.WAITING;
                state.detail = (spec.mandatory ? "File wajib belum tersedia: " : "Opsional belum tersedia: ")
                        + spec.archiveName;
            } else {
                state.status = Status.WAITING;
                state.detail = "Siap dipasang dari " + formatSourceLabel(src.kind);
            }
            states.add(state);
        }
        return states;
    }

    public List<String> getMissingMandatoryArchives(List<ComponentState> states) {
        List<String> missing = new ArrayList<>();
        for (ComponentState st : states) {
            if (st.status != Status.INSTALLED
                    && st.spec.mandatory
                    && st.spec.supportedOnAbi
                    && !st.isPackageAvailable()) {
                missing.add(st.spec.archiveName);
            }
        }
        return missing;
    }

    /**
     * Installs all pending available components synchronously on the caller's background thread.
     * Skips components already validly installed.
     */
    public void installPending(List<ComponentState> states, String onlyComponentId, InstallListener listener) {
        int totalToProcess = 0;
        for (ComponentState st : states) {
            boolean matchesFilter = (onlyComponentId == null || onlyComponentId.equals(st.spec.id));
            if (matchesFilter && st.status != Status.INSTALLED && st.spec.supportedOnAbi && st.isPackageAvailable()) {
                totalToProcess++;
            }
        }

        if (totalToProcess == 0) {
            listener.onFinished(states, false, "Tidak ada paket komponen lokal yang siap dipasang.");
            return;
        }

        int processed = 0;
        boolean anyFailed = false;

        for (ComponentState st : states) {
            boolean matchesFilter = (onlyComponentId == null || onlyComponentId.equals(st.spec.id));
            if (!matchesFilter) {
                continue;
            }
            if (st.status == Status.INSTALLED || !st.spec.supportedOnAbi || !st.isPackageAvailable()) {
                continue;
            }

            st.status = Status.INSTALLING;
            st.progressPercent = 0;
            st.detail = "Memeriksa & mengekstrak " + st.spec.archiveName + "...";
            listener.onStateUpdated(
                    states,
                    computeOverallPercent(states),
                    "Memasang " + st.spec.name + "..."
            );

            try {
                installSingleComponent(st, listener, states);
                st.status = Status.INSTALLED;
                st.progressPercent = 100;
                st.detail = "Terpasang & terverifikasi";
            } catch (Exception ex) {
                anyFailed = true;
                st.status = Status.FAILED;
                st.detail = "Gagal: " + (ex.getMessage() != null ? ex.getMessage() : "Kesalahan ekstraksi");
            }
            processed++;
            listener.onStateUpdated(
                    states,
                    computeOverallPercent(states),
                    "Progres: " + processed + "/" + totalToProcess + " komponen diproses"
            );
        }

        String summary = anyFailed
                ? "Sebagian komponen gagal dipasang. Gunakan tombol Retry."
                : "Instalasi komponen selesai dan terverifikasi.";
        listener.onFinished(states, !anyFailed, summary);
    }

    public static int computeOverallPercent(List<ComponentState> states) {
        if (states == null || states.isEmpty()) return 0;
        int counted = 0;
        int sum = 0;
        for (ComponentState st : states) {
            if (!st.spec.supportedOnAbi) continue;
            if (!st.spec.mandatory && !st.isPackageAvailable() && st.status != Status.INSTALLED) continue;
            counted++;
            if (st.status == Status.INSTALLED) sum += 100;
            else if (st.status == Status.INSTALLING) sum += Math.max(0, Math.min(99, st.progressPercent));
        }
        return counted == 0 ? 0 : Math.round(sum / (float) counted);
    }

    private void installSingleComponent(
            ComponentState st,
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        File targetDir = new File(filesDir, st.spec.installSubdir);
        if (isInstalledAndValid(st.spec, targetDir)) {
            return;
        }
        // Clean target dir so retries start from a consistent state
        if (targetDir.exists()) {
            deleteRecursively(targetDir);
        }
        if (!targetDir.mkdirs() && !targetDir.exists()) {
            throw new IOException("Tidak dapat membuat direktori " + targetDir.getName());
        }

        SourceInfo src = findLocalSource(st.spec.archiveName);
        if (src.kind == SourceKind.NONE) {
            throw new IOException("File paket tidak ditemukan: " + st.spec.archiveName);
        }

        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        long bytesRead = 0L;
        long totalSize = Math.max(src.sizeBytes, 1L);
        int entryCount = 0;

        InputStream rawIn = openSourceStream(src);
        try (DigestInputStream digestIn = new DigestInputStream(new BufferedInputStream(rawIn), sha256);
             ZipInputStream zis = new ZipInputStream(digestIn)) {

            byte[] buffer = new byte[16384];
            ZipEntry entry;
            int lastReported = -1;

            while ((entry = zis.getNextEntry()) != null) {
                String entryName = entry.getName();
                File destFile = new File(targetDir, entryName);
                if (!isSafeZipTarget(targetDir, destFile)) {
                    throw new SecurityException("Zip path traversal diblokir: " + entryName);
                }

                if (entry.isDirectory()) {
                    if (!destFile.exists() && !destFile.mkdirs()) {
                        throw new IOException("Gagal membuat folder: " + entryName);
                    }
                } else {
                    File parent = destFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("Gagal membuat folder induk: " + parent.getName());
                    }
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(destFile))) {
                        int read;
                        while ((read = zis.read(buffer)) != -1) {
                            bos.write(buffer, 0, read);
                            bytesRead += read;
                            if (src.sizeBytes > 0) {
                                int pct = (int) Math.min(95, (bytesRead * 95L) / totalSize);
                                if (pct >= lastReported + 5) {
                                    lastReported = pct;
                                    st.progressPercent = pct;
                                    listener.onStateUpdated(
                                            allStates,
                                            computeOverallPercent(allStates),
                                            "Mengekstrak " + st.spec.name + " (" + pct + "%)"
                                    );
                                }
                            }
                        }
                    }
                    // Ensure Java binaries remain executable
                    if (st.spec.javaMajor > 0 && (entryName.endsWith("/bin/java") || "bin/java".equals(entryName))) {
                        //noinspection ResultOfMethodCallIgnored
                        destFile.setExecutable(true, false);
                    }
                    entryCount++;
                }
                zis.closeEntry();
            }
            // Drain trailing zip bytes so SHA-256 covers the full archive
            byte[] drain = new byte[4096];
            while (digestIn.read(drain) != -1) {
                // intentionally drained
            }
        }

        if (entryCount == 0) {
            deleteRecursively(targetDir);
            throw new IOException("Arsip kosong atau format ZIP tidak valid.");
        }

        String actualSha = toHexSha256(sha256.digest());
        if (st.expectedSha256 != null && !st.expectedSha256.isEmpty()
                && !st.expectedSha256.equalsIgnoreCase(actualSha)) {
            deleteRecursively(targetDir);
            throw new IOException("Verifikasi SHA-256 gagal (file rusak).");
        }

        // Verify required files inside extracted component directory
        List<String> required = collectRequiredFiles(st.spec);
        for (String rel : required) {
            File reqFile = new File(targetDir, rel);
            if (!reqFile.exists()) {
                deleteRecursively(targetDir);
                throw new IOException("File wajib hilang setelah ekstraksi: " + rel);
            }
        }

        // Write integrity receipt
        InstallReceipt receipt = new InstallReceipt();
        receipt.componentId = st.spec.id;
        receipt.archiveName = st.spec.archiveName;
        receipt.abi = detectedAbi;
        receipt.sha256 = actualSha;
        receipt.entryCount = entryCount;
        receipt.totalBytes = bytesRead;
        receipt.installedAtEpochMs = System.currentTimeMillis();

        try (FileOutputStream fos = new FileOutputStream(new File(targetDir, RECEIPT_FILE))) {
            fos.write(gson.toJson(receipt).getBytes(StandardCharsets.UTF_8));
        }
    }

    private List<String> collectRequiredFiles(ComponentSpec spec) {
        List<String> result = new ArrayList<>(spec.requiredFiles);
        ManifestEntry me = manifestEntries.get(spec.archiveName);
        if (me != null && me.requiredFiles != null) {
            for (String rel : me.requiredFiles) {
                if (!result.contains(rel)) result.add(rel);
            }
        }
        return result;
    }

    private boolean isInstalledAndValid(ComponentSpec spec, File targetDir) {
        if (!targetDir.exists() || !targetDir.isDirectory()) return false;
        File receiptFile = new File(targetDir, RECEIPT_FILE);
        if (!receiptFile.exists()) {
            // Also recognize pre-installed Java runtimes verified by JavaRuntimeManager
            if (spec.javaMajor > 0) {
                for (String rel : spec.requiredFiles) {
                    if (!new File(targetDir, rel).exists()) return false;
                }
                return !spec.requiredFiles.isEmpty();
            }
            return false;
        }
        try {
            String json = readFileToString(receiptFile);
            InstallReceipt receipt = gson.fromJson(json, InstallReceipt.class);
            if (receipt == null || !spec.id.equals(receipt.componentId) || receipt.entryCount <= 0) {
                return false;
            }
            if (!detectedAbi.equals(receipt.abi)) {
                return false;
            }
        } catch (Exception ignored) {
            return false;
        }
        for (String rel : collectRequiredFiles(spec)) {
            if (!new File(targetDir, rel).exists()) {
                return false;
            }
        }
        return true;
    }

    private static class SourceInfo {
        final SourceKind kind;
        final String assetPath;
        final File localFile;
        final long sizeBytes;

        SourceInfo(SourceKind kind, String assetPath, File localFile, long sizeBytes) {
            this.kind = kind;
            this.assetPath = assetPath;
            this.localFile = localFile;
            this.sizeBytes = sizeBytes;
        }
    }

    private SourceInfo findLocalSource(String archiveName) {
        // 1. Check APK assets/components/
        String assetPath = ASSET_DIR + "/" + archiveName;
        AssetManager am = context.getAssets();
        try (InputStream is = am.open(assetPath)) {
            long len = -1L;
            try {
                len = am.openFd(assetPath).getLength();
            } catch (Exception ignored) {
                // Compressed assets cannot expose FD length; stream extraction still works
            }
            return new SourceInfo(SourceKind.APK_ASSET, assetPath, null, len);
        } catch (IOException ignored) {
            // Not bundled in APK assets
        }

        // 2. Check app-scoped external component_packages directory
        if (externalPkgDir != null) {
            File extFile = new File(externalPkgDir, archiveName);
            if (extFile.exists() && extFile.isFile() && extFile.length() > 0) {
                return new SourceInfo(SourceKind.EXTERNAL_LOCAL, null, extFile, extFile.length());
            }
        }

        // 3. Check internal component_packages directory
        File intFile = new File(internalPkgDir, archiveName);
        if (intFile.exists() && intFile.isFile() && intFile.length() > 0) {
            return new SourceInfo(SourceKind.INTERNAL_LOCAL, null, intFile, intFile.length());
        }

        return new SourceInfo(SourceKind.NONE, null, null, -1L);
    }

    private InputStream openSourceStream(SourceInfo src) throws IOException {
        if (src.kind == SourceKind.APK_ASSET) {
            return context.getAssets().open(src.assetPath);
        }
        if (src.localFile != null) {
            return new FileInputStream(src.localFile);
        }
        throw new IOException("Sumber paket tidak tersedia.");
    }

    private void loadManifest() {
        String raw = null;
        // Prefer APK assets manifest
        try (InputStream is = context.getAssets().open(ASSET_DIR + "/" + MANIFEST_FILE)) {
            raw = readStreamToString(is);
        } catch (Exception ignored) {
            File localManifest = new File(externalPkgDir, MANIFEST_FILE);
            if (localManifest.exists()) {
                try {
                    raw = readFileToString(localManifest);
                } catch (Exception ignored2) {
                    raw = null;
                }
            }
        }
        if (raw == null || raw.trim().isEmpty()) return;
        try {
            JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
            if (!root.has("components")) return;
            JsonObject comps = root.getAsJsonObject("components");
            for (Map.Entry<String, JsonElement> e : comps.entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject obj = e.getValue().getAsJsonObject();
                ManifestEntry me = new ManifestEntry();
                if (obj.has("sha256") && !obj.get("sha256").isJsonNull()) {
                    me.sha256 = obj.get("sha256").getAsString().trim();
                }
                if (obj.has("requiredFiles") && obj.get("requiredFiles").isJsonArray()) {
                    for (JsonElement rf : obj.getAsJsonArray("requiredFiles")) {
                        me.requiredFiles.add(rf.getAsString());
                    }
                }
                manifestEntries.put(e.getKey(), me);
            }
        } catch (Exception ignored) {
            // Invalid optional manifest ignored gracefully
        }
    }

    private static String formatSourceLabel(SourceKind kind) {
        if (kind == SourceKind.APK_ASSET) return "paket APK";
        if (kind == SourceKind.EXTERNAL_LOCAL) return "penyimpanan lokal";
        if (kind == SourceKind.INTERNAL_LOCAL) return "cache internal";
        return "tidak tersedia";
    }

    private static String readFileToString(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            return readStreamToString(fis);
        }
    }

    private static String readStreamToString(InputStream is) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void deleteRecursively(File target) {
        if (target == null || !target.exists()) return;
        File[] children = target.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        target.delete();
    }
}
