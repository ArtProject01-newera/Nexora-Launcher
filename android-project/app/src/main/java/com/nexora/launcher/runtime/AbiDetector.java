package com.nexora.launcher.runtime;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Automatic ABI, OpenJDK arch, OpenGL ES, and Vulkan hardware detector.
 * Distinguishes ARM64 devices that also support 32-bit ABIs by inspecting
 * Build.SUPPORTED_64_BIT_ABIS before 32-bit fallback lists.
 */
public class AbiDetector {

    public enum Architecture {
        ARM64("ARM64", "arm64-v8a"),
        ARMV7("ARMv7", "armeabi-v7a"),
        UNSUPPORTED("Unsupported Architecture", "");

        public final String displayLabel;
        public final String androidAbi;

        Architecture(String displayLabel, String androidAbi) {
            this.displayLabel = displayLabel;
            this.androidAbi = androidAbi;
        }
    }

    public static class DeviceCapabilities {
        public final String primaryAbi;
        public final List<String> supportedAbis;
        public final boolean is64Bit;
        public final String openJdkArch;
        public final String lwjglArch;
        public final boolean supportsVulkan11;
        public final int androidApiLevel;
        public final Architecture architecture;
        public final boolean supportsArm64;
        public final boolean supportsArmv7;

        public DeviceCapabilities(
                String primaryAbi,
                List<String> supportedAbis,
                boolean is64Bit,
                String openJdkArch,
                String lwjglArch,
                boolean supportsVulkan11,
                int androidApiLevel
        ) {
            this(
                    primaryAbi,
                    supportedAbis,
                    is64Bit,
                    openJdkArch,
                    lwjglArch,
                    supportsVulkan11,
                    androidApiLevel,
                    classifyFromAbiList(supportedAbis, primaryAbi),
                    containsAbi(supportedAbis, "arm64-v8a") || "arm64-v8a".equals(primaryAbi),
                    containsAbi(supportedAbis, "armeabi-v7a") || "armeabi-v7a".equals(primaryAbi)
            );
        }

        public DeviceCapabilities(
                String primaryAbi,
                List<String> supportedAbis,
                boolean is64Bit,
                String openJdkArch,
                String lwjglArch,
                boolean supportsVulkan11,
                int androidApiLevel,
                Architecture architecture,
                boolean supportsArm64,
                boolean supportsArmv7
        ) {
            this.primaryAbi = primaryAbi;
            this.supportedAbis = supportedAbis;
            this.is64Bit = is64Bit;
            this.openJdkArch = openJdkArch;
            this.lwjglArch = lwjglArch;
            this.supportsVulkan11 = supportsVulkan11;
            this.androidApiLevel = androidApiLevel;
            this.architecture = architecture != null ? architecture : Architecture.UNSUPPORTED;
            this.supportsArm64 = supportsArm64;
            this.supportsArmv7 = supportsArmv7;
        }

        public String getArchitectureLabel() {
            return architecture.displayLabel;
        }

        public boolean isSupportedArchitecture() {
            return architecture == Architecture.ARM64 || architecture == Architecture.ARMV7;
        }
    }

    private AbiDetector() {}

    public static DeviceCapabilities detect(Context context) {
        String[] abis = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
                ? Build.SUPPORTED_ABIS
                : new String[]{Build.CPU_ABI};
        String[] abis64 = Build.SUPPORTED_64_BIT_ABIS != null ? Build.SUPPORTED_64_BIT_ABIS : new String[0];
        String[] abis32 = Build.SUPPORTED_32_BIT_ABIS != null ? Build.SUPPORTED_32_BIT_ABIS : new String[0];

        Architecture arch = classifyArchitecture(abis, abis64, abis32);
        String primary = resolvePrimaryAndroidAbi(abis, abis64, abis32);
        boolean hasArm64 = arch == Architecture.ARM64
                || containsAbi(abis64, "arm64-v8a")
                || containsAbi(abis, "arm64-v8a");
        boolean hasArmv7 = containsAbi(abis32, "armeabi-v7a")
                || containsAbi(abis, "armeabi-v7a");
        boolean is64 = arch == Architecture.ARM64
                || "arm64-v8a".equals(primary)
                || "x86_64".equals(primary);

        boolean vulkan11 = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && context != null) {
            vulkan11 = context.getPackageManager().hasSystemFeature(
                    PackageManager.FEATURE_VULKAN_HARDWARE_VERSION,
                    0x401000 // Vulkan 1.1
            );
        }
        return new DeviceCapabilities(
                primary,
                Collections.unmodifiableList(Arrays.asList(abis)),
                is64,
                mapAbiToOpenJdkArch(primary),
                mapAbiToLwjglArch(primary),
                vulkan11,
                Build.VERSION.SDK_INT,
                arch,
                hasArm64,
                hasArmv7
        );
    }

    /**
     * Pure Java ABI classifier (unit-testable without Android runtime).
     * Never misidentifies an ARM64 device that also exposes 32-bit armeabi-v7a compatibility.
     */
    public static Architecture classifyArchitecture(
            String[] supportedAbis,
            String[] supported64BitAbis,
            String[] supported32BitAbis
    ) {
        if (containsAbi(supported64BitAbis, "arm64-v8a") || containsAbi(supportedAbis, "arm64-v8a")) {
            return Architecture.ARM64;
        }
        if (containsAbi(supported32BitAbis, "armeabi-v7a") || containsAbi(supportedAbis, "armeabi-v7a")) {
            return Architecture.ARMV7;
        }
        return Architecture.UNSUPPORTED;
    }

    public static String resolvePrimaryAndroidAbi(
            String[] supportedAbis,
            String[] supported64BitAbis,
            String[] supported32BitAbis
    ) {
        Architecture arch = classifyArchitecture(supportedAbis, supported64BitAbis, supported32BitAbis);
        if (arch == Architecture.ARM64) return "arm64-v8a";
        if (arch == Architecture.ARMV7) return "armeabi-v7a";
        if (supportedAbis != null) {
            for (String abi : supportedAbis) {
                if (abi != null && !abi.trim().isEmpty()) {
                    return abi.trim();
                }
            }
        }
        return "unknown";
    }

    private static Architecture classifyFromAbiList(List<String> abis, String primaryAbi) {
        if ("arm64-v8a".equals(primaryAbi) || containsAbi(abis, "arm64-v8a")) {
            return Architecture.ARM64;
        }
        if ("armeabi-v7a".equals(primaryAbi) || containsAbi(abis, "armeabi-v7a")) {
            return Architecture.ARMV7;
        }
        return Architecture.UNSUPPORTED;
    }

    private static boolean containsAbi(String[] abis, String target) {
        if (abis == null || target == null) return false;
        for (String abi : abis) {
            if (target.equals(abi)) return true;
        }
        return false;
    }

    private static boolean containsAbi(List<String> abis, String target) {
        if (abis == null || target == null) return false;
        for (String abi : abis) {
            if (target.equals(abi)) return true;
        }
        return false;
    }

    public static String mapAbiToOpenJdkArch(String abi) {
        if ("arm64-v8a".equals(abi)) return "aarch64";
        if ("armeabi-v7a".equals(abi)) return "arm";
        if ("x86_64".equals(abi)) return "x86_64";
        if ("x86".equals(abi)) return "i386";
        return "unknown";
    }

    public static String mapAbiToLwjglArch(String abi) {
        if ("arm64-v8a".equals(abi)) return "arm64";
        if ("armeabi-v7a".equals(abi)) return "arm32";
        if ("x86_64".equals(abi)) return "x64";
        if ("x86".equals(abi)) return "x86";
        return "unknown";
    }

    public static boolean isSupportedAndroidAbi(String abi) {
        return "arm64-v8a".equals(abi) || "armeabi-v7a".equals(abi);
    }

    public static String getJvmLibSubpath(String abi) {
        // ARM64 uses server VM; 32-bit ARMv7 OpenJDK builds may provide client or server VM.
        return "arm64-v8a".equals(abi) ? "lib/server/libjvm.so" : "lib/client/libjvm.so";
    }
}
