package com.nexora.launcher.engine;

import android.content.Context;

import com.nexora.launcher.runtime.AbiDetector;
import com.nexora.launcher.runtime.RuntimeArchiveUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads native runtime libraries in deterministic dependency order and records
 * real per-library diagnostics without swallowing failures or faking success.
 * Verifies ELF architecture before calling System.load() on downloaded libraries.
 */
public class NativeLibraryLoader {

    public enum Status {
        LOADED,
        MISSING_FILE,
        ABI_MISMATCH,
        LINK_ERROR
    }

    public static class LoadResult {
        public final String libraryName;
        public final Status status;
        public final String detail;

        public LoadResult(String libraryName, Status status, String detail) {
            this.libraryName = libraryName;
            this.status = status;
            this.detail = detail;
        }
    }

    private NativeLibraryLoader() {}

    public static List<LoadResult> loadOrdered(Context context, List<String> libraryNames) {
        List<LoadResult> results = new ArrayList<>();
        String nativeDir = context.getApplicationInfo().nativeLibraryDir;
        String flavorAbi = com.nexora.launcher.BuildConfig.TARGET_ABI;
        String abi = (flavorAbi != null && !flavorAbi.isEmpty())
                ? flavorAbi
                : AbiDetector.detect(context).primaryAbi;
        File downloadedDir = EngineRegistry.getDownloadedNativeLibsDir(context, abi);
        for (String name : libraryNames) {
            File apkSo = resolveLibraryFile(new File(nativeDir), name);
            File dlSo = resolveLibraryFile(downloadedDir, name);
            if (apkSo != null && apkSo.exists()) {
                String actualLibName = stripLibPrefixAndSo(apkSo.getName(), name);
                try {
                    System.loadLibrary(actualLibName);
                    results.add(new LoadResult(name, Status.LOADED, apkSo.length() + " bytes (APK)"));
                } catch (UnsatisfiedLinkError | SecurityException err) {
                    results.add(new LoadResult(name, Status.LINK_ERROR, err.getMessage()));
                }
                continue;
            }
            if (dlSo != null && dlSo.exists() && dlSo.length() > 0) {
                RuntimeArchiveUtils.ElfInfo elf = RuntimeArchiveUtils.inspectElf(dlSo);
                if (!elf.validElf || !abi.equals(elf.androidAbi)) {
                    results.add(new LoadResult(
                            name,
                            Status.ABI_MISMATCH,
                            "Expected " + abi + " ELF, found " + elf.displayLabel
                                    + " (" + elf.androidAbi + ") at " + dlSo.getName()
                    ));
                    continue;
                }
                try {
                    System.load(dlSo.getAbsolutePath());
                    results.add(new LoadResult(name, Status.LOADED,
                            dlSo.length() + " bytes (" + elf.displayLabel + ", downloaded)"));
                } catch (UnsatisfiedLinkError | SecurityException err) {
                    results.add(new LoadResult(name, Status.LINK_ERROR, err.getMessage()));
                }
                continue;
            }
            results.add(new LoadResult(
                    name,
                    Status.MISSING_FILE,
                    "Not found lib" + name + ".so in " + nativeDir + " or " + downloadedDir.getAbsolutePath()
            ));
        }
        return results;
    }

    private static File resolveLibraryFile(File dir, String libName) {
        if (dir == null || libName == null) return null;
        File exact = new File(dir, "lib" + libName + ".so");
        if (exact.exists()) return exact;
        if ("OSMesa_8".equals(libName)) {
            File fallback = new File(dir, "libOSMesa.so");
            if (fallback.exists()) return fallback;
        }
        return exact;
    }

    private static String stripLibPrefixAndSo(String fileName, String fallback) {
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
}
