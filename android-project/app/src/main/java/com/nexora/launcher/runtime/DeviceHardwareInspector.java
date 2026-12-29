package com.nexora.launcher.runtime;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ConfigurationInfo;
import android.os.Build;

import java.util.Locale;

/**
 * Lightweight hardware capability inspector designed for Settings & Diagnostics.
 * Never spawns an offscreen EGL/GL context on the UI thread, keeping 3 GB RAM devices fast.
 */
public class DeviceHardwareInspector {

    public static class HardwareSnapshot {
        public final String primaryAbi;
        public final boolean is64Bit;
        public final String supportedAbisText;
        public final int totalRamMb;
        public final int availableRamMb;
        public final boolean isLowRamDevice;
        public final int glesMajor;
        public final int glesMinor;
        public final boolean supportsVulkan11;
        public final int androidApiLevel;
        public final String androidRelease;
        public final String deviceModel;
        public final int cpuCores;

        public HardwareSnapshot(
                String primaryAbi,
                boolean is64Bit,
                String supportedAbisText,
                int totalRamMb,
                int availableRamMb,
                boolean isLowRamDevice,
                int glesMajor,
                int glesMinor,
                boolean supportsVulkan11,
                int androidApiLevel,
                String androidRelease,
                String deviceModel,
                int cpuCores
        ) {
            this.primaryAbi = primaryAbi;
            this.is64Bit = is64Bit;
            this.supportedAbisText = supportedAbisText;
            this.totalRamMb = totalRamMb;
            this.availableRamMb = availableRamMb;
            this.isLowRamDevice = isLowRamDevice;
            this.glesMajor = glesMajor;
            this.glesMinor = glesMinor;
            this.supportsVulkan11 = supportsVulkan11;
            this.androidApiLevel = androidApiLevel;
            this.androidRelease = androidRelease;
            this.deviceModel = deviceModel;
            this.cpuCores = cpuCores;
        }

        public String getGlesLabel() {
            return glesMajor > 0 ? ("OpenGL ES " + glesMajor + "." + glesMinor) : "Tidak terdeteksi";
        }
    }

    private DeviceHardwareInspector() {}

    public static HardwareSnapshot inspect(Context context) {
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(context);

        int totalRamMb = 0;
        int availRamMb = 0;
        boolean osLowRam = false;
        int glesMajor = 0;
        int glesMinor = 0;

        if (context != null) {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                totalRamMb = (int) (mi.totalMem / (1024L * 1024L));
                availRamMb = (int) (mi.availMem / (1024L * 1024L));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                    osLowRam = am.isLowRamDevice();
                }

                ConfigurationInfo ci = am.getDeviceConfigurationInfo();
                if (ci != null && ci.reqGlEsVersion != ConfigurationInfo.GL_ES_VERSION_UNDEFINED) {
                    glesMajor = (ci.reqGlEsVersion & 0xffff0000) >> 16;
                    glesMinor = ci.reqGlEsVersion & 0x0000ffff;
                }
            }
        }

        boolean lowRam = osLowRam || (totalRamMb > 0 && totalRamMb <= 3584);
        String model = (Build.MANUFACTURER != null ? Build.MANUFACTURER : "Android")
                + " " + (Build.MODEL != null ? Build.MODEL : "Device");
        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());

        return new HardwareSnapshot(
                caps.primaryAbi,
                caps.is64Bit,
                caps.supportedAbis.toString(),
                totalRamMb,
                availRamMb,
                lowRam,
                glesMajor,
                glesMinor,
                caps.supportsVulkan11,
                caps.androidApiLevel,
                Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "?",
                model.trim(),
                cores
        );
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }
}
