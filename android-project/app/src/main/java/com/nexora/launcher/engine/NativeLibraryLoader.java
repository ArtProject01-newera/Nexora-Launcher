package com.nexora.launcher.engine;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads native runtime libraries in deterministic dependency order and records
 * real per-library diagnostics without swallowing failures or faking success.
 */
public class NativeLibraryLoader {

    public enum Status {
        LOADED,
        MISSING_FILE,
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
        for (String name : libraryNames) {
            String soFileName = "lib" + name + ".so";
            File soFile = new File(nativeDir, soFileName);
            if (!soFile.exists()) {
                results.add(new LoadResult(
                        name,
                        Status.MISSING_FILE,
                        "Not found at " + soFile.getAbsolutePath()
                ));
                continue;
            }
            try {
                System.loadLibrary(name);
                results.add(new LoadResult(name, Status.LOADED, soFile.length() + " bytes"));
            } catch (UnsatisfiedLinkError | SecurityException err) {
                results.add(new LoadResult(name, Status.LINK_ERROR, err.getMessage()));
            }
        }
        return results;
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
