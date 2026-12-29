package com.nexora.launcher;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nexora.launcher.auth.MicrosoftAuthManager;
import com.nexora.launcher.content.ContentManager;
import com.nexora.launcher.minecraft.ModLoaderInstaller;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AuthAndContentTest {

    @Test
    public void validatesMinecraftOwnershipEntitlements() {
        JsonObject owns = JsonParser.parseString(
                "{\"items\":[{\"name\":\"product_minecraft\"},{\"name\":\"game_minecraft\"}]}"
        ).getAsJsonObject();
        JsonObject empty = JsonParser.parseString("{\"items\":[]}").getAsJsonObject();
        JsonObject unrelated = JsonParser.parseString(
                "{\"items\":[{\"name\":\"other_game\"}]}"
        ).getAsJsonObject();

        assertTrue(MicrosoftAuthManager.hasMinecraftEntitlement(owns));
        assertFalse(MicrosoftAuthManager.hasMinecraftEntitlement(empty));
        assertFalse(MicrosoftAuthManager.hasMinecraftEntitlement(unrelated));
    }

    @Test
    public void mapsOfficialXboxXstsErrors() {
        assertTrue(MicrosoftAuthManager.describeXstsError(2148916233L).contains("No Xbox profile"));
        assertTrue(MicrosoftAuthManager.describeXstsError(2148916235L).contains("unavailable"));
        assertTrue(MicrosoftAuthManager.describeXstsError(2148916238L).contains("Family group"));
    }

    @Test
    public void parsesMavenCoordinatesAndOfficialLoaderHosts() {
        assertEquals(
                "net/fabricmc/fabric-loader/0.16.0/fabric-loader-0.16.0.jar",
                ModLoaderInstaller.mavenCoordToPath("net.fabricmc:fabric-loader:0.16.0")
        );
        assertTrue(ModLoaderInstaller.isOfficialLoaderUrl("https://meta.fabricmc.net/v2/versions/loader/1.21.4"));
        assertTrue(ModLoaderInstaller.isOfficialLoaderUrl("https://maven.quiltmc.org/repository/release/"));
        assertTrue(ModLoaderInstaller.isOfficialLoaderUrl("https://maven.minecraftforge.net/net/minecraftforge/forge/"));
        assertFalse(ModLoaderInstaller.isOfficialLoaderUrl("http://meta.fabricmc.net/v2/versions/loader/1.21.4"));
        assertFalse(ModLoaderInstaller.isOfficialLoaderUrl("https://evil.example.com/loader.jar"));
    }

    @Test
    public void allowsOnlyOfficialModrinthHttpsUrls() {
        assertTrue(ContentManager.isOfficialModrinthUrl("https://cdn.modrinth.com/data/AANobbMI/versions/abc/sodium.jar"));
        assertTrue(ContentManager.isOfficialModrinthUrl("https://api.modrinth.com/v2/search"));
        assertFalse(ContentManager.isOfficialModrinthUrl("http://cdn.modrinth.com/sodium.jar"));
        assertFalse(ContentManager.isOfficialModrinthUrl("https://unknown.example.net/sodium.jar"));
    }
}
