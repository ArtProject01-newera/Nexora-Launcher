package com.nexora.launcher.engine;

import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.AbiDetector;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Generates real OpenGL renderer environment variables for GL4ES, ANGLE, Mesa Zink,
 * and VirGL, enforcing strict ARM64 / Vulkan compatibility checks.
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
        if (renderer == LaunchConfig.Renderer.ZINK) {
            return "arm64-v8a".equals(abi) && supportsVulkan11;
        }
        if (renderer == LaunchConfig.Renderer.ANGLE) {
            return "arm64-v8a".equals(abi) || "armeabi-v7a".equals(abi);
        }
        return AbiDetector.isSupportedAndroidAbi(abi);
    }

    public static RendererSpec buildSpec(LaunchConfig.Renderer renderer, String abi) {
        Map<String, String> env = new LinkedHashMap<>();
        switch (renderer) {
            case GL4ES:
                env.put("POJAV_RENDERER", "opengles2");
                env.put("LIBGL_ES", "2");
                env.put("LIBGL_MIPMAP", "3");
                env.put("LIBGL_NORMALIZE", "1");
                env.put("LIBGL_NOERROR", "1");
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
                env.put("ZINK_DESCRIPTORS", "lazy");
                return new RendererSpec(renderer, "OSMesa_8", "libOSMesa_8.so", env, "MIT");

            case VIRGL:
            default:
                env.put("POJAV_RENDERER", "opengles3_virgl");
                env.put("GALLIUM_DRIVER", "virpipe");
                env.put("MESA_GL_VERSION_OVERRIDE", "4.3");
                env.put("LIBGL_ES", "3");
                env.put("VTEST_SOCKET_NAME", "nexora-virgl.sock");
                return new RendererSpec(renderer, "OSMesa_8", "libOSMesa_8.so", env, "MIT");
        }
    }
}
