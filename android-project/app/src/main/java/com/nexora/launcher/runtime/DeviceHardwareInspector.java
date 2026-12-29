package com.nexora.launcher.runtime;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ConfigurationInfo;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageManager;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;

import java.io.File;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Lightweight hardware capability inspector designed for Settings & Diagnostics.
 * Never spawns an offscreen EGL/GL context on the UI thread, keeping 3 GB RAM devices fast.
 * Use probeGpuDriverViaEgl() on a background thread for exact GL_VENDOR / GL_RENDERER / GL_VERSION.
 */
public class DeviceHardwareInspector {

    public static class GpuDriverProbe {
        public final boolean ok;
        public final String vendor;
        public final String renderer;
        public final String glVersion;
        public final String error;

        public GpuDriverProbe(boolean ok, String vendor, String renderer, String glVersion, String error) {
            this.ok = ok;
            this.vendor = vendor != null ? vendor : "";
            this.renderer = renderer != null ? renderer : "";
            this.glVersion = glVersion != null ? glVersion : "";
            this.error = error != null ? error : "";
        }

        public String getSummaryLabel() {
            if (!ok) return "Probe unavailable";
            StringBuilder sb = new StringBuilder();
            if (!vendor.isEmpty()) sb.append(vendor);
            if (!renderer.isEmpty()) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(renderer);
            }
            return sb.length() > 0 ? sb.toString() : glVersion;
        }
    }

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
        public final boolean supportsVulkan;
        public final int vulkanVersionRaw;
        public final int vulkanHardwareLevel;
        public final String gpuDriverHint;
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
            this(
                    primaryAbi,
                    is64Bit,
                    supportedAbisText,
                    totalRamMb,
                    availableRamMb,
                    isLowRamDevice,
                    glesMajor,
                    glesMinor,
                    supportsVulkan11,
                    supportsVulkan11,
                    supportsVulkan11 ? 0x401000 : 0,
                    -1,
                    "",
                    androidApiLevel,
                    androidRelease,
                    deviceModel,
                    cpuCores
            );
        }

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
                boolean supportsVulkan,
                int vulkanVersionRaw,
                int vulkanHardwareLevel,
                String gpuDriverHint,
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
            this.supportsVulkan = supportsVulkan;
            this.vulkanVersionRaw = vulkanVersionRaw;
            this.vulkanHardwareLevel = vulkanHardwareLevel;
            this.gpuDriverHint = gpuDriverHint != null ? gpuDriverHint : "";
            this.androidApiLevel = androidApiLevel;
            this.androidRelease = androidRelease;
            this.deviceModel = deviceModel;
            this.cpuCores = cpuCores;
        }

        public String getGlesLabel() {
            return glesMajor > 0 ? ("OpenGL ES " + glesMajor + "." + glesMinor) : "Tidak terdeteksi";
        }

        public String getVulkanLabel() {
            if (!supportsVulkan) {
                return "Unavailable";
            }
            if (vulkanVersionRaw > 0) {
                int major = (vulkanVersionRaw >> 22) & 0x3ff;
                int minor = (vulkanVersionRaw >> 12) & 0x3ff;
                return "Vulkan " + major + "." + minor
                        + (vulkanHardwareLevel >= 0 ? (" (L" + vulkanHardwareLevel + ")") : "");
            }
            return supportsVulkan11 ? "Vulkan 1.1+" : "Vulkan 1.0";
        }

        public String getGpuDriverLabel() {
            return !gpuDriverHint.isEmpty() ? gpuDriverHint : "Default Android EGL";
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
        boolean supportsVulkan = caps.supportsVulkan11;
        int vulkanVersionRaw = caps.supportsVulkan11 ? 0x401000 : 0;
        int vulkanLevel = -1;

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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                PackageManager pm = context.getPackageManager();
                if (pm != null) {
                    int detectedVer = readSystemFeatureVersion(pm, PackageManager.FEATURE_VULKAN_HARDWARE_VERSION);
                    if (detectedVer > 0) {
                        vulkanVersionRaw = detectedVer;
                        supportsVulkan = true;
                    } else if (pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x403000)) {
                        vulkanVersionRaw = 0x403000;
                        supportsVulkan = true;
                    } else if (pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x402000)) {
                        vulkanVersionRaw = 0x402000;
                        supportsVulkan = true;
                    } else if (pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x401000)) {
                        vulkanVersionRaw = 0x401000;
                        supportsVulkan = true;
                    } else if (pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x400000)) {
                        vulkanVersionRaw = 0x400000;
                        supportsVulkan = true;
                    }
                    int detectedLevel = readSystemFeatureVersion(pm, PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL);
                    if (detectedLevel >= 0) {
                        vulkanLevel = detectedLevel;
                    }
                }
            }
        }

        boolean lowRam = osLowRam || (totalRamMb > 0 && totalRamMb <= 3584);
        String model = (Build.MANUFACTURER != null ? Build.MANUFACTURER : "Android")
                + " " + (Build.MODEL != null ? Build.MODEL : "Device");
        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        String driverHint = detectGpuDriverHint(caps.is64Bit);

        return new HardwareSnapshot(
                caps.primaryAbi,
                caps.is64Bit,
                caps.supportedAbis.toString(),
                totalRamMb,
                availRamMb,
                lowRam,
                glesMajor,
                glesMinor,
                caps.supportsVulkan11 || vulkanVersionRaw >= 0x401000,
                supportsVulkan,
                vulkanVersionRaw,
                vulkanLevel,
                driverHint,
                caps.androidApiLevel,
                Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "?",
                model.trim(),
                cores
        );
    }

    private static int readSystemFeatureVersion(PackageManager pm, String featureName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || pm == null || featureName == null) {
            return -1;
        }
        try {
            FeatureInfo[] features = pm.getSystemAvailableFeatures();
            if (features == null) return -1;
            for (FeatureInfo fi : features) {
                if (fi != null && featureName.equals(fi.name)) {
                    return fi.version;
                }
            }
        } catch (Throwable ignored) {
            // Non-fatal fallback to hasSystemFeature probes
        }
        return -1;
    }

    /**
     * Fast, non-blocking GPU driver hint using Android build metadata, system properties,
     * and vendor driver filenames. Safe to call on UI thread on Android 5.0+.
     */
    public static String detectGpuDriverHint(boolean is64Bit) {
        String eglProp = readSystemProperty("ro.hardware.egl");
        String vkProp = readSystemProperty("ro.hardware.vulkan");
        String vendorHint = "";
        if (!eglProp.isEmpty()) {
            vendorHint = eglProp;
        } else if (!vkProp.isEmpty()) {
            vendorHint = vkProp;
        }

        if (vendorHint.isEmpty()) {
            String libPrefix = is64Bit ? "lib64" : "lib";
            vendorHint = scanDriverDir("/vendor/" + libPrefix + "/egl");
            if (vendorHint.isEmpty()) {
                vendorHint = scanDriverDir("/system/" + libPrefix + "/egl");
            }
            if (vendorHint.isEmpty()) {
                vendorHint = scanDriverDir("/vendor/" + libPrefix + "/hw");
            }
        }

        String soc = "";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                if (Build.SOC_MODEL != null && !Build.SOC_MODEL.isEmpty()
                        && !"unknown".equalsIgnoreCase(Build.SOC_MODEL)) {
                    soc = Build.SOC_MODEL;
                }
            } catch (Throwable ignored) {}
        }
        String hwName = Build.HARDWARE != null ? Build.HARDWARE : "";
        if (vendorHint.isEmpty()) {
            if (!soc.isEmpty()) return soc;
            return hwName;
        }
        if (!soc.isEmpty() && !vendorHint.toLowerCase(Locale.US).contains(soc.toLowerCase(Locale.US))) {
            return vendorHint + " (" + soc + ")";
        }
        if (!hwName.isEmpty() && !vendorHint.toLowerCase(Locale.US).contains(hwName.toLowerCase(Locale.US))) {
            return vendorHint + " (" + hwName + ")";
        }
        return vendorHint;
    }

    private static String scanDriverDir(String path) {
        try {
            File dir = new File(path);
            if (!dir.exists() || !dir.isDirectory()) return "";
            String[] files = dir.list();
            if (files == null) return "";
            for (String f : files) {
                String low = f.toLowerCase(Locale.US);
                if (low.contains("adreno")) return "Adreno";
                if (low.contains("mali")) return "ARM Mali";
                if (low.contains("powervr") || low.contains("img")) return "PowerVR";
                if (low.contains("xclipse")) return "Samsung Xclipse";
                if (low.contains("tegra")) return "NVIDIA Tegra";
                if (low.contains("angle")) return "ANGLE";
                if (low.contains("swiftshader")) return "SwiftShader";
            }
        } catch (Throwable ignored) {
            // SELinux may restrict listing vendor dirs on some OEM Android builds
        }
        return "";
    }

    private static String readSystemProperty(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            Object val = get.invoke(null, key, "");
            return val != null ? String.valueOf(val).trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    /**
     * Background-thread-only EGL14 1x1 Pbuffer probe to read real GL_VENDOR, GL_RENDERER,
     * and GL_VERSION from the device GPU driver. Always releases EGL resources cleanly.
     */
    public static GpuDriverProbe probeGpuDriverViaEgl() {
        EGLDisplay display = EGL14.EGL_NO_DISPLAY;
        EGLContext context = EGL14.EGL_NO_CONTEXT;
        EGLSurface surface = EGL14.EGL_NO_SURFACE;
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (display == EGL14.EGL_NO_DISPLAY) {
                return new GpuDriverProbe(false, "", "", "", "EGL_NO_DISPLAY");
            }
            int[] version = new int[2];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return new GpuDriverProbe(false, "", "", "", "eglInitialize failed");
            }

            int[] configAttribs = new int[]{
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] numConfigs = new int[1];
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0)
                    || numConfigs[0] <= 0 || configs[0] == null) {
                return new GpuDriverProbe(false, "", "", "", "No EGLConfig");
            }

            int[] pbufferAttribs = new int[]{
                    EGL14.EGL_WIDTH, 1,
                    EGL14.EGL_HEIGHT, 1,
                    EGL14.EGL_NONE
            };
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufferAttribs, 0);
            if (surface == null || surface == EGL14.EGL_NO_SURFACE) {
                return new GpuDriverProbe(false, "", "", "", "eglCreatePbufferSurface failed");
            }

            int[] ctxAttribs = new int[]{
                    EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                    EGL14.EGL_NONE
            };
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0);
            if (context == null || context == EGL14.EGL_NO_CONTEXT) {
                return new GpuDriverProbe(false, "", "", "", "eglCreateContext failed");
            }

            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                return new GpuDriverProbe(false, "", "", "", "eglMakeCurrent failed");
            }

            String vendor = GLES20.glGetString(GLES20.GL_VENDOR);
            String renderer = GLES20.glGetString(GLES20.GL_RENDERER);
            String glVersion = GLES20.glGetString(GLES20.GL_VERSION);
            return new GpuDriverProbe(true, vendor, renderer, glVersion, "");
        } catch (Throwable t) {
            return new GpuDriverProbe(false, "", "", "", t.getMessage());
        } finally {
            try {
                if (display != null && display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                    if (surface != null && surface != EGL14.EGL_NO_SURFACE) {
                        EGL14.eglDestroySurface(display, surface);
                    }
                    if (context != null && context != EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglDestroyContext(display, context);
                    }
                    EGL14.eglTerminate(display);
                }
            } catch (Throwable ignored) {}
        }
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
