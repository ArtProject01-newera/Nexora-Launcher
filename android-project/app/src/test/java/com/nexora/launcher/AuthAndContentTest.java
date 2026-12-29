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

    @Test
    public void validatesOfflineUsernamesAndDeterministicUuid() {
        assertEquals(null, com.nexora.launcher.auth.OfflineAccountManager.validateUsername("Steve_2026"));
        assertTrue(com.nexora.launcher.auth.OfflineAccountManager.validateUsername("ab") != null);
        assertTrue(com.nexora.launcher.auth.OfflineAccountManager.validateUsername("this_name_is_too_long") != null);
        assertTrue(com.nexora.launcher.auth.OfflineAccountManager.validateUsername("Bad Name!") != null);

        String u1 = com.nexora.launcher.auth.OfflineAccountManager.generateOfflineUuid("Steve");
        String u2 = com.nexora.launcher.auth.OfflineAccountManager.generateOfflineUuid("Steve");
        String expected = java.util.UUID.nameUUIDFromBytes(
                "OfflinePlayer:Steve".getBytes(java.nio.charset.StandardCharsets.UTF_8)
        ).toString();
        assertEquals(expected, u1);
        assertEquals(u1, u2);
        assertFalse(u1.equals(com.nexora.launcher.auth.OfflineAccountManager.generateOfflineUuid("Alex")));

        com.nexora.launcher.auth.OfflineAccountManager.OfflineProfile offline =
                new com.nexora.launcher.auth.OfflineAccountManager.OfflineProfile("id-1", "Steve", u1, 0L);
        MicrosoftAuthManager.MinecraftProfile launch =
                com.nexora.launcher.auth.OfflineAccountManager.toLaunchProfile(offline);
        assertFalse(launch.entitlementVerified);
        assertEquals("", launch.accessToken);
        assertEquals(u1, launch.uuid);
        assertEquals("Steve", launch.username);
    }

    @Test
    public void verifiesComponentInstallerCatalogAndZipSlipGuard() throws Exception {
        java.util.List<com.nexora.launcher.runtime.ComponentInstallerManager.ComponentSpec> arm64 =
                com.nexora.launcher.runtime.ComponentInstallerManager.buildCatalogForAbi("arm64-v8a");
        assertEquals(9, arm64.size());

        java.util.List<com.nexora.launcher.runtime.ComponentInstallerManager.ComponentState> states =
                new java.util.ArrayList<>();
        for (com.nexora.launcher.runtime.ComponentInstallerManager.ComponentSpec spec : arm64) {
            com.nexora.launcher.runtime.ComponentInstallerManager.ComponentState st =
                    new com.nexora.launcher.runtime.ComponentInstallerManager.ComponentState(spec);
            states.add(st);
        }
        // Missing all mandatory packages -> PASANG must be disabled
        assertFalse(com.nexora.launcher.runtime.ComponentInstallerManager.canStartInstall(states));

        // Mark all mandatory packages available -> PASANG may enable
        for (com.nexora.launcher.runtime.ComponentInstallerManager.ComponentState st : states) {
            if (st.spec.mandatory) {
                st.sourceKind = com.nexora.launcher.runtime.ComponentInstallerManager.SourceKind.APK_ASSET;
            }
        }
        assertTrue(com.nexora.launcher.runtime.ComponentInstallerManager.canStartInstall(states));

        // Mark all installed -> nothing pending, PASANG disables again
        for (com.nexora.launcher.runtime.ComponentInstallerManager.ComponentState st : states) {
            st.status = com.nexora.launcher.runtime.ComponentInstallerManager.Status.INSTALLED;
        }
        assertFalse(com.nexora.launcher.runtime.ComponentInstallerManager.canStartInstall(states));

        java.io.File root = new java.io.File("/tmp/nexora_test_root");
        assertTrue(com.nexora.launcher.runtime.ComponentInstallerManager.isSafeZipTarget(
                root, new java.io.File(root, "lib/liblwjgl.so")));
        assertFalse(com.nexora.launcher.runtime.ComponentInstallerManager.isSafeZipTarget(
                root, new java.io.File(root, "../evil.so")));
        assertEquals("00ff0a", com.nexora.launcher.runtime.ComponentInstallerManager.toHexSha256(
                new byte[]{0x00, (byte) 0xff, 0x0a}));
    }
}
