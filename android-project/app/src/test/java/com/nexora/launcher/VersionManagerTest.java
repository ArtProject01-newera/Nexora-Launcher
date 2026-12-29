package com.nexora.launcher;

import com.google.gson.JsonParser;
import com.google.gson.JsonObject;
import com.nexora.launcher.minecraft.MinecraftInstaller;
import com.nexora.launcher.minecraft.MinecraftRuleEvaluator;
import com.nexora.launcher.minecraft.ResumableDownloader;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class VersionManagerTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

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

    @Test
    public void validatesSha1HexAndContentRangeStrictly() {
        String validSha = "0123456789abcdef0123456789abcdef01234567";
        assertTrue(ResumableDownloader.isValidSha1Hex(validSha));
        assertTrue(ResumableDownloader.isValidSha1Hex(validSha.toUpperCase(Locale.US)));
        assertFalse(ResumableDownloader.isValidSha1Hex(""));
        assertFalse(ResumableDownloader.isValidSha1Hex("not-a-sha1"));
        assertFalse(ResumableDownloader.isValidSha1Hex("0123456789abcdef"));

        assertTrue(ResumableDownloader.isValidContentRange("bytes 100-199/200", 100L, 200L));
        assertTrue(ResumableDownloader.isValidContentRange("bytes 100-199/*", 100L, -1L));
        assertFalse(ResumableDownloader.isValidContentRange("bytes 0-199/200", 100L, 200L));
        assertFalse(ResumableDownloader.isValidContentRange("bytes 100-200/200", 100L, 200L));
        assertFalse(ResumableDownloader.isValidContentRange("bytes 100-199/250", 100L, 200L));
        assertFalse(ResumableDownloader.isValidContentRange(null, 100L, 200L));
        assertFalse(ResumableDownloader.isValidContentRange("items 100-199/200", 100L, 200L));
    }

    @Test
    public void computesExponentialBackoff() {
        assertEquals(500L, ResumableDownloader.computeBackoffMs(1, 500L));
        assertEquals(1000L, ResumableDownloader.computeBackoffMs(2, 500L));
        assertEquals(2000L, ResumableDownloader.computeBackoffMs(3, 500L));
        assertEquals(0L, ResumableDownloader.computeBackoffMs(1, 0L));
    }

    @Test
    public void rejectsMissingExpectedSha1() throws Exception {
        ResumableDownloader dl = new ResumableDownloader(new OkHttpClient(), ResumableDownloader.OFFICIAL_MOJANG_POLICY, 3, 0L);
        File target = new File(tmp.getRoot(), "lib-test.jar");
        try {
            dl.downloadVerified("https://libraries.minecraft.net/test/lib-test.jar", target, "", 10L, null, null);
            fail("Expected IOException when expected SHA-1 is missing");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().toLowerCase(Locale.US).contains("sha-1"));
        }
        assertFalse(target.exists());
    }

    @Test
    public void retriesThreeTimesDeletesCorruptPartAndReportsSha1Details() throws Exception {
        byte[] badBytes = "corrupted-payload".getBytes(StandardCharsets.UTF_8);
        byte[] goodBytes = "official-payload-content".getBytes(StandardCharsets.UTF_8);
        String expectedSha = sha1Hex(goodBytes);
        String actualBadSha = sha1Hex(badBytes);
        AtomicInteger calls = new AtomicInteger(0);

        OkHttpClient client = new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    calls.incrementAndGet();
                    Request req = chain.request();
                    return new Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(ResponseBody.create(badBytes, MediaType.get("application/octet-stream")))
                            .build();
                })
                .build();

        ResumableDownloader dl = new ResumableDownloader(client, ResumableDownloader.OFFICIAL_MOJANG_POLICY, 3, 0L);
        File target = new File(tmp.getRoot(), "broken-lib.jar");
        File part = new File(tmp.getRoot(), "broken-lib.jar.part");

        try {
            dl.downloadVerified(
                    "https://libraries.minecraft.net/test/broken-lib.jar",
                    target,
                    expectedSha,
                    badBytes.length,
                    null,
                    null
            );
            fail("Expected Sha1MismatchException");
        } catch (ResumableDownloader.Sha1MismatchException ex) {
            assertEquals("broken-lib.jar", ex.fileName);
            assertEquals(expectedSha, ex.expectedSha1);
            assertEquals(actualBadSha, ex.actualSha1);
            assertEquals(3, ex.attempts);
        }
        assertEquals(3, calls.get());
        assertFalse("Corrupt target must never be saved", target.exists());
        assertFalse("Corrupt .part temp file must be deleted", part.exists());
    }

    @Test
    public void resetsToFreshDownloadWhenResumeContentRangeIsInvalid() throws Exception {
        byte[] fullBytes = "0123456789ABCDEFGHIJ".getBytes(StandardCharsets.UTF_8);
        String expectedSha = sha1Hex(fullBytes);
        List<String> rangeHeaders = new ArrayList<>();

        OkHttpClient client = new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    Request req = chain.request();
                    String range = req.header("Range");
                    rangeHeaders.add(range);
                    if (range != null) {
                        // Return invalid Content-Range to simulate broken resume proxy
                        return new Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(206)
                                .message("Partial Content")
                                .header("Content-Range", "bytes 0-9/20")
                                .body(ResponseBody.create(Arrays.copyOfRange(fullBytes, 0, 10), MediaType.get("application/octet-stream")))
                                .build();
                    }
                    return new Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(ResponseBody.create(fullBytes, MediaType.get("application/octet-stream")))
                            .build();
                })
                .build();

        File target = new File(tmp.getRoot(), "resume-fallback.jar");
        File part = new File(tmp.getRoot(), "resume-fallback.jar.part");
        try (FileOutputStream fos = new FileOutputStream(part)) {
            fos.write(Arrays.copyOfRange(fullBytes, 0, 10));
        }

        ResumableDownloader dl = new ResumableDownloader(client, ResumableDownloader.OFFICIAL_MOJANG_POLICY, 3, 0L);
        ResumableDownloader.Outcome outcome = dl.downloadVerified(
                "https://libraries.minecraft.net/test/resume-fallback.jar",
                target,
                expectedSha,
                fullBytes.length,
                null,
                null
        );

        assertEquals(ResumableDownloader.Outcome.DOWNLOADED, outcome);
        assertEquals(2, rangeHeaders.size());
        assertEquals("bytes=10-", rangeHeaders.get(0));
        assertEquals(null, rangeHeaders.get(1));
        assertTrue(target.exists());
        assertFalse(part.exists());
        assertEquals(expectedSha, ResumableDownloader.computeSha1(target));
    }

    @Test
    public void resumesWithValidContentRangeAndVerifiesSha1() throws Exception {
        byte[] fullBytes = "ABCDEFGHIJ0123456789".getBytes(StandardCharsets.UTF_8);
        String expectedSha = sha1Hex(fullBytes);
        byte[] tail = Arrays.copyOfRange(fullBytes, 10, fullBytes.length);

        OkHttpClient client = new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    Request req = chain.request();
                    assertEquals("bytes=10-", req.header("Range"));
                    assertEquals("identity", req.header("Accept-Encoding"));
                    return new Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .header("Content-Range", "bytes 10-19/20")
                            .body(ResponseBody.create(tail, MediaType.get("application/octet-stream")))
                            .build();
                })
                .build();

        File target = new File(tmp.getRoot(), "valid-resume.jar");
        File part = new File(tmp.getRoot(), "valid-resume.jar.part");
        try (FileOutputStream fos = new FileOutputStream(part)) {
            fos.write(Arrays.copyOfRange(fullBytes, 0, 10));
        }

        ResumableDownloader dl = new ResumableDownloader(client, ResumableDownloader.OFFICIAL_MOJANG_POLICY, 3, 0L);
        ResumableDownloader.Outcome outcome = dl.downloadVerified(
                "https://libraries.minecraft.net/test/valid-resume.jar",
                target,
                expectedSha,
                fullBytes.length,
                null,
                null
        );

        assertEquals(ResumableDownloader.Outcome.RESUMED_AND_COMPLETED, outcome);
        assertTrue(target.exists());
        assertFalse(part.exists());
        assertEquals(expectedSha, ResumableDownloader.computeSha1(target));
    }

    private static String sha1Hex(byte[] bytes) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest(bytes)) {
            sb.append(String.format(Locale.US, "%02x", b));
        }
        return sb.toString();
    }
}
