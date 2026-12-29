package com.nexora.launcher;

import com.nexora.launcher.engine.EngineRegistry;
import com.nexora.launcher.engine.GameEnvironmentBuilder;
import com.nexora.launcher.engine.OpenAlAudioConfigurator;
import com.nexora.launcher.engine.RendererProfileManager;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.AbiDetector;
import com.nexora.launcher.runtime.DeviceHardwareInspector;

import org.junit.Test;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class EngineStage2Test {

    @Test
    public void mapsAbisToOpenJdkAndLwjglArchitectures() {
        assertEquals("aarch64", AbiDetector.mapAbiToOpenJdkArch("arm64-v8a"));
        assertEquals("arm64", AbiDetector.mapAbiToLwjglArch("arm64-v8a"));
        assertEquals("arm", AbiDetector.mapAbiToOpenJdkArch("armeabi-v7a"));
        assertEquals("arm32", AbiDetector.mapAbiToLwjglArch("armeabi-v7a"));
        assertEquals("lib/server/libjvm.so", AbiDetector.getJvmLibSubpath("arm64-v8a"));
        assertEquals("lib/client/libjvm.so", AbiDetector.getJvmLibSubpath("armeabi-v7a"));

        // ARM64 device exposing 32-bit compatibility MUST be classified as ARM64
        assertEquals(
                AbiDetector.Architecture.ARM64,
                AbiDetector.classifyArchitecture(
                        new String[]{"arm64-v8a", "armeabi-v7a", "armeabi"},
                        new String[]{"arm64-v8a"},
                        new String[]{"armeabi-v7a", "armeabi"}
                )
        );
        assertEquals(
                AbiDetector.Architecture.ARM64,
                AbiDetector.classifyArchitecture(
                        new String[]{"armeabi-v7a", "arm64-v8a"},
                        new String[]{"arm64-v8a"},
                        new String[]{"armeabi-v7a"}
                )
        );
        assertEquals(
                "arm64-v8a",
                AbiDetector.resolvePrimaryAndroidAbi(
                        new String[]{"armeabi-v7a", "arm64-v8a"},
                        new String[]{"arm64-v8a"},
                        new String[]{"armeabi-v7a"}
                )
        );
        assertEquals(
                AbiDetector.Architecture.ARMV7,
                AbiDetector.classifyArchitecture(
                        new String[]{"armeabi-v7a", "armeabi"},
                        new String[0],
                        new String[]{"armeabi-v7a", "armeabi"}
                )
        );
        assertEquals(
                AbiDetector.Architecture.UNSUPPORTED,
                AbiDetector.classifyArchitecture(
                        new String[]{"x86_64", "x86"},
                        new String[]{"x86_64"},
                        new String[]{"x86"}
                )
        );
    }

    @Test
    public void enforcesRendererAbiCompatibility() {
        assertTrue(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.GL4ES, "arm64-v8a", false));
        assertTrue(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.GL4ES, "armeabi-v7a", false));
        assertTrue(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.ZINK, "arm64-v8a", true));
        assertFalse(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.ZINK, "arm64-v8a", false));
        assertFalse(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.ZINK, "armeabi-v7a", true));
        assertFalse(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.ANGLE, "arm64-v8a", false, 2));
        assertTrue(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.ANGLE, "arm64-v8a", false, 3));
        assertFalse(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.VIRGL, "armeabi-v7a", false, 2));
        assertTrue(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.VIRGL, "armeabi-v7a", false, 3));
        assertEquals("libOSMesa.so", RendererProfileManager.getCandidateLibraryFiles(LaunchConfig.Renderer.ZINK)[0]);
        assertEquals("libOSMesa.so", RendererProfileManager.buildSpec(LaunchConfig.Renderer.ZINK, "arm64-v8a").lwjglOpenGlLibName);
    }

    @Test
    public void selectsAutomaticFallbackRendererInPriorityOrder() {
        Set<LaunchConfig.Renderer> gl4esOnly = EnumSet.of(LaunchConfig.Renderer.GL4ES);
        assertEquals(
                LaunchConfig.Renderer.GL4ES,
                RendererProfileManager.selectFallbackRenderer(
                        LaunchConfig.Renderer.ANGLE, "arm64-v8a", true, 3, gl4esOnly, false)
        );
        assertEquals(
                LaunchConfig.Renderer.GL4ES,
                RendererProfileManager.selectFallbackRenderer(
                        LaunchConfig.Renderer.ZINK, "armeabi-v7a", true, 3,
                        EnumSet.of(LaunchConfig.Renderer.GL4ES, LaunchConfig.Renderer.ZINK), false)
        );
        assertEquals(
                LaunchConfig.Renderer.GL4ES,
                RendererProfileManager.selectFallbackRenderer(
                        LaunchConfig.Renderer.ZINK, "arm64-v8a", false, 3,
                        EnumSet.of(LaunchConfig.Renderer.GL4ES, LaunchConfig.Renderer.ZINK), false)
        );
        assertEquals(
                LaunchConfig.Renderer.ZINK,
                RendererProfileManager.selectFallbackRenderer(
                        LaunchConfig.Renderer.ZINK, "arm64-v8a", true, 3,
                        EnumSet.of(LaunchConfig.Renderer.GL4ES, LaunchConfig.Renderer.ZINK), false)
        );
        assertEquals(
                LaunchConfig.Renderer.GL4ES,
                RendererProfileManager.selectFallbackRenderer(
                        LaunchConfig.Renderer.VIRGL, "arm64-v8a", true, 3,
                        EnumSet.of(LaunchConfig.Renderer.GL4ES, LaunchConfig.Renderer.VIRGL), false)
        );
        assertEquals(
                LaunchConfig.Renderer.VIRGL,
                RendererProfileManager.selectFallbackRenderer(
                        LaunchConfig.Renderer.VIRGL, "arm64-v8a", true, 3,
                        EnumSet.of(LaunchConfig.Renderer.GL4ES, LaunchConfig.Renderer.VIRGL), true)
        );
        assertEquals(
                LaunchConfig.Renderer.ANGLE,
                RendererProfileManager.selectFallbackRenderer(
                        LaunchConfig.Renderer.GL4ES, "arm64-v8a", true, 3,
                        EnumSet.of(LaunchConfig.Renderer.ANGLE, LaunchConfig.Renderer.ZINK), false)
        );
        assertEquals(
                LaunchConfig.Renderer.ZINK,
                RendererProfileManager.selectFallbackRenderer(
                        LaunchConfig.Renderer.GL4ES, "arm64-v8a", true, 3,
                        EnumSet.of(LaunchConfig.Renderer.ZINK, LaunchConfig.Renderer.VIRGL), true)
        );
        assertEquals(
                LaunchConfig.Renderer.GL4ES,
                RendererProfileManager.selectFallbackRenderer(
                        LaunchConfig.Renderer.ANGLE, "armeabi-v7a", false, 2,
                        EnumSet.noneOf(LaunchConfig.Renderer.class), false)
        );
    }

    @Test
    public void reportsHonestReadinessAndClassifiesRequiredVsOptionalLibs() {
        RendererProfileManager.RendererReadiness zinkArmv7 =
                RendererProfileManager.evaluateRenderer(null, LaunchConfig.Renderer.ZINK, "armeabi-v7a", 3, true, true);
        assertEquals(RendererProfileManager.ReadinessStatus.NOT_COMPATIBLE, zinkArmv7.status);
        assertFalse(zinkArmv7.isReady());

        RendererProfileManager.RendererReadiness zinkNoVk =
                RendererProfileManager.evaluateRenderer(null, LaunchConfig.Renderer.ZINK, "arm64-v8a", 3, false, true);
        assertEquals(RendererProfileManager.ReadinessStatus.NOT_COMPATIBLE, zinkNoVk.status);

        RendererProfileManager.RendererReadiness angleMissing =
                RendererProfileManager.evaluateRenderer(null, LaunchConfig.Renderer.ANGLE, "arm64-v8a", 3, true, true);
        assertEquals(RendererProfileManager.ReadinessStatus.NOT_INSTALLED, angleMissing.status);
        assertFalse(angleMissing.isReady());

        RendererProfileManager.RendererReadiness virglGles2 =
                RendererProfileManager.evaluateRenderer(null, LaunchConfig.Renderer.VIRGL, "armeabi-v7a", 2, false, true);
        assertEquals(RendererProfileManager.ReadinessStatus.NOT_COMPATIBLE, virglGles2.status);

        assertTrue(EngineRegistry.isRequiredLibrary("libgl4es_114.so"));
        assertTrue(EngineRegistry.isRequiredLibrary("libpojavexec.so"));
        assertTrue(EngineRegistry.isRequiredLibrary("libopenal.so"));
        assertTrue(EngineRegistry.isRequiredLibrary("liblwjgl.so"));
        assertTrue(EngineRegistry.isRequiredLibrary("liblwjgl_nanovg.so"));
        assertFalse(EngineRegistry.isOptionalLibrary("libgl4es_114.so"));

        assertTrue(EngineRegistry.isOptionalLibrary("libEGL_angle.so"));
        assertTrue(EngineRegistry.isOptionalLibrary("libOSMesa.so"));
        assertTrue(EngineRegistry.isOptionalLibrary("libc++_shared.so"));
        assertTrue(EngineRegistry.isOptionalLibrary("libunpack200.so"));
        assertFalse(EngineRegistry.isRequiredLibrary("libEGL_angle.so"));

        // libjavacore.so is an Android OS ART library — never a required OpenJDK/Pojav library.
        assertTrue(EngineRegistry.isAndroidSystemLibrary("libjavacore.so"));
        assertTrue(EngineRegistry.isAndroidSystemLibrary("armeabi-v7a/libjavacore.so"));
        assertFalse(EngineRegistry.isRequiredLibrary("libjavacore.so"));
        assertTrue(EngineRegistry.requiresExternalNdkBuild("armeabi-v7a/libpojavexec.so"));

        EngineRegistry.MissingArtifactClassification cls =
                EngineRegistry.classifyMissingArtifacts(Arrays.asList(
                        "armeabi-v7a/libjavacore.so",
                        "armeabi-v7a/libpojavexec.so",
                        "armeabi-v7a/libopenal.so",
                        "ABI_MISMATCH:armeabi-v7a/libgl4es_114.so"
                ));
        assertEquals(Collections.singletonList("armeabi-v7a/libopenal.so"), cls.downloadableMissing);
        assertEquals(Collections.singletonList("armeabi-v7a/libpojavexec.so"), cls.externalNdkRequired);
        assertEquals(Collections.singletonList("ABI_MISMATCH:armeabi-v7a/libgl4es_114.so"), cls.abiMismatched);
        assertTrue(cls.canRepairViaInstaller());
    }

    @Test
    public void configuresOpenAlAudioEnvironment() {
        Map<String, String> enabled = OpenAlAudioConfigurator.buildEnv(true, false);
        assertEquals("opensl", enabled.get("ALSOFT_DRIVERS"));
        Map<String, String> muted = OpenAlAudioConfigurator.buildEnv(false, true);
        assertEquals("null", muted.get("ALSOFT_DRIVERS"));
    }

    @Test
    public void buildsValidEnvironmentAndClampsArmv7Heap() {
        AbiDetector.DeviceCapabilities armv7 = new AbiDetector.DeviceCapabilities(
                "armeabi-v7a", Collections.singletonList("armeabi-v7a"), false, "arm", "arm32", false, 29
        );
        LaunchConfig cfg = new LaunchConfig();
        cfg.allocatedRamMb = 4096;
        cfg.renderer = LaunchConfig.Renderer.ZINK;
        cfg.javaMajor = 17;
        cfg.audioEnabled = true;

        Map<String, String> env = GameEnvironmentBuilder.buildEnvironment(
                cfg, armv7, null, new File("/jre"), new File("/mc"), new File("/native"), new File("/cache"),
                LaunchConfig.Renderer.GL4ES, 3
        );
        assertEquals("2048", env.get("NEXORA_RAM_MB"));
        assertEquals("opengles2", env.get("POJAV_RENDERER"));
        assertEquals("oboe,opensl", env.get("ALSOFT_DRIVERS"));
        assertEquals("armeabi-v7a", env.get("NEXORA_ABI"));
        assertEquals("ZINK", env.get("NEXORA_REQUESTED_RENDERER"));
        assertEquals("GL4ES", env.get("NEXORA_EFFECTIVE_RENDERER"));
        assertEquals("true", env.get("NEXORA_RENDERER_FALLBACK_USED"));
        assertEquals("3", env.get("NEXORA_GLES_VERSION"));
        assertEquals("false", env.get("NEXORA_VULKAN_SUPPORTED"));

        List<String> args = GameEnvironmentBuilder.buildJvmArguments(
                cfg, armv7, new File("/mc"), new File("/native"), new File("/cache"),
                LaunchConfig.Renderer.GL4ES
        );
        assertTrue(args.contains("-Xmx2048M"));
        assertTrue(args.contains("-Dorg.lwjgl.opengl.libname=libgl4es_114.so"));
        assertTrue(args.contains("-Dorg.lwjgl.openal.libname=libopenal.so"));
    }

    @Test
    public void decodesVulkanVersionLabelsCorrectly() {
        DeviceHardwareInspector.HardwareSnapshot vk13 = new DeviceHardwareInspector.HardwareSnapshot(
                "arm64-v8a", true, "[arm64-v8a]", 6144, 3072, false,
                3, 2, true, true, 0x403000, 1, "Adreno",
                33, "13", "Test Phone", 8
        );
        assertEquals("Vulkan 1.3 (L1)", vk13.getVulkanLabel());
        assertEquals("Adreno", vk13.getGpuDriverLabel());

        DeviceHardwareInspector.HardwareSnapshot noVk = new DeviceHardwareInspector.HardwareSnapshot(
                "armeabi-v7a", false, "[armeabi-v7a]", 2048, 900, true,
                3, 0, false, false, 0, -1, "",
                21, "5.0", "Old Phone", 4
        );
        assertEquals("Unavailable", noVk.getVulkanLabel());
        assertEquals("Default Android EGL", noVk.getGpuDriverLabel());
    }
}
