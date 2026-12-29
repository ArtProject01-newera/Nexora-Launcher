package com.nexora.launcher.engine;

import android.content.Context;

import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.AbiDetector;
import com.nexora.launcher.runtime.RuntimeArchiveUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads native runtime libraries in deterministic dependency order and records
 * real per-library diagnostics without swallowing failures or faking success.
 * Verifies ELF architecture before calling System.load() on downloaded libraries,
 * and distinguishes optional libraries from required ones.
 */
public class NativeLibraryLoader {

    public enum Status {
        LOADED,
        MISSING_FILE,
        ABI_MISMATCH,
        LINK_ERROR
    }

    public static class LoadSpec {
        public final String libraryName;
        public final boolean optional;

        public LoadSpec(String libraryName, boolean optional) {
            this.libraryName = libraryName;
            this.optional = optional;
        }
    }

    public static class LoadResult {
        public final String libraryName;
        public final Status status;
        public final String detail;
        public final boolean optional;

        public LoadResult(String libraryName, Status status, String detail) {
            this(libraryName, status, detail, false);
        }

        public LoadResult(String libraryName, Status status, String detail, boolean optional) {
            this.libraryName = libraryName;
            this.status = status;
            this.detail = detail;
            this.optional = optional;
        }
    }

    // Cache verified load outcomes per (abi + library file/size/mtime) so Settings UI
    // never repeatedly triggers System.load() or spams native linker failures.
    private static final Map<String, LoadResult> LOAD_CACHE = new ConcurrentHashMap<>();

    private NativeLibraryLoader() {}

    public static void clearLoadCache() {
        LOAD_CACHE.clear();
    }

    public static List<LoadResult> loadOrdered(Context context, List<String> libraryNames) {
        List<LoadSpec> specs = new ArrayList<>();
        if (libraryNames != null) {
            for (String name : libraryNames) {
                specs.add(new LoadSpec(name, isDefaultOptional(name)));
            }
        }
        return loadOrderedSpecs(context, specs);
    }

    public static List<LoadResult> loadOrderedSpecs(Context context, List<LoadSpec> specs) {
        List<LoadResult> results = new ArrayList<>();
        if (context == null || specs == null) return results;
        String abi = resolveTargetAbi(context);
        for (LoadSpec spec : specs) {
            if (spec == null || spec.libraryName == null || spec.libraryName.isEmpty()) continue;
            results.add(loadSingleInternal(context, spec.libraryName, abi, spec.optional));
        }
        return results;
    }

    /**
     * Probes the actual native library for a renderer backend through Android's native loader
     * (with ELF architecture check on downloaded .so files). Never fakes LOADED status.
     */
    public static LoadResult probeRendererLibrary(
            Context context,
            LaunchConfig.Renderer renderer,
            String abi
    ) {
        if (renderer == null) {
            return new LoadResult("gl4es_114", Status.MISSING_FILE, "Renderer is null", false);
        }
        String effectiveAbi = (abi != null && !abi.isEmpty()) ? abi : resolveTargetAbi(context);
        String[] candidates = RendererProfileManager.getCandidateLibraryFiles(renderer);
        String primaryName = stripLibPrefixAndSo(candidates[0], renderer.name().toLowerCase());
        boolean optional = renderer != LaunchConfig.Renderer.GL4ES;

        if (context == null) {
            return new LoadResult(primaryName, Status.MISSING_FILE, "No Android context", optional);
        }

        File apkDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File dlDir = EngineRegistry.getDownloadedNativeLibsDir(context, effectiveAbi);

        LoadResult lastError = null;
        for (String fileName : candidates) {
            String libName = stripLibPrefixAndSo(fileName, primaryName);
            File apkSo = new File(apkDir, fileName);
            File dlSo = new File(dlDir, fileName);
            if ((apkSo.exists() && apkSo.length() > 0) || (dlSo.exists() && dlSo.length() > 0)) {
                LoadResult res = loadSingleInternal(context, libName, effectiveAbi, optional);
                if (res.status == Status.LOADED) {
                    return res;
                }
                lastError = res;
            }
        }

        if (lastError != null) {
            return lastError;
        }
        return new LoadResult(
                primaryName,
                Status.MISSING_FILE,
                "Not found " + candidates[0] + " in " + apkDir.getAbsolutePath()
                        + " or " + dlDir.getAbsolutePath(),
                optional
        );
    }

    private static LoadResult loadSingleInternal(Context context, String name, String abi, boolean optional) {
        File nativeDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File downloadedDir = EngineRegistry.getDownloadedNativeLibsDir(context, abi);
        File apkSo = resolveLibraryFile(nativeDir, name);
        File dlSo = resolveLibraryFile(downloadedDir, name);

        if (apkSo != null && apkSo.exists() && apkSo.length() > 0) {
            String cacheKey = abi + "|apk|" + apkSo.getName() + "|" + apkSo.length();
            LoadResult cached = LOAD_CACHE.get(cacheKey);
            if (cached != null && cached.status == Status.LOADED) {
                return new LoadResult(name, cached.status, cached.detail, optional);
            }
            String actualLibName = stripLibPrefixAndSo(apkSo.getName(), name);
            try {
                System.loadLibrary(actualLibName);
                LoadResult ok = new LoadResult(name, Status.LOADED, apkSo.length() + " bytes (APK)", optional);
                LOAD_CACHE.put(cacheKey, ok);
                return ok;
            } catch (UnsatisfiedLinkError | SecurityException err) {
                LoadResult fail = new LoadResult(name, Status.LINK_ERROR, safeMessage(err), optional);
                LOAD_CACHE.put(cacheKey, fail);
                return fail;
            }
        }

        if (dlSo != null && dlSo.exists() && dlSo.length() > 0) {
            String cacheKey = abi + "|dl|" + dlSo.getAbsolutePath() + "|" + dlSo.length() + "|" + dlSo.lastModified();
            LoadResult cached = LOAD_CACHE.get(cacheKey);
            if (cached != null) {
                return new LoadResult(name, cached.status, cached.detail, optional);
            }
            RuntimeArchiveUtils.ElfInfo elf = RuntimeArchiveUtils.inspectElf(dlSo);
            if (!elf.validElf || !abi.equals(elf.androidAbi)) {
                LoadResult mismatch = new LoadResult(
                        name,
                        Status.ABI_MISMATCH,
                        "Expected " + abi + " ELF, found " + elf.displayLabel
                                + " (" + elf.androidAbi + ") at " + dlSo.getName(),
                        optional
                );
                LOAD_CACHE.put(cacheKey, mismatch);
                return mismatch;
            }
            try {
                System.load(dlSo.getAbsolutePath());
                LoadResult ok = new LoadResult(
                        name,
                        Status.LOADED,
                        dlSo.length() + " bytes (" + elf.displayLabel + ", downloaded)",
                        optional
                );
                LOAD_CACHE.put(cacheKey, ok);
                return ok;
            } catch (UnsatisfiedLinkError | SecurityException err) {
                LoadResult fail = new LoadResult(name, Status.LINK_ERROR, safeMessage(err), optional);
                LOAD_CACHE.put(cacheKey, fail);
                return fail;
            }
        }

        return new LoadResult(
                name,
                Status.MISSING_FILE,
                "Not found lib" + name + ".so in " + nativeDir.getAbsolutePath()
                        + " or " + downloadedDir.getAbsolutePath(),
                optional
        );
    }

    private static String resolveTargetAbi(Context context) {
        String flavorAbi = com.nexora.launcher.BuildConfig.TARGET_ABI;
        if (flavorAbi != null && !flavorAbi.isEmpty()) {
            return flavorAbi;
        }
        return AbiDetector.detect(context).primaryAbi;
    }

    private static String safeMessage(Throwable t) {
        if (t == null) return "Unknown link error";
        String msg = t.getMessage();
        return (msg != null && !msg.trim().isEmpty()) ? msg.trim() : t.getClass().getSimpleName();
    }

    private static boolean isDefaultOptional(String libName) {
        if (libName == null) return false;
        return "c++_shared".equals(libName)
                || "EGL_angle".equals(libName)
                || "OSMesa".equals(libName)
                || "OSMesa_8".equals(libName)
                || "unpack200".equals(libName);
    }

    private static File resolveLibraryFile(File dir, String libName) {
        if (dir == null || libName == null) return null;
        File exact = new File(dir, "lib" + libName + ".so");
        if (exact.exists()) return exact;
        if ("OSMesa_8".equals(libName)) {
            File fallback = new File(dir, "libOSMesa.so");
            if (fallback.exists()) return fallback;
        } else if ("OSMesa".equals(libName)) {
            File legacy = new File(dir, "libOSMesa_8.so");
            if (legacy.exists()) return legacy;
        }
        return exact;
    }

    public static String stripLibPrefixAndSo(String fileName, String fallback) {
        if (fileName != null && fileName.startsWith("lib") && fileName.endsWith(".so")) {
            return fileName.substring(3, fileName.length() - 3);
        }
        return fallback;
    }

    public static List<String> defaultLoadOrder(String rendererLibName) {
        List<String> order = new ArrayList<>();
        order.add("c++_shared");
        order.add(OpenAlAudioConfigurator.NATIVE_LIB_NAME);
        if (rendererLibName != null && !rendererLibName.isEmpty()) {
            order.add(rendererLibName);
        }
        order.add("lwjgl");
        order.add("pojavexec");
        return order;
    }

    public static List<LoadSpec> defaultLoadSpecs(String rendererLibName) {
        List<LoadSpec> order = new ArrayList<>();
        order.add(new LoadSpec("c++_shared", true));
        order.add(new LoadSpec(OpenAlAudioConfigurator.NATIVE_LIB_NAME, false));
        if (rendererLibName != null && !rendererLibName.isEmpty()) {
            order.add(new LoadSpec(rendererLibName, false));
        }
        order.add(new LoadSpec("lwjgl", false));
        order.add(new LoadSpec("pojavexec", false));
        return order;
    }
}
