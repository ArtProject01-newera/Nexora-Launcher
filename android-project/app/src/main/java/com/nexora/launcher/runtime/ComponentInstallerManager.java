package com.nexora.launcher.runtime;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;
import android.system.Os;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;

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
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Hybrid (Online + Offline) Component Installer engine for NEXORA Launcher.
 *
 * Workflow:
 * 1. Detect device ABI (arm64-v8a / armeabi-v7a).
 * 2. Restore already-installed components verified by receipt + required files.
 * 3. Detect local archives (APK assets/components/, external/internal component_packages/).
 * 4. For missing archives, resolve verified HTTPS sources from component_sources.json.
 * 5. Download missing components with ComponentDownloadManager (resumable .part + retries).
 * 6. Verify SHA-256 before atomic move and extraction.
 * 7. Extract .zip/.aar/.tar.xz or copy multi-JAR bundles with Zip-Slip / Tar-Slip protection.
 * 8. Verify all required files (including POSIX executable bit on bin/java).
 * 9. Persist installation receipt (.nexora_installed.json) under context.getFilesDir().
 *
 * Honest guarantees:
 * - Zero fake URLs, zero empty placeholder ZIPs, zero wrong-ABI runtime installs.
 * - Components lacking a verified standalone official archive stay NOT_AVAILABLE / BLOCKED
 *   unless provided locally.
 */
public class ComponentInstallerManager {

    public static final String ASSET_DIR = "components";
    public static final String MANIFEST_FILE = "components_manifest.json";
    public static final String SOURCES_MANIFEST_FILE = ComponentDownloadManifest.MANIFEST_FILE;
    public static final String RECEIPT_FILE = ".nexora_installed.json";
    private static final long PROGRESS_THROTTLE_MS = 220L;
    private static final long MAX_EXTRACT_BYTES = 1536L * 1024L * 1024L;
    private static final int MAX_EXTRACT_ENTRIES = 60000;
    private static final int MAX_MANIFEST_BYTES = 4 * 1024 * 1024;
    private static final long MIN_EXTRACT_HEADROOM_BYTES = 32L * 1024L * 1024L;
    private static final int XZ_MEMORY_LIMIT_KB_ARM64 = 65536; // 64 MB cap prevents LZMA2 OOM bombs
    private static final int XZ_MEMORY_LIMIT_KB_LOW_MEM = 32768; // 32 MB cap on ARMv7 / low-RAM devices
    private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();
    /** Single-flight lock so heavy extractions (Java Runtime / Native Libs) never overlap in RAM. */
    private static final Semaphore EXTRACTION_GATE = new Semaphore(1, true);

    public enum Status {
        NOT_AVAILABLE,
        READY_TO_DOWNLOAD,
        WAITING,
        DOWNLOADING,
        VERIFYING,
        INSTALLING,
        INSTALLED,
        FAILED
    }

    public enum SourceKind {
        NONE,
        APK_ASSET,
        EXTERNAL_LOCAL,
        INTERNAL_LOCAL,
        REMOTE_DOWNLOAD,
        BLOCKED_NO_SOURCE
    }

    public enum SetupStatus {
        NEEDS_SETUP,
        NEEDS_REPAIR,
        COMPLETED_VALID
    }

    public static class SetupEvaluation {
        public final SetupStatus setupStatus;
        public final List<ComponentState> states;
        public final List<String> validMandatoryIds;
        public final List<String> missingOrCorruptedIds;
        public final List<String> repairReasons;
        public final int manifestVersion;
        public final String manifestUpdatedAt;
        public final String targetAbi;
        public final String installDirectory;
        public final boolean allMandatoryValid;

        public SetupEvaluation(
                SetupStatus setupStatus,
                List<ComponentState> states,
                List<String> validMandatoryIds,
                List<String> missingOrCorruptedIds,
                List<String> repairReasons,
                int manifestVersion,
                String manifestUpdatedAt,
                String targetAbi,
                String installDirectory,
                boolean allMandatoryValid
        ) {
            this.setupStatus = setupStatus;
            this.states = states;
            this.validMandatoryIds = validMandatoryIds;
            this.missingOrCorruptedIds = missingOrCorruptedIds;
            this.repairReasons = repairReasons;
            this.manifestVersion = manifestVersion;
            this.manifestUpdatedAt = manifestUpdatedAt;
            this.targetAbi = targetAbi;
            this.installDirectory = installDirectory;
            this.allMandatoryValid = allMandatoryValid;
        }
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
        public String version;
        public int progressPercent;
        public int downloadPercent;
        public long downloadedBytes;
        public long speedBytesPerSec;
        public long packageSizeBytes;
        public String expectedSha256;
        public String sourceNote;
        public boolean hasResumablePart;
        public String archiveFormat;
        public int artifactCount;
        public List<String> dependencies = new ArrayList<>();
        public boolean repairNeeded;
        public String repairReason;
        public String installDirPath;

        public ComponentState(ComponentSpec spec) {
            this.spec = spec;
            this.status = Status.WAITING;
            this.sourceKind = SourceKind.NONE;
            this.detail = "Menunggu pemasangan";
            this.version = "";
            this.progressPercent = 0;
            this.downloadPercent = 0;
            this.downloadedBytes = 0L;
            this.speedBytesPerSec = 0L;
            this.packageSizeBytes = -1L;
            this.expectedSha256 = null;
            this.sourceNote = "";
            this.hasResumablePart = false;
            this.archiveFormat = "";
            this.artifactCount = 0;
            this.repairNeeded = false;
            this.repairReason = "";
            this.installDirPath = "";
        }

        public boolean isPackageAvailable() {
            return sourceKind == SourceKind.APK_ASSET
                    || sourceKind == SourceKind.EXTERNAL_LOCAL
                    || sourceKind == SourceKind.INTERNAL_LOCAL
                    || sourceKind == SourceKind.REMOTE_DOWNLOAD;
        }

        public boolean isLocalArchive() {
            return sourceKind == SourceKind.APK_ASSET
                    || sourceKind == SourceKind.EXTERNAL_LOCAL
                    || sourceKind == SourceKind.INTERNAL_LOCAL;
        }

        public boolean isRemoteDownload() {
            return sourceKind == SourceKind.REMOTE_DOWNLOAD;
        }

        public boolean isBlocked() {
            return sourceKind == SourceKind.BLOCKED_NO_SOURCE;
        }

        public ComponentState copy() {
            ComponentState clone = new ComponentState(this.spec);
            clone.status = this.status;
            clone.sourceKind = this.sourceKind;
            clone.detail = this.detail;
            clone.version = this.version;
            clone.progressPercent = this.progressPercent;
            clone.downloadPercent = this.downloadPercent;
            clone.downloadedBytes = this.downloadedBytes;
            clone.speedBytesPerSec = this.speedBytesPerSec;
            clone.packageSizeBytes = this.packageSizeBytes;
            clone.expectedSha256 = this.expectedSha256;
            clone.sourceNote = this.sourceNote;
            clone.hasResumablePart = this.hasResumablePart;
            clone.archiveFormat = this.archiveFormat;
            clone.artifactCount = this.artifactCount;
            clone.dependencies = this.dependencies != null ? new ArrayList<>(this.dependencies) : new ArrayList<>();
            clone.repairNeeded = this.repairNeeded;
            clone.repairReason = this.repairReason;
            clone.installDirPath = this.installDirPath;
            return clone;
        }
    }

    public static List<ComponentState> snapshotStates(List<ComponentState> states) {
        if (states == null) return Collections.emptyList();
        List<ComponentState> copy = new ArrayList<>(states.size());
        for (ComponentState st : states) {
            copy.add(st.copy());
        }
        return copy;
    }

    public interface InstallListener {
        void onStateUpdated(List<ComponentState> states, int downloadPercent, int overallPercent, String message);
        void onFinished(List<ComponentState> states, boolean allSucceeded, String message);
    }

    /** Optional richer progress listener separating download, verification, extraction, and active component name. */
    public interface DetailedInstallListener extends InstallListener {
        void onDetailedProgress(
                List<ComponentState> states,
                String activeComponentId,
                String activeComponentName,
                String activeStage,
                int downloadPercent,
                int verifyPercent,
                int extractPercent,
                int installPercent,
                int overallPercent,
                String message
        );
    }

    private static class ManifestEntry {
        String componentId;
        String archiveName;
        String archiveFormat;
        String version;
        long sizeBytes;
        String sha256;
        List<String> requiredFiles = new ArrayList<>();
    }

    private static class InstallReceipt {
        String componentId;
        String version;
        String archiveName;
        String abi;
        String sha256;
        int entryCount;
        long totalBytes;
        long installedAtEpochMs;
    }

    private final Context context;
    private final String detectedAbi;
    private final int androidApiLevel;
    private final File filesDir;
    private final File componentsRoot;
    private final File runtimesRoot;
    private final File downloadsRoot;
    private final File manifestsRoot;
    private final File internalPkgDir;
    private final File externalPkgDir;
    private final ComponentDownloadManager downloadManager;
    private final Gson gson = new Gson();
    private final Map<String, ManifestEntry> manifestEntries = new HashMap<>();
    private final Map<String, ManifestEntry> manifestEntriesById = new HashMap<>();
    private Map<String, ComponentDownloadManifest.ManifestComponent> remoteSources = new HashMap<>();
    private int manifestSchemaVersion = 0;
    private String manifestUpdatedAt = "";
    private volatile AtomicBoolean activeCancelFlag = new AtomicBoolean(false);
    private volatile long lastEmitMs = 0L;
    private volatile int lastEmitOverall = -1;
    private volatile String lastEmitStage = "";
    private volatile String lastEmitComponentId = "";
    private volatile String currentActiveComponentId = "";
    private volatile String currentActiveComponentName = "";
    private volatile String currentActiveStage = "idle";
    private volatile int currentVerifyPercent = 0;
    private volatile int currentExtractPercent = 0;
    private volatile int currentInstallPercent = 0;
    private volatile int maxObservedOverall = 0;

    public ComponentInstallerManager(Context context) {
        this.context = context.getApplicationContext();
        String flavorAbi = com.nexora.launcher.BuildConfig.TARGET_ABI;
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(this.context);
        this.detectedAbi = (flavorAbi != null && !flavorAbi.isEmpty()) ? flavorAbi : caps.primaryAbi;
        this.androidApiLevel = caps.androidApiLevel;
        this.filesDir = this.context.getFilesDir();
        this.componentsRoot = new File(this.filesDir, "components");
        this.runtimesRoot = new File(this.filesDir, "runtimes");
        this.downloadsRoot = new File(this.filesDir, "component_downloads");
        this.manifestsRoot = new File(this.filesDir, "component_manifests");
        this.internalPkgDir = new File(this.filesDir, "component_packages");
        File ext = this.context.getExternalFilesDir("component_packages");
        this.externalPkgDir = ext != null ? ext : this.internalPkgDir;
        this.downloadManager = new ComponentDownloadManager(this.context);
        ensureStorageDirs();
        cleanupStaleTempDirs();
        loadManifest();
        loadSourcesManifest();
    }

    private void ensureStorageDirs() {
        File[] dirs = new File[]{componentsRoot, runtimesRoot, downloadsRoot, manifestsRoot, internalPkgDir};
        for (File d : dirs) {
            if (!d.exists()) {
                //noinspection ResultOfMethodCallIgnored
                d.mkdirs();
            }
        }
    }

    public void cleanupStaleTempDirs() {
        File[] roots = new File[]{componentsRoot, runtimesRoot};
        for (File root : roots) {
            if (root == null || !root.isDirectory()) continue;
            File[] children = root.listFiles();
            if (children == null) continue;
            for (File child : children) {
                String name = child.getName();
                if (child.isDirectory() && (name.contains(".staging-") || name.contains(".backup-"))) {
                    deleteRecursively(child);
                }
            }
        }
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

    public File getDownloadsDirectory() {
        return downloadsRoot;
    }

    public File getInstallRootDirectory() {
        return filesDir;
    }

    public int getManifestSchemaVersion() {
        return manifestSchemaVersion;
    }

    public String getManifestUpdatedAt() {
        return manifestUpdatedAt;
    }

    public void cancelActiveOperation() {
        activeCancelFlag.set(true);
    }

    public boolean isNetworkAvailable() {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network active = cm.getActiveNetwork();
                if (active == null) return false;
                NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                return caps != null
                        && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            } else {
                //noinspection deprecation
                NetworkInfo info = cm.getActiveNetworkInfo();
                //noinspection deprecation
                return info != null && info.isConnected();
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Pure static catalog helper (testable on JVM without Android Context).
     * ARM64 and ARMv7 both expose verified Java 8, 17, 21, and optional Java 25 runtimes
     * pointing strictly to matching-ABI binaries.
     */
    public static List<ComponentSpec> buildCatalogForAbi(String abi) {
        boolean isArm64 = "arm64-v8a".equals(abi);
        boolean isArmV7 = "armeabi-v7a".equals(abi);
        boolean supportedAbi = isArm64 || isArmV7;
        String abiLabel = isArm64 ? "ARM64" : (isArmV7 ? "ARMv7" : abi);

        List<ComponentSpec> list = new ArrayList<>();
        list.add(new ComponentSpec(
                "java_8",
                "Java Runtime 8",
                "Runtime Java 8 untuk Minecraft 1.16 ke bawah (" + abiLabel + ")",
                "jre-8-" + abi + ".zip",
                "runtimes/jre-8-" + abi,
                supportedAbi,
                JavaRuntimeManager.isJavaSupportedOnAbi(8, abi),
                8,
                Arrays.asList(JavaRuntimeManager.getRequiredRuntimeFiles(8, abi))
        ));
        list.add(new ComponentSpec(
                "java_17",
                "Java Runtime 17",
                "Runtime Java 17 untuk Minecraft 1.17 – 1.20.4 (" + abiLabel + ")",
                "jre-17-" + abi + ".zip",
                "runtimes/jre-17-" + abi,
                supportedAbi,
                JavaRuntimeManager.isJavaSupportedOnAbi(17, abi),
                17,
                Arrays.asList(JavaRuntimeManager.getRequiredRuntimeFiles(17, abi))
        ));
        list.add(new ComponentSpec(
                "java_21",
                "Java Runtime 21",
                "Runtime Java 21 untuk Minecraft 1.20.5+ (" + abiLabel + ")",
                "jre-21-" + abi + ".zip",
                "runtimes/jre-21-" + abi,
                supportedAbi,
                JavaRuntimeManager.isJavaSupportedOnAbi(21, abi),
                21,
                Arrays.asList(JavaRuntimeManager.getRequiredRuntimeFiles(21, abi))
        ));
        list.add(new ComponentSpec(
                "java_25",
                "Java Runtime 25",
                "Runtime Java 25 opsional (" + abiLabel + ")",
                "jre-25-" + abi + ".zip",
                "runtimes/jre-25-" + abi,
                false,
                JavaRuntimeManager.isJavaSupportedOnAbi(25, abi),
                25,
                Arrays.asList(JavaRuntimeManager.getRequiredRuntimeFiles(25, abi))
        ));
        list.add(new ComponentSpec(
                "caciocavallo",
                "CacioCavallo",
                "Backend GUI AWT untuk Java di Android",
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
                "Library grafis dan input LWJGL 3",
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
                "Akses fungsi native sistem Android",
                "jna.zip",
                "components/jna",
                true,
                true,
                0,
                Collections.<String>emptyList()
        ));
        list.add(new ComponentSpec(
                "native_libs",
                "Native Libraries (" + abiLabel + ")",
                "Library native GL4ES / OpenAL / LWJGL .so (" + abiLabel + ")",
                "native-libs-" + abi + ".zip",
                "components/native-libs-" + abi,
                supportedAbi,
                supportedAbi,
                0,
                Arrays.asList(
                        "libgl4es_114.so",
                        "libopenal.so",
                        "liblwjgl.so",
                        "liblwjgl_opengl.so",
                        "liblwjgl_stb.so",
                        "liblwjgl_nanovg.so",
                        "liblwjgl_tinyfd.so",
                        "libfreetype.so",
                        "libOSMesa.so",
                        "libunpack200.so"
                )
        ));
        list.add(new ComponentSpec(
                "launcher_components",
                "Launcher Components",
                "Patcher, injector & XML keamanan Log4j NEXORA",
                "nexora-launcher-components.zip",
                "components/launcher-components",
                true,
                true,
                0,
                Arrays.asList(
                        "MioLibPatcher/MioLibPatcher.jar",
                        "arc_dns_injector/arc_dns_injector.jar",
                        "forge_installer/forge_installer.jar",
                        "methods_injector_agent/lwjgl2_methods_injector.jar",
                        "methods_injector_agent/methods_injector_agent.jar",
                        "security/log4j-rce-patch-1.12.xml",
                        "security/log4j-rce-patch-1.21.2.xml",
                        "security/log4j-rce-patch-1.7.xml"
                )
        ));
        return list;
    }

    /**
     * Enables install button when:
     * - No active download/verify/install is in progress.
     * - All mandatory supported components are either INSTALLED or have a valid local/remote source.
     * - At least one supported component still needs installation.
     */
    public static boolean canStartInstall(List<ComponentState> states) {
        if (states == null || states.isEmpty()) return false;
        boolean hasPendingInstall = false;
        for (ComponentState st : states) {
            if (isBusyStatus(st.status)) {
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
     * Hybrid partial install check: returns true when at least one pending supported component
     * can be downloaded or installed (even if some separate components remain blocked).
     */
    public static boolean hasAnyActionableComponent(List<ComponentState> states) {
        if (states == null || states.isEmpty()) return false;
        for (ComponentState st : states) {
            if (isBusyStatus(st.status)) return false;
        }
        for (ComponentState st : states) {
            if (st.spec.supportedOnAbi && st.status != Status.INSTALLED && st.isPackageAvailable()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isBusyStatus(Status status) {
        return status == Status.DOWNLOADING
                || status == Status.VERIFYING
                || status == Status.INSTALLING;
    }

    public static boolean areAllMandatoryInstalled(List<ComponentState> states) {
        if (states == null || states.isEmpty()) return false;
        boolean sawMandatory = false;
        for (ComponentState st : states) {
            if (st.spec.supportedOnAbi && st.spec.mandatory) {
                sawMandatory = true;
                if (st.status != Status.INSTALLED) {
                    return false;
                }
            }
        }
        return sawMandatory;
    }

    /**
     * Returns true ONLY when every mandatory supported component is either already
     * verified on disk or bundled locally (APK assets / local archive), requiring zero download.
     */
    public static boolean isFullBundleOfflineReady(List<ComponentState> states) {
        if (states == null || states.isEmpty()) return false;
        boolean sawMandatory = false;
        for (ComponentState st : states) {
            if (st.spec.supportedOnAbi && st.spec.mandatory) {
                sawMandatory = true;
                if (st.status != Status.INSTALLED && !st.isLocalArchive()) {
                    return false;
                }
            }
        }
        return sawMandatory;
    }

    public static int countInstalled(List<ComponentState> states) {
        if (states == null) return 0;
        int count = 0;
        for (ComponentState st : states) {
            if (st.spec.supportedOnAbi && st.status == Status.INSTALLED) count++;
        }
        return count;
    }

    public static int countSupported(List<ComponentState> states) {
        if (states == null) return 0;
        int count = 0;
        for (ComponentState st : states) {
            if (st.spec.supportedOnAbi) count++;
        }
        return count;
    }

    public static long getTotalDownloadBytes(List<ComponentState> states) {
        if (states == null) return 0L;
        long total = 0L;
        for (ComponentState st : states) {
            if (st.spec.supportedOnAbi && st.status != Status.INSTALLED && st.isRemoteDownload() && st.packageSizeBytes > 0) {
                total += st.packageSizeBytes;
            }
        }
        return total;
    }

    public static boolean isSafeZipTarget(File targetRoot, File destFile) throws IOException {
        String rootCanonical = targetRoot.getCanonicalPath();
        String destCanonical = destFile.getCanonicalPath();
        return destCanonical.equals(rootCanonical)
                || destCanonical.startsWith(rootCanonical + File.separator);
    }

    public static String toHexSha256(byte[] digest) {
        char[] out = new char[digest.length * 2];
        for (int i = 0; i < digest.length; i++) {
            int v = digest[i] & 0xFF;
            out[i * 2] = HEX_CHARS[v >>> 4];
            out[i * 2 + 1] = HEX_CHARS[v & 0x0F];
        }
        return new String(out);
    }

    public List<ComponentState> inspectAll() {
        boolean online = isNetworkAvailable();
        List<ComponentSpec> specs = buildCatalogForAbi(detectedAbi);
        List<ComponentState> states = new ArrayList<>();
        for (ComponentSpec spec : specs) {
            ComponentState state = new ComponentState(spec);
            ManifestEntry me = manifestEntries.get(spec.archiveName);
            if (me != null) {
                state.expectedSha256 = me.sha256;
            }
            ComponentDownloadManifest.ManifestComponent remote = remoteSources.get(spec.id);
            if (remote != null) {
                state.version = remote.version != null ? remote.version : "";
                state.sourceNote = remote.sourceNote != null ? remote.sourceNote : "";
                state.archiveFormat = remote.archiveFormat != null ? remote.archiveFormat : "";
                state.artifactCount = remote.getVerifiedArtifacts().size();
                if (remote.dependencies != null) {
                    state.dependencies = new ArrayList<>(remote.dependencies);
                }
            }

            File targetDir = new File(filesDir, spec.installSubdir);
            state.installDirPath = targetDir.getAbsolutePath();
            if (!spec.supportedOnAbi) {
                state.status = Status.NOT_AVAILABLE;
                state.sourceKind = SourceKind.BLOCKED_NO_SOURCE;
                state.detail = "Tidak diperlukan / tidak didukung pada " + detectedAbi;
                states.add(state);
                continue;
            }

            String validationError = validateComponentReason(spec, targetDir);
            if (validationError == null) {
                state.status = Status.INSTALLED;
                state.progressPercent = 100;
                state.downloadPercent = 100;
                state.repairNeeded = false;
                state.repairReason = "";
                InstallReceipt receipt = readReceipt(targetDir);
                if (receipt != null && receipt.version != null && !receipt.version.isEmpty() && state.version.isEmpty()) {
                    state.version = receipt.version;
                }
                if (receipt != null && receipt.sha256 != null && !receipt.sha256.isEmpty()) {
                    state.expectedSha256 = receipt.sha256;
                }
                state.detail = "Terpasang & terverifikasi" + (state.version.isEmpty() ? "" : " · " + state.version);
                states.add(state);
                continue;
            }

            boolean hasExistingArtifacts = targetDir.exists() && targetDir.isDirectory();
            if (hasExistingArtifacts) {
                state.repairNeeded = true;
                state.repairReason = validationError;
            }

            // 1. Check bundled APK assets and local archives first (strict offline-first priority)
            SourceInfo local = findLocalSourceForComponent(spec, remote);
            if (local.kind != SourceKind.NONE) {
                state.sourceKind = local.kind;
                ManifestEntry matchedEntry = manifestEntries.get(local.matchedArchiveName);
                if (matchedEntry == null && remote != null && local.matchedArchiveName.equals(remote.archiveName)) {
                    state.expectedSha256 = remote.sha256 != null ? remote.sha256 : state.expectedSha256;
                } else if (matchedEntry != null) {
                    if (matchedEntry.sha256 != null && !matchedEntry.sha256.isEmpty()) {
                        state.expectedSha256 = matchedEntry.sha256;
                    }
                    if (matchedEntry.version != null && !matchedEntry.version.isEmpty()) {
                        state.version = matchedEntry.version;
                    }
                    if (matchedEntry.archiveFormat != null && !matchedEntry.archiveFormat.isEmpty()) {
                        state.archiveFormat = matchedEntry.archiveFormat;
                    }
                }
                if (state.archiveFormat.isEmpty()) {
                    state.archiveFormat = inferArchiveFormat(local.matchedArchiveName);
                }
                state.packageSizeBytes = local.sizeBytes > 0
                        ? local.sizeBytes
                        : (matchedEntry != null && matchedEntry.sizeBytes > 0 ? matchedEntry.sizeBytes : -1L);
                state.status = Status.WAITING;
                state.detail = local.kind == SourceKind.APK_ASSET
                        ? "Tersedia di dalam APK (offline)"
                        : "Siap dipasang dari " + formatSourceLabel(local.kind);
                states.add(state);
                continue;
            }

            // 2. Check remote verified manifest source
            if (remote != null && remote.hasVerifiedDownload()) {
                state.packageSizeBytes = remote.getTotalDownloadSizeBytes();
                state.expectedSha256 = remote.sha256 != null && !remote.sha256.isEmpty()
                        ? remote.sha256
                        : state.expectedSha256;
                state.hasResumablePart = hasAnyPartFile(spec.id, remote);

                if (online) {
                    state.sourceKind = SourceKind.REMOTE_DOWNLOAD;
                    state.status = Status.READY_TO_DOWNLOAD;
                    String sizeText = ComponentDownloadManager.formatBytes(state.packageSizeBytes);
                    state.detail = (state.hasResumablePart ? "Resume tersedia · " : "Siap diunduh · ")
                            + sizeText + (state.version.isEmpty() ? "" : " · " + state.version);
                } else {
                    state.sourceKind = SourceKind.REMOTE_DOWNLOAD;
                    state.status = Status.NOT_AVAILABLE;
                    state.detail = "Offline — hubungkan internet untuk mengunduh ("
                            + ComponentDownloadManager.formatBytes(state.packageSizeBytes) + ")";
                }
                states.add(state);
                continue;
            }

            // 3. Honest BLOCKED state when neither local archive nor verified remote source exists
            state.sourceKind = SourceKind.BLOCKED_NO_SOURCE;
            state.status = Status.NOT_AVAILABLE;
            if (remote != null && remote.isBlocked() && remote.sourceNote != null && !remote.sourceNote.isEmpty()) {
                state.detail = remote.sourceNote;
            } else {
                state.detail = (spec.mandatory ? "File wajib belum tersedia: " : "Opsional belum tersedia: ")
                        + spec.archiveName;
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

    public List<String> getBlockedMandatoryComponents(List<ComponentState> states) {
        List<String> blocked = new ArrayList<>();
        for (ComponentState st : states) {
            if (st.status != Status.INSTALLED
                    && st.spec.mandatory
                    && st.spec.supportedOnAbi
                    && st.isBlocked()) {
                blocked.add(st.spec.name);
            }
        }
        return blocked;
    }

    /**
     * Evaluates the real installation & first-time setup status on disk.
     * Never trusts setupCompleted alone: verifies receipts, required files, and ELF ABI headers.
     */
    public SetupEvaluation evaluateSetupState(SetupStateStore store) {
        SetupStateStore.SetupState saved = store != null ? store.load() : new SetupStateStore.SetupState();
        List<ComponentState> states = inspectAll();
        List<String> validMandatory = new ArrayList<>();
        List<String> missingOrCorrupt = new ArrayList<>();
        List<String> repairReasons = new ArrayList<>();

        boolean previouslyCompleted = saved.setupCompleted;
        boolean abiChanged = saved.targetAbi != null
                && !saved.targetAbi.isEmpty()
                && !detectedAbi.equals(saved.targetAbi);

        for (ComponentState st : states) {
            if (!st.spec.supportedOnAbi) continue;
            if (st.status == Status.INSTALLED) {
                if (st.spec.mandatory) validMandatory.add(st.spec.id);
            } else if (st.spec.mandatory) {
                missingOrCorrupt.add(st.spec.id);
                if (previouslyCompleted || st.repairNeeded) {
                    st.repairNeeded = true;
                    String reason = st.repairReason != null && !st.repairReason.isEmpty()
                            ? st.repairReason
                            : (abiChanged
                                ? "Arsitektur berubah dari " + saved.targetAbi + " ke " + detectedAbi
                                : "Komponen wajib hilang atau tidak valid");
                    st.repairReason = reason;
                    repairReasons.add(st.spec.name + ": " + reason);
                }
            } else if (saved.components != null && saved.components.containsKey(st.spec.id)) {
                st.repairNeeded = true;
                if (st.repairReason == null || st.repairReason.isEmpty()) {
                    st.repairReason = "Komponen opsional yang sebelumnya terpasang hilang atau rusak";
                }
            }
        }

        boolean allMandatoryValid = areAllMandatoryInstalled(states);
        SetupStatus status;
        if (allMandatoryValid && previouslyCompleted && !abiChanged) {
            status = SetupStatus.COMPLETED_VALID;
            if (store != null) {
                store.touchLastVerified(saved, System.currentTimeMillis());
            }
        } else if (!allMandatoryValid && (previouslyCompleted || !validMandatory.isEmpty())) {
            status = previouslyCompleted ? SetupStatus.NEEDS_REPAIR : SetupStatus.NEEDS_SETUP;
        } else if (allMandatoryValid) {
            // Physically valid, waiting for user to press START NEXORA to finalize permanent record
            status = SetupStatus.NEEDS_SETUP;
        } else {
            status = SetupStatus.NEEDS_SETUP;
        }

        return new SetupEvaluation(
                status,
                states,
                validMandatory,
                missingOrCorrupt,
                repairReasons,
                manifestSchemaVersion,
                manifestUpdatedAt,
                detectedAbi,
                filesDir.getAbsolutePath(),
                allMandatoryValid
        );
    }

    /**
     * Permanently records setup completion ONLY after verifying every mandatory component
     * is genuinely installed and valid on disk for this ABI.
     */
    public SetupStateStore.SetupState persistCompletedSetup(
            SetupStateStore store,
            List<ComponentState> states
    ) throws IOException {
        List<ComponentState> freshStates = inspectAll();
        if (!areAllMandatoryInstalled(freshStates)) {
            throw new IllegalStateException("Tidak dapat menyelesaikan setup: masih ada komponen wajib yang belum terpasang atau tidak valid.");
        }
        long now = System.currentTimeMillis();
        SetupStateStore.SetupState record = new SetupStateStore.SetupState();
        record.setupCompleted = true;
        record.manifestVersion = manifestSchemaVersion;
        record.manifestUpdatedAt = manifestUpdatedAt;
        record.targetAbi = detectedAbi;
        record.installDirectory = filesDir.getAbsolutePath();
        record.completedAtEpochMs = now;
        record.lastVerifiedAtEpochMs = now;

        for (ComponentState st : freshStates) {
            if (!st.spec.supportedOnAbi || st.status != Status.INSTALLED) continue;
            File targetDir = new File(filesDir, st.spec.installSubdir);
            InstallReceipt receipt = readReceipt(targetDir);
            SetupStateStore.ComponentRecord cr = new SetupStateStore.ComponentRecord();
            cr.id = st.spec.id;
            cr.name = st.spec.name;
            cr.version = !st.version.isEmpty() ? st.version : (receipt != null && receipt.version != null ? receipt.version : "");
            cr.abi = detectedAbi;
            cr.sha256 = receipt != null && receipt.sha256 != null ? receipt.sha256 : (st.expectedSha256 != null ? st.expectedSha256 : "");
            cr.installDir = targetDir.getAbsolutePath();
            cr.entryCount = receipt != null ? receipt.entryCount : 0;
            cr.totalBytes = receipt != null ? receipt.totalBytes : 0L;
            cr.mandatory = st.spec.mandatory;
            cr.installedAtEpochMs = receipt != null ? receipt.installedAtEpochMs : now;
            record.components.put(cr.id, cr);
        }

        store.save(record);
        if (states != null) {
            for (int i = 0; i < states.size() && i < freshStates.size(); i++) {
                states.get(i).status = freshStates.get(i).status;
                states.get(i).repairNeeded = false;
                states.get(i).repairReason = "";
            }
        }
        return record;
    }

    /**
     * Downloads (if remote) and installs pending components on the caller's background thread.
     * Already-installed valid components are never re-downloaded.
     */
    public void installPending(List<ComponentState> states, String onlyComponentId, InstallListener listener) {
        installPending(states, onlyComponentId, new AtomicBoolean(false), listener);
    }

    /**
     * Downloads (if remote) and installs pending components on the caller's background thread.
     * - Mandatory components are prioritized before optional components.
     * - Already-installed valid components are never re-downloaded.
     * - Heavy extractions are serialized via EXTRACTION_GATE to prevent OOM on 3 GB RAM devices.
     * - Emits defensive state snapshots so UI reads never race with worker mutations.
     */
    public void installPending(
            List<ComponentState> inputStates,
            String onlyComponentId,
            AtomicBoolean externalCancelFlag,
            InstallListener listener
    ) {
        AtomicBoolean cancelFlag = externalCancelFlag != null ? externalCancelFlag : new AtomicBoolean(false);
        this.activeCancelFlag = cancelFlag;
        this.lastEmitMs = 0L;
        this.lastEmitOverall = -1;
        this.lastEmitStage = "";
        this.lastEmitComponentId = "";
        this.maxObservedOverall = 0;
        this.currentVerifyPercent = 0;
        this.currentExtractPercent = 0;
        this.currentInstallPercent = 0;

        // Work on our own defensive snapshot list to avoid ConcurrentModificationException with UI
        List<ComponentState> states = snapshotStates(inputStates);

        // Priority queue: mandatory components first, optional components last
        List<ComponentState> queueOrder = new ArrayList<>();
        for (ComponentState st : states) {
            boolean matchesFilter = (onlyComponentId == null || onlyComponentId.equals(st.spec.id));
            if (matchesFilter && st.status != Status.INSTALLED && st.spec.supportedOnAbi && st.isPackageAvailable() && st.spec.mandatory) {
                queueOrder.add(st);
            }
        }
        for (ComponentState st : states) {
            boolean matchesFilter = (onlyComponentId == null || onlyComponentId.equals(st.spec.id));
            if (matchesFilter && st.status != Status.INSTALLED && st.spec.supportedOnAbi && st.isPackageAvailable() && !st.spec.mandatory) {
                queueOrder.add(st);
            }
        }

        int totalToProcess = queueOrder.size();
        if (totalToProcess == 0) {
            if (listener != null) {
                listener.onFinished(snapshotStates(states), areAllMandatoryInstalled(states),
                        "Tidak ada komponen yang siap diunduh atau dipasang.");
            }
            return;
        }

        int processed = 0;
        boolean anyFailed = false;
        boolean cancelled = false;
        String lastErrorSummary = "";

        for (ComponentState st : queueOrder) {
            if (cancelFlag.get()) {
                cancelled = true;
                break;
            }

            currentActiveComponentId = st.spec.id;
            currentActiveComponentName = st.spec.name;
            currentVerifyPercent = 0;
            currentExtractPercent = 0;
            currentInstallPercent = 0;

            try {
                if (st.isLocalArchive()) {
                    st.status = Status.INSTALLING;
                    st.progressPercent = 5;
                    st.detail = "Mengekstrak " + st.spec.archiveName + "...";
                    setActiveStage("extracting", 0, 5, 5);
                    notifyUpdateForce(listener, states, "Mengekstrak " + st.spec.name + "...");
                    acquireExtractionGate(cancelFlag);
                    try {
                        installFromLocalArchive(st, cancelFlag, listener, states);
                    } finally {
                        EXTRACTION_GATE.release();
                    }
                } else if (st.isRemoteDownload()) {
                    if (!isNetworkAvailable()) {
                        throw new IOException("Tidak ada koneksi internet untuk mengunduh " + st.spec.name + ".");
                    }
                    installFromRemoteManifest(st, cancelFlag, listener, states);
                }

                st.status = Status.INSTALLED;
                st.progressPercent = 100;
                st.downloadPercent = 100;
                st.speedBytesPerSec = 0L;
                st.hasResumablePart = false;
                st.repairNeeded = false;
                st.repairReason = "";
                st.detail = "Terpasang & terverifikasi" + (st.version.isEmpty() ? "" : " · " + st.version);
                setActiveStage("installed", 100, 100, 100);
            } catch (ComponentDownloadManager.DownloadCancelledException ex) {
                cancelled = true;
                st.status = st.isRemoteDownload() ? Status.READY_TO_DOWNLOAD : Status.WAITING;
                st.speedBytesPerSec = 0L;
                st.hasResumablePart = st.isRemoteDownload();
                st.detail = "Dijeda — progres disimpan untuk resume.";
                setActiveStage("paused", currentVerifyPercent, currentExtractPercent, currentInstallPercent);
                notifyUpdateForce(listener, states, ex.getMessage());
                break;
            } catch (OutOfMemoryError oom) {
                anyFailed = true;
                st.status = Status.FAILED;
                st.speedBytesPerSec = 0L;
                lastErrorSummary = "Memori (RAM) tidak cukup saat memasang " + st.spec.name + ". Tutup aplikasi lain lalu coba lagi.";
                st.detail = lastErrorSummary;
                cleanupStaleTempDirs();
                setActiveStage("error", currentVerifyPercent, currentExtractPercent, currentInstallPercent);
            } catch (Exception ex) {
                anyFailed = true;
                st.status = Status.FAILED;
                st.speedBytesPerSec = 0L;
                String msg = ex.getMessage() != null ? ex.getMessage() : "Kesalahan instalasi";
                lastErrorSummary = msg;
                st.detail = "Gagal: " + msg;
                setActiveStage("error", currentVerifyPercent, currentExtractPercent, currentInstallPercent);
            }
            processed++;
            notifyUpdateForce(listener, states,
                    "Progres: " + processed + "/" + totalToProcess + " komponen · " + st.spec.name);
        }

        currentActiveComponentId = "";
        currentActiveComponentName = "";
        currentActiveStage = cancelled ? "paused" : (anyFailed ? "error" : "done");

        if (listener == null) return;
        if (cancelled) {
            listener.onFinished(snapshotStates(states), false,
                    "Download dijeda. Tekan DOWNLOAD & INSTALL untuk melanjutkan.");
            return;
        }
        List<String> blocked = getBlockedMandatoryComponents(states);
        String summary;
        if (anyFailed) {
            summary = !lastErrorSummary.isEmpty()
                    ? "Sebagian gagal: " + lastErrorSummary
                    : "Sebagian komponen gagal diproses. Gunakan tombol Retry.";
        } else if (!blocked.isEmpty()) {
            summary = "Komponen online terpasang. " + blocked.size()
                    + " komponen wajib masih memerlukan arsip lokal.";
        } else {
            summary = "Semua komponen berhasil dipasang & terverifikasi.";
        }
        listener.onFinished(snapshotStates(states), !anyFailed && blocked.isEmpty(), summary);
    }

    private void acquireExtractionGate(AtomicBoolean cancelFlag) throws ComponentDownloadManager.DownloadCancelledException {
        while (true) {
            if (cancelFlag != null && cancelFlag.get()) {
                throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi dibatalkan.");
            }
            try {
                if (EXTRACTION_GATE.tryAcquire(150L, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    return;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi terinterupsi.");
            }
        }
    }

    private void setActiveStage(String stage, int verifyPct, int extractPct, int installPct) {
        this.currentActiveStage = stage;
        this.currentVerifyPercent = Math.max(0, Math.min(100, verifyPct));
        this.currentExtractPercent = Math.max(0, Math.min(100, extractPct));
        this.currentInstallPercent = Math.max(0, Math.min(100, installPct));
    }

    private void notifyUpdate(InstallListener listener, List<ComponentState> states, String message) {
        emitProgress(listener, states, message, false);
    }

    private void notifyUpdateForce(InstallListener listener, List<ComponentState> states, String message) {
        emitProgress(listener, states, message, true);
    }

    private void emitProgress(InstallListener listener, List<ComponentState> states, String message, boolean force) {
        if (listener == null) return;
        long now = System.currentTimeMillis();
        int rawOverall = computeOverallPercent(states);
        // Never report 100% overall while any supported mandatory component is still unverified
        if (rawOverall >= 100 && !areAllMandatoryInstalled(states)) {
            rawOverall = 99;
        }
        // Keep overall progress monotonic during an active installation run
        int monotonicOverall = Math.max(maxObservedOverall, rawOverall);
        boolean stageChanged = !currentActiveStage.equals(lastEmitStage)
                || !currentActiveComponentId.equals(lastEmitComponentId);
        boolean pctChanged = monotonicOverall != lastEmitOverall;
        boolean elapsed = (now - lastEmitMs) >= PROGRESS_THROTTLE_MS;

        if (!force && !stageChanged && !(elapsed && (pctChanged || (now - lastEmitMs) >= PROGRESS_THROTTLE_MS))) {
            return;
        }
        if (!force && !stageChanged && !elapsed) {
            return;
        }

        lastEmitMs = now;
        lastEmitOverall = monotonicOverall;
        lastEmitStage = currentActiveStage;
        lastEmitComponentId = currentActiveComponentId;
        maxObservedOverall = monotonicOverall;

        int dlPct = computeDownloadPercent(states);
        List<ComponentState> snap = snapshotStates(states);
        if (listener instanceof DetailedInstallListener) {
            ((DetailedInstallListener) listener).onDetailedProgress(
                    snap,
                    currentActiveComponentId,
                    currentActiveComponentName,
                    currentActiveStage,
                    dlPct,
                    currentVerifyPercent,
                    currentExtractPercent,
                    currentInstallPercent,
                    monotonicOverall,
                    message
            );
        } else {
            listener.onStateUpdated(snap, dlPct, monotonicOverall, message);
        }
    }

    public static int computeDownloadPercent(List<ComponentState> states) {
        if (states == null || states.isEmpty()) return 0;
        long totalBytes = 0L;
        long doneBytes = 0L;
        for (ComponentState st : states) {
            if (!st.spec.supportedOnAbi || (!st.isRemoteDownload() && st.status != Status.INSTALLED)) {
                continue;
            }
            long sz = st.packageSizeBytes > 0 ? st.packageSizeBytes : 0L;
            if (sz == 0L) continue;
            totalBytes += sz;
            if (st.status == Status.INSTALLED || st.status == Status.VERIFYING || st.status == Status.INSTALLING) {
                doneBytes += sz;
            } else if (st.status == Status.DOWNLOADING) {
                doneBytes += Math.min(sz, Math.max(0L, st.downloadedBytes));
            }
        }
        if (totalBytes == 0L) {
            return areAllMandatoryInstalled(states) ? 100 : 0;
        }
        return (int) Math.min(100L, Math.round((doneBytes * 100.0) / totalBytes));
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
            else if (st.status == Status.INSTALLING) sum += 70 + Math.round((Math.max(0, Math.min(100, st.progressPercent)) * 29f) / 100f);
            else if (st.status == Status.VERIFYING) sum += 65;
            else if (st.status == Status.DOWNLOADING) sum += Math.round((Math.max(0, Math.min(100, st.downloadPercent)) * 60f) / 100f);
        }
        return counted == 0 ? 0 : Math.round(sum / (float) counted);
    }

    private void installFromRemoteManifest(
            ComponentState st,
            AtomicBoolean cancelFlag,
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        ComponentDownloadManifest.ManifestComponent remote = remoteSources.get(st.spec.id);
        if (remote == null || !remote.hasVerifiedDownload()) {
            throw new IOException("Manifest download tidak valid untuk " + st.spec.name);
        }
        File targetDir = new File(filesDir, st.spec.installSubdir);
        if (isInstalledAndValid(st.spec, targetDir)) {
            return;
        }

        List<ComponentDownloadManifest.ArtifactEntry> artifacts = remote.getVerifiedArtifacts();
        File componentDownloadDir = new File(downloadsRoot, st.spec.id);
        if (!componentDownloadDir.exists() && !componentDownloadDir.mkdirs()) {
            throw new IOException("Tidak dapat membuat folder download: " + st.spec.id);
        }

        List<ComponentDownloadManager.DownloadRequest> queue = new ArrayList<>();
        long totalExpectedBytes = 0L;
        for (ComponentDownloadManifest.ArtifactEntry art : artifacts) {
            File destFile = new File(componentDownloadDir, art.fileName);
            if (!isSafeZipTarget(componentDownloadDir, destFile)) {
                throw new SecurityException("Nama file artifact tidak aman: " + art.fileName);
            }
            queue.add(new ComponentDownloadManager.DownloadRequest(
                    st.spec.id,
                    st.spec.name,
                    art.downloadUrl,
                    destFile,
                    art.sha256,
                    art.sizeBytes
            ));
            if (art.sizeBytes > 0) totalExpectedBytes += art.sizeBytes;
        }

        final long finalTotalBytes = Math.max(1L, totalExpectedBytes);
        final long[] completedBeforeCurrent = new long[]{0L};

        st.status = Status.DOWNLOADING;
        st.downloadPercent = 0;
        st.progressPercent = 0;
        st.detail = "Menghubungkan ke server resmi...";
        setActiveStage("downloading", 0, 0, 0);
        notifyUpdateForce(listener, allStates, "Mengunduh " + st.spec.name + "...");

        downloadManager.downloadQueue(queue, cancelFlag, new ComponentDownloadManager.QueueProgressListener() {
            @Override
            public void onItemStarted(int index, int total, ComponentDownloadManager.DownloadRequest req) {
                st.status = Status.DOWNLOADING;
                currentActiveComponentId = st.spec.id;
                currentActiveComponentName = st.spec.name;
                setActiveStage("downloading", 0, 0, 0);
                String verb = st.repairNeeded ? "Mengunduh ulang " : "Mengunduh ";
                st.detail = verb + req.destinationFile.getName()
                        + (total > 1 ? " (" + (index + 1) + "/" + total + ")" : "");
                notifyUpdateForce(listener, allStates, verb + st.spec.name + "...");
            }

            @Override
            public void onItemProgress(int index, int total, ComponentDownloadManager.DownloadRequest req, long bytesDownloaded, long totalBytes, int percent, long bytesPerSecond) {
                long combined = completedBeforeCurrent[0] + bytesDownloaded;
                st.downloadedBytes = Math.max(st.downloadedBytes, Math.min(finalTotalBytes, combined));
                int nextPct = (int) Math.min(100L, (st.downloadedBytes * 100L) / finalTotalBytes);
                st.downloadPercent = Math.max(st.downloadPercent, nextPct);
                st.speedBytesPerSec = bytesPerSecond;
                st.detail = ComponentDownloadManager.formatBytes(st.downloadedBytes)
                        + " / " + ComponentDownloadManager.formatBytes(finalTotalBytes)
                        + " · " + ComponentDownloadManager.formatSpeed(bytesPerSecond);
                setActiveStage("downloading", 0, 0, 0);
                notifyUpdate(listener, allStates, "Mengunduh " + st.spec.name + " (" + st.downloadPercent + "%)");
            }

            @Override
            public void onItemVerifying(int index, int total, ComponentDownloadManager.DownloadRequest req) {
                st.status = Status.VERIFYING;
                st.speedBytesPerSec = 0L;
                st.detail = "Memverifikasi SHA-256 " + req.destinationFile.getName() + "...";
                setActiveStage("verifying", 50, 0, 0);
                notifyUpdateForce(listener, allStates, "Memverifikasi SHA-256 " + st.spec.name + "...");
            }

            @Override
            public void onItemCompleted(int index, int total, ComponentDownloadManager.DownloadRequest req, ComponentDownloadManager.DownloadOutcome outcome) {
                long accounted = req.expectedSizeBytes > 0 ? req.expectedSizeBytes : req.destinationFile.length();
                completedBeforeCurrent[0] += Math.max(0L, accounted);
                st.downloadedBytes = Math.min(finalTotalBytes, Math.max(st.downloadedBytes, completedBeforeCurrent[0]));
                int nextPct = (int) Math.min(100L, (st.downloadedBytes * 100L) / finalTotalBytes);
                st.downloadPercent = Math.max(st.downloadPercent, nextPct);
                setActiveStage("verifying", 100, 0, 0);
            }
        });

        // Extraction / Installation phase serialized by EXTRACTION_GATE inside crash-safe staging dir
        acquireExtractionGate(cancelFlag);
        File stagingDir = null;
        try {
            stagingDir = createStagingDir(targetDir);
            st.status = Status.INSTALLING;
            st.progressPercent = 2;
            st.detail = "Menyiapkan ekstraksi " + st.spec.name + "...";
            setActiveStage("extracting", 100, 2, 2);
            notifyUpdateForce(listener, allStates, "Mengekstrak " + st.spec.name + "...");

            long estimatedRequiredBytes = Math.max(MIN_EXTRACT_HEADROOM_BYTES, totalExpectedBytes * 3L);
            ensureUsableSpace(targetDir.getParentFile(), estimatedRequiredBytes, st.spec.name);

            int entryCount = 0;
            long totalWritten = 0L;
            String receiptSha = "";

            String format = remote.archiveFormat != null ? remote.archiveFormat.toLowerCase(Locale.US) : "";
            if ("tar.xz".equals(format)) {
                ComponentDownloadManager.DownloadRequest single = queue.get(0);
                receiptSha = single.expectedSha256;
                long[] metrics = extractTarXzSafely(single.destinationFile, stagingDir, st, cancelFlag, listener, allStates);
                entryCount = (int) metrics[0];
                totalWritten = metrics[1];
            } else if ("tar.gz".equals(format) || "tgz".equals(format)) {
                ComponentDownloadManager.DownloadRequest single = queue.get(0);
                receiptSha = single.expectedSha256;
                long[] metrics = extractTarGzSafely(single.destinationFile, stagingDir, st, cancelFlag, listener, allStates);
                entryCount = (int) metrics[0];
                totalWritten = metrics[1];
            } else if ("zip".equals(format) || "aar".equals(format)) {
                ComponentDownloadManager.DownloadRequest single = queue.get(0);
                receiptSha = single.expectedSha256;
                long[] metrics = extractZipFileSafely(single.destinationFile, stagingDir, st, cancelFlag, listener, allStates);
                entryCount = (int) metrics[0];
                totalWritten = metrics[1];
            } else if ("multi-jar".equals(format)) {
                MessageDigest bundleDigest = MessageDigest.getInstance("SHA-256");
                for (ComponentDownloadManager.DownloadRequest req : queue) {
                    if (cancelFlag.get()) {
                        throw new ComponentDownloadManager.DownloadCancelledException("Instalasi dibatalkan.");
                    }
                    String relPath = componentDownloadDir.toURI().relativize(req.destinationFile.toURI()).getPath();
                    File outFile = relPath.isEmpty()
                            ? new File(stagingDir, req.destinationFile.getName())
                            : new File(stagingDir, relPath);
                    if (!isSafeZipTarget(stagingDir, outFile)) {
                        throw new SecurityException("Blocked unsafe target path: " + outFile.getName());
                    }
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("Gagal membuat folder: " + parent.getName());
                    }
                    totalWritten += copyFile(req.destinationFile, outFile);
                    bundleDigest.update(req.expectedSha256.getBytes(StandardCharsets.UTF_8));
                    entryCount++;
                    int pct = Math.min(95, (entryCount * 95) / Math.max(1, queue.size()));
                    st.progressPercent = Math.max(st.progressPercent, pct);
                    setActiveStage("installing", 100, 100, st.progressPercent);
                    notifyUpdate(listener, allStates, "Memasang " + st.spec.name + " (" + entryCount + "/" + queue.size() + ")...");
                }
                receiptSha = toHexSha256(bundleDigest.digest());
            } else if ("multi-bundle".equals(format)) {
                MessageDigest bundleDigest = MessageDigest.getInstance("SHA-256");
                int processedArtifacts = 0;
                for (ComponentDownloadManager.DownloadRequest req : queue) {
                    if (cancelFlag.get()) {
                        throw new ComponentDownloadManager.DownloadCancelledException("Instalasi dibatalkan.");
                    }
                    String lowerName = req.destinationFile.getName().toLowerCase(Locale.US);
                    if (lowerName.endsWith(".aar") || lowerName.endsWith(".zip")) {
                        long[] extracted = extractMatchingAbiSosFlattened(req.destinationFile, stagingDir, detectedAbi, cancelFlag);
                        entryCount += (int) extracted[0];
                        totalWritten += extracted[1];
                    } else {
                        String relPath = componentDownloadDir.toURI().relativize(req.destinationFile.toURI()).getPath();
                        File outFile = relPath.isEmpty()
                                ? new File(stagingDir, req.destinationFile.getName())
                                : new File(stagingDir, relPath);
                        if (!isSafeZipTarget(stagingDir, outFile)) {
                            throw new SecurityException("Blocked unsafe target path: " + outFile.getName());
                        }
                        File parent = outFile.getParentFile();
                        if (parent != null && !parent.exists() && !parent.mkdirs()) {
                            throw new IOException("Gagal membuat folder: " + parent.getName());
                        }
                        totalWritten += copyFile(req.destinationFile, outFile);
                        markExecutableIfNeeded(st.spec, outFile.getName(), outFile);
                        if (outFile.getName().toLowerCase(Locale.US).endsWith(".so")) {
                            verifyElfAbiOrFail(outFile, detectedAbi);
                        }
                        entryCount++;
                    }
                    bundleDigest.update(req.expectedSha256.getBytes(StandardCharsets.UTF_8));
                    processedArtifacts++;
                    int pct = Math.min(95, (processedArtifacts * 95) / Math.max(1, queue.size()));
                    st.progressPercent = Math.max(st.progressPercent, pct);
                    setActiveStage("installing", 100, st.progressPercent, st.progressPercent);
                    notifyUpdate(listener, allStates, "Memasang " + st.spec.name + " (" + processedArtifacts + "/" + queue.size() + ")...");
                }
                receiptSha = toHexSha256(bundleDigest.digest());
            } else {
                throw new IOException("Format arsip tidak didukung: " + format);
            }

            if (entryCount == 0) {
                throw new IOException("Tidak ada file yang diekstrak dari " + st.spec.name);
            }

            st.status = Status.VERIFYING;
            setActiveStage("verifying", 90, 100, 96);
            notifyUpdateForce(listener, allStates, "Memverifikasi file " + st.spec.name + "...");
            verifyRequiredFilesOrFail(st.spec, remote.requiredFiles, stagingDir);
            writeReceipt(st.spec, remote.version, remote.archiveName, receiptSha, entryCount, totalWritten, stagingDir);
            commitStagingDir(stagingDir, targetDir);
        } catch (Throwable ex) {
            deleteRecursively(stagingDir);
            if (ex instanceof Exception) throw (Exception) ex;
            throw (Error) ex;
        } finally {
            EXTRACTION_GATE.release();
        }
    }

    private void installFromLocalArchive(
            ComponentState st,
            AtomicBoolean cancelFlag,
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        File targetDir = new File(filesDir, st.spec.installSubdir);
        if (isInstalledAndValid(st.spec, targetDir)) {
            return;
        }

        ComponentDownloadManifest.ManifestComponent remote = remoteSources.get(st.spec.id);
        SourceInfo src = findLocalSourceForComponent(st.spec, remote);
        if (src.kind == SourceKind.NONE) {
            throw new IOException("File paket tidak ditemukan: " + st.spec.archiveName);
        }

        String matchedName = src.matchedArchiveName != null && !src.matchedArchiveName.isEmpty()
                ? src.matchedArchiveName
                : st.spec.archiveName;
        ManifestEntry matchedEntry = manifestEntries.get(matchedName);
        String expectedSha = st.expectedSha256;
        if (matchedEntry != null && matchedEntry.sha256 != null && !matchedEntry.sha256.isEmpty()) {
            expectedSha = matchedEntry.sha256;
        } else if (remote != null && matchedName.equals(remote.archiveName)
                && remote.sha256 != null && !remote.sha256.isEmpty()) {
            expectedSha = remote.sha256;
        }
        long knownSize = src.sizeBytes > 0
                ? src.sizeBytes
                : (matchedEntry != null && matchedEntry.sizeBytes > 0 ? matchedEntry.sizeBytes : -1L);
        String format = (matchedEntry != null && matchedEntry.archiveFormat != null && !matchedEntry.archiveFormat.isEmpty())
                ? matchedEntry.archiveFormat.toLowerCase(Locale.US)
                : inferArchiveFormat(matchedName);

        long estimatedNeed = knownSize > 0
                ? Math.max(MIN_EXTRACT_HEADROOM_BYTES, knownSize * 3L)
                : MIN_EXTRACT_HEADROOM_BYTES;
        ensureUsableSpace(targetDir.getParentFile(), estimatedNeed, st.spec.name);

        File stagingDir = createStagingDir(targetDir);
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            long bytesRead = 0L;
            long totalSize = Math.max(knownSize, 1L);
            int entryCount = 0;

            InputStream rawIn = openSourceStream(src);
            try (CountingInputStream counter = new CountingInputStream(new BufferedInputStream(rawIn, 32768));
                 DigestInputStream digestIn = new DigestInputStream(counter, sha256)) {

                if ("tar.xz".equals(format) || matchedName.toLowerCase(Locale.US).endsWith(".tar.xz")) {
                    try (XZCompressorInputStream xzi = new XZCompressorInputStream(digestIn, false, resolveXzMemoryLimitKb());
                         TarArchiveInputStream tai = new TarArchiveInputStream(xzi)) {
                        long[] res = extractTarStreamSafely(tai, counter, totalSize, stagingDir, st, cancelFlag, listener, allStates);
                        entryCount = (int) res[0];
                        bytesRead = res[1];
                        drainDigestStream(digestIn, cancelFlag);
                    }
                } else if ("tar.gz".equals(format) || "tgz".equals(format)
                        || matchedName.toLowerCase(Locale.US).endsWith(".tar.gz")
                        || matchedName.toLowerCase(Locale.US).endsWith(".tgz")) {
                    try (GzipCompressorInputStream gzi = new GzipCompressorInputStream(digestIn, false);
                         TarArchiveInputStream tai = new TarArchiveInputStream(gzi)) {
                        long[] res = extractTarStreamSafely(tai, counter, totalSize, stagingDir, st, cancelFlag, listener, allStates);
                        entryCount = (int) res[0];
                        bytesRead = res[1];
                        drainDigestStream(digestIn, cancelFlag);
                    }
                } else {
                    try (ZipInputStream zis = new ZipInputStream(digestIn)) {
                        byte[] buffer = new byte[32768];
                        ZipEntry entry;
                        int lastReported = 0;
                        long lastNotifyMs = 0L;

                        while ((entry = zis.getNextEntry()) != null) {
                            if (cancelFlag != null && cancelFlag.get()) {
                                throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi dibatalkan.");
                            }
                            String entryName = entry.getName();
                            // Strict ABI isolation for bundled .aar/.zip containing jni/<abi>/ entries
                            if (entryName.startsWith("jni/") && !entryName.equals("jni/")) {
                                String rest = entryName.substring(4);
                                int slash = rest.indexOf('/');
                                String entryAbi = slash > 0 ? rest.substring(0, slash) : rest;
                                if (!entryAbi.isEmpty() && !entryAbi.equals(detectedAbi)) {
                                    zis.closeEntry();
                                    continue;
                                }
                            }
                            File destFile = new File(stagingDir, entryName);
                            if (!isSafeZipTarget(stagingDir, destFile)) {
                                throw new SecurityException("Zip path traversal diblokir: " + entryName);
                            }

                            if (entry.isDirectory()) {
                                if (!destFile.exists() && !destFile.mkdirs()) {
                                    throw new IOException("Gagal membuat folder: " + entryName);
                                }
                            } else {
                                entryCount++;
                                if (entryCount > MAX_EXTRACT_ENTRIES) {
                                    throw new SecurityException("Arsip memiliki terlalu banyak file (batas " + MAX_EXTRACT_ENTRIES + ").");
                                }
                                File parent = destFile.getParentFile();
                                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                                    throw new IOException("Gagal membuat folder induk: " + parent.getName());
                                }
                                try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(destFile), 16384)) {
                                    int read;
                                    while ((read = zis.read(buffer)) != -1) {
                                        if (cancelFlag != null && cancelFlag.get()) {
                                            throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi dibatalkan.");
                                        }
                                        bytesRead += read;
                                        if (bytesRead > MAX_EXTRACT_BYTES) {
                                            throw new SecurityException("Ukuran ekstraksi melebihi batas aman 1.5 GB.");
                                        }
                                        bos.write(buffer, 0, read);
                                    }
                                }
                                markExecutableIfNeeded(st.spec, entryName, destFile);
                                if (knownSize > 0) {
                                    int pct = (int) Math.min(95L, (counter.getBytesRead() * 95L) / totalSize);
                                    pct = Math.max(lastReported, pct);
                                    long now = System.currentTimeMillis();
                                    if ((now - lastNotifyMs) >= PROGRESS_THROTTLE_MS || pct >= lastReported + 5) {
                                        lastNotifyMs = now;
                                        lastReported = pct;
                                        st.progressPercent = pct;
                                        st.detail = "Mengekstrak " + pct + "% (" + entryCount + " file)";
                                        setActiveStage("extracting", 0, pct, pct);
                                        notifyUpdate(listener, allStates, "Mengekstrak " + st.spec.name + " (" + pct + "%)");
                                    }
                                }
                            }
                            zis.closeEntry();
                        }
                        drainDigestStream(digestIn, cancelFlag);
                    }
                }
            }

            if (entryCount == 0) {
                throw new IOException("Arsip kosong atau format tidak valid: " + matchedName);
            }

            st.status = Status.VERIFYING;
            setActiveStage("verifying", 85, 100, 96);
            notifyUpdateForce(listener, allStates, "Memverifikasi " + st.spec.name + "...");
            String actualSha = toHexSha256(sha256.digest());
            if (expectedSha != null && !expectedSha.isEmpty()
                    && !expectedSha.equalsIgnoreCase(actualSha)) {
                throw new SecurityException("Verifikasi SHA-256 gagal untuk " + matchedName + " (file rusak).");
            }

            List<String> extraReq = new ArrayList<>();
            if (matchedEntry != null && matchedEntry.requiredFiles != null) {
                extraReq.addAll(matchedEntry.requiredFiles);
            }
            if (remote != null && remote.requiredFiles != null) {
                extraReq.addAll(remote.requiredFiles);
            }
            verifyRequiredFilesOrFail(st.spec, extraReq, stagingDir);
            writeReceipt(st.spec, st.version, matchedName, actualSha, entryCount, bytesRead, stagingDir);
            commitStagingDir(stagingDir, targetDir);
        } catch (Throwable ex) {
            deleteRecursively(stagingDir);
            if (ex instanceof Exception) throw (Exception) ex;
            throw (Error) ex;
        }
    }

    private static void drainDigestStream(DigestInputStream digestIn, AtomicBoolean cancelFlag) throws IOException {
        byte[] drain = new byte[8192];
        while (digestIn.read(drain) != -1) {
            if (cancelFlag != null && cancelFlag.get()) {
                throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi dibatalkan.");
            }
        }
    }

    private static String inferArchiveFormat(String archiveName) {
        if (archiveName == null) return "";
        String lower = archiveName.toLowerCase(Locale.US);
        if (lower.endsWith(".tar.xz")) return "tar.xz";
        if (lower.endsWith(".tar.gz")) return "tar.gz";
        if (lower.endsWith(".tgz")) return "tgz";
        if (lower.endsWith(".aar")) return "aar";
        if (lower.endsWith(".zip")) return "zip";
        return "";
    }

    private File createStagingDir(File targetDir) throws IOException {
        File parent = targetDir.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Tidak dapat membuat direktori induk: " + parent.getName());
        }
        File staging = new File(parent, "." + targetDir.getName() + ".staging-" + System.nanoTime());
        if (!staging.mkdirs()) {
            throw new IOException("Tidak dapat membuat folder staging sementara.");
        }
        return staging;
    }

    private void commitStagingDir(File stagingDir, File targetDir) throws IOException {
        File backupDir = new File(targetDir.getParentFile(), "." + targetDir.getName() + ".backup-" + System.nanoTime());
        boolean hadExisting = targetDir.exists();
        if (hadExisting && !targetDir.renameTo(backupDir)) {
            throw new IOException("Gagal mengamankan instalasi lama sebelum pembaruan: " + targetDir.getName());
        }
        if (!stagingDir.renameTo(targetDir)) {
            if (hadExisting && backupDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                backupDir.renameTo(targetDir);
            }
            throw new IOException("Gagal memindahkan hasil instalasi ke " + targetDir.getName());
        }
        if (hadExisting && backupDir.exists()) {
            deleteRecursively(backupDir);
        }
    }

    private int resolveXzMemoryLimitKb() {
        return "armeabi-v7a".equals(detectedAbi) ? XZ_MEMORY_LIMIT_KB_LOW_MEM : XZ_MEMORY_LIMIT_KB_ARM64;
    }

    private long[] extractTarXzSafely(
            File archiveFile,
            File targetDir,
            ComponentState st,
            AtomicBoolean cancelFlag,
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        long archiveLen = Math.max(1L, archiveFile.length());
        try (CountingInputStream counter = new CountingInputStream(new BufferedInputStream(new FileInputStream(archiveFile), 32768));
             XZCompressorInputStream xzi = new XZCompressorInputStream(counter, false, resolveXzMemoryLimitKb());
             TarArchiveInputStream tai = new TarArchiveInputStream(xzi)) {
            return extractTarStreamSafely(tai, counter, archiveLen, targetDir, st, cancelFlag, listener, allStates);
        }
    }

    private long[] extractTarGzSafely(
            File archiveFile,
            File targetDir,
            ComponentState st,
            AtomicBoolean cancelFlag,
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        long archiveLen = Math.max(1L, archiveFile.length());
        try (CountingInputStream counter = new CountingInputStream(new BufferedInputStream(new FileInputStream(archiveFile), 32768));
             GzipCompressorInputStream gzi = new GzipCompressorInputStream(counter, false);
             TarArchiveInputStream tai = new TarArchiveInputStream(gzi)) {
            return extractTarStreamSafely(tai, counter, archiveLen, targetDir, st, cancelFlag, listener, allStates);
        }
    }

    private long[] extractTarStreamSafely(
            TarArchiveInputStream tai,
            CountingInputStream counter,
            long archiveLen,
            File targetDir,
            ComponentState st,
            AtomicBoolean cancelFlag,
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        long entryCount = 0L;
        long bytesWritten = 0L;
        byte[] buffer = new byte[32768];
        List<String[]> deferredSymlinks = new ArrayList<>();
        TarArchiveEntry entry;
        long lastNotifyMs = 0L;
        int lastPct = 0;

        while ((entry = tai.getNextEntry()) != null) {
            if (cancelFlag != null && cancelFlag.get()) {
                throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi dibatalkan.");
            }
            String cleanName = entry.getName();
            if (cleanName.startsWith("./")) {
                cleanName = cleanName.substring(2);
            }
            if (cleanName.isEmpty() || ".".equals(cleanName)) {
                continue;
            }
            File destFile = new File(targetDir, cleanName);
            if (!isSafeZipTarget(targetDir, destFile)) {
                throw new SecurityException("Tar path traversal diblokir: " + entry.getName());
            }
            if (entry.isDirectory()) {
                if (!destFile.exists() && !destFile.mkdirs()) {
                    throw new IOException("Gagal membuat folder: " + cleanName);
                }
            } else if (entry.isSymbolicLink()) {
                deferredSymlinks.add(new String[]{cleanName, entry.getLinkName()});
            } else {
                entryCount++;
                if (entryCount > MAX_EXTRACT_ENTRIES) {
                    throw new SecurityException("Arsip memiliki terlalu banyak file (batas " + MAX_EXTRACT_ENTRIES + ").");
                }
                File parent = destFile.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IOException("Gagal membuat folder induk: " + parent.getName());
                }
                try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(destFile), 16384)) {
                    int n;
                    while ((n = tai.read(buffer)) != -1) {
                        if (cancelFlag != null && cancelFlag.get()) {
                            throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi dibatalkan.");
                        }
                        bytesWritten += n;
                        if (bytesWritten > MAX_EXTRACT_BYTES) {
                            throw new SecurityException("Ukuran ekstraksi melebihi batas aman 1.5 GB.");
                        }
                        bos.write(buffer, 0, n);
                    }
                }
                if ((entry.getMode() & 0111) != 0) {
                    //noinspection ResultOfMethodCallIgnored
                    destFile.setExecutable(true, false);
                }
                markExecutableIfNeeded(st.spec, cleanName, destFile);

                long now = System.currentTimeMillis();
                int pct = (int) Math.min(95L, (counter.getBytesRead() * 95L) / Math.max(1L, archiveLen));
                pct = Math.max(lastPct, pct); // Strictly monotonic: NEVER wraps backwards
                if ((now - lastNotifyMs) >= PROGRESS_THROTTLE_MS || (pct > lastPct && now - lastNotifyMs >= 180L)) {
                    lastNotifyMs = now;
                    lastPct = pct;
                    st.progressPercent = pct;
                    st.detail = "Mengekstrak " + pct + "% (" + entryCount + " file)";
                    setActiveStage("extracting", 100, pct, pct);
                    notifyUpdate(listener, allStates, "Mengekstrak " + st.spec.name + " (" + pct + "%)");
                }
            }
        }

        // Safely recreate symlinks confined within targetDir (Android API 21+)
        for (String[] pair : deferredSymlinks) {
            File linkFile = new File(targetDir, pair[0]);
            String linkTarget = pair[1];
            if (linkTarget == null || linkTarget.isEmpty()) continue;
            File resolvedTarget = new File(linkFile.getParentFile(), linkTarget);
            if (!isSafeZipTarget(targetDir, resolvedTarget)) {
                continue;
            }
            if (linkFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                linkFile.delete();
            }
            File parent = linkFile.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            Os.symlink(linkTarget, linkFile.getAbsolutePath());
        }

        return new long[]{entryCount, bytesWritten};
    }

    private long[] extractZipFileSafely(
            File archiveFile,
            File targetDir,
            ComponentState st,
            AtomicBoolean cancelFlag,
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        long entryCount = 0L;
        long bytesWritten = 0L;
        long totalSize = Math.max(1L, archiveFile.length());
        byte[] buffer = new byte[32768];

        try (CountingInputStream counter = new CountingInputStream(new BufferedInputStream(new FileInputStream(archiveFile), 32768));
             ZipInputStream zis = new ZipInputStream(counter)) {
            ZipEntry entry;
            int lastPct = 0;
            long lastNotifyMs = 0L;
            while ((entry = zis.getNextEntry()) != null) {
                if (cancelFlag != null && cancelFlag.get()) {
                    throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi dibatalkan.");
                }
                String entryName = entry.getName();
                if (entryName.startsWith("jni/") && !entryName.equals("jni/")) {
                    String rest = entryName.substring(4);
                    int slash = rest.indexOf('/');
                    String entryAbi = slash > 0 ? rest.substring(0, slash) : rest;
                    if (!entryAbi.isEmpty() && !entryAbi.equals(detectedAbi)) {
                        zis.closeEntry();
                        continue;
                    }
                }
                File destFile = new File(targetDir, entryName);
                if (!isSafeZipTarget(targetDir, destFile)) {
                    throw new SecurityException("Zip path traversal diblokir: " + entryName);
                }
                if (entry.isDirectory()) {
                    if (!destFile.exists() && !destFile.mkdirs()) {
                        throw new IOException("Gagal membuat folder: " + entryName);
                    }
                } else {
                    entryCount++;
                    if (entryCount > MAX_EXTRACT_ENTRIES) {
                        throw new SecurityException("Arsip memiliki terlalu banyak file (batas " + MAX_EXTRACT_ENTRIES + ").");
                    }
                    File parent = destFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("Gagal membuat folder induk: " + parent.getName());
                    }
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(destFile), 16384)) {
                        int n;
                        while ((n = zis.read(buffer)) != -1) {
                            if (cancelFlag != null && cancelFlag.get()) {
                                throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi dibatalkan.");
                            }
                            bytesWritten += n;
                            if (bytesWritten > MAX_EXTRACT_BYTES) {
                                throw new SecurityException("Ukuran ekstraksi melebihi batas aman 1.5 GB.");
                            }
                            bos.write(buffer, 0, n);
                        }
                    }
                    markExecutableIfNeeded(st.spec, entryName, destFile);
                    int pct = (int) Math.min(95L, (counter.getBytesRead() * 95L) / totalSize);
                    pct = Math.max(lastPct, pct);
                    long now = System.currentTimeMillis();
                    if ((now - lastNotifyMs) >= PROGRESS_THROTTLE_MS || (pct >= lastPct + 5)) {
                        lastNotifyMs = now;
                        lastPct = pct;
                        st.progressPercent = pct;
                        st.detail = "Mengekstrak " + pct + "% (" + entryCount + " file)";
                        setActiveStage("extracting", 100, pct, pct);
                        notifyUpdate(listener, allStates, "Mengekstrak " + st.spec.name + " (" + pct + "%)");
                    }
                }
                zis.closeEntry();
            }
        }
        return new long[]{entryCount, bytesWritten};
    }

    private void markExecutableIfNeeded(ComponentSpec spec, String entryName, File destFile) {
        if (entryName.endsWith(".so")
                || (spec.javaMajor > 0 && (entryName.startsWith("bin/") || entryName.contains("/bin/")))) {
            //noinspection ResultOfMethodCallIgnored
            destFile.setExecutable(true, false);
        }
    }

    /**
     * Pure-Java ELF header validator ensuring installed native binaries strictly match the target ABI.
     * arm64-v8a requires ELF64 (class=2) + EM_AARCH64 (machine=183).
     * armeabi-v7a requires ELF32 (class=1) + EM_ARM (machine=40).
     */
    public static void verifyElfAbiOrFail(File file, String expectedAbi) throws IOException {
        if (!"arm64-v8a".equals(expectedAbi) && !"armeabi-v7a".equals(expectedAbi)) {
            return;
        }
        byte[] header = new byte[20];
        int readTotal = 0;
        try (FileInputStream fis = new FileInputStream(file)) {
            while (readTotal < header.length) {
                int r = fis.read(header, readTotal, header.length - readTotal);
                if (r < 0) break;
                readTotal += r;
            }
        }
        if (readTotal < 20
                || header[0] != 0x7f
                || header[1] != 'E'
                || header[2] != 'L'
                || header[3] != 'F') {
            throw new SecurityException("Bukan binary ELF valid: " + file.getName());
        }
        int elfClass = header[4] & 0xff;
        int eiData = header[5] & 0xff;
        int machine;
        if (eiData == 1) { // Little-endian
            machine = (header[18] & 0xff) | ((header[19] & 0xff) << 8);
        } else if (eiData == 2) { // Big-endian
            machine = ((header[18] & 0xff) << 8) | (header[19] & 0xff);
        } else {
            throw new SecurityException("Endianness ELF tidak valid: " + file.getName());
        }

        int expectedClass = "arm64-v8a".equals(expectedAbi) ? 2 : 1;
        int expectedMachine = "arm64-v8a".equals(expectedAbi) ? 183 : 40;
        if (elfClass != expectedClass || machine != expectedMachine) {
            throw new SecurityException(
                    "ABI mismatch pada " + file.getName()
                            + " (diharapkan " + expectedAbi
                            + ", ditemukan class=" + elfClass + " machine=" + machine + ")"
            );
        }
    }

    private long[] extractMatchingAbiSosFlattened(File archiveFile, File targetDir, String targetAbi, AtomicBoolean cancelFlag) throws Exception {
        long entryCount = 0L;
        long bytesWritten = 0L;
        byte[] buffer = new byte[16384];
        String prefix = "jni/" + targetAbi + "/";

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(archiveFile), 16384))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (cancelFlag != null && cancelFlag.get()) {
                    throw new ComponentDownloadManager.DownloadCancelledException("Ekstraksi native library dibatalkan.");
                }
                String entryName = entry.getName();
                if (!entry.isDirectory() && entryName.startsWith(prefix) && entryName.endsWith(".so")) {
                    String baseName = entryName.substring(prefix.length());
                    if (baseName.contains("/") || baseName.contains("\\") || !ComponentDownloadManifest.isSafeRelativeFileName(baseName)) {
                        zis.closeEntry();
                        continue;
                    }
                    File destFile = new File(targetDir, baseName);
                    if (!isSafeZipTarget(targetDir, destFile)) {
                        throw new SecurityException("Zip path traversal diblokir: " + entryName);
                    }
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(destFile), 16384)) {
                        int n;
                        while ((n = zis.read(buffer)) != -1) {
                            bytesWritten += n;
                            if (bytesWritten > MAX_EXTRACT_BYTES) {
                                throw new SecurityException("Ukuran native library melebihi batas aman 1.5 GB.");
                            }
                            bos.write(buffer, 0, n);
                        }
                    }
                    //noinspection ResultOfMethodCallIgnored
                    destFile.setExecutable(true, false);
                    verifyElfAbiOrFail(destFile, targetAbi);
                    entryCount++;
                }
                zis.closeEntry();
            }
        }
        return new long[]{entryCount, bytesWritten};
    }

    private void verifyRequiredFilesOrFail(
            ComponentSpec spec,
            List<String> manifestRequired,
            File targetDir
    ) throws IOException {
        List<String> required = collectRequiredFiles(spec, manifestRequired);
        for (String rel : required) {
            File reqFile = new File(targetDir, rel);
            if (!reqFile.exists() || reqFile.length() == 0) {
                deleteRecursively(targetDir);
                throw new IOException("File wajib hilang setelah ekstraksi: " + rel);
            }
            if (rel.endsWith(".so") || (spec.javaMajor > 0 && "bin/java".equals(rel))) {
                try {
                    verifyElfAbiOrFail(reqFile, detectedAbi);
                } catch (IOException | SecurityException err) {
                    deleteRecursively(targetDir);
                    throw err;
                }
            }
        }
        if (spec.javaMajor > 0) {
            File javaBin = new File(targetDir, "bin/java");
            if (javaBin.exists() && !javaBin.canExecute()) {
                //noinspection ResultOfMethodCallIgnored
                javaBin.setExecutable(true, false);
            }
        }
    }

    private void writeReceipt(
            ComponentSpec spec,
            String version,
            String archiveName,
            String sha256,
            int entryCount,
            long totalBytes,
            File targetDir
    ) throws IOException {
        InstallReceipt receipt = new InstallReceipt();
        receipt.componentId = spec.id;
        receipt.version = version != null ? version : "";
        receipt.archiveName = archiveName;
        receipt.abi = detectedAbi;
        receipt.sha256 = sha256;
        receipt.entryCount = entryCount;
        receipt.totalBytes = totalBytes;
        receipt.installedAtEpochMs = System.currentTimeMillis();

        try (FileOutputStream fos = new FileOutputStream(new File(targetDir, RECEIPT_FILE))) {
            fos.write(gson.toJson(receipt).getBytes(StandardCharsets.UTF_8));
        }
    }

    private List<String> collectRequiredFiles(ComponentSpec spec, List<String> extra) {
        List<String> result = new ArrayList<>(spec.requiredFiles);
        if (extra != null) {
            for (String rel : extra) {
                if (!result.contains(rel)) result.add(rel);
            }
        }
        ManifestEntry me = manifestEntries.get(spec.archiveName);
        if (me != null && me.requiredFiles != null) {
            for (String rel : me.requiredFiles) {
                if (!result.contains(rel)) result.add(rel);
            }
        }
        ManifestEntry meById = manifestEntriesById.get(spec.id);
        if (meById != null && meById.requiredFiles != null) {
            for (String rel : meById.requiredFiles) {
                if (!result.contains(rel)) result.add(rel);
            }
        }
        ComponentDownloadManifest.ManifestComponent remote = remoteSources.get(spec.id);
        if (remote != null && remote.requiredFiles != null) {
            for (String rel : remote.requiredFiles) {
                if (!result.contains(rel)) result.add(rel);
            }
        }
        return result;
    }

    private InstallReceipt readReceipt(File targetDir) {
        File receiptFile = new File(targetDir, RECEIPT_FILE);
        if (!receiptFile.exists()) return null;
        try {
            String json = readFileToString(receiptFile);
            return gson.fromJson(json, InstallReceipt.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Validates an installed component directory against receipt, ABI isolation, required files,
     * and ELF headers. Returns null when valid, or a human-readable failure reason otherwise.
     */
    private String validateComponentReason(ComponentSpec spec, File targetDir) {
        if (!targetDir.exists() || !targetDir.isDirectory()) {
            return "Direktori belum terpasang";
        }
        File receiptFile = new File(targetDir, RECEIPT_FILE);
        if (!receiptFile.exists()) {
            if (spec.javaMajor > 0) {
                for (String rel : spec.requiredFiles) {
                    File f = new File(targetDir, rel);
                    if (!f.exists() || f.length() == 0) {
                        return "File wajib hilang: " + rel;
                    }
                }
                return spec.requiredFiles.isEmpty() ? "Receipt instalasi tidak ditemukan" : null;
            }
            return "Receipt instalasi tidak ditemukan";
        }
        InstallReceipt receipt = readReceipt(targetDir);
        if (receipt == null || !spec.id.equals(receipt.componentId) || receipt.entryCount <= 0) {
            return "Receipt instalasi rusak atau tidak lengkap";
        }
        if (!detectedAbi.equals(receipt.abi)) {
            return "ABI tidak cocok (terpasang " + receipt.abi + ", dibutuhkan " + detectedAbi + ")";
        }
        for (String rel : collectRequiredFiles(spec, null)) {
            File f = new File(targetDir, rel);
            if (!f.exists() || f.length() == 0) {
                return "File wajib hilang: " + rel;
            }
            if (rel.endsWith(".so") || (spec.javaMajor > 0 && "bin/java".equals(rel))) {
                try {
                    verifyElfAbiOrFail(f, detectedAbi);
                } catch (Exception err) {
                    return "ELF tidak valid: " + rel;
                }
            }
        }
        return null;
    }

    private boolean isInstalledAndValid(ComponentSpec spec, File targetDir) {
        return validateComponentReason(spec, targetDir) == null;
    }

    private boolean hasAnyPartFile(String componentId, ComponentDownloadManifest.ManifestComponent remote) {
        File dir = new File(downloadsRoot, componentId);
        if (!dir.exists()) return false;
        for (ComponentDownloadManifest.ArtifactEntry art : remote.getVerifiedArtifacts()) {
            File target = new File(dir, art.fileName);
            File part = downloadManager.getPartFile(target);
            if (part.exists() && part.length() > 0) {
                return true;
            }
        }
        return false;
    }

    private static class SourceInfo {
        final SourceKind kind;
        final String assetPath;
        final File localFile;
        final long sizeBytes;
        final String matchedArchiveName;

        SourceInfo(SourceKind kind, String assetPath, File localFile, long sizeBytes, String matchedArchiveName) {
            this.kind = kind;
            this.assetPath = assetPath;
            this.localFile = localFile;
            this.sizeBytes = sizeBytes;
            this.matchedArchiveName = matchedArchiveName != null ? matchedArchiveName : "";
        }
    }

    private SourceInfo findLocalSourceForComponent(
            ComponentSpec spec,
            ComponentDownloadManifest.ManifestComponent remote
    ) {
        List<String> candidates = new ArrayList<>();
        ManifestEntry byId = manifestEntriesById.get(spec.id);
        if (byId != null && byId.archiveName != null && !byId.archiveName.isEmpty()) {
            candidates.add(byId.archiveName);
        }
        if (spec.archiveName != null && !spec.archiveName.isEmpty() && !candidates.contains(spec.archiveName)) {
            candidates.add(spec.archiveName);
        }
        if (remote != null && remote.archiveName != null && !remote.archiveName.isEmpty()
                && !candidates.contains(remote.archiveName)) {
            candidates.add(remote.archiveName);
        }
        for (String name : candidates) {
            SourceInfo found = findLocalSource(name);
            if (found.kind != SourceKind.NONE) {
                return found;
            }
        }
        return new SourceInfo(SourceKind.NONE, null, null, -1L, "");
    }

    private SourceInfo findLocalSource(String archiveName) {
        String assetPath = ASSET_DIR + "/" + archiveName;
        AssetManager am = context.getAssets();
        try (InputStream is = am.open(assetPath)) {
            long len = -1L;
            try (AssetFileDescriptor afd = am.openFd(assetPath)) {
                len = afd.getLength();
            } catch (Exception ignored) {
                // Compressed assets cannot expose FD length
            }
            return new SourceInfo(SourceKind.APK_ASSET, assetPath, null, len, archiveName);
        } catch (IOException ignored) {
            // Not bundled in APK assets
        }

        if (externalPkgDir != null) {
            File extFile = new File(externalPkgDir, archiveName);
            if (extFile.exists() && extFile.isFile() && extFile.length() > 0) {
                return new SourceInfo(SourceKind.EXTERNAL_LOCAL, null, extFile, extFile.length(), archiveName);
            }
        }

        File intFile = new File(internalPkgDir, archiveName);
        if (intFile.exists() && intFile.isFile() && intFile.length() > 0) {
            return new SourceInfo(SourceKind.INTERNAL_LOCAL, null, intFile, intFile.length(), archiveName);
        }

        return new SourceInfo(SourceKind.NONE, null, null, -1L, archiveName);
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
                me.archiveName = e.getKey();
                if (obj.has("componentId") && !obj.get("componentId").isJsonNull()) {
                    me.componentId = obj.get("componentId").getAsString().trim();
                }
                if (obj.has("archiveFormat") && !obj.get("archiveFormat").isJsonNull()) {
                    me.archiveFormat = obj.get("archiveFormat").getAsString().trim();
                }
                if (obj.has("version") && !obj.get("version").isJsonNull()) {
                    me.version = obj.get("version").getAsString().trim();
                }
                if (obj.has("sizeBytes") && !obj.get("sizeBytes").isJsonNull()) {
                    me.sizeBytes = obj.get("sizeBytes").getAsLong();
                }
                if (obj.has("sha256") && !obj.get("sha256").isJsonNull()) {
                    me.sha256 = obj.get("sha256").getAsString().trim();
                }
                if (obj.has("requiredFiles") && obj.get("requiredFiles").isJsonArray()) {
                    for (JsonElement rf : obj.getAsJsonArray("requiredFiles")) {
                        me.requiredFiles.add(rf.getAsString());
                    }
                }
                manifestEntries.put(e.getKey(), me);
                if (me.componentId != null && !me.componentId.isEmpty()) {
                    manifestEntriesById.put(me.componentId, me);
                }
            }
        } catch (Exception ignored) {
            // Optional legacy local manifest
        }
    }

    private void loadSourcesManifest() {
        String abiManifestFile = ComponentDownloadManifest.manifestFileForAbi(detectedAbi);
        String[] candidates = abiManifestFile.equals(SOURCES_MANIFEST_FILE)
                ? new String[]{SOURCES_MANIFEST_FILE}
                : new String[]{abiManifestFile, SOURCES_MANIFEST_FILE};

        String raw = null;
        for (String candidate : candidates) {
            try (InputStream is = context.getAssets().open(ASSET_DIR + "/" + candidate)) {
                raw = readStreamToString(is);
                try (FileOutputStream fos = new FileOutputStream(new File(manifestsRoot, candidate))) {
                    fos.write(raw.getBytes(StandardCharsets.UTF_8));
                } catch (Exception ignored) {
                    // Non-fatal cache write
                }
                break;
            } catch (Exception ignored) {
                File saved = new File(manifestsRoot, candidate);
                if (saved.exists()) {
                    try {
                        raw = readFileToString(saved);
                        break;
                    } catch (Exception ignored2) {
                        raw = null;
                    }
                }
            }
        }
        if (raw == null || raw.trim().isEmpty()) return;
        try {
            ComponentDownloadManifest parsed = ComponentDownloadManifest.parse(raw);
            manifestSchemaVersion = parsed.getSchemaVersion();
            manifestUpdatedAt = parsed.getUpdatedAt();
            remoteSources = parsed.resolveForAbi(detectedAbi, androidApiLevel);
        } catch (Exception ignored) {
            remoteSources = new HashMap<>();
            manifestSchemaVersion = 0;
            manifestUpdatedAt = "";
        }
    }

    private static String formatSourceLabel(SourceKind kind) {
        if (kind == SourceKind.APK_ASSET) return "paket APK";
        if (kind == SourceKind.EXTERNAL_LOCAL) return "penyimpanan lokal";
        if (kind == SourceKind.INTERNAL_LOCAL) return "cache internal";
        if (kind == SourceKind.REMOTE_DOWNLOAD) return "server resmi HTTPS";
        return "tidak tersedia";
    }

    private static long copyFile(File source, File target) throws IOException {
        long total = 0L;
        try (InputStream in = new BufferedInputStream(new FileInputStream(source));
             BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                total += n;
            }
        }
        return total;
    }

    private static String readFileToString(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            return readStreamToString(fis);
        }
    }

    private static void ensureUsableSpace(File dir, long requiredBytes, String label) throws IOException {
        if (dir == null || requiredBytes <= 0L) return;
        long usable = dir.getUsableSpace();
        if (usable > 0L && usable < requiredBytes) {
            throw new IOException("Penyimpanan tidak cukup untuk mengekstrak " + label
                    + " (dibutuhkan " + ComponentDownloadManager.formatBytes(requiredBytes)
                    + ", tersedia " + ComponentDownloadManager.formatBytes(usable) + ").");
        }
    }

    private static final class CountingInputStream extends java.io.FilterInputStream {
        private long bytesRead = 0L;

        CountingInputStream(InputStream in) {
            super(in);
        }

        long getBytesRead() {
            return bytesRead;
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b != -1) bytesRead++;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) bytesRead += n;
            return n;
        }

        @Override
        public long skip(long n) throws IOException {
            long skipped = super.skip(n);
            if (skipped > 0) bytesRead += skipped;
            return skipped;
        }
    }

    private static String readStreamToString(InputStream is) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int n;
        while ((n = is.read(buf)) != -1) {
            total += n;
            if (total > MAX_MANIFEST_BYTES) {
                throw new IOException("File manifest melebihi batas ukuran aman 4 MB.");
            }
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
