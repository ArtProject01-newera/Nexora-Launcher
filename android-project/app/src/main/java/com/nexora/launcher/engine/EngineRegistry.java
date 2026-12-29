package com.nexora.launcher.engine;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

/**
 * Discovers an installed MinecraftEngineProvider module if bundled with the APK.
 * Never returns a fake or simulated engine; explicitly reports missing native artifacts.
 */
public class EngineRegistry {

    private static final String[] REQUIRED_NATIVE_LIBS = new String[]{
            "libpojavexec.so",
            "libopenal.so",
            "libgl4es_114.so"
    };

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

    public static List<String> inspectNativeLibs(Context context, String abi) {
        List<String> missing = new ArrayList<>();
        File nativeDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File downloadedDir = getDownloadedNativeLibsDir(context, abi);
        for (String lib : REQUIRED_NATIVE_LIBS) {
            File apkLib = new File(nativeDir, lib);
            File dlLib = new File(downloadedDir, lib);
            if (!apkLib.exists() && !(dlLib.exists() && dlLib.length() > 0)) {
                missing.add(abi + "/" + lib);
            }
        }
        return missing;
    }
}
