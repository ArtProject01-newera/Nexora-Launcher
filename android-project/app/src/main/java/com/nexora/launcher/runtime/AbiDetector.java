package com.nexora.launcher.runtime;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Automatic ABI, OpenJDK arch, OpenGL ES, and Vulkan hardware detector.
 */
public class AbiDetector {

    public static class DeviceCapabilities {
        public final String primaryAbi;
        public final List<String> supportedAbis;
        public final boolean is64Bit;
        public final String openJdkArch;
        public final String lwjglArch;
        public final boolean supportsVulkan11;
        public final int androidApiLevel;

        public DeviceCapabilities(
                String primaryAbi,
                List<String> supportedAbis,
                boolean is64Bit,
                String openJdkArch,
                String lwjglArch,
                boolean supportsVulkan11,
                int androidApiLevel
        ) {
            this.primaryAbi = primaryAbi;
            this.supportedAbis = supportedAbis;
            this.is64Bit = is64Bit;
            this.openJdkArch = openJdkArch;
            this.lwjglArch = lwjglArch;
            this.supportsVulkan11 = supportsVulkan11;
            this.androidApiLevel = androidApiLevel;
        }
    }

    private AbiDetector() {}

    public static DeviceCapabilities detect(Context context) {
        String[] abis = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
                ? Build.SUPPORTED_ABIS
                : new String[]{Build.CPU_ABI};
        String primary = abis[0];
        boolean is64 = "arm64-v8a".equals(primary) || "x86_64".equals(primary);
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
                Build.VERSION.SDK_INT
        );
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
