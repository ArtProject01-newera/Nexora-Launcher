package com.nexora.launcher.runtime;

import android.content.Context;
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
    }

    public interface InstallListener {
        void onStateUpdated(List<ComponentState> states, int downloadPercent, int overallPercent, String message);
        void onFinished(List<ComponentState> states, boolean allSucceeded, String message);
    }

    private static class ManifestEntry {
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
    private Map<String, ComponentDownloadManifest.ManifestComponent> remoteSources = new HashMap<>();
    private int manifestSchemaVersion = 0;
    private String manifestUpdatedAt = "";
    private AtomicBoolean activeCancelFlag = new AtomicBoolean(false);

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
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        return sb.toString();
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

            // 1. Check local archive first (offline-first priority)
            SourceInfo local = findLocalSource(spec.archiveName);
            if (local.kind != SourceKind.NONE) {
                state.sourceKind = local.kind;
                state.packageSizeBytes = local.sizeBytes;
                state.status = Status.WAITING;
                state.detail = "Siap dipasang dari " + formatSourceLabel(local.kind);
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
        activeCancelFlag = new AtomicBoolean(false);
        AtomicBoolean cancelFlag = activeCancelFlag;

        int totalToProcess = 0;
        for (ComponentState st : states) {
            boolean matchesFilter = (onlyComponentId == null || onlyComponentId.equals(st.spec.id));
            if (matchesFilter && st.status != Status.INSTALLED && st.spec.supportedOnAbi && st.isPackageAvailable()) {
                totalToProcess++;
            }
        }

        if (totalToProcess == 0) {
            listener.onFinished(states, false, "Tidak ada komponen yang siap diunduh atau dipasang.");
            return;
        }

        int processed = 0;
        boolean anyFailed = false;
        boolean cancelled = false;

        for (ComponentState st : states) {
            if (cancelFlag.get()) {
                cancelled = true;
                break;
            }
            boolean matchesFilter = (onlyComponentId == null || onlyComponentId.equals(st.spec.id));
            if (!matchesFilter || st.status == Status.INSTALLED || !st.spec.supportedOnAbi || !st.isPackageAvailable()) {
                continue;
            }

            try {
                if (st.isLocalArchive()) {
                    st.status = Status.INSTALLING;
                    st.progressPercent = 10;
                    st.detail = "Mengekstrak " + st.spec.archiveName + "...";
                    notifyUpdate(listener, states, "Memasang " + st.spec.name + "...");
                    installFromLocalArchive(st, listener, states);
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
                st.detail = "Terpasang & terverifikasi" + (st.version.isEmpty() ? "" : " · " + st.version);
            } catch (ComponentDownloadManager.DownloadCancelledException ex) {
                cancelled = true;
                st.status = Status.READY_TO_DOWNLOAD;
                st.speedBytesPerSec = 0L;
                st.hasResumablePart = true;
                st.detail = "Dijeda — progres disimpan untuk resume.";
                notifyUpdate(listener, states, ex.getMessage());
                break;
            } catch (Exception ex) {
                anyFailed = true;
                st.status = Status.FAILED;
                st.speedBytesPerSec = 0L;
                st.detail = "Gagal: " + (ex.getMessage() != null ? ex.getMessage() : "Kesalahan instalasi");
            }
            processed++;
            notifyUpdate(listener, states, "Progres: " + processed + "/" + totalToProcess + " komponen diproses");
        }

        if (cancelled) {
            listener.onFinished(states, false, "Download dijeda. Tekan DOWNLOAD & INSTALL untuk melanjutkan.");
            return;
        }
        List<String> blocked = getBlockedMandatoryComponents(states);
        String summary;
        if (anyFailed) {
            summary = "Sebagian komponen gagal diproses. Gunakan tombol Retry.";
        } else if (!blocked.isEmpty()) {
            summary = "Komponen online terpasang. " + blocked.size()
                    + " komponen wajib masih memerlukan arsip lokal.";
        } else {
            summary = "Semua komponen berhasil dipasang & terverifikasi.";
        }
        listener.onFinished(states, !anyFailed && blocked.isEmpty(), summary);
    }

    private void notifyUpdate(InstallListener listener, List<ComponentState> states, String message) {
        if (listener != null) {
            listener.onStateUpdated(
                    states,
                    computeDownloadPercent(states),
                    computeOverallPercent(states),
                    message
            );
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
        notifyUpdate(listener, allStates, "Mengunduh " + st.spec.name + "...");

        downloadManager.downloadQueue(queue, cancelFlag, new ComponentDownloadManager.QueueProgressListener() {
            @Override
            public void onItemStarted(int index, int total, ComponentDownloadManager.DownloadRequest req) {
                st.status = Status.DOWNLOADING;
                st.detail = "Mengunduh " + new File(req.destinationFile.getName()).getName()
                        + (total > 1 ? " (" + (index + 1) + "/" + total + ")" : "");
                notifyUpdate(listener, allStates, "Mengunduh " + st.spec.name + "...");
            }

            @Override
            public void onItemProgress(int index, int total, ComponentDownloadManager.DownloadRequest req, long bytesDownloaded, long totalBytes, int percent, long bytesPerSecond) {
                long combined = completedBeforeCurrent[0] + bytesDownloaded;
                st.downloadedBytes = Math.min(finalTotalBytes, combined);
                st.downloadPercent = (int) Math.min(100L, (st.downloadedBytes * 100L) / finalTotalBytes);
                st.speedBytesPerSec = bytesPerSecond;
                st.detail = ComponentDownloadManager.formatBytes(st.downloadedBytes)
                        + " / " + ComponentDownloadManager.formatBytes(finalTotalBytes)
                        + " · " + ComponentDownloadManager.formatSpeed(bytesPerSecond);
                notifyUpdate(listener, allStates, "Mengunduh " + st.spec.name + " (" + st.downloadPercent + "%)");
            }

            @Override
            public void onItemVerifying(int index, int total, ComponentDownloadManager.DownloadRequest req) {
                st.status = Status.VERIFYING;
                st.speedBytesPerSec = 0L;
                st.detail = "Memverifikasi SHA-256 " + req.destinationFile.getName() + "...";
                notifyUpdate(listener, allStates, "Memverifikasi " + st.spec.name + "...");
            }

            @Override
            public void onItemCompleted(int index, int total, ComponentDownloadManager.DownloadRequest req, ComponentDownloadManager.DownloadOutcome outcome) {
                if (req.expectedSizeBytes > 0) {
                    completedBeforeCurrent[0] += req.expectedSizeBytes;
                }
                st.downloadedBytes = Math.min(finalTotalBytes, completedBeforeCurrent[0]);
                st.downloadPercent = (int) Math.min(100L, (st.downloadedBytes * 100L) / finalTotalBytes);
            }
        });

        // Extraction / Installation phase using crash-safe sibling staging directory
        st.status = Status.INSTALLING;
        st.progressPercent = 5;
        st.detail = "Memasang " + st.spec.name + "...";
        notifyUpdate(listener, allStates, "Memasang " + st.spec.name + "...");

        File stagingDir = createStagingDir(targetDir);
        try {
            int entryCount = 0;
            long totalWritten = 0L;
            String receiptSha = "";

            String format = remote.archiveFormat != null ? remote.archiveFormat.toLowerCase(Locale.US) : "";
            if ("tar.xz".equals(format)) {
                ComponentDownloadManager.DownloadRequest single = queue.get(0);
                receiptSha = single.expectedSha256;
                long[] metrics = extractTarXzSafely(single.destinationFile, stagingDir, st, listener, allStates);
                entryCount = (int) metrics[0];
                totalWritten = metrics[1];
            } else if ("zip".equals(format) || "aar".equals(format)) {
                ComponentDownloadManager.DownloadRequest single = queue.get(0);
                receiptSha = single.expectedSha256;
                long[] metrics = extractZipFileSafely(single.destinationFile, stagingDir, st, listener, allStates);
                entryCount = (int) metrics[0];
                totalWritten = metrics[1];
            } else if ("multi-jar".equals(format)) {
                MessageDigest bundleDigest = MessageDigest.getInstance("SHA-256");
                for (ComponentDownloadManager.DownloadRequest req : queue) {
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
                    st.progressPercent = Math.min(95, (entryCount * 95) / Math.max(1, queue.size()));
                    notifyUpdate(listener, allStates, "Menyalin " + outFile.getName() + "...");
                }
                receiptSha = toHexSha256(bundleDigest.digest());
            } else if ("multi-bundle".equals(format)) {
                MessageDigest bundleDigest = MessageDigest.getInstance("SHA-256");
                int processedArtifacts = 0;
                for (ComponentDownloadManager.DownloadRequest req : queue) {
                    String lowerName = req.destinationFile.getName().toLowerCase(Locale.US);
                    if (lowerName.endsWith(".aar") || lowerName.endsWith(".zip")) {
                        long[] extracted = extractMatchingAbiSosFlattened(req.destinationFile, stagingDir, detectedAbi);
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
                        entryCount++;
                    }
                    bundleDigest.update(req.expectedSha256.getBytes(StandardCharsets.UTF_8));
                    processedArtifacts++;
                    st.progressPercent = Math.min(95, (processedArtifacts * 95) / Math.max(1, queue.size()));
                    notifyUpdate(listener, allStates, "Memasang " + req.destinationFile.getName() + "...");
                }
                receiptSha = toHexSha256(bundleDigest.digest());
            } else {
                throw new IOException("Format arsip tidak didukung: " + format);
            }

            if (entryCount == 0) {
                throw new IOException("Tidak ada file yang diekstrak dari " + st.spec.name);
            }

            st.status = Status.VERIFYING;
            notifyUpdate(listener, allStates, "Memverifikasi " + st.spec.name + "...");
            verifyRequiredFilesOrFail(st.spec, remote.requiredFiles, stagingDir);
            writeReceipt(st.spec, remote.version, remote.archiveName, receiptSha, entryCount, totalWritten, stagingDir);
            commitStagingDir(stagingDir, targetDir);
        } catch (Exception ex) {
            deleteRecursively(stagingDir);
            throw ex;
        }
    }

    private void installFromLocalArchive(
            ComponentState st,
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        File targetDir = new File(filesDir, st.spec.installSubdir);
        if (isInstalledAndValid(st.spec, targetDir)) {
            return;
        }

        SourceInfo src = findLocalSource(st.spec.archiveName);
        if (src.kind == SourceKind.NONE) {
            throw new IOException("File paket tidak ditemukan: " + st.spec.archiveName);
        }

        File stagingDir = createStagingDir(targetDir);
        try {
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
                    File destFile = new File(stagingDir, entryName);
                    if (!isSafeZipTarget(stagingDir, destFile)) {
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
                                        notifyUpdate(listener, allStates, "Mengekstrak " + st.spec.name + " (" + pct + "%)");
                                    }
                                }
                            }
                        }
                        markExecutableIfNeeded(st.spec, entryName, destFile);
                        entryCount++;
                    }
                    zis.closeEntry();
                }
                byte[] drain = new byte[4096];
                while (digestIn.read(drain) != -1) {
                    // drain trailing zip bytes so SHA-256 covers the full archive
                }
            }

            if (entryCount == 0) {
                throw new IOException("Arsip kosong atau format ZIP tidak valid.");
            }

            st.status = Status.VERIFYING;
            notifyUpdate(listener, allStates, "Memverifikasi " + st.spec.name + "...");
            String actualSha = toHexSha256(sha256.digest());
            if (st.expectedSha256 != null && !st.expectedSha256.isEmpty()
                    && !st.expectedSha256.equalsIgnoreCase(actualSha)) {
                throw new SecurityException("Verifikasi SHA-256 gagal (file rusak).");
            }

            verifyRequiredFilesOrFail(st.spec, null, stagingDir);
            writeReceipt(st.spec, st.version, st.spec.archiveName, actualSha, entryCount, bytesRead, stagingDir);
            commitStagingDir(stagingDir, targetDir);
        } catch (Exception ex) {
            deleteRecursively(stagingDir);
            throw ex;
        }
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
            deleteRecursively(targetDir);
            hadExisting = false;
        }
        if (!stagingDir.renameTo(targetDir)) {
            if (hadExisting && backupDir.exists()) {
                // Restore previous directory if commit failed
                //noinspection ResultOfMethodCallIgnored
                backupDir.renameTo(targetDir);
            }
            throw new IOException("Gagal memindahkan hasil instalasi ke " + targetDir.getName());
        }
        if (hadExisting && backupDir.exists()) {
            deleteRecursively(backupDir);
        }
    }

    private long[] extractTarXzSafely(
            File archiveFile,
            File targetDir,
            ComponentState st,
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        long entryCount = 0L;
        long bytesWritten = 0L;
        byte[] buffer = new byte[32768];
        List<String[]> deferredSymlinks = new ArrayList<>();

        try (InputStream fi = new BufferedInputStream(new FileInputStream(archiveFile));
             XZCompressorInputStream xzi = new XZCompressorInputStream(fi);
             TarArchiveInputStream tai = new TarArchiveInputStream(xzi)) {
            TarArchiveEntry entry;
            long lastNotifyMs = 0L;
            while ((entry = tai.getNextEntry()) != null) {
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
                    File parent = destFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("Gagal membuat folder induk: " + parent.getName());
                    }
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(destFile))) {
                        int n;
                        while ((n = tai.read(buffer)) != -1) {
                            bos.write(buffer, 0, n);
                            bytesWritten += n;
                        }
                    }
                    if ((entry.getMode() & 0111) != 0) {
                        //noinspection ResultOfMethodCallIgnored
                        destFile.setExecutable(true, false);
                    }
                    markExecutableIfNeeded(st.spec, cleanName, destFile);
                    entryCount++;

                    long now = System.currentTimeMillis();
                    if (now - lastNotifyMs >= 150L) {
                        lastNotifyMs = now;
                        st.progressPercent = (int) Math.min(95, 10 + (entryCount % 85));
                        notifyUpdate(listener, allStates, "Mengekstrak " + st.spec.name + " (" + entryCount + " file)...");
                    }
                }
            }
        }

        // Safely recreate symlinks confined within targetDir (Android API 21+)
        for (String[] pair : deferredSymlinks) {
            File linkFile = new File(targetDir, pair[0]);
            String linkTarget = pair[1];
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
            InstallListener listener,
            List<ComponentState> allStates
    ) throws Exception {
        long entryCount = 0L;
        long bytesWritten = 0L;
        long totalSize = Math.max(1L, archiveFile.length());
        byte[] buffer = new byte[16384];

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(archiveFile)))) {
            ZipEntry entry;
            int lastPct = -1;
            while ((entry = zis.getNextEntry()) != null) {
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
                    File parent = destFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("Gagal membuat folder induk: " + parent.getName());
                    }
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(destFile))) {
                        int n;
                        while ((n = zis.read(buffer)) != -1) {
                            bos.write(buffer, 0, n);
                            bytesWritten += n;
                        }
                    }
                    markExecutableIfNeeded(st.spec, entryName, destFile);
                    entryCount++;
                    int pct = (int) Math.min(95, (bytesWritten * 95L) / totalSize);
                    if (pct >= lastPct + 10) {
                        lastPct = pct;
                        st.progressPercent = pct;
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

    private long[] extractMatchingAbiSosFlattened(File archiveFile, File targetDir, String targetAbi) throws Exception {
        long entryCount = 0L;
        long bytesWritten = 0L;
        byte[] buffer = new byte[16384];
        String prefix = "jni/" + targetAbi + "/";

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(archiveFile)))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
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
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(destFile))) {
                        int n;
                        while ((n = zis.read(buffer)) != -1) {
                            bos.write(buffer, 0, n);
                            bytesWritten += n;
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

        SourceInfo(SourceKind kind, String assetPath, File localFile, long sizeBytes) {
            this.kind = kind;
            this.assetPath = assetPath;
            this.localFile = localFile;
            this.sizeBytes = sizeBytes;
        }
    }

    private SourceInfo findLocalSource(String archiveName) {
        String assetPath = ASSET_DIR + "/" + archiveName;
        AssetManager am = context.getAssets();
        try (InputStream is = am.open(assetPath)) {
            long len = -1L;
            try {
                len = am.openFd(assetPath).getLength();
            } catch (Exception ignored) {
                // Compressed assets cannot expose FD length
            }
            return new SourceInfo(SourceKind.APK_ASSET, assetPath, null, len);
        } catch (IOException ignored) {
            // Not bundled in APK assets
        }

        if (externalPkgDir != null) {
            File extFile = new File(externalPkgDir, archiveName);
            if (extFile.exists() && extFile.isFile() && extFile.length() > 0) {
                return new SourceInfo(SourceKind.EXTERNAL_LOCAL, null, extFile, extFile.length());
            }
        }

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
