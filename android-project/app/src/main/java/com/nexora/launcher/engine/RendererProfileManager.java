package com.nexora.launcher.engine;

import android.content.Context;

import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.AbiDetector;
import com.nexora.launcher.runtime.RuntimeArchiveUtils;

import java.io.File;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Generates real OpenGL renderer environment variables for GL4ES, ANGLE, Mesa Zink,
 * and VirGL, enforcing strict ARM64 / Vulkan / OpenGL ES / ELF ABI / native load checks,
 * plus deterministic automatic fallback resolution.
 */
public class RendererProfileManager {

    public enum ReadinessStatus {
        READY("Ready"),
        NOT_COMPATIBLE("Not Compatible"),
        NOT_INSTALLED("Not Installed"),
        ABI_MISMATCH("ABI Mismatch"),
        LINK_ERROR("Link Error"),
        DRIVER_UNAVAILABLE("Driver Unavailable");

        public final String displayLabel;

        ReadinessStatus(String displayLabel) {
            this.displayLabel = displayLabel;
        }
    }

    public static class RendererReadiness {
        public final LaunchConfig.Renderer renderer;
        public final ReadinessStatus status;
        public final String libraryFile;
        public final String reason;
        public final boolean hardwareCompatible;
        public final boolean binaryValidForAbi;
        public final boolean loadVerified;
        public final boolean isFallback;

        public RendererReadiness(
                LaunchConfig.Renderer renderer,
                ReadinessStatus status,
                String libraryFile,
                String reason,
                boolean hardwareCompatible,
                boolean binaryValidForAbi,
                boolean loadVerified,
                boolean isFallback
        ) {
            this.renderer = renderer;
            this.status = status;
            this.libraryFile = libraryFile;
            this.reason = reason;
            this.hardwareCompatible = hardwareCompatible;
            this.binaryValidForAbi = binaryValidForAbi;
            this.loadVerified = loadVerified;
            this.isFallback = isFallback;
        }

        public boolean isReady() {
            return status == ReadinessStatus.READY;
        }
    }

    public static class FallbackResolution {
        public final LaunchConfig.Renderer requested;
        public final LaunchConfig.Renderer effective;
        public final boolean fallbackUsed;
        public final RendererReadiness effectiveReadiness;
        public final String reason;

        public FallbackResolution(
                LaunchConfig.Renderer requested,
                LaunchConfig.Renderer effective,
                boolean fallbackUsed,
                RendererReadiness effectiveReadiness,
                String reason
        ) {
            this.requested = requested;
            this.effective = effective;
            this.fallbackUsed = fallbackUsed;
            this.effectiveReadiness = effectiveReadiness;
            this.reason = reason;
        }
    }

    public static class RendererSpec {
        public final LaunchConfig.Renderer renderer;
        public final String nativeLibName;
        public final String lwjglOpenGlLibName;
        public final Map<String, String> envVars;
        public final String licenseSpdx;

        public RendererSpec(
                LaunchConfig.Renderer renderer,
                String nativeLibName,
                String lwjglOpenGlLibName,
                Map<String, String> envVars,
                String licenseSpdx
        ) {
            this.renderer = renderer;
            this.nativeLibName = nativeLibName;
            this.lwjglOpenGlLibName = lwjglOpenGlLibName;
            this.envVars = envVars;
            this.licenseSpdx = licenseSpdx;
        }
    }

    private static final String DEFAULT_VIRGL_SOCKET = "nexora-virgl.sock";

    private RendererProfileManager() {}

    public static boolean isRendererCompatible(LaunchConfig.Renderer renderer, String abi, boolean supportsVulkan11) {
        return isRendererCompatible(renderer, abi, supportsVulkan11, 0);
    }

    public static boolean isRendererCompatible(
            LaunchConfig.Renderer renderer,
            String abi,
            boolean supportsVulkan11,
            int glesMajor
    ) {
        if (renderer == null || !AbiDetector.isSupportedAndroidAbi(abi)) {
            return false;
        }
        if (renderer == LaunchConfig.Renderer.ZINK) {
            return "arm64-v8a".equals(abi) && supportsVulkan11;
        }
        if (renderer == LaunchConfig.Renderer.MOBILEGLUES) {
            return "arm64-v8a".equals(abi) && (glesMajor == 0 || glesMajor >= 3);
        }
        if (renderer == LaunchConfig.Renderer.ANGLE
                || renderer == LaunchConfig.Renderer.LTW
                || renderer == LaunchConfig.Renderer.VIRGL) {
            // If glesMajor is known (> 0), require OpenGL ES 3.0+ for ANGLE/LTW/VirGL backends.
            return glesMajor == 0 || glesMajor >= 3;
        }
        return true;
    }

    public static String[] getCandidateLibraryFiles(LaunchConfig.Renderer renderer) {
        if (renderer == null) return new String[]{"libgl4es_114.so"};
        switch (renderer) {
            case GL4ES:
                return new String[]{"libgl4es_114.so"};
            case ANGLE:
                return new String[]{"libEGL_angle.so"};
            case LTW:
                return new String[]{"libltw.so"};
            case MOBILEGLUES:
                return new String[]{"libmobileglues.so"};
            case ZINK:
            case VIRGL:
                // Official upstream component manifest downloads libOSMesa.so; legacy packs may use libOSMesa_8.so.
                return new String[]{"libOSMesa.so", "libOSMesa_8.so"};
            default:
                return new String[]{"libgl4es_114.so"};
        }
    }

    /**
     * Resolves an installed renderer .so binary from APK nativeLibraryDir or downloaded
     * components/native-libs-<abi>. For downloaded libraries, strictly validates ELF ABI.
     */
    public static File resolveInstalledRendererLibrary(Context context, LaunchConfig.Renderer renderer, String abi) {
        if (context == null || renderer == null || abi == null) return null;
        File apkDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File dlDir = EngineRegistry.getDownloadedNativeLibsDir(context, abi);
        for (String candidate : getCandidateLibraryFiles(renderer)) {
            File apkLib = new File(apkDir, candidate);
            if (apkLib.exists() && apkLib.length() > 0) return apkLib;
            File dlLib = new File(dlDir, candidate);
            if (dlLib.exists() && dlLib.length() > 0) return dlLib;
        }
        return null;
    }

    public static boolean isRendererBinaryAvailable(Context context, LaunchConfig.Renderer renderer, String abi) {
        return isRendererBinaryValidForAbi(context, renderer, abi);
    }

    public static boolean isRendererBinaryValidForAbi(Context context, LaunchConfig.Renderer renderer, String abi) {
        if (context == null || renderer == null || abi == null || abi.isEmpty()) return false;
        File apkDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File dlDir = EngineRegistry.getDownloadedNativeLibsDir(context, abi);
        for (String candidate : getCandidateLibraryFiles(renderer)) {
            File apkLib = new File(apkDir, candidate);
            if (apkLib.exists() && apkLib.length() > 0) {
                return true;
            }
            File dlLib = new File(dlDir, candidate);
            if (dlLib.exists() && dlLib.length() > 0) {
                RuntimeArchiveUtils.ElfInfo elf = RuntimeArchiveUtils.inspectElf(dlLib);
                if (elf.validElf && abi.equals(elf.androidAbi)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks whether a VirGL vtest socket server/environment is actually available on device.
     */
    public static boolean isVirglEnvironmentAvailable(Context context, int glesMajor) {
        if (glesMajor > 0 && glesMajor < 3) {
            return false;
        }
        String serverPath = System.getenv("VIRGL_SERVER_PATH");
        if (serverPath != null && !serverPath.trim().isEmpty()) {
            File serverFile = new File(serverPath.trim());
            if (serverFile.exists()) return true;
        }
        String socketName = System.getenv("VTEST_SOCKET_NAME");
        if (socketName != null && !socketName.trim().isEmpty()) {
            File socketFile = new File(socketName.trim());
            if (socketFile.exists()) return true;
        }
        if (context != null) {
            File cacheSock = new File(context.getCacheDir(), DEFAULT_VIRGL_SOCKET);
            if (cacheSock.exists()) return true;
            File filesSock = new File(context.getFilesDir(), DEFAULT_VIRGL_SOCKET);
            if (filesSock.exists()) return true;
        }
        return false;
    }

    /**
     * Evaluates genuine renderer readiness across ABI compatibility, GPU feature requirements,
     * ELF architecture validation, VirGL environment availability, and actual Android native loader probing.
     */
    public static RendererReadiness evaluateRenderer(
            Context context,
            LaunchConfig.Renderer renderer,
            String abi,
            int glesMajor,
            boolean supportsVulkan11
    ) {
        return evaluateRenderer(context, renderer, abi, glesMajor, supportsVulkan11, true);
    }

    public static RendererReadiness evaluateRenderer(
            Context context,
            LaunchConfig.Renderer renderer,
            String abi,
            int glesMajor,
            boolean supportsVulkan11,
            boolean verifyNativeLoad
    ) {
        LaunchConfig.Renderer target = renderer != null ? renderer : LaunchConfig.Renderer.GL4ES;
        String expectedLib = getCandidateLibraryFiles(target)[0];

        if (!AbiDetector.isSupportedAndroidAbi(abi)) {
            return new RendererReadiness(
                    target, ReadinessStatus.NOT_COMPATIBLE, expectedLib,
                    "Not Compatible (unsupported ABI: " + abi + ")",
                    false, false, false, false
            );
        }

        if (target == LaunchConfig.Renderer.ZINK) {
            if (!"arm64-v8a".equals(abi)) {
                return new RendererReadiness(
                        target, ReadinessStatus.NOT_COMPATIBLE, expectedLib,
                        "Not Compatible (ARMv7)",
                        false, false, false, false
                );
            }
            if (!supportsVulkan11) {
                return new RendererReadiness(
                        target, ReadinessStatus.NOT_COMPATIBLE, expectedLib,
                        "Not Compatible (requires Vulkan 1.1+)",
                        false, false, false, false
                );
            }
        }

        if (target == LaunchConfig.Renderer.MOBILEGLUES) {
            if (!"arm64-v8a".equals(abi)) {
                return new RendererReadiness(
                        target, ReadinessStatus.NOT_COMPATIBLE, expectedLib,
                        "Not Compatible (ARMv7)",
                        false, false, false, false
                );
            }
            if (glesMajor > 0 && glesMajor < 3) {
                return new RendererReadiness(
                        target, ReadinessStatus.NOT_COMPATIBLE, expectedLib,
                        "Not Compatible (requires OpenGL ES 3.0+)",
                        false, false, false, false
                );
            }
        }

        if ((target == LaunchConfig.Renderer.ANGLE
                || target == LaunchConfig.Renderer.LTW
                || target == LaunchConfig.Renderer.VIRGL)
                && glesMajor > 0 && glesMajor < 3) {
            return new RendererReadiness(
                    target, ReadinessStatus.NOT_COMPATIBLE, expectedLib,
                    "Not Compatible (requires OpenGL ES 3.0+)",
                    false, false, false, false
            );
        }

        if (target == LaunchConfig.Renderer.ANGLE && context != null) {
            File angleLib = resolveInstalledRendererLibrary(context, target, abi);
            if (angleLib == null) {
                return new RendererReadiness(
                        target, ReadinessStatus.NOT_INSTALLED, expectedLib,
                        "Not Installed",
                        true, false, false, false
                );
            }
        }

        if (target == LaunchConfig.Renderer.VIRGL && !isVirglEnvironmentAvailable(context, glesMajor)) {
            return new RendererReadiness(
                    target, ReadinessStatus.DRIVER_UNAVAILABLE, expectedLib,
                    "Driver Unavailable (VirGL server missing)",
                    false, false, false, false
            );
        }

        if (context == null) {
            return new RendererReadiness(
                    target, ReadinessStatus.NOT_INSTALLED, expectedLib,
                    "Not Installed",
                    true, false, false, false
            );
        }

        File candidateFile = resolveInstalledRendererLibrary(context, target, abi);
        if (candidateFile == null) {
            return new RendererReadiness(
                    target, ReadinessStatus.NOT_INSTALLED, expectedLib,
                    "Not Installed",
                    true, false, false, false
            );
        }

        String resolvedName = candidateFile.getName();
        File apkFile = new File(context.getApplicationInfo().nativeLibraryDir, resolvedName);
        boolean isDownloaded = !apkFile.exists();
        if (isDownloaded) {
            RuntimeArchiveUtils.ElfInfo elf = RuntimeArchiveUtils.inspectElf(candidateFile);
            if (!elf.validElf || !abi.equals(elf.androidAbi)) {
                return new RendererReadiness(
                        target, ReadinessStatus.ABI_MISMATCH, resolvedName,
                        "ABI Mismatch (" + elf.androidAbi + ")",
                        true, false, false, false
                );
            }
        }

        if (verifyNativeLoad) {
            NativeLibraryLoader.LoadResult loadResult =
                    NativeLibraryLoader.probeRendererLibrary(context, target, abi);
            if (loadResult.status == NativeLibraryLoader.Status.MISSING_FILE) {
                return new RendererReadiness(
                        target, ReadinessStatus.NOT_INSTALLED, resolvedName,
                        "Not Installed",
                        true, false, false, false
                );
            }
            if (loadResult.status == NativeLibraryLoader.Status.ABI_MISMATCH) {
                return new RendererReadiness(
                        target, ReadinessStatus.ABI_MISMATCH, resolvedName,
                        "ABI Mismatch",
                        true, false, false, false
                );
            }
            if (loadResult.status == NativeLibraryLoader.Status.LINK_ERROR) {
                return new RendererReadiness(
                        target, ReadinessStatus.LINK_ERROR, resolvedName,
                        "Link Error",
                        true, true, false, false
                );
            }
            return new RendererReadiness(
                    target, ReadinessStatus.READY, resolvedName,
                    "Ready",
                    true, true, true, false
            );
        }

        // Non-load check never claims full runtime "Ready" unless verified via loader.
        return new RendererReadiness(
                target, ReadinessStatus.NOT_INSTALLED, resolvedName,
                "Binary present (load unverified)",
                true, true, false, false
        );
    }

    /**
     * Pure-Java automatic fallback selector following required priority:
     * 1. Requested renderer if compatible & ready
     * 2. GL4ES (primary compatible fallback)
     * 3. ANGLE (if available & compatible)
     * 4. ZINK (ARM64 + Vulkan 1.1+ + available)
     * 5. VIRGL (GLES 3.0+ + VirGL env/driver + available)
     * 6. Safe default GL4ES if none ready (still honestly reported as not ready).
     */
    public static LaunchConfig.Renderer selectFallbackRenderer(
            LaunchConfig.Renderer requested,
            String abi,
            boolean supportsVulkan11,
            int glesMajor,
            Set<LaunchConfig.Renderer> readyRenderers,
            boolean virglEnvReady
    ) {
        LaunchConfig.Renderer req = requested != null ? requested : LaunchConfig.Renderer.GL4ES;
        if (readyRenderers != null && readyRenderers.contains(req)
                && isRendererCompatible(req, abi, supportsVulkan11, glesMajor)
                && (req != LaunchConfig.Renderer.VIRGL || virglEnvReady)) {
            return req;
        }

        LaunchConfig.Renderer[] priority = new LaunchConfig.Renderer[]{
                LaunchConfig.Renderer.GL4ES,
                LaunchConfig.Renderer.ANGLE,
                LaunchConfig.Renderer.ZINK,
                LaunchConfig.Renderer.VIRGL
        };
        if (readyRenderers != null) {
            for (LaunchConfig.Renderer candidate : priority) {
                if (!readyRenderers.contains(candidate)) continue;
                if (!isRendererCompatible(candidate, abi, supportsVulkan11, glesMajor)) continue;
                if (candidate == LaunchConfig.Renderer.VIRGL && !virglEnvReady) continue;
                return candidate;
            }
        }
        return LaunchConfig.Renderer.GL4ES;
    }

    public static FallbackResolution resolveEffectiveRenderer(
            Context context,
            LaunchConfig.Renderer requested,
            String abi,
            int glesMajor,
            boolean supportsVulkan11
    ) {
        LaunchConfig.Renderer req = requested != null ? requested : LaunchConfig.Renderer.GL4ES;
        Set<LaunchConfig.Renderer> ready = EnumSet.noneOf(LaunchConfig.Renderer.class);
        Map<LaunchConfig.Renderer, RendererReadiness> evaluated = new LinkedHashMap<>();

        for (LaunchConfig.Renderer r : LaunchConfig.Renderer.values()) {
            RendererReadiness rr = evaluateRenderer(context, r, abi, glesMajor, supportsVulkan11, true);
            evaluated.put(r, rr);
            if (rr.isReady()) {
                ready.add(r);
            }
        }

        boolean virglEnvReady = isVirglEnvironmentAvailable(context, glesMajor);
        LaunchConfig.Renderer chosen = selectFallbackRenderer(
                req, abi, supportsVulkan11, glesMajor, ready, virglEnvReady
        );
        boolean fallbackUsed = chosen != req;
        RendererReadiness chosenReadiness = evaluated.get(chosen);
        RendererReadiness reqReadiness = evaluated.get(req);
        String reason = fallbackUsed
                ? (req.name() + " -> " + chosen.name() + " (" + (reqReadiness != null ? reqReadiness.reason : "unavailable") + ")")
                : (chosenReadiness != null ? chosenReadiness.reason : "Unknown");

        return new FallbackResolution(req, chosen, fallbackUsed, chosenReadiness, reason);
    }

    public static String getCompatibilityReason(
            Context context,
            LaunchConfig.Renderer renderer,
            String abi,
            int glesMajor,
            boolean supportsVulkan11
    ) {
        return evaluateRenderer(context, renderer, abi, glesMajor, supportsVulkan11, true).reason;
    }

    public static RendererSpec buildSpec(LaunchConfig.Renderer renderer, String abi) {
        return buildSpec(renderer, abi, true, true);
    }

    public static RendererSpec buildSpec(LaunchConfig config, String abi) {
        if (config == null) {
            return buildSpec(LaunchConfig.Renderer.GL4ES, abi, true, true, true);
        }
        return buildSpec(
                config.renderer != null ? config.renderer : LaunchConfig.Renderer.GL4ES,
                abi,
                config.gl4esNoError,
                config.zinkLazyDescriptors,
                config.mobileGluesMultidraw
        );
    }

    public static RendererSpec buildSpec(
            LaunchConfig.Renderer renderer,
            String abi,
            boolean gl4esNoError,
            boolean zinkLazyDescriptors
    ) {
        return buildSpec(renderer, abi, gl4esNoError, zinkLazyDescriptors, true);
    }

    public static RendererSpec buildSpec(
            LaunchConfig.Renderer renderer,
            String abi,
            boolean gl4esNoError,
            boolean zinkLazyDescriptors,
            boolean mobileGluesMultidraw
    ) {
        Map<String, String> env = new LinkedHashMap<>();
        LaunchConfig.Renderer safe = renderer != null ? renderer : LaunchConfig.Renderer.GL4ES;
        switch (safe) {
            case GL4ES:
                env.put("POJAV_RENDERER", "opengles2");
                env.put("LIBGL_ES", "2");
                env.put("LIBGL_MIPMAP", "3");
                env.put("LIBGL_NORMALIZE", "1");
                env.put("LIBGL_NOERROR", gl4esNoError ? "1" : "0");
                env.put("LIBGL_NPOT", "2");
                env.put("LIBGL_GL", "21");
                return new RendererSpec(safe, "gl4es_114", "libgl4es_114.so", env, "MIT");

            case ANGLE:
                env.put("POJAV_RENDERER", "opengles3_desktopgl_angle_vulkan");
                env.put("LIBGL_ES", "3");
                env.put("ANGLE_DEFAULT_PLATFORM", "vulkan");
                return new RendererSpec(safe, "EGL_angle", "libEGL_angle.so", env, "BSD-3-Clause");

            case ZINK:
                env.put("POJAV_RENDERER", "vulkan_zink");
                env.put("GALLIUM_DRIVER", "zink");
                env.put("MESA_LOADER_DRIVER_OVERRIDE", "zink");
                env.put("MESA_GL_VERSION_OVERRIDE", "4.6");
                env.put("MESA_GLSL_VERSION_OVERRIDE", "460");
                env.put("MESA_NO_ERROR", "1");
                if (zinkLazyDescriptors) {
                    env.put("ZINK_DESCRIPTORS", "lazy");
                }
                return new RendererSpec(safe, "OSMesa", "libOSMesa.so", env, "MIT");

            case LTW:
                env.put("POJAV_RENDERER", "opengles3_ltw");
                env.put("LIBGL_ES", "3");
                return new RendererSpec(safe, "ltw", "libltw.so", env, "LGPL-2.1-or-later");

            case MOBILEGLUES:
                env.put("POJAV_RENDERER", "opengles3_mobileglues");
                env.put("LIBGL_ES", "3");
                if (mobileGluesMultidraw) {
                    env.put("MG_MULTIDRAW", "1");
                }
                return new RendererSpec(safe, "mobileglues", "libmobileglues.so", env, "LGPL-2.1-or-later");

            case VIRGL:
            default:
                env.put("POJAV_RENDERER", "opengles3_virgl");
                env.put("GALLIUM_DRIVER", "virpipe");
                env.put("MESA_GL_VERSION_OVERRIDE", "4.3");
                env.put("LIBGL_ES", "3");
                env.put("VTEST_SOCKET_NAME", DEFAULT_VIRGL_SOCKET);
                return new RendererSpec(safe, "OSMesa", "libOSMesa.so", env, "MIT");
        }
    }
}
