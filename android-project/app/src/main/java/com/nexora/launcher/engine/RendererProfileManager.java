package com.nexora.launcher.engine;

import android.content.Context;

import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.AbiDetector;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Generates real OpenGL renderer environment variables for GL4ES, ANGLE, Mesa Zink,
 * and VirGL, enforcing strict ARM64 / Vulkan / OpenGL ES / binary availability checks.
 */
public class RendererProfileManager {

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
        if (!AbiDetector.isSupportedAndroidAbi(abi)) {
            return false;
        }
        if (renderer == LaunchConfig.Renderer.ZINK) {
            return "arm64-v8a".equals(abi) && supportsVulkan11;
        }
        if (renderer == LaunchConfig.Renderer.ANGLE || renderer == LaunchConfig.Renderer.VIRGL) {
            // If glesMajor is known (> 0), require OpenGL ES 3.0+ for ANGLE/VirGL backends.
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
            case ZINK:
            case VIRGL:
                // Official upstream component manifest downloads libOSMesa.so; legacy packs may use libOSMesa_8.so.
                return new String[]{"libOSMesa.so", "libOSMesa_8.so"};
            default:
                return new String[]{"libgl4es_114.so"};
        }
    }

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
        return resolveInstalledRendererLibrary(context, renderer, abi) != null;
    }

    public static String getCompatibilityReason(
            Context context,
            LaunchConfig.Renderer renderer,
            String abi,
            int glesMajor,
            boolean supportsVulkan11
    ) {
        if (!AbiDetector.isSupportedAndroidAbi(abi)) {
            return "Unsupported ABI (" + abi + ")";
        }
        if (renderer == LaunchConfig.Renderer.ZINK) {
            if (!"arm64-v8a".equals(abi)) return "Requires ARM64 (arm64-v8a)";
            if (!supportsVulkan11) return "Requires Vulkan 1.1 hardware support";
        }
        if ((renderer == LaunchConfig.Renderer.ANGLE || renderer == LaunchConfig.Renderer.VIRGL)
                && glesMajor > 0 && glesMajor < 3) {
            return "Requires OpenGL ES 3.0+ (detected " + glesMajor + ".x)";
        }
        if (context != null && !isRendererBinaryAvailable(context, renderer, abi)) {
            String[] expected = getCandidateLibraryFiles(renderer);
            return "Missing native binary (" + expected[0] + ")";
        }
        return "Ready";
    }

    public static RendererSpec buildSpec(LaunchConfig.Renderer renderer, String abi) {
        return buildSpec(renderer, abi, true, true);
    }

    public static RendererSpec buildSpec(LaunchConfig config, String abi) {
        if (config == null) {
            return buildSpec(LaunchConfig.Renderer.GL4ES, abi, true, true);
        }
        return buildSpec(
                config.renderer != null ? config.renderer : LaunchConfig.Renderer.GL4ES,
                abi,
                config.gl4esNoError,
                config.zinkLazyDescriptors
        );
    }

    public static RendererSpec buildSpec(
            LaunchConfig.Renderer renderer,
            String abi,
            boolean gl4esNoError,
            boolean zinkLazyDescriptors
    ) {
        Map<String, String> env = new LinkedHashMap<>();
        switch (renderer) {
            case GL4ES:
                env.put("POJAV_RENDERER", "opengles2");
                env.put("LIBGL_ES", "2");
                env.put("LIBGL_MIPMAP", "3");
                env.put("LIBGL_NORMALIZE", "1");
                env.put("LIBGL_NOERROR", gl4esNoError ? "1" : "0");
                env.put("LIBGL_NPOT", "2");
                env.put("LIBGL_GL", "21");
                return new RendererSpec(renderer, "gl4es_114", "libgl4es_114.so", env, "MIT");

            case ANGLE:
                env.put("POJAV_RENDERER", "opengles3_desktopgl_angle_vulkan");
                env.put("LIBGL_ES", "3");
                env.put("ANGLE_DEFAULT_PLATFORM", "vulkan");
                return new RendererSpec(renderer, "EGL_angle", "libEGL_angle.so", env, "BSD-3-Clause");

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
                return new RendererSpec(renderer, "OSMesa", "libOSMesa.so", env, "MIT");

            case VIRGL:
            default:
                env.put("POJAV_RENDERER", "opengles3_virgl");
                env.put("GALLIUM_DRIVER", "virpipe");
                env.put("MESA_GL_VERSION_OVERRIDE", "4.3");
                env.put("LIBGL_ES", "3");
                env.put("VTEST_SOCKET_NAME", "nexora-virgl.sock");
                return new RendererSpec(renderer, "OSMesa", "libOSMesa.so", env, "MIT");
        }
    }
}
