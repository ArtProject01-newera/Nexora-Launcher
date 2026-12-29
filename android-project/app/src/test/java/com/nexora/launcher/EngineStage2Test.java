package com.nexora.launcher;

import com.nexora.launcher.engine.GameEnvironmentBuilder;
import com.nexora.launcher.engine.OpenAlAudioConfigurator;
import com.nexora.launcher.engine.RendererProfileManager;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.AbiDetector;

import org.junit.Test;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Map;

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
        cfg.renderer = LaunchConfig.Renderer.GL4ES;
        cfg.javaMajor = 17;
        cfg.audioEnabled = true;

        Map<String, String> env = GameEnvironmentBuilder.buildEnvironment(
                cfg, armv7, null, new File("/jre"), new File("/mc"), new File("/native"), new File("/cache")
        );
        assertEquals("2048", env.get("NEXORA_RAM_MB"));
        assertEquals("opengles2", env.get("POJAV_RENDERER"));
        assertEquals("oboe,opensl", env.get("ALSOFT_DRIVERS"));
        assertEquals("armeabi-v7a", env.get("NEXORA_ABI"));

        List<String> args = GameEnvironmentBuilder.buildJvmArguments(
                cfg, armv7, new File("/mc"), new File("/native"), new File("/cache")
        );
        assertTrue(args.contains("-Xmx2048M"));
        assertTrue(args.contains("-Dorg.lwjgl.opengl.libname=libgl4es_114.so"));
        assertTrue(args.contains("-Dorg.lwjgl.openal.libname=libopenal.so"));
    }
}
