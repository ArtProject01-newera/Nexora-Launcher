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
    }

    @Test
    public void enforcesRendererAbiCompatibility() {
        assertTrue(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.GL4ES, "arm64-v8a", false));
        assertTrue(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.GL4ES, "armeabi-v7a", false));
        assertTrue(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.ZINK, "arm64-v8a", true));
        assertFalse(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.ZINK, "arm64-v8a", false));
        assertFalse(RendererProfileManager.isRendererCompatible(LaunchConfig.Renderer.ZINK, "armeabi-v7a", true));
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
