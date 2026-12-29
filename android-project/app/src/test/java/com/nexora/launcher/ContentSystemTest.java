package com.nexora.launcher;

import com.nexora.launcher.content.ContentManager;
import com.nexora.launcher.content.ModrinthClient;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Pure-JVM unit tests exercising the real ContentManager (import, scan, duplicate handling,
 * ZIP/category validation, metadata/compatibility detection, enable/disable, delete, refresh)
 * and ModrinthClient JSON parsers without mocking.
 */
public class ContentSystemTest {

    private File tempRoot;
    private File modsDir;
    private File resourcePacksDir;
    private File shaderPacksDir;
    private ContentManager manager;

    @Before
    public void setUp() {
        tempRoot = new File(System.getProperty("java.io.tmpdir"), "nexora_content_test_" + System.nanoTime());
        modsDir = new File(tempRoot, "mods");
        resourcePacksDir = new File(tempRoot, "resourcepacks");
        shaderPacksDir = new File(tempRoot, "shaderpacks");
        manager = new ContentManager(modsDir, resourcePacksDir, shaderPacksDir);
    }

    @After
    public void tearDown() {
        deleteRecursive(tempRoot);
    }

    private void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File c : children) {
                deleteRecursive(c);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private byte[] buildZip(String entryName, String content) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            ZipEntry entry = new ZipEntry(entryName);
            zos.putNextEntry(entry);
            zos.write(content.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }

    @Test
    public void importScanToggleDeleteRefreshFlowForFabricMod() throws Exception {
        byte[] fabricJar = buildZip(
                "fabric.mod.json",
                "{\"schemaVersion\":1,\"id\":\"sodium\",\"depends\":{\"minecraft\":\">=1.21\"}}"
        );
        ContentManager.ContentItem imported = manager.importFromStream(
                ContentManager.Category.MOD,
                "Sodium-0.6.jar",
                new ByteArrayInputStream(fabricJar),
                "fabric-loader-0.16.9-1.21.4"
        );
        assertEquals("Sodium-0.6.jar", imported.displayName);
        assertEquals("Fabric", imported.detectedLoader);
        assertEquals(">=1.21", imported.detectedMcVersion);
        assertTrue(imported.compatibleWithTarget);
        assertTrue(imported.enabled);
        assertTrue(imported.validArchive);

        // Scan must immediately return the imported file (not empty)
        List<ContentManager.ContentItem> scanned = manager.list(ContentManager.Category.MOD, "1.21.4");
        assertEquals(1, scanned.size());
        assertEquals("Sodium-0.6.jar", scanned.get(0).displayName);
        assertTrue(scanned.get(0).compatibleWithTarget);

        // Incompatible MC version check
        List<ContentManager.ContentItem> olderScan = manager.list(ContentManager.Category.MOD, "1.19.4");
        assertFalse(olderScan.get(0).compatibleWithTarget);

        // Duplicate import must not overwrite original
        ContentManager.ContentItem duplicate = manager.importFromStream(
                ContentManager.Category.MOD,
                "Sodium-0.6.jar",
                new ByteArrayInputStream(fabricJar)
        );
        assertEquals("Sodium-0.6 (1).jar", duplicate.displayName);
        assertEquals(2, manager.list(ContentManager.Category.MOD).size());

        // Disable & re-enable
        assertTrue(manager.toggleEnabled(ContentManager.Category.MOD, scanned.get(0)));
        assertTrue(manager.hasInstalledFile(ContentManager.Category.MOD, "Sodium-0.6.jar"));
        List<ContentManager.ContentItem> afterDisable = manager.list(ContentManager.Category.MOD);
        ContentManager.ContentItem disabledItem = findByName(afterDisable, "Sodium-0.6.jar");
        assertFalse(disabledItem.enabled);
        assertTrue(disabledItem.file.getName().endsWith(".disabled"));

        assertTrue(manager.toggleEnabled(ContentManager.Category.MOD, disabledItem));
        ContentManager.ContentItem reEnabledItem = findByName(manager.list(ContentManager.Category.MOD), "Sodium-0.6.jar");
        assertTrue(reEnabledItem.enabled);

        // Delete
        assertTrue(manager.delete(ContentManager.Category.MOD, reEnabledItem));
        assertEquals(1, manager.list(ContentManager.Category.MOD).size());
    }

    @Test
    public void detectsQuiltForgeResourcePackAndShaderPackAndUppercaseExtensions() throws Exception {
        byte[] quiltJar = buildZip(
                "quilt.mod.json",
                "{\"quilt_loader\":{\"depends\":[{\"id\":\"minecraft\",\"versions\":\"1.21.1\"}]}}"
        );
        ContentManager.ContentItem q = manager.importFromStream(
                ContentManager.Category.MOD, "quilt-mod.JAR", new ByteArrayInputStream(quiltJar), "1.21.1"
        );
        assertEquals("Quilt", q.detectedLoader);
        assertEquals("1.21.1", q.detectedMcVersion);
        assertTrue(q.compatibleWithTarget);

        byte[] forgeJar = buildZip(
                "META-INF/mods.toml",
                "[[dependencies.example]]\nmodId=\"minecraft\"\nversionRange=\"[1.20.1,1.21)\"\n"
        );
        ContentManager.ContentItem f = manager.importFromStream(
                ContentManager.Category.MOD, "forge-mod.jar", new ByteArrayInputStream(forgeJar), "1.20.1"
        );
        assertEquals("Forge", f.detectedLoader);
        assertTrue(f.compatibleWithTarget);

        byte[] rpZip = buildZip("pack.mcmeta", "{\"pack\":{\"pack_format\":34,\"description\":\"Test\"}}");
        ContentManager.ContentItem rp = manager.importFromStream(
                ContentManager.Category.RESOURCE_PACK, "Faithful.ZIP", new ByteArrayInputStream(rpZip), "1.21.1"
        );
        assertEquals("Resource Pack", rp.detectedLoader);
        assertEquals("1.21–1.21.1", rp.detectedMcVersion);
        assertTrue(rp.compatibleWithTarget);
        assertEquals(1, manager.list(ContentManager.Category.RESOURCE_PACK).size());

        byte[] shaderZip = buildZip("shaders/gbuffers_textured.fsh", "void main() {}");
        ContentManager.ContentItem sh = manager.importFromStream(
                ContentManager.Category.SHADER_PACK, "BSL.zip", new ByteArrayInputStream(shaderZip), "1.21.4"
        );
        assertEquals("Shader Pack", sh.detectedLoader);
        assertEquals(1, manager.list(ContentManager.Category.SHADER_PACK).size());
    }

    @Test
    public void rejectsInvalidExtensionsCorruptFilesAndMissingPackMetadata() throws Exception {
        byte[] validZip = buildZip("hello.txt", "world");

        expectImportFailure(ContentManager.Category.MOD, "readme.txt", validZip);
        expectImportFailure(ContentManager.Category.MOD, "pack.zip", validZip);
        expectImportFailure(ContentManager.Category.RESOURCE_PACK, "mod.jar", validZip);
        expectImportFailure(ContentManager.Category.MOD, "empty.jar", new byte[0]);
        expectImportFailure(ContentManager.Category.MOD, "fake.jar", "not a zip archive".getBytes(StandardCharsets.UTF_8));
        expectImportFailure(ContentManager.Category.RESOURCE_PACK, "missing-mcmeta.zip", validZip);
        expectImportFailure(ContentManager.Category.SHADER_PACK, "missing-shaders.zip", validZip);

        // Nested pack.mcmeta inside subfolder must be rejected with clear hint
        byte[] nestedRp = buildZip("SubFolder/pack.mcmeta", "{\"pack\":{\"pack_format\":34}}");
        try {
            manager.importFromStream(ContentManager.Category.RESOURCE_PACK, "nested.zip", new ByteArrayInputStream(nestedRp));
            fail("Expected nested resource pack rejection");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("subfolder"));
        }

        // Verify nothing invalid ended up in any directory
        assertEquals(0, manager.list(ContentManager.Category.MOD).size());
        assertEquals(0, manager.list(ContentManager.Category.RESOURCE_PACK).size());
        assertEquals(0, manager.list(ContentManager.Category.SHADER_PACK).size());
    }

    @Test
    public void parsesModrinthSearchVersionsFacetsAndBaseMcVersions() throws Exception {
        assertEquals("1.21.4", ContentManager.extractBaseMcVersion("fabric-loader-0.16.9-1.21.4"));
        assertEquals("1.21.1", ContentManager.extractBaseMcVersion("quilt-loader-0.27.1-1.21.1"));
        assertEquals("1.20.1", ContentManager.extractBaseMcVersion("forge-1.20.1-47.3.0"));
        assertEquals("1.21.4", ContentManager.extractBaseMcVersion("1.21.4"));

        String facets = ModrinthClient.buildFacetsJson(
                ContentManager.Category.MOD,
                "fabric-loader-0.16.9-1.21.4",
                "fabric"
        );
        assertEquals("[[\"project_type:mod\"],[\"versions:1.21.4\"],[\"categories:fabric\"]]", facets);

        String searchJson = "{\"hits\":[{"
                + "\"project_id\":\"AANobbMI\","
                + "\"slug\":\"sodium\","
                + "\"title\":\"Sodium\","
                + "\"description\":\"Fast renderer mod\","
                + "\"author\":\"jellysquid3\","
                + "\"icon_url\":\"https://cdn.modrinth.com/data/AANobbMI/icon.png\","
                + "\"downloads\":12500000,"
                + "\"project_type\":\"mod\","
                + "\"categories\":[\"optimization\",\"fabric\",\"neoforge\"],"
                + "\"versions\":[\"1.20.1\",\"1.21.4\"]"
                + "}]}";
        List<ModrinthClient.ProjectSummary> hits = ModrinthClient.parseSearchResponse(searchJson);
        assertEquals(1, hits.size());
        assertEquals("Sodium", hits.get(0).title);
        assertEquals("https://cdn.modrinth.com/data/AANobbMI/icon.png", hits.get(0).iconUrl);
        assertTrue(hits.get(0).loaders.contains("fabric"));
        assertEquals("12.5M", ModrinthClient.formatDownloads(hits.get(0).downloads));

        String versionsJson = "[{"
                + "\"id\":\"v1\",\"version_number\":\"mc1.21.4-0.6.5\",\"version_type\":\"release\","
                + "\"game_versions\":[\"1.21.4\"],\"loaders\":[\"fabric\"],"
                + "\"files\":["
                + "{\"filename\":\"sodium-sources.zip\",\"url\":\"https://cdn.modrinth.com/data/A/src.zip\",\"size\":100,\"primary\":false,\"hashes\":{\"sha512\":\"aaa\"}},"
                + "{\"filename\":\"sodium-fabric-0.6.5.jar\",\"url\":\"https://cdn.modrinth.com/data/A/sodium.jar\",\"size\":1200000,\"primary\":true,\"hashes\":{\"sha512\":\"bbb\"}},"
                + "{\"filename\":\"evil.jar\",\"url\":\"https://evil.example.com/evil.jar\",\"size\":100,\"primary\":false,\"hashes\":{}}"
                + "]}]";
        List<ModrinthClient.ProjectVersionFile> versions = ModrinthClient.parseVersionsResponse(versionsJson, ".jar");
        assertEquals(1, versions.size());
        assertEquals("sodium-fabric-0.6.5.jar", versions.get(0).filename);
        assertEquals("bbb", versions.get(0).sha512);
    }

    private void expectImportFailure(ContentManager.Category category, String name, byte[] data) {
        try {
            manager.importFromStream(category, name, new ByteArrayInputStream(data));
            fail("Expected import rejection for " + name);
        } catch (IOException expected) {
            // Expected validation error
        }
    }

    private ContentManager.ContentItem findByName(List<ContentManager.ContentItem> list, String name) {
        for (ContentManager.ContentItem item : list) {
            if (name.equals(item.displayName)) return item;
        }
        throw new AssertionError("Missing item: " + name);
    }
}
