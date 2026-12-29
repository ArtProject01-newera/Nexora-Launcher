package com.nexora.launcher;

import com.nexora.launcher.engine.GameEnvironmentBuilder;
import com.nexora.launcher.engine.OpenAlAudioConfigurator;
import com.nexora.launcher.engine.RendererProfileManager;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.AbiDetector;
import com.nexora.launcher.runtime.RuntimeArchiveUtils;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class SettingsSystemTest {

    @Test
    public void recommendsSafeRamFor3GbDevicesAndClampsBounds() {
        LaunchConfig.RamRecommendation rec3GbArm64 =
                LaunchConfig.recommendRamForDevice(3072, "arm64-v8a", false);
        assertTrue(rec3GbArm64.isLowRamProfile);
        assertTrue(rec3GbArm64.maxMb <= 1664);
        assertTrue(rec3GbArm64.minMb >= LaunchConfig.MIN_HEAP_FLOOR_MB);
        assertTrue(rec3GbArm64.minMb <= rec3GbArm64.maxMb);

        LaunchConfig.RamRecommendation rec3GbArmv7 =
                LaunchConfig.recommendRamForDevice(3072, "armeabi-v7a", false);
        assertTrue(rec3GbArmv7.isLowRamProfile);
        assertTrue(rec3GbArmv7.maxMb <= LaunchConfig.ARMV7_MAX_HEAP_MB);

        int[] clamped = LaunchConfig.clampRamBounds(2500, 4096, "arm64-v8a", 3072);
        assertTrue("3 GB device must leave system memory headroom", clamped[1] <= 2150);
        assertTrue(clamped[0] <= clamped[1]);
    }

    @Test
    public void resolvesAutoJavaAndGuardsUnsupportedAbi() {
        LaunchConfig cfg = new LaunchConfig();
        cfg.autoSelectJava = true;
        cfg.javaMajor = 8;
        assertEquals(8, cfg.resolveEffectiveJavaMajor("1.12.2", "arm64-v8a"));
        assertEquals(17, cfg.resolveEffectiveJavaMajor("1.20.4", "arm64-v8a"));
        assertEquals(21, cfg.resolveEffectiveJavaMajor("1.21.4", "arm64-v8a"));
        assertEquals(21, cfg.resolveEffectiveJavaMajor("1.21.4", "armeabi-v7a"));

        cfg.autoSelectJava = false;
        cfg.javaMajor = 21;
        assertEquals(21, cfg.resolveEffectiveJavaMajor("1.20.4", "armeabi-v7a"));
        assertEquals(21, cfg.resolveEffectiveJavaMajor("1.20.4", "arm64-v8a"));
        assertEquals(21, cfg.resolveEffectiveJavaMajor("1.20.4", "x86"));
    }

    @Test
    public void validatesCustomEnvVarsAndBlocksProtectedKeys() {
        String raw = "# comment\n"
                + "MESA_DEBUG=0\n"
                + "LIBGL_BATCH = 1\n"
                + "PATH=/evil/bin\n"
                + "LD_PRELOAD=/evil.so\n"
                + "HOME=/tmp/fake\n"
                + "NEXORA_AUTH_MODE=microsoft\n"
                + "BAD-KEY=value\n"
                + "NOEQUALS\n";
        Map<String, String> parsed = LaunchConfig.parseCustomEnvVars(raw);
        assertEquals(2, parsed.size());
        assertEquals("0", parsed.get("MESA_DEBUG"));
        assertEquals("1", parsed.get("LIBGL_BATCH"));
        assertNull(parsed.get("PATH"));
        assertNull(parsed.get("LD_PRELOAD"));
        assertNull(parsed.get("HOME"));
        assertNull(parsed.get("NEXORA_AUTH_MODE"));
    }

    @Test
    public void roundTripsBackupRestoreJsonAndRejectsInvalidSchema() throws Exception {
        LaunchConfig orig = new LaunchConfig();
        orig.allocatedRamMb = 1536;
        orig.minRamMb = 384;
        orig.resolutionScale = 0.75f;
        orig.renderer = LaunchConfig.Renderer.ANGLE;
        orig.fpsLimit = 45;
        orig.vsyncEnabled = false;
        orig.guiScale = 2;
        orig.renderDistance = 6;
        orig.simulationDistance = 5;
        orig.fullscreenEnabled = false;
        orig.audioBackend = "opensl";
        orig.audioBufferSize = 2048;
        orig.masterVolumePercent = 65;
        orig.language = "id";
        orig.customEnvVars = "MESA_DEBUG=0";
        orig.customJvmArgs = "-XX:+UseG1GC -XX:MaxGCPauseMillis=90";
        orig.gl4esNoError = false;
        orig.zinkLazyDescriptors = false;
        orig.debugLoggingEnabled = true;
        orig.verifyRuntimeOnLaunch = false;
        orig.selectedRuntimeId = "custom-java21-arm64-a1b2c3";
        orig.preferredRuntimeAbi = "arm64-v8a";
        orig.gcPreset = "minimal_serial";
        orig.autoTrimCacheLowRam = false;
        orig.graphicsPreset = "fabulous";
        orig.mipmapLevels = 0;
        orig.entityDistancePercent = 75;
        orig.gamepadEnabled = true;
        orig.gamepadButtonPreset = "nintendo";
        orig.gamepadDeadzone = 0.22f;
        orig.gamepadSensitivity = 1.6f;
        orig.gamepadInvertY = true;
        orig.gamepadVibration = false;
        orig.uiThemeMode = "midnight_amoled";
        orig.uiAccentStyle = "cyan_pulse";
        orig.uiCompactMode = true;
        orig.uiAnimationsEnabled = false;
        orig.uiFontScale = 1.10f;

        String json = orig.toJson();
        LaunchConfig restored = LaunchConfig.fromJson(json, "1.20.4", "arm64-v8a");

        assertEquals(1536, restored.allocatedRamMb);
        assertEquals(384, restored.minRamMb);
        assertEquals(0.75f, restored.resolutionScale, 0.001f);
        assertEquals(LaunchConfig.Renderer.ANGLE, restored.renderer);
        assertEquals(45, restored.fpsLimit);
        assertFalse(restored.vsyncEnabled);
        assertEquals(2, restored.guiScale);
        assertEquals(6, restored.renderDistance);
        assertEquals(5, restored.simulationDistance);
        assertFalse(restored.fullscreenEnabled);
        assertEquals("opensl", restored.audioBackend);
        assertEquals(2048, restored.audioBufferSize);
        assertEquals(65, restored.masterVolumePercent);
        assertEquals("id", restored.language);
        assertEquals("MESA_DEBUG=0", restored.customEnvVars);
        assertFalse(restored.gl4esNoError);
        assertFalse(restored.zinkLazyDescriptors);
        assertTrue(restored.debugLoggingEnabled);
        assertFalse(restored.verifyRuntimeOnLaunch);
        assertEquals("custom-java21-arm64-a1b2c3", restored.selectedRuntimeId);
        assertEquals("arm64-v8a", restored.preferredRuntimeAbi);
        assertEquals("minimal_serial", restored.gcPreset);
        assertFalse(restored.autoTrimCacheLowRam);
        assertEquals("fabulous", restored.graphicsPreset);
        assertEquals(0, restored.mipmapLevels);
        assertEquals(75, restored.entityDistancePercent);
        assertTrue(restored.gamepadEnabled);
        assertEquals("nintendo", restored.gamepadButtonPreset);
        assertEquals(0.22f, restored.gamepadDeadzone, 0.001f);
        assertEquals(1.6f, restored.gamepadSensitivity, 0.001f);
        assertTrue(restored.gamepadInvertY);
        assertFalse(restored.gamepadVibration);
        assertEquals("midnight_amoled", restored.uiThemeMode);
        assertEquals("cyan_pulse", restored.uiAccentStyle);
        assertTrue(restored.uiCompactMode);
        assertFalse(restored.uiAnimationsEnabled);
        assertEquals(1.10f, restored.uiFontScale, 0.001f);

        // Verify backward compatibility with legacy schema v2 backups
        LaunchConfig legacy = LaunchConfig.fromJson("{\"schemaVersion\":2,\"allocatedRamMb\":1280}", "1.20.4", "arm64-v8a");
        assertEquals(1280, legacy.allocatedRamMb);
        assertEquals("standard", legacy.gamepadButtonPreset);
        assertEquals("dark_navy", legacy.uiThemeMode);

        try {
            LaunchConfig.fromJson("{\"schemaVersion\":99}", "1.20.4", "arm64-v8a");
            fail("Expected JSONException for unsupported schema version");
        } catch (org.json.JSONException expected) {
            // Expected
        }
    }

    @Test
    public void appliesSettingsToLaunchEnvironmentJvmArgsAndOptionsTxt() throws Exception {
        AbiDetector.DeviceCapabilities arm64 = new AbiDetector.DeviceCapabilities(
                "arm64-v8a", Collections.singletonList("arm64-v8a"), true, "aarch64", "arm64", true, 30
        );
        LaunchConfig cfg = new LaunchConfig();
        cfg.versionId = "1.21.4";
        cfg.autoSelectJava = true;
        cfg.minRamMb = 384;
        cfg.allocatedRamMb = 1152;
        cfg.lowRamMode = true;
        cfg.fpsLimit = 0; // Unlimited -> 260 in options.txt
        cfg.vsyncEnabled = false;
        cfg.guiScale = 3;
        cfg.renderDistance = 7;
        cfg.simulationDistance = 5;
        cfg.fullscreenEnabled = true;
        cfg.renderer = LaunchConfig.Renderer.GL4ES;
        cfg.gl4esNoError = false;
        cfg.audioEnabled = true;
        cfg.audioBackend = "opensl";
        cfg.audioBufferSize = 2048;
        cfg.masterVolumePercent = 80;
        cfg.customJvmArgs = "";
        cfg.useRecommendedGcFlags = true;
        cfg.gcPreset = "low_ram";
        cfg.graphicsPreset = "fast";
        cfg.mipmapLevels = 0;
        cfg.entityDistancePercent = 75;
        cfg.gamepadEnabled = true;
        cfg.gamepadButtonPreset = "xbox";
        cfg.uiThemeMode = "midnight_amoled";
        cfg.uiAccentStyle = "cyan_pulse";
        cfg.selectedRuntimeId = "custom-java21-arm64-abc123";
        cfg.preferredRuntimeAbi = "arm64-v8a";
        cfg.customEnvVars = "CUSTOM_FLAG=hello\nPATH=/blocked";

        Map<String, String> env = GameEnvironmentBuilder.buildEnvironment(
                cfg, arm64, null, new File("/jre"), new File("/mc"), new File("/native"), new File("/cache")
        );
        assertEquals("21", env.get("NEXORA_JAVA_MAJOR"));
        assertEquals("custom-java21-arm64-abc123", env.get("NEXORA_RUNTIME_ID"));
        assertEquals("arm64-v8a", env.get("NEXORA_PREFERRED_ABI"));
        assertEquals("384", env.get("NEXORA_MIN_RAM_MB"));
        assertEquals("1152", env.get("NEXORA_RAM_MB"));
        assertEquals("0", env.get("LIBGL_NOERROR"));
        assertEquals("opensl", env.get("ALSOFT_DRIVERS"));
        assertEquals("2048", env.get("ALSOFT_PERIOD_SIZE"));
        assertEquals("80", env.get("NEXORA_MASTER_VOLUME"));
        assertEquals("hello", env.get("CUSTOM_FLAG"));
        assertEquals("xbox", env.get("NEXORA_GAMEPAD_PRESET"));
        assertEquals("fast", env.get("NEXORA_GRAPHICS_PRESET"));
        assertEquals("0", env.get("NEXORA_MIPMAPS"));
        assertEquals("75", env.get("NEXORA_ENTITY_DISTANCE"));
        assertEquals("midnight_amoled", env.get("NEXORA_UI_THEME"));
        assertEquals("cyan_pulse", env.get("NEXORA_UI_ACCENT"));
        assertFalse("/blocked".equals(env.get("PATH")));

        List<String> jvmArgs = GameEnvironmentBuilder.buildJvmArguments(
                cfg, arm64, new File("/mc"), new File("/native"), new File("/cache")
        );
        assertTrue(jvmArgs.contains("-Xms384M"));
        assertTrue(jvmArgs.contains("-Xmx1152M"));
        assertTrue(jvmArgs.contains("-XX:+UseG1GC"));
        assertTrue(jvmArgs.contains("-XX:MaxGCPauseMillis=100"));
        assertTrue(jvmArgs.contains("-XX:InitiatingHeapOccupancyPercent=35"));

        // Verify minimal_serial GC preset
        cfg.gcPreset = "minimal_serial";
        List<String> serialArgs = GameEnvironmentBuilder.buildJvmArguments(
                cfg, arm64, new File("/mc"), new File("/native"), new File("/cache")
        );
        assertTrue(serialArgs.contains("-XX:+UseSerialGC"));

        // Verify RendererProfileManager & OpenAlAudioConfigurator overloads directly
        RendererProfileManager.RendererSpec zinkNoLazy =
                RendererProfileManager.buildSpec(LaunchConfig.Renderer.ZINK, "arm64-v8a", true, false);
        assertNull(zinkNoLazy.envVars.get("ZINK_DESCRIPTORS"));
        Map<String, String> audioNull = OpenAlAudioConfigurator.buildEnv(true, "null", 512, true);
        assertEquals("null", audioNull.get("ALSOFT_DRIVERS"));

        // Verify options.txt merge preserves unrelated user options
        File tmpDir = new File(System.getProperty("java.io.tmpdir"), "nexora_opts_test_" + System.nanoTime());
        assertTrue(tmpDir.mkdirs());
        try {
            File optsFile = new File(tmpDir, "options.txt");
            try (FileWriter fw = new FileWriter(optsFile)) {
                fw.write("key_key.jump:key.keyboard.space\n");
                fw.write("renderDistance:12\n");
            }
            GameEnvironmentBuilder.writeMinecraftOptionsOverrides(tmpDir, cfg);

            StringBuilder merged = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new FileReader(optsFile))) {
                String line;
                while ((line = br.readLine()) != null) {
                    merged.append(line).append('\n');
                }
            }
            String content = merged.toString();
            assertTrue(content.contains("key_key.jump:key.keyboard.space"));
            assertTrue(content.contains("renderDistance:7"));
            assertTrue(content.contains("simulationDistance:5"));
            assertTrue(content.contains("guiScale:3"));
            assertTrue(content.contains("maxFps:260"));
            assertTrue(content.contains("enableVsync:false"));
            assertTrue(content.contains("graphicsMode:0"));
            assertTrue(content.contains("mipmapLevels:0"));
            assertTrue(content.contains("entityDistanceScaling:0.75"));
            assertTrue(content.contains("soundCategory_master:0.80"));
        } finally {
            File opts = new File(tmpDir, "options.txt");
            if (opts.exists()) opts.delete();
            tmpDir.delete();
        }
    }

    @Test
    public void detectsElfArchitecturesAndSanitizesArchivePaths() throws Exception {
        // Zip-slip / tar-slip path checks
        assertNull(RuntimeArchiveUtils.sanitizeArchivePath("../evil/libjvm.so"));
        assertNull(RuntimeArchiveUtils.sanitizeArchivePath("/etc/passwd"));
        assertEquals("bin/java", RuntimeArchiveUtils.sanitizeArchivePath("./bin/java"));

        // OpenJDK release version parsing
        assertEquals(8, RuntimeArchiveUtils.parseMajorFromVersionString("1.8.0_402"));
        assertEquals(17, RuntimeArchiveUtils.parseMajorFromVersionString("17.0.12"));
        assertEquals(21, RuntimeArchiveUtils.parseMajorFromVersionString("21.0.5+11"));
        assertEquals(25, RuntimeArchiveUtils.parseMajorFromVersionString("25-ea"));

        // ELF header detection for ARMv7, ARM64, x86, x86_64
        File tmpElf = File.createTempFile("nexora_elf_", ".bin");
        try {
            int[][] cases = new int[][]{
                    {1, 40},  // ARMv7
                    {2, 183}, // ARM64
                    {1, 3},   // x86
                    {2, 62}   // x86_64
            };
            String[] expected = new String[]{"armeabi-v7a", "arm64-v8a", "x86", "x86_64"};
            for (int i = 0; i < cases.length; i++) {
                byte[] hdr = new byte[20];
                hdr[0] = 0x7f; hdr[1] = 'E'; hdr[2] = 'L'; hdr[3] = 'F';
                hdr[4] = (byte) cases[i][0]; // EI_CLASS
                hdr[5] = 1;                  // Little-endian
                hdr[18] = (byte) (cases[i][1] & 0xff);
                hdr[19] = (byte) ((cases[i][1] >> 8) & 0xff);
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmpElf)) {
                    fos.write(hdr);
                }
                RuntimeArchiveUtils.ElfInfo info = RuntimeArchiveUtils.inspectElf(tmpElf);
                assertTrue(info.validElf);
                assertEquals(expected[i], info.androidAbi);
            }
        } finally {
            tmpElf.delete();
        }
    }
}
