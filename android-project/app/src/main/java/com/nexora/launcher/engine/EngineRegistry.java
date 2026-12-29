package com.nexora.launcher.engine;

import android.content.Context;

import com.nexora.launcher.runtime.RuntimeArchiveUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.ServiceLoader;

/**
 * Discovers an installed MinecraftEngineProvider module if bundled with the APK.
 * Never returns a fake or simulated engine; explicitly separates missing required
 * vs missing optional native artifacts and validates ELF ABI on downloaded libraries.
 */
public class EngineRegistry {

    public static final String[] REQUIRED_NATIVE_LIBS = new String[]{
            "libpojavexec.so",
            "libopenal.so",
            "libgl4es_114.so",
            "liblwjgl.so",
            "liblwjgl_opengl.so",
            "liblwjgl_stb.so",
            "liblwjgl_nanovg.so",
            "liblwjgl_tinyfd.so",
            "libfreetype.so"
    };

    public static final String[] OPTIONAL_NATIVE_LIBS = new String[]{
            "libc++_shared.so",
            "libEGL_angle.so",
            "libOSMesa.so",
            "libunpack200.so"
    };

    /**
     * Required native libraries that are NOT published as standalone prebuilt binaries in the
     * component manifest and must be compiled from upstream PojavLauncher/Amethyst-Android C/JNI
     * sources (LGPL-3.0-only, commit b0c24f8b) with matching Java JNI bridge classes.
     */
    public static final String[] EXTERNAL_NDK_ONLY_LIBS = new String[]{
            "libpojavexec.so"
    };

    /**
     * Android OS runtime libraries (AOSP libcore/ART). These are NOT OpenJDK or PojavLauncher
     * libraries and must never be bundled, faked, or listed as missing launcher engine artifacts.
     */
    public static final String[] ANDROID_SYSTEM_ONLY_LIBS = new String[]{
            "libjavacore.so"
    };

    public static class MissingArtifactClassification {
        public final List<String> downloadableMissing;
        public final List<String> externalNdkRequired;
        public final List<String> abiMismatched;

        public MissingArtifactClassification(
                List<String> downloadableMissing,
                List<String> externalNdkRequired,
                List<String> abiMismatched
        ) {
            this.downloadableMissing = Collections.unmodifiableList(downloadableMissing);
            this.externalNdkRequired = Collections.unmodifiableList(externalNdkRequired);
            this.abiMismatched = Collections.unmodifiableList(abiMismatched);
        }

        public boolean hasAnyMissing() {
            return !downloadableMissing.isEmpty() || !externalNdkRequired.isEmpty() || !abiMismatched.isEmpty();
        }

        public boolean canRepairViaInstaller() {
            return !downloadableMissing.isEmpty() || !abiMismatched.isEmpty();
        }
    }

    public static class NativeLibAudit {
        public final String abi;
        public final List<String> presentRequired;
        public final List<String> missingRequired;
        public final List<String> presentOptional;
        public final List<String> missingOptional;
        public final List<String> abiMismatched;

        public NativeLibAudit(
                String abi,
                List<String> presentRequired,
                List<String> missingRequired,
                List<String> presentOptional,
                List<String> missingOptional,
                List<String> abiMismatched
        ) {
            this.abi = abi;
            this.presentRequired = Collections.unmodifiableList(presentRequired);
            this.missingRequired = Collections.unmodifiableList(missingRequired);
            this.presentOptional = Collections.unmodifiableList(presentOptional);
            this.missingOptional = Collections.unmodifiableList(missingOptional);
            this.abiMismatched = Collections.unmodifiableList(abiMismatched);
        }

        public boolean hasFatalIssues() {
            return !missingRequired.isEmpty() || !abiMismatched.isEmpty();
        }

        public int requiredTotal() {
            return REQUIRED_NATIVE_LIBS.length;
        }

        public int optionalTotal() {
            return OPTIONAL_NATIVE_LIBS.length;
        }
    }

    private EngineRegistry() {}

    public static MinecraftEngineProvider findInstalledProvider() {
        ServiceLoader<MinecraftEngineProvider> loader =
                ServiceLoader.load(MinecraftEngineProvider.class);
        for (MinecraftEngineProvider provider : loader) {
            return provider;
        }
        return null;
    }

    public static File getDownloadedNativeLibsDir(Context context, String abi) {
        return new File(context.getFilesDir(), "components/native-libs-" + abi);
    }

    public static boolean isOptionalLibrary(String fileName) {
        if (fileName == null) return false;
        String normalized = fileName.startsWith("lib") && fileName.endsWith(".so")
                ? fileName
                : ("lib" + fileName + ".so");
        return Arrays.asList(OPTIONAL_NATIVE_LIBS).contains(normalized);
    }

    public static boolean isRequiredLibrary(String fileName) {
        if (fileName == null) return false;
        String normalized = fileName.startsWith("lib") && fileName.endsWith(".so")
                ? fileName
                : ("lib" + fileName + ".so");
        return Arrays.asList(REQUIRED_NATIVE_LIBS).contains(normalized);
    }

    /**
     * Full native library audit by ABI, verifying ELF architecture on downloaded .so files
     * and separating required libraries from optional backends/helpers.
     */
    public static NativeLibAudit auditNativeLibs(Context context, String abi) {
        List<String> presentReq = new ArrayList<>();
        List<String> missingReq = new ArrayList<>();
        List<String> presentOpt = new ArrayList<>();
        List<String> missingOpt = new ArrayList<>();
        List<String> mismatched = new ArrayList<>();

        if (context == null || abi == null || abi.isEmpty()) {
            for (String lib : REQUIRED_NATIVE_LIBS) missingReq.add(String.valueOf(abi) + "/" + lib);
            for (String lib : OPTIONAL_NATIVE_LIBS) missingOpt.add(String.valueOf(abi) + "/" + lib);
            return new NativeLibAudit(String.valueOf(abi), presentReq, missingReq, presentOpt, missingOpt, mismatched);
        }

        File nativeDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File downloadedDir = getDownloadedNativeLibsDir(context, abi);

        auditList(nativeDir, downloadedDir, abi, REQUIRED_NATIVE_LIBS, presentReq, missingReq, mismatched, true);
        auditList(nativeDir, downloadedDir, abi, OPTIONAL_NATIVE_LIBS, presentOpt, missingOpt, mismatched, false);

        return new NativeLibAudit(abi, presentReq, missingReq, presentOpt, missingOpt, mismatched);
    }

    private static void auditList(
            File apkDir,
            File downloadedDir,
            String abi,
            String[] libs,
            List<String> present,
            List<String> missing,
            List<String> mismatched,
            boolean treatMismatchAsMissing
    ) {
        for (String lib : libs) {
            File apkLib = resolveCandidateFile(apkDir, lib);
            if (apkLib != null && apkLib.exists() && apkLib.length() > 0) {
                present.add(abi + "/" + lib);
                continue;
            }
            File dlLib = resolveCandidateFile(downloadedDir, lib);
            if (dlLib != null && dlLib.exists() && dlLib.length() > 0) {
                RuntimeArchiveUtils.ElfInfo elf = RuntimeArchiveUtils.inspectElf(dlLib);
                if (elf.validElf && abi.equals(elf.androidAbi)) {
                    present.add(abi + "/" + lib);
                } else {
                    String label = abi + "/" + lib + " (expected " + abi + ", found " + elf.androidAbi + ")";
                    if (treatMismatchAsMissing) {
                        mismatched.add(label);
                    } else {
                        // Optional library with wrong ABI is flagged as mismatched too so it is never silently loaded.
                        mismatched.add(label);
                        missing.add(abi + "/" + lib);
                    }
                }
                continue;
            }
            missing.add(abi + "/" + lib);
        }
    }

    private static File resolveCandidateFile(File dir, String libFileName) {
        if (dir == null || libFileName == null) return null;
        File exact = new File(dir, libFileName);
        if (exact.exists()) return exact;
        if ("libOSMesa.so".equals(libFileName)) {
            File legacy = new File(dir, "libOSMesa_8.so");
            if (legacy.exists()) return legacy;
        }
        return exact;
    }

    /**
     * Backward-compatible helper returning missing or ABI-mismatched REQUIRED libraries only.
     * Optional libraries (ANGLE, OSMesa, libc++_shared, libunpack200) are never returned as fatal errors.
     */
    public static List<String> inspectNativeLibs(Context context, String abi) {
        NativeLibAudit audit = auditNativeLibs(context, abi);
        List<String> fatal = new ArrayList<>(audit.missingRequired);
        for (String mismatch : audit.abiMismatched) {
            if (!isOptionalMismatchEntry(mismatch)) {
                fatal.add("ABI_MISMATCH:" + mismatch);
            }
        }
        return fatal;
    }

    public static boolean requiresExternalNdkBuild(String fileName) {
        if (fileName == null) return false;
        String base = extractFileName(fileName);
        String normalized = base.startsWith("lib") && base.endsWith(".so")
                ? base
                : ("lib" + base + ".so");
        return Arrays.asList(EXTERNAL_NDK_ONLY_LIBS).contains(normalized);
    }

    public static boolean isAndroidSystemLibrary(String fileName) {
        if (fileName == null) return false;
        String base = extractFileName(fileName);
        String normalized = base.startsWith("lib") && base.endsWith(".so")
                ? base
                : ("lib" + base + ".so");
        return Arrays.asList(ANDROID_SYSTEM_ONLY_LIBS).contains(normalized);
    }

    /**
     * Classifies missing required artifacts into downloadable components (repairable via
     * ComponentInstallerFragment) vs external NDK-only JNI libraries (libpojavexec.so).
     */
    public static MissingArtifactClassification classifyMissingArtifacts(List<String> missingArtifacts) {
        List<String> downloadable = new ArrayList<>();
        List<String> externalNdk = new ArrayList<>();
        List<String> mismatched = new ArrayList<>();
        if (missingArtifacts != null) {
            for (String item : missingArtifacts) {
                if (item == null || item.trim().isEmpty()) continue;
                if (item.startsWith("ABI_MISMATCH:")) {
                    mismatched.add(item);
                } else if (requiresExternalNdkBuild(item)) {
                    externalNdk.add(item);
                } else if (!isAndroidSystemLibrary(item)) {
                    downloadable.add(item);
                }
            }
        }
        return new MissingArtifactClassification(downloadable, externalNdk, mismatched);
    }

    private static String extractFileName(String pathOrName) {
        int slash = pathOrName.lastIndexOf('/');
        return slash >= 0 ? pathOrName.substring(slash + 1) : pathOrName;
    }

    private static boolean isOptionalMismatchEntry(String mismatchEntry) {
        if (mismatchEntry == null) return false;
        for (String opt : OPTIONAL_NATIVE_LIBS) {
            if (mismatchEntry.contains("/" + opt)) return true;
        }
        return false;
    }
}
