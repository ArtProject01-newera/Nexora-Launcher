package com.nexora.launcher;

import com.google.gson.JsonParser;
import com.google.gson.JsonObject;
import com.nexora.launcher.minecraft.MinecraftInstaller;
import com.nexora.launcher.minecraft.MinecraftRuleEvaluator;
import com.nexora.launcher.minecraft.ResumableDownloader;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VersionManagerTest {

    @Test
    public void allowsOnlyOfficialMojangHttpsHosts() {
        assertTrue(ResumableDownloader.isOfficialMojangUrl("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"));
        assertTrue(ResumableDownloader.isOfficialMojangUrl("https://piston-data.mojang.com/v1/objects/abc/client.jar"));
        assertTrue(ResumableDownloader.isOfficialMojangUrl("https://libraries.minecraft.net/com/google/code/gson/gson.jar"));
        assertTrue(ResumableDownloader.isOfficialMojangUrl("https://resources.download.minecraft.net/ab/abcdef"));

        assertFalse(ResumableDownloader.isOfficialMojangUrl("http://piston-data.mojang.com/v1/objects/abc/client.jar"));
        assertFalse(ResumableDownloader.isOfficialMojangUrl("https://example.com/pirated-client.jar"));
    }

    @Test
    public void evaluatesMojangLibraryRulesForAndroidLinux() {
        JsonObject winOnly = JsonParser.parseString(
                "{\"rules\":[{\"action\":\"allow\",\"os\":{\"name\":\"windows\"}}]}"
        ).getAsJsonObject();
        JsonObject linuxAllowed = JsonParser.parseString(
                "{\"rules\":[{\"action\":\"allow\",\"os\":{\"name\":\"linux\"}}]}"
        ).getAsJsonObject();
        JsonObject noRules = JsonParser.parseString("{\"name\":\"org.slf4j:slf4j-api\"}").getAsJsonObject();

        assertFalse(MinecraftRuleEvaluator.isLibraryAllowedForAndroid(winOnly));
        assertTrue(MinecraftRuleEvaluator.isLibraryAllowedForAndroid(linuxAllowed));
        assertTrue(MinecraftRuleEvaluator.isLibraryAllowedForAndroid(noRules));
    }

    @Test
    public void mapsAssetHashToOfficialRelativePath() {
        assertEquals(
                "ab/abcdef1234567890",
                MinecraftInstaller.computeAssetObjectRelativePath("abcdef1234567890")
        );
    }
}
