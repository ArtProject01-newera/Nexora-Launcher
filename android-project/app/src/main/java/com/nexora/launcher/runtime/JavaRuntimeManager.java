package com.nexora.launcher.runtime;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Manages Java 8, Java 17, and Java 21 OpenJDK Mobile Runtimes aligned with official
 * Minecraft version manifest javaVersion.majorVersion and device ABI capabilities.
 */
public class JavaRuntimeManager {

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
     * Honest ABI guard: never claim ARMv7 supports Java 21/25 when no verified 32-bit build exists.
     */
    public static boolean isJavaSupportedOnAbi(int javaMajor, String abi) {
        if ("arm64-v8a".equals(abi)) {
            return javaMajor == 8 || javaMajor == 17 || javaMajor == 21 || javaMajor == 25;
        }
        if ("armeabi-v7a".equals(abi)) {
            return javaMajor == 8 || javaMajor == 17;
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
}
