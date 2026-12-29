package com.nexora.launcher.runtime;

import android.content.Context;
import android.net.Uri;

import com.nexora.launcher.launch.LaunchConfig;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Manages Java 8, 17, 21, and optional 25 OpenJDK Mobile Runtimes plus custom imported runtimes
 * (ZIP, TAR.XZ, or SAF folder) with strict ELF ABI verification, safe deletion protection,
 * 5-point runtime verification, and Minecraft launch integration.
 */
public class JavaRuntimeManager {

    public static final String CUSTOM_META_FILE = "nexora_runtime.json";
    public static final String CUSTOM_DIR_PREFIX = "custom-";

    public static class RuntimeEntry {
        public final String id;            // e.g. "jre-21-armeabi-v7a" or "custom-<slug>"
        public final String displayName;
        public final String versionString;
        public final int javaMajor;
        public final String abi;           // armeabi-v7a, arm64-v8a, x86, x86_64, unknown
        public final String abiLabel;      // ARMv7, ARM64, x86, x86_64, Unknown
        public final String vendor;
        public final File directory;
        public final boolean isCustom;
        public final boolean complete;
        public final boolean compatibleWithDevice;
        public final int fileCount;
        public final long totalBytes;
        public final List<String> missingFiles;

        public RuntimeEntry(
                String id,
                String displayName,
                String versionString,
                int javaMajor,
                String abi,
                String abiLabel,
                String vendor,
                File directory,
                boolean isCustom,
                boolean complete,
                boolean compatibleWithDevice,
                int fileCount,
                long totalBytes,
                List<String> missingFiles
        ) {
            this.id = id;
            this.displayName = displayName;
            this.versionString = versionString;
            this.javaMajor = javaMajor;
            this.abi = abi;
            this.abiLabel = abiLabel;
            this.vendor = vendor;
            this.directory = directory;
            this.isCustom = isCustom;
            this.complete = complete;
            this.compatibleWithDevice = compatibleWithDevice;
            this.fileCount = fileCount;
            this.totalBytes = totalBytes;
            this.missingFiles = missingFiles != null ? missingFiles : Collections.<String>emptyList();
        }
    }

    public enum CheckStatus {
        PASS,
        WARN,
        FAIL
    }

    public static class VerificationCheck {
        public final String title;
        public final CheckStatus status;
        public final String detail;

        public VerificationCheck(String title, CheckStatus status, String detail) {
            this.title = title;
            this.status = status;
            this.detail = detail;
        }
    }

    public static class VerificationReport {
        public final RuntimeEntry entry;
        public final boolean passed;
        public final List<VerificationCheck> checks;
        public final String liveJavaVersionOutput;
        public final String javaBinSha256;

        public VerificationReport(
                RuntimeEntry entry,
                boolean passed,
                List<VerificationCheck> checks,
                String liveJavaVersionOutput,
                String javaBinSha256
        ) {
            this.entry = entry;
            this.passed = passed;
            this.checks = checks;
            this.liveJavaVersionOutput = liveJavaVersionOutput;
            this.javaBinSha256 = javaBinSha256;
        }
    }

    private final Context context;
    private final File runtimesRoot;

    public JavaRuntimeManager(Context context) {
        this.context = context;
        this.runtimesRoot = new File(context.getFilesDir(), "runtimes");
    }

    public AbiDetector.DeviceCapabilities getCapabilities() {
        return AbiDetector.detect(context);
    }

    public String getPrimaryAbi() {
        String flavorAbi = com.nexora.launcher.BuildConfig.TARGET_ABI;
        if (flavorAbi != null && !flavorAbi.isEmpty()) {
            return flavorAbi;
        }
        return getCapabilities().primaryAbi;
    }

    public boolean isArm64() {
        return "arm64-v8a".equals(getPrimaryAbi());
    }

    public boolean isArmV7() {
        return "armeabi-v7a".equals(getPrimaryAbi());
    }

    public static int recommendJavaMajor(String mcVersionId) {
        if (mcVersionId == null || mcVersionId.isEmpty()) {
            return 21;
        }
        String[] parts = mcVersionId.split("\\.");
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            int patch = parts.length > 2 ? Integer.parseInt(parts[2].replaceAll("[^0-9].*", "")) : 0;
            if (major == 1) {
                if (minor <= 16) return 8;
                if (minor <= 19 || (minor == 20 && patch < 5)) return 17;
                return 21;
            }
        } catch (NumberFormatException ignored) {
            // Snapshots / non-semver IDs default to modern Java 21
        }
        return 21;
    }

    /**
     * ABI support guard backed by verified Android OpenJDK mobile builds
     * (AngelAuraMC/angelauramc-openjdk-build): ARM64 & ARMv7 both ship ELF binaries
     * for Java 8, 17, 21, and optional Java 25. Never map ARMv7 to ARM64 artifacts.
     */
    public static boolean isJavaSupportedOnAbi(int javaMajor, String abi) {
        if ("arm64-v8a".equals(abi) || "armeabi-v7a".equals(abi)) {
            return javaMajor == 8 || javaMajor == 17 || javaMajor == 21 || javaMajor == 25;
        }
        return false;
    }

    public static String[] getRequiredRuntimeFiles(int javaMajor, String abi) {
        if (javaMajor == 8) {
            if ("arm64-v8a".equals(abi)) {
                return new String[]{
                        "bin/java",
                        "lib/aarch64/jli/libjli.so",
                        "lib/aarch64/server/libjvm.so"
                };
            }
            if ("armeabi-v7a".equals(abi)) {
                return new String[]{
                        "bin/java",
                        "lib/aarch32/jli/libjli.so",
                        "lib/aarch32/client/libjvm.so"
                };
            }
        }
        if (javaMajor == 25 && "armeabi-v7a".equals(abi)) {
            // Verified AngelAuraMC jre25-android-arm.tar.xz ships server VM on ARMv7.
            return new String[]{
                    "bin/java",
                    "lib/libjli.so",
                    "lib/server/libjvm.so"
            };
        }
        return new String[]{
                "bin/java",
                "lib/libjli.so",
                AbiDetector.getJvmLibSubpath(abi)
        };
    }

    public boolean isRuntimeComplete(int javaMajor) {
        String abi = getPrimaryAbi();
        if (!isJavaSupportedOnAbi(javaMajor, abi)) {
            return false;
        }
        File dir = getRuntimeDir(javaMajor);
        if (!dir.exists()) return false;
        for (String rel : getRequiredRuntimeFiles(javaMajor, abi)) {
            if (!new File(dir, rel).exists()) {
                return false;
            }
        }
        return true;
    }

    public List<String> getMissingRuntimeFiles(int javaMajor) {
        List<String> missing = new ArrayList<>();
        String abi = getPrimaryAbi();
        File dir = getRuntimeDir(javaMajor);
        for (String rel : getRequiredRuntimeFiles(javaMajor, abi)) {
            File f = new File(dir, rel);
            if (!f.exists()) {
                missing.add("jre-" + javaMajor + "-" + abi + "/" + rel);
            }
        }
        return missing;
    }

    public List<Integer> getInstalledJavaMajors() {
        List<Integer> found = new ArrayList<>();
        for (int ver : new int[]{8, 17, 21, 25}) {
            if (isRuntimeComplete(ver)) {
                found.add(ver);
            }
        }
        return found;
    }

    public File getRuntimesRoot() {
        return runtimesRoot;
    }

    public File getRuntimeDir(int javaMajor) {
        return new File(runtimesRoot, "jre-" + javaMajor + "-" + getPrimaryAbi());
    }

    // ------------------------------------------------------------------
    // Extended Runtime Manager (Managed + Custom Imported Runtimes)
    // ------------------------------------------------------------------

    public List<RuntimeEntry> listAllRuntimes() {
        List<RuntimeEntry> result = new ArrayList<>();
        AbiDetector.DeviceCapabilities caps = getCapabilities();
        String deviceAbi = getPrimaryAbi();

        // 1. Standard managed runtimes for this device ABI
        for (int major : new int[]{8, 17, 21, 25}) {
            String id = "jre-" + major + "-" + deviceAbi;
            File dir = new File(runtimesRoot, id);
            boolean supported = isJavaSupportedOnAbi(major, deviceAbi);
            result.add(buildManagedEntry(id, major, deviceAbi, caps, dir, supported));
        }

        // 2. Any other directories found under runtimes/ (custom imported or foreign ABI)
        if (runtimesRoot.exists() && runtimesRoot.isDirectory()) {
            File[] children = runtimesRoot.listFiles();
            if (children != null) {
                Arrays.sort(children, new Comparator<File>() {
                    @Override
                    public int compare(File a, File b) {
                        return a.getName().compareToIgnoreCase(b.getName());
                    }
                });
                for (File child : children) {
                    if (!child.isDirectory()) continue;
                    String name = child.getName();
                    if (name.equals("jre-8-" + deviceAbi)
                            || name.equals("jre-17-" + deviceAbi)
                            || name.equals("jre-21-" + deviceAbi)
                            || name.equals("jre-25-" + deviceAbi)
                            || name.startsWith(".staging-")) {
                        continue;
                    }
                    result.add(buildCustomOrForeignEntry(child, caps));
                }
            }
        }
        return result;
    }

    public List<RuntimeEntry> getCompatibleInstalledRuntimes() {
        List<RuntimeEntry> out = new ArrayList<>();
        for (RuntimeEntry e : listAllRuntimes()) {
            if (e.complete && e.compatibleWithDevice) {
                out.add(e);
            }
        }
        return out;
    }

    public RuntimeEntry findRuntimeById(String runtimeId) {
        if (runtimeId == null || runtimeId.trim().isEmpty()) return null;
        for (RuntimeEntry e : listAllRuntimes()) {
            if (runtimeId.equals(e.id)) return e;
        }
        return null;
    }

    public RuntimeEntry resolveRuntimeEntry(LaunchConfig config, String mcVersionId) {
        String deviceAbi = getPrimaryAbi();
        if (config != null && !config.autoSelectJava
                && config.selectedRuntimeId != null && !config.selectedRuntimeId.trim().isEmpty()) {
            RuntimeEntry selected = findRuntimeById(config.selectedRuntimeId);
            if (selected != null && selected.compatibleWithDevice) {
                return selected;
            }
        }
        int effectiveMajor = config != null
                ? config.resolveEffectiveJavaMajor(mcVersionId, deviceAbi)
                : recommendJavaMajor(mcVersionId);
        RuntimeEntry managed = findRuntimeById("jre-" + effectiveMajor + "-" + deviceAbi);
        if (managed != null) return managed;
        return buildManagedEntry(
                "jre-" + effectiveMajor + "-" + deviceAbi,
                effectiveMajor,
                deviceAbi,
                getCapabilities(),
                getRuntimeDir(effectiveMajor),
                isJavaSupportedOnAbi(effectiveMajor, deviceAbi)
        );
    }

    public File resolveRuntimeDir(LaunchConfig config, String mcVersionId) {
        RuntimeEntry entry = resolveRuntimeEntry(config, mcVersionId);
        if (entry != null && entry.directory != null) {
            return entry.directory;
        }
        int major = config != null
                ? config.resolveEffectiveJavaMajor(mcVersionId, getPrimaryAbi())
                : recommendJavaMajor(mcVersionId);
        return getRuntimeDir(major);
    }

    public boolean isRuntimeProtectedInUse(RuntimeEntry entry, LaunchConfig config, String activeMcVersion) {
        if (entry == null || config == null) return false;
        RuntimeEntry active = resolveRuntimeEntry(config, activeMcVersion);
        if (active != null && active.id.equals(entry.id)) {
            return true;
        }
        if (config.selectedRuntimeId != null && !config.selectedRuntimeId.isEmpty()
                && config.selectedRuntimeId.equals(entry.id)) {
            return true;
        }
        return false;
    }

    public void deleteRuntime(RuntimeEntry entry, LaunchConfig config, String activeMcVersion) throws IOException {
        if (entry == null || entry.directory == null) {
            throw new IllegalArgumentException("Invalid runtime entry.");
        }
        if (!entry.directory.exists()) {
            throw new IOException("Runtime directory does not exist.");
        }
        if (isRuntimeProtectedInUse(entry, config, activeMcVersion)) {
            throw new IllegalStateException(
                    entry.displayName + " is currently selected as the active/default runtime. "
                            + "Switch to another runtime before deleting it."
            );
        }
        RuntimeArchiveUtils.deleteRecursivelySafe(entry.directory, runtimesRoot);
    }

    public RuntimeEntry importRuntimeFromZip(
            InputStream inputStream,
            String sourceLabel,
            RuntimeArchiveUtils.ProgressCallback cb
    ) throws IOException {
        File staging = createStagingDir();
        try {
            if (cb != null) cb.onProgress("Extracting ZIP runtime archive...");
            RuntimeArchiveUtils.extractZipSafely(inputStream, staging, cb);
            return validateAndCommitStaging(staging, sourceLabel, cb);
        } catch (IOException | RuntimeException ex) {
            cleanupStaging(staging);
            throw ex;
        }
    }

    public RuntimeEntry importRuntimeFromTarXz(
            InputStream inputStream,
            String sourceLabel,
            RuntimeArchiveUtils.ProgressCallback cb
    ) throws IOException {
        File staging = createStagingDir();
        try {
            if (cb != null) cb.onProgress("Extracting TAR.XZ runtime archive...");
            RuntimeArchiveUtils.extractTarXzSafely(inputStream, staging, cb);
            return validateAndCommitStaging(staging, sourceLabel, cb);
        } catch (IOException | RuntimeException ex) {
            cleanupStaging(staging);
            throw ex;
        }
    }

    public RuntimeEntry importRuntimeFromFolder(
            Uri treeUri,
            String sourceLabel,
            RuntimeArchiveUtils.ProgressCallback cb
    ) throws IOException {
        File staging = createStagingDir();
        try {
            if (cb != null) cb.onProgress("Copying runtime folder...");
            RuntimeArchiveUtils.copyDocumentTreeSafely(context, treeUri, staging, cb);
            return validateAndCommitStaging(staging, sourceLabel, cb);
        } catch (IOException | RuntimeException ex) {
            cleanupStaging(staging);
            throw ex;
        }
    }

    private RuntimeEntry validateAndCommitStaging(
            File staging,
            String sourceLabel,
            RuntimeArchiveUtils.ProgressCallback cb
    ) throws IOException {
        if (cb != null) cb.onProgress("Validating Java executable & ELF ABI...");
        File javaBin = new File(staging, "bin/java");
        if (!javaBin.exists() || javaBin.length() == 0L) {
            throw new IOException("Invalid Java runtime: missing bin/java executable.");
        }

        RuntimeArchiveUtils.ElfInfo elf = RuntimeArchiveUtils.inspectElf(javaBin);
        if (!elf.validElf) {
            throw new IOException("bin/java is not a valid ELF binary (" + elf.displayLabel + ").");
        }

        AbiDetector.DeviceCapabilities caps = getCapabilities();
        if (!caps.supportedAbis.contains(elf.androidAbi)) {
            throw new SecurityException(
                    "Incompatible runtime ABI: found " + elf.displayLabel + " (" + elf.androidAbi
                            + "), but this device supports " + caps.supportedAbis + "."
            );
        }

        // Verify libjvm.so & libjli.so exist in any standard layout
        File libJvm = locateCoreLibrary(staging, "libjvm.so");
        File libJli = locateCoreLibrary(staging, "libjli.so");
        if (libJvm == null || libJli == null) {
            throw new IOException("Incomplete runtime: missing libjvm.so or libjli.so.");
        }
        RuntimeArchiveUtils.ElfInfo jvmElf = RuntimeArchiveUtils.inspectElf(libJvm);
        if (!jvmElf.validElf || !elf.androidAbi.equals(jvmElf.androidAbi)) {
            throw new SecurityException(
                    "ABI mismatch inside runtime: bin/java is " + elf.displayLabel
                            + " but libjvm.so is " + jvmElf.displayLabel + "."
            );
        }

        Map<String, String> release = RuntimeArchiveUtils.readReleaseProperties(staging);
        String verStr = release.get("JAVA_VERSION");
        int major = RuntimeArchiveUtils.parseMajorFromVersionString(verStr);
        String vendor = release.get("IMPLEMENTOR");
        if (verStr == null || verStr.isEmpty()) {
            verStr = major > 0 ? String.valueOf(major) : "Custom";
        }
        if (vendor == null || vendor.isEmpty()) {
            vendor = "Imported Runtime";
        }

        String safeBase = (major > 0 ? ("java" + major) : "jdk")
                + "-" + elf.displayLabel.toLowerCase(Locale.US)
                + "-" + UUID.randomUUID().toString().substring(0, 6);
        String runtimeId = CUSTOM_DIR_PREFIX + safeBase;
        String displayName = (sourceLabel != null && !sourceLabel.trim().isEmpty())
                ? sourceLabel.trim().replaceAll("\\.(zip|tar\\.xz|txz|xz)$", "")
                : ("Java " + (major > 0 ? major : "Custom") + " (Imported)");

        File finalDir = new File(runtimesRoot, runtimeId);
        if (!staging.renameTo(finalDir)) {
            throw new IOException("Failed to move validated runtime into runtimes directory.");
        }
        RuntimeArchiveUtils.markExecutablesRecursive(finalDir);
        writeCustomMeta(finalDir, runtimeId, displayName, verStr, major, elf.androidAbi, vendor);

        if (cb != null) cb.onProgress("Runtime registered: " + displayName);
        return buildCustomOrForeignEntry(finalDir, caps);
    }

    public VerificationReport verifyRuntime(RuntimeEntry entry, boolean tryExecVersion) {
        List<VerificationCheck> checks = new ArrayList<>();
        AbiDetector.DeviceCapabilities caps = getCapabilities();
        boolean allOk = true;
        String liveVersionOut = null;
        String sha256 = null;

        if (entry == null || entry.directory == null || !entry.directory.exists()) {
            checks.add(new VerificationCheck("Runtime Directory", CheckStatus.FAIL, "Directory does not exist."));
            return new VerificationReport(entry, false, checks, null, null);
        }

        // 1. Java executable check
        File javaBin = new File(entry.directory, "bin/java");
        if (!javaBin.exists() || javaBin.length() == 0L) {
            checks.add(new VerificationCheck("Java Executable", CheckStatus.FAIL, "bin/java is missing or empty."));
            allOk = false;
        } else {
            boolean canExec = javaBin.canExecute();
            if (!canExec) {
                //noinspection ResultOfMethodCallIgnored
                javaBin.setExecutable(true, false);
                canExec = javaBin.canExecute();
            }
            checks.add(new VerificationCheck(
                    "Java Executable",
                    canExec ? CheckStatus.PASS : CheckStatus.WARN,
                    "bin/java (" + DeviceHardwareInspector.formatBytes(javaBin.length()) + ")"
                            + (canExec ? " · executable" : " · executable bit could not be set")
            ));
            try {
                sha256 = RuntimeArchiveUtils.computeSha256(javaBin);
            } catch (IOException ignored) {
                // Non-fatal
            }
        }

        // 2. ABI / Architecture check
        RuntimeArchiveUtils.ElfInfo javaElf = RuntimeArchiveUtils.inspectElf(javaBin);
        if (!javaElf.validElf) {
            checks.add(new VerificationCheck("Runtime ABI", CheckStatus.FAIL, "bin/java ELF header invalid (" + javaElf.displayLabel + ")."));
            allOk = false;
        } else if (!caps.supportedAbis.contains(javaElf.androidAbi)) {
            checks.add(new VerificationCheck("Runtime ABI", CheckStatus.FAIL,
                    "ABI mismatch: runtime is " + javaElf.displayLabel + " (" + javaElf.androidAbi
                            + "), device expects " + caps.supportedAbis + "."));
            allOk = false;
        } else {
            checks.add(new VerificationCheck("Runtime ABI", CheckStatus.PASS,
                    javaElf.displayLabel + " (" + javaElf.androidAbi + ") matches device ("
                            + RuntimeArchiveUtils.toFriendlyAbiLabel(caps.primaryAbi) + ")."));
        }

        // 3. Java Version check (release metadata + optional live -version probe)
        Map<String, String> release = RuntimeArchiveUtils.readReleaseProperties(entry.directory);
        String relVer = release.get("JAVA_VERSION");
        String relVendor = release.get("IMPLEMENTOR");
        if (relVer != null && !relVer.isEmpty()) {
            checks.add(new VerificationCheck("Java Version", CheckStatus.PASS,
                    "release: " + relVer + (relVendor != null ? " (" + relVendor + ")" : "")));
        } else {
            checks.add(new VerificationCheck("Java Version", CheckStatus.WARN,
                    "No OpenJDK release file found; detected major=" + (entry.javaMajor > 0 ? entry.javaMajor : "unknown") + "."));
        }

        if (tryExecVersion && javaBin.exists() && javaElf.validElf && caps.supportedAbis.contains(javaElf.androidAbi)) {
            String probed = probeLiveJavaVersion(entry.directory, javaBin, caps);
            if (probed != null) {
                liveVersionOut = probed;
                checks.add(new VerificationCheck("Live Execution Probe", CheckStatus.PASS, probed));
            } else {
                checks.add(new VerificationCheck("Live Execution Probe", CheckStatus.WARN,
                        "Could not execute bin/java directly (may require native JNI loader on this Android version)."));
            }
        }

        // 4. Native dependencies check
        String[] coreLibs = new String[]{"libjli.so", "libjvm.so", "libjava.so", "libverify.so", "libzip.so", "libnet.so", "libnio.so"};
        List<String> missingDeps = new ArrayList<>();
        List<String> mismatchedDeps = new ArrayList<>();
        int checkedDeps = 0;
        for (String libName : coreLibs) {
            File found = locateCoreLibrary(entry.directory, libName);
            if (found == null) {
                missingDeps.add(libName);
            } else {
                checkedDeps++;
                RuntimeArchiveUtils.ElfInfo libElf = RuntimeArchiveUtils.inspectElf(found);
                if (!libElf.validElf || (javaElf.validElf && !javaElf.androidAbi.equals(libElf.androidAbi))) {
                    mismatchedDeps.add(libName + "=" + libElf.displayLabel);
                }
            }
        }
        if (!mismatchedDeps.isEmpty()) {
            checks.add(new VerificationCheck("Native Dependencies", CheckStatus.FAIL,
                    "ABI mismatch in: " + mismatchedDeps));
            allOk = false;
        } else if (missingDeps.contains("libjli.so") || missingDeps.contains("libjvm.so")) {
            checks.add(new VerificationCheck("Native Dependencies", CheckStatus.FAIL,
                    "Missing critical libs: " + missingDeps));
            allOk = false;
        } else if (!missingDeps.isEmpty()) {
            checks.add(new VerificationCheck("Native Dependencies", CheckStatus.WARN,
                    checkedDeps + "/" + coreLibs.length + " core libs OK; missing: " + missingDeps));
        } else {
            checks.add(new VerificationCheck("Native Dependencies", CheckStatus.PASS,
                    "All " + coreLibs.length + " core native libraries verified (" + javaElf.displayLabel + ")."));
        }

        // 5. Runtime file integrity check
        File modulesFile = new File(entry.directory, "lib/modules");
        File rtJar = new File(entry.directory, "lib/rt.jar");
        File securityCacerts = new File(entry.directory, "lib/security/cacerts");
        boolean hasStdLib = (modulesFile.exists() && modulesFile.length() > 1024L)
                || (rtJar.exists() && rtJar.length() > 1024L);
        long[] stats = RuntimeArchiveUtils.computeDirStats(entry.directory);
        if (!hasStdLib) {
            checks.add(new VerificationCheck("File Integrity", CheckStatus.FAIL,
                    "Missing standard library (lib/modules or lib/rt.jar). " + stats[0] + " files found."));
            allOk = false;
        } else if (!securityCacerts.exists()) {
            checks.add(new VerificationCheck("File Integrity", CheckStatus.WARN,
                    stats[0] + " files (" + DeviceHardwareInspector.formatBytes(stats[1])
                            + ") · lib/security/cacerts missing (HTTPS may fail)."));
        } else {
            checks.add(new VerificationCheck("File Integrity", CheckStatus.PASS,
                    stats[0] + " files (" + DeviceHardwareInspector.formatBytes(stats[1]) + ") · stdlib & cacerts OK."));
        }

        return new VerificationReport(entry, allOk, checks, liveVersionOut, sha256);
    }

    private String probeLiveJavaVersion(File jreDir, File javaBin, AbiDetector.DeviceCapabilities caps) {
        try {
            ProcessBuilder pb = new ProcessBuilder(javaBin.getAbsolutePath(), "-version");
            pb.redirectErrorStream(true);
            Map<String, String> env = pb.environment();
            String jrePath = jreDir.getAbsolutePath();
            String vmDir = jrePath + "/" + (caps.is64Bit ? "lib/server" : "lib/client");
            String legacyVmDir = jrePath + "/lib/" + (caps.is64Bit ? "aarch64/server" : "aarch32/client");
            String legacyJliDir = jrePath + "/lib/" + (caps.is64Bit ? "aarch64/jli" : "aarch32/jli");
            env.put("JAVA_HOME", jrePath);
            env.put("LD_LIBRARY_PATH", jrePath + "/lib:" + vmDir + ":" + legacyVmDir + ":" + legacyJliDir
                    + ":/system/lib" + (caps.is64Bit ? "64" : ""));
            Process p = pb.start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                int lines = 0;
                while ((line = br.readLine()) != null && lines < 3) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(line.trim());
                    lines++;
                }
            }
            p.waitFor();
            return sb.length() > 0 ? sb.toString() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private RuntimeEntry buildManagedEntry(
            String id,
            int major,
            String deviceAbi,
            AbiDetector.DeviceCapabilities caps,
            File dir,
            boolean supported
    ) {
        List<String> missing = new ArrayList<>();
        boolean exists = dir.exists() && dir.isDirectory();
        if (exists) {
            for (String rel : getRequiredRuntimeFiles(major, deviceAbi)) {
                if (!new File(dir, rel).exists()) {
                    missing.add(rel);
                }
            }
        } else {
            missing.addAll(Arrays.asList(getRequiredRuntimeFiles(major, deviceAbi)));
        }

        String detectedAbi = deviceAbi;
        String versionStr = String.valueOf(major);
        String vendor = "OpenJDK Mobile";
        int fileCount = 0;
        long totalBytes = 0L;
        if (exists) {
            File javaBin = new File(dir, "bin/java");
            RuntimeArchiveUtils.ElfInfo elf = RuntimeArchiveUtils.inspectElf(javaBin);
            if (elf.validElf) detectedAbi = elf.androidAbi;
            Map<String, String> rel = RuntimeArchiveUtils.readReleaseProperties(dir);
            if (rel.containsKey("JAVA_VERSION")) versionStr = rel.get("JAVA_VERSION");
            if (rel.containsKey("IMPLEMENTOR")) vendor = rel.get("IMPLEMENTOR");
            long[] stats = RuntimeArchiveUtils.computeDirStats(dir);
            fileCount = (int) stats[0];
            totalBytes = stats[1];
        }

        boolean complete = exists && missing.isEmpty() && supported && caps.supportedAbis.contains(detectedAbi);
        return new RuntimeEntry(
                id,
                "Java " + major + (major == 25 ? " (Optional)" : ""),
                versionStr,
                major,
                detectedAbi,
                RuntimeArchiveUtils.toFriendlyAbiLabel(detectedAbi),
                vendor,
                dir,
                false,
                complete,
                supported && (!exists || caps.supportedAbis.contains(detectedAbi)),
                fileCount,
                totalBytes,
                missing
        );
    }

    private RuntimeEntry buildCustomOrForeignEntry(File dir, AbiDetector.DeviceCapabilities caps) {
        String id = dir.getName();
        JSONObject meta = readCustomMeta(dir);
        Map<String, String> rel = RuntimeArchiveUtils.readReleaseProperties(dir);
        File javaBin = new File(dir, "bin/java");
        RuntimeArchiveUtils.ElfInfo elf = RuntimeArchiveUtils.inspectElf(javaBin);
        String detectedAbi = elf.validElf ? elf.androidAbi : (meta != null ? meta.optString("abi", "unknown") : "unknown");
        String verStr = rel.containsKey("JAVA_VERSION")
                ? rel.get("JAVA_VERSION")
                : (meta != null ? meta.optString("versionString", "Custom") : "Custom");
        int major = RuntimeArchiveUtils.parseMajorFromVersionString(verStr);
        if (major <= 0 && meta != null) major = meta.optInt("javaMajor", 0);
        String vendor = rel.containsKey("IMPLEMENTOR")
                ? rel.get("IMPLEMENTOR")
                : (meta != null ? meta.optString("vendor", "Imported Runtime") : "Imported Runtime");
        String displayName = meta != null
                ? meta.optString("displayName", id)
                : id;

        List<String> missing = new ArrayList<>();
        if (!javaBin.exists()) missing.add("bin/java");
        if (locateCoreLibrary(dir, "libjli.so") == null) missing.add("libjli.so");
        if (locateCoreLibrary(dir, "libjvm.so") == null) missing.add("libjvm.so");

        boolean compat = elf.validElf && caps.supportedAbis.contains(detectedAbi);
        long[] stats = RuntimeArchiveUtils.computeDirStats(dir);
        return new RuntimeEntry(
                id,
                displayName,
                verStr,
                major,
                detectedAbi,
                RuntimeArchiveUtils.toFriendlyAbiLabel(detectedAbi),
                vendor,
                dir,
                true,
                missing.isEmpty() && compat,
                compat,
                (int) stats[0],
                stats[1],
                missing
        );
    }

    private File locateCoreLibrary(File root, String targetName) {
        String[] candidates = new String[]{
                "lib/" + targetName,
                "lib/server/" + targetName,
                "lib/client/" + targetName,
                "lib/aarch64/" + targetName,
                "lib/aarch64/jli/" + targetName,
                "lib/aarch64/server/" + targetName,
                "lib/aarch32/" + targetName,
                "lib/aarch32/jli/" + targetName,
                "lib/aarch32/client/" + targetName,
                "lib/aarch32/server/" + targetName,
                "lib/amd64/" + targetName,
                "lib/i386/" + targetName
        };
        for (String rel : candidates) {
            File f = new File(root, rel);
            if (f.exists() && f.isFile() && f.length() > 0L) {
                return f;
            }
        }
        return null;
    }

    private File createStagingDir() throws IOException {
        if (!runtimesRoot.exists() && !runtimesRoot.mkdirs()) {
            throw new IOException("Cannot create runtimes directory.");
        }
        File staging = new File(runtimesRoot, ".staging-" + System.nanoTime());
        if (!staging.mkdirs()) {
            throw new IOException("Cannot create temporary staging folder.");
        }
        return staging;
    }

    private void cleanupStaging(File staging) {
        try {
            RuntimeArchiveUtils.deleteRecursivelySafe(staging, runtimesRoot);
        } catch (IOException ignored) {
            // Best-effort cleanup
        }
    }

    private void writeCustomMeta(
            File dir,
            String id,
            String displayName,
            String versionString,
            int javaMajor,
            String abi,
            String vendor
    ) {
        JSONObject obj = new JSONObject();
        try {
            obj.put("id", id);
            obj.put("displayName", displayName);
            obj.put("versionString", versionString);
            obj.put("javaMajor", javaMajor);
            obj.put("abi", abi);
            obj.put("vendor", vendor);
            obj.put("importedAtMs", System.currentTimeMillis());
            try (FileWriter fw = new FileWriter(new File(dir, CUSTOM_META_FILE))) {
                fw.write(obj.toString(2));
            }
        } catch (JSONException | IOException ignored) {
            // Non-fatal metadata write
        }
    }

    private JSONObject readCustomMeta(File dir) {
        File meta = new File(dir, CUSTOM_META_FILE);
        if (!meta.exists() || !meta.isFile()) return null;
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new FileReader(meta))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return new JSONObject(sb.toString());
        } catch (Exception ignored) {
            return null;
        }
    }
}
