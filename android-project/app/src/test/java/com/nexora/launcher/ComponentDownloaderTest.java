package com.nexora.launcher;

import com.nexora.launcher.runtime.ComponentDownloadManager;
import com.nexora.launcher.runtime.ComponentDownloadManifest;
import com.nexora.launcher.runtime.ComponentInstallerManager;
import com.nexora.launcher.runtime.JavaRuntimeManager;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ComponentDownloaderTest {

    private static String sha256Hex(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(data);
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static String readAssetManifestFromDisk() throws IOException {
        File[] candidates = new File[]{
                new File("src/main/assets/components/component_sources.json"),
                new File("app/src/main/assets/components/component_sources.json")
        };
        File chosen = null;
        for (File c : candidates) {
            if (c.exists() && c.isFile()) {
                chosen = c;
                break;
            }
        }
        assertNotNull("component_sources.json must exist in app/src/main/assets/components/", chosen);
        try (FileInputStream fis = new FileInputStream(chosen);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Test
    public void validatesRealComponentSourcesManifestForArm64AndArmv7() throws Exception {
        String json = readAssetManifestFromDisk();
        ComponentDownloadManifest manifest = ComponentDownloadManifest.parse(json);

        Map<String, ComponentDownloadManifest.ManifestComponent> arm64 =
                manifest.resolveForAbi("arm64-v8a", 29);
        assertTrue(arm64.get("java_8").hasVerifiedDownload());
        assertTrue(arm64.get("java_17").hasVerifiedDownload());
        assertTrue(arm64.get("java_21").hasVerifiedDownload());
        assertTrue(arm64.get("java_25").hasVerifiedDownload());
        assertFalse(arm64.get("java_25").mandatory);
        assertTrue(arm64.get("caciocavallo").hasVerifiedDownload());
        assertTrue(arm64.get("lwjgl").hasVerifiedDownload());
        assertTrue(arm64.get("jna").hasVerifiedDownload());
        assertTrue(arm64.get("native_libs").hasVerifiedDownload());
        assertFalse(arm64.get("native_libs").isBlocked());
        assertTrue(arm64.get("native_libs").requiredFiles.contains("libgl4es_114.so"));
        assertTrue(arm64.get("native_libs").requiredFiles.contains("libopenal.so"));
        assertTrue(arm64.get("launcher_components").hasVerifiedDownload());
        assertFalse(arm64.get("launcher_components").isBlocked());
        assertEquals(8, arm64.get("launcher_components").artifacts.size());

        Map<String, ComponentDownloadManifest.ManifestComponent> armv7 =
                manifest.resolveForAbi("armeabi-v7a", 29);
        assertTrue(armv7.get("java_8").hasVerifiedDownload());
        assertTrue(armv7.get("java_17").hasVerifiedDownload());
        assertTrue(armv7.get("java_21").hasVerifiedDownload());
        assertTrue(armv7.get("java_21").mandatory);
        assertTrue(armv7.get("java_21").downloadUrl.contains("jre21-android-arm.tar.xz"));
        assertFalse("ARMv7 Java 21 must never use ARM64 URL", armv7.get("java_21").downloadUrl.contains("arm64"));
        assertTrue(armv7.get("java_21").requiredFiles.contains("lib/client/libjvm.so"));
        assertTrue(armv7.get("java_25").hasVerifiedDownload());
        assertFalse("Java 25 must stay optional on ARMv7", armv7.get("java_25").mandatory);
        assertTrue(armv7.get("java_25").downloadUrl.contains("jre25-android-arm.tar.xz"));
        assertFalse("ARMv7 Java 25 must never use ARM64 URL", armv7.get("java_25").downloadUrl.contains("arm64"));
        assertTrue("Verified ARMv7 Java 25 ships server VM", armv7.get("java_25").requiredFiles.contains("lib/server/libjvm.so"));
        assertTrue(armv7.get("jna").hasVerifiedDownload());
        assertTrue(armv7.get("jna").requiredFiles.contains("jni/armeabi-v7a/libjnidispatch.so"));
        assertTrue(armv7.get("native_libs").hasVerifiedDownload());
        assertFalse(armv7.get("native_libs").isBlocked());
        for (ComponentDownloadManifest.ArtifactEntry art : armv7.get("native_libs").artifacts) {
            assertFalse("ARMv7 native lib must never use arm64 URL: " + art.downloadUrl,
                    art.downloadUrl.contains("arm64-v8a"));
        }
        assertTrue(armv7.get("launcher_components").hasVerifiedDownload());
        assertFalse(armv7.get("launcher_components").isBlocked());
    }

    @Test
    public void validatesSeparatePerAbiManifestsAndDependencies() throws Exception {
        assertEquals("arm64-v8a.json", ComponentDownloadManifest.manifestFileForAbi("arm64-v8a"));
        assertEquals("armeabi-v7a.json", ComponentDownloadManifest.manifestFileForAbi("armeabi-v7a"));

        for (String abi : new String[]{"arm64-v8a", "armeabi-v7a"}) {
            String fileName = ComponentDownloadManifest.manifestFileForAbi(abi);
            File[] candidates = new File[]{
                    new File("src/main/assets/components/" + fileName),
                    new File("app/src/main/assets/components/" + fileName)
            };
            File chosen = null;
            for (File c : candidates) {
                if (c.exists() && c.isFile()) {
                    chosen = c;
                    break;
                }
            }
            assertNotNull(fileName + " must exist in app/src/main/assets/components/", chosen);
            String json;
            try (FileInputStream fis = new FileInputStream(chosen);
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = fis.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                json = new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
            ComponentDownloadManifest manifest = ComponentDownloadManifest.parse(json);
            assertEquals(abi, manifest.getTargetAbi());
            Map<String, ComponentDownloadManifest.ManifestComponent> resolved = manifest.resolveForAbi(abi, 21);
            assertEquals(9, resolved.size());
            assertTrue(resolved.get("lwjgl").dependencies.contains("native_libs"));
            assertTrue(resolved.get("launcher_components").dependencies.contains("java_17"));
            for (ComponentDownloadManifest.ManifestComponent comp : resolved.values()) {
                assertTrue(comp.id + " must have verified download for " + abi, comp.hasVerifiedDownload());
                assertNotNull(comp.dependencies);
                for (ComponentDownloadManifest.ArtifactEntry art : comp.getVerifiedArtifacts()) {
                    if ("armeabi-v7a".equals(abi)) {
                        assertFalse("ARMv7 manifest must never contain arm64 URL: " + art.downloadUrl,
                                art.downloadUrl.contains("arm64"));
                    } else {
                        assertFalse("ARM64 manifest must never contain android-arm.tar.xz URL: " + art.downloadUrl,
                                art.downloadUrl.contains("android-arm.tar.xz"));
                        assertFalse("ARM64 manifest must never contain armeabi-v7a URL: " + art.downloadUrl,
                                art.downloadUrl.contains("armeabi-v7a"));
                    }
                }
            }
        }
    }

    @Test
    public void blocksHttpAndUntrustedHostsAndPathTraversal() {
        assertTrue(ComponentDownloadManifest.isAllowedHttpsUrl(
                "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre17/jre17-android-arm64.tar.xz"));
        assertTrue(ComponentDownloadManifest.isAllowedHttpsUrl(
                "https://repo1.maven.org/maven2/net/java/dev/jna/jna/5.17.0/jna-5.17.0.aar"));
        assertFalse(ComponentDownloadManifest.isAllowedHttpsUrl(
                "http://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre17/jre17-android-arm64.tar.xz"));
        assertFalse(ComponentDownloadManifest.isAllowedHttpsUrl(
                "https://evil.example.com/fake-jre.tar.xz"));
        assertFalse(ComponentDownloadManifest.isSafeRelativeFileName("../evil.jar"));
        assertFalse(ComponentDownloadManifest.isSafeRelativeFileName("/etc/passwd"));
        assertTrue(ComponentDownloadManifest.isSafeRelativeFileName("caciocavallo17/cacio-tta-1.18-SNAPSHOT.jar"));
    }

    @Test
    public void downloadsResumesVerifiesSha256AndRejectsCorruptPayload() throws Exception {
        byte[] payload = "NEXORA-ANDROID-TEST-ARCHIVE-PAYLOAD-1234567890".getBytes(StandardCharsets.UTF_8);
        String validSha = sha256Hex(payload);
        File tmpDir = new File(System.getProperty("java.io.tmpdir"), "nexora_dl_test_" + System.nanoTime());
        assertTrue(tmpDir.mkdirs());
        try {
            String url = "https://repo1.maven.org/maven2/net/java/dev/jna/jna/5.17.0/test.bin";
            File target = new File(tmpDir, "test.bin");

            // 1. Fresh download succeeds and creates final verified file (removes .part)
            AtomicInteger calls = new AtomicInteger(0);
            OkHttpClient clientOk = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        calls.incrementAndGet();
                        return new Response.Builder()
                                .request(chain.request())
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(ResponseBody.create(payload, MediaType.get("application/octet-stream")))
                                .build();
                    })
                    .build();

            ComponentDownloadManager dm = new ComponentDownloadManager(tmpDir, clientOk, 2);
            ComponentDownloadManager.DownloadRequest req = new ComponentDownloadManager.DownloadRequest(
                    "jna", "JNA", url, target, validSha, payload.length
            );
            assertEquals(ComponentDownloadManager.DownloadOutcome.DOWNLOADED, dm.downloadVerified(req, new AtomicBoolean(false), null));
            assertTrue(target.exists());
            assertFalse(dm.getPartFile(target).exists());

            // 2. Second call skips network completely (already verified)
            assertEquals(ComponentDownloadManager.DownloadOutcome.ALREADY_VERIFIED, dm.downloadVerified(req, new AtomicBoolean(false), null));
            assertEquals(1, calls.get());

            // 3. Resume from .part using HTTP 206 Partial Content
            assertTrue(target.delete());
            int split = 18;
            byte[] firstHalf = Arrays.copyOfRange(payload, 0, split);
            byte[] secondHalf = Arrays.copyOfRange(payload, split, payload.length);
            try (FileOutputStream fos = new FileOutputStream(dm.getPartFile(target))) {
                fos.write(firstHalf);
            }
            AtomicBoolean sawRangeHeader = new AtomicBoolean(false);
            OkHttpClient clientResume = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        if (("bytes=" + split + "-").equals(chain.request().header("Range"))) {
                            sawRangeHeader.set(true);
                        }
                        return new Response.Builder()
                                .request(chain.request())
                                .protocol(Protocol.HTTP_1_1)
                                .code(206)
                                .message("Partial Content")
                                .header("Content-Range", "bytes " + split + "-" + (payload.length - 1) + "/" + payload.length)
                                .header("Content-Length", String.valueOf(secondHalf.length))
                                .body(ResponseBody.create(secondHalf, MediaType.get("application/octet-stream")))
                                .build();
                    })
                    .build();
            ComponentDownloadManager dmResume = new ComponentDownloadManager(tmpDir, clientResume, 2);
            assertEquals(
                    ComponentDownloadManager.DownloadOutcome.RESUMED_AND_COMPLETED,
                    dmResume.downloadVerified(req, new AtomicBoolean(false), null)
            );
            assertTrue(sawRangeHeader.get());
            assertEquals(validSha, ComponentDownloadManager.computeSha256(target));

            // 4. SHA-256 mismatch fails loudly and deletes corrupt .part file
            assertTrue(target.delete());
            String wrongSha = "0000000000000000000000000000000000000000000000000000000000000000";
            ComponentDownloadManager.DownloadRequest badReq = new ComponentDownloadManager.DownloadRequest(
                    "jna", "JNA", url, target, wrongSha, payload.length
            );
            try {
                dm.downloadVerified(badReq, new AtomicBoolean(false), null);
                fail("Expected SecurityException on SHA-256 mismatch");
            } catch (SecurityException expected) {
                assertFalse(target.exists());
                assertFalse(dm.getPartFile(target).exists());
            }
        } finally {
            File[] files = tmpDir.listFiles();
            if (files != null) {
                for (File f : files) f.delete();
            }
            tmpDir.delete();
        }
    }

    @Test
    public void rejectsMismatchedOrMissingContentRangeAndRecoversWithFullRestart() throws Exception {
        byte[] payload = "NEXORA-RANGE-RECOVERY-OFFLINE-TEST-PAYLOAD-987654321".getBytes(StandardCharsets.UTF_8);
        String validSha = sha256Hex(payload);
        String url = "https://repo1.maven.org/maven2/net/java/dev/jna/jna/5.17.0/range.bin";
        File tmpDir = new File(System.getProperty("java.io.tmpdir"), "nexora_range_test_" + System.nanoTime());
        assertTrue(tmpDir.mkdirs());
        try {
            File target = new File(tmpDir, "range.bin");
            ComponentDownloadManager.DownloadRequest req = new ComponentDownloadManager.DownloadRequest(
                    "jna", "JNA", url, target, validSha, payload.length
            );

            // Case A: Server returns HTTP 206 with mismatched Content-Range offset -> wipe .part, restart via 200 OK
            byte[] partial = Arrays.copyOfRange(payload, 0, 12);
            try (FileOutputStream fos = new FileOutputStream(new File(tmpDir, "range.bin.part"))) {
                fos.write(partial);
            }
            AtomicInteger badOffsetCalls = new AtomicInteger(0);
            OkHttpClient clientMismatch = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        int n = badOffsetCalls.incrementAndGet();
                        if (n == 1 && chain.request().header("Range") != null) {
                            return new Response.Builder()
                                    .request(chain.request())
                                    .protocol(Protocol.HTTP_1_1)
                                    .code(206)
                                    .message("Partial Content")
                                    .header("Content-Range", "bytes 0-" + (payload.length - 1) + "/" + payload.length)
                                    .body(ResponseBody.create(payload, MediaType.get("application/octet-stream")))
                                    .build();
                        }
                        return new Response.Builder()
                                .request(chain.request())
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(ResponseBody.create(payload, MediaType.get("application/octet-stream")))
                                .build();
                    })
                    .build();
            ComponentDownloadManager dmMismatch = new ComponentDownloadManager(tmpDir, clientMismatch, 2);
            assertEquals(ComponentDownloadManager.DownloadOutcome.DOWNLOADED, dmMismatch.downloadVerified(req, new AtomicBoolean(false), null));
            assertEquals(2, badOffsetCalls.get());
            assertEquals(validSha, ComponentDownloadManager.computeSha256(target));
            assertFalse(dmMismatch.getPartFile(target).exists());

            // Case B: Server returns HTTP 206 without Content-Range header -> wipe .part, restart via 200 OK
            assertTrue(target.delete());
            try (FileOutputStream fos = new FileOutputStream(new File(tmpDir, "range.bin.part"))) {
                fos.write(partial);
            }
            AtomicInteger missingHeaderCalls = new AtomicInteger(0);
            OkHttpClient clientMissingHeader = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        int n = missingHeaderCalls.incrementAndGet();
                        if (n == 1 && chain.request().header("Range") != null) {
                            byte[] tail = Arrays.copyOfRange(payload, 12, payload.length);
                            return new Response.Builder()
                                    .request(chain.request())
                                    .protocol(Protocol.HTTP_1_1)
                                    .code(206)
                                    .message("Partial Content")
                                    .body(ResponseBody.create(tail, MediaType.get("application/octet-stream")))
                                    .build();
                        }
                        return new Response.Builder()
                                .request(chain.request())
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(ResponseBody.create(payload, MediaType.get("application/octet-stream")))
                                .build();
                    })
                    .build();
            ComponentDownloadManager dmMissing = new ComponentDownloadManager(tmpDir, clientMissingHeader, 2);
            assertEquals(ComponentDownloadManager.DownloadOutcome.DOWNLOADED, dmMissing.downloadVerified(req, new AtomicBoolean(false), null));
            assertEquals(2, missingHeaderCalls.get());
            assertEquals(validSha, ComponentDownloadManager.computeSha256(target));

            // Case C: Server ignores Range header and returns full 200 OK -> overwrite .part cleanly (never append)
            assertTrue(target.delete());
            try (FileOutputStream fos = new FileOutputStream(new File(tmpDir, "range.bin.part"))) {
                fos.write(partial);
            }
            OkHttpClient clientIgnoreRange = new OkHttpClient.Builder()
                    .addInterceptor(chain -> new Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(ResponseBody.create(payload, MediaType.get("application/octet-stream")))
                            .build())
                    .build();
            ComponentDownloadManager dmIgnore = new ComponentDownloadManager(tmpDir, clientIgnoreRange, 2);
            assertEquals(ComponentDownloadManager.DownloadOutcome.DOWNLOADED, dmIgnore.downloadVerified(req, new AtomicBoolean(false), null));
            assertEquals(payload.length, target.length());
            assertEquals(validSha, ComponentDownloadManager.computeSha256(target));
        } finally {
            File[] files = tmpDir.listFiles();
            if (files != null) {
                for (File f : files) f.delete();
            }
            tmpDir.delete();
        }
    }

    @Test
    public void handlesHttp416CorruptTargetTruncatedStreamAndCancelSafely() throws Exception {
        byte[] payload = "NEXORA-416-CORRUPT-TRUNCATED-CANCEL-TEST-0123456789".getBytes(StandardCharsets.UTF_8);
        String validSha = sha256Hex(payload);
        String url = "https://repo1.maven.org/maven2/net/java/dev/jna/jna/5.17.0/edge.bin";
        File tmpDir = new File(System.getProperty("java.io.tmpdir"), "nexora_edge_test_" + System.nanoTime());
        assertTrue(tmpDir.mkdirs());
        try {
            File target = new File(tmpDir, "edge.bin");
            File part = new File(tmpDir, "edge.bin.part");
            ComponentDownloadManager.DownloadRequest req = new ComponentDownloadManager.DownloadRequest(
                    "jna", "JNA", url, target, validSha, payload.length
            );

            // 1. Pre-existing complete valid .part promotes locally without hitting network
            try (FileOutputStream fos = new FileOutputStream(part)) {
                fos.write(payload);
            }
            AtomicInteger zeroCalls = new AtomicInteger(0);
            OkHttpClient clientZero = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        zeroCalls.incrementAndGet();
                        throw new AssertionError("Network must not be called for complete valid .part");
                    })
                    .build();
            ComponentDownloadManager dmZero = new ComponentDownloadManager(tmpDir, clientZero, 1);
            assertEquals(ComponentDownloadManager.DownloadOutcome.RESUMED_AND_COMPLETED, dmZero.downloadVerified(req, new AtomicBoolean(false), null));
            assertEquals(0, zeroCalls.get());
            assertTrue(target.exists());
            assertFalse(part.exists());

            // 2. HTTP 416 with unknown expected size and valid .part promotes cleanly
            assertTrue(target.delete());
            try (FileOutputStream fos = new FileOutputStream(part)) {
                fos.write(payload);
            }
            OkHttpClient client416Valid = new OkHttpClient.Builder()
                    .addInterceptor(chain -> new Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(416)
                            .message("Range Not Satisfiable")
                            .body(ResponseBody.create(new byte[0], MediaType.get("application/octet-stream")))
                            .build())
                    .build();
            ComponentDownloadManager.DownloadRequest unknownSizeReq = new ComponentDownloadManager.DownloadRequest(
                    "jna", "JNA", url, target, validSha, -1L
            );
            ComponentDownloadManager dm416 = new ComponentDownloadManager(tmpDir, client416Valid, 1);
            assertEquals(ComponentDownloadManager.DownloadOutcome.RESUMED_AND_COMPLETED, dm416.downloadVerified(unknownSizeReq, new AtomicBoolean(false), null));
            assertEquals(validSha, ComponentDownloadManager.computeSha256(target));

            // 3. HTTP 416 with corrupt .part deletes it and restarts cleanly via 200 OK
            assertTrue(target.delete());
            try (FileOutputStream fos = new FileOutputStream(part)) {
                fos.write("CORRUPT-DATA-BYTES".getBytes(StandardCharsets.UTF_8));
            }
            AtomicInteger retry416Calls = new AtomicInteger(0);
            OkHttpClient client416Corrupt = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        int n = retry416Calls.incrementAndGet();
                        if (n == 1) {
                            return new Response.Builder()
                                    .request(chain.request())
                                    .protocol(Protocol.HTTP_1_1)
                                    .code(416)
                                    .message("Range Not Satisfiable")
                                    .body(ResponseBody.create(new byte[0], MediaType.get("application/octet-stream")))
                                    .build();
                        }
                        return new Response.Builder()
                                .request(chain.request())
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(ResponseBody.create(payload, MediaType.get("application/octet-stream")))
                                .build();
                    })
                    .build();
            ComponentDownloadManager dm416Corrupt = new ComponentDownloadManager(tmpDir, client416Corrupt, 1);
            assertEquals(ComponentDownloadManager.DownloadOutcome.DOWNLOADED, dm416Corrupt.downloadVerified(unknownSizeReq, new AtomicBoolean(false), null));
            assertEquals(2, retry416Calls.get());
            assertEquals(validSha, ComponentDownloadManager.computeSha256(target));

            // 4. Truncated stream throws IOException, preserves .part, and never creates final file
            assertTrue(target.delete());
            byte[] truncated = Arrays.copyOfRange(payload, 0, 10);
            OkHttpClient clientTruncated = new OkHttpClient.Builder()
                    .addInterceptor(chain -> new Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(ResponseBody.create(truncated, MediaType.get("application/octet-stream")))
                            .build())
                    .build();
            ComponentDownloadManager dmTruncated = new ComponentDownloadManager(tmpDir, clientTruncated, 1);
            try {
                dmTruncated.downloadVerified(req, new AtomicBoolean(false), null);
                fail("Expected IOException on truncated download");
            } catch (IOException expected) {
                assertFalse(target.exists());
                assertTrue(part.exists());
                assertEquals(10L, part.length());
            }

            // 5. Corrupt existing final file is deleted and re-downloaded cleanly
            part.delete();
            try (FileOutputStream fos = new FileOutputStream(target)) {
                fos.write("BAD-FINAL".getBytes(StandardCharsets.UTF_8));
            }
            OkHttpClient clientOk = new OkHttpClient.Builder()
                    .addInterceptor(chain -> new Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(ResponseBody.create(payload, MediaType.get("application/octet-stream")))
                            .build())
                    .build();
            ComponentDownloadManager dmRepair = new ComponentDownloadManager(tmpDir, clientOk, 1);
            assertEquals(ComponentDownloadManager.DownloadOutcome.DOWNLOADED, dmRepair.downloadVerified(req, new AtomicBoolean(false), null));
            assertEquals(validSha, ComponentDownloadManager.computeSha256(target));

            // 6. Cooperative cancellation stops cleanly without creating final file
            assertTrue(target.delete());
            AtomicBoolean cancelled = new AtomicBoolean(true);
            try {
                dmRepair.downloadVerified(req, cancelled, null);
                fail("Expected DownloadCancelledException");
            } catch (ComponentDownloadManager.DownloadCancelledException expected) {
                assertFalse(target.exists());
            }
        } finally {
            File[] files = tmpDir.listFiles();
            if (files != null) {
                for (File f : files) f.delete();
            }
            tmpDir.delete();
        }
    }

    @Test
    public void verifiesJdk8AndArmv7CatalogContracts() {
        List<String> jdk8Arm64 = Arrays.asList(JavaRuntimeManager.getRequiredRuntimeFiles(8, "arm64-v8a"));
        assertTrue(jdk8Arm64.contains("lib/aarch64/jli/libjli.so"));
        assertTrue(jdk8Arm64.contains("lib/aarch64/server/libjvm.so"));

        List<String> jdk8Armv7 = Arrays.asList(JavaRuntimeManager.getRequiredRuntimeFiles(8, "armeabi-v7a"));
        assertTrue(jdk8Armv7.contains("lib/aarch32/jli/libjli.so"));
        assertTrue(jdk8Armv7.contains("lib/aarch32/client/libjvm.so"));

        List<String> jdk25Armv7 = Arrays.asList(JavaRuntimeManager.getRequiredRuntimeFiles(25, "armeabi-v7a"));
        assertTrue(jdk25Armv7.contains("bin/java"));
        assertTrue(jdk25Armv7.contains("lib/libjli.so"));
        assertTrue(jdk25Armv7.contains("lib/server/libjvm.so"));

        List<ComponentInstallerManager.ComponentSpec> armv7 =
                ComponentInstallerManager.buildCatalogForAbi("armeabi-v7a");
        for (ComponentInstallerManager.ComponentSpec spec : armv7) {
            if ("java_21".equals(spec.id)) {
                assertTrue("Java 21 is supported on ARMv7 via verified ELF32 build", spec.supportedOnAbi);
                assertTrue("Java 21 is mandatory on ARMv7", spec.mandatory);
            } else if ("java_25".equals(spec.id)) {
                assertTrue("Java 25 is supported on ARMv7 via verified ELF32 build", spec.supportedOnAbi);
                assertFalse("Java 25 must stay optional on ARMv7", spec.mandatory);
            }
        }
    }

    @Test
    public void verifiesElfAbiHeaderGuard() throws Exception {
        File tmpDir = new File(System.getProperty("java.io.tmpdir"), "nexora_elf_test_" + System.nanoTime());
        assertTrue(tmpDir.mkdirs());
        try {
            File arm64Elf = new File(tmpDir, "libtest64.so");
            byte[] h64 = new byte[20];
            h64[0] = 0x7f; h64[1] = 'E'; h64[2] = 'L'; h64[3] = 'F';
            h64[4] = 2; // ELF64
            h64[5] = 1; // little-endian
            h64[18] = (byte) 183; h64[19] = 0; // EM_AARCH64
            try (FileOutputStream fos = new FileOutputStream(arm64Elf)) {
                fos.write(h64);
            }

            File armv7Elf = new File(tmpDir, "libtest32.so");
            byte[] h32 = new byte[20];
            h32[0] = 0x7f; h32[1] = 'E'; h32[2] = 'L'; h32[3] = 'F';
            h32[4] = 1; // ELF32
            h32[5] = 1; // little-endian
            h32[18] = 40; h32[19] = 0; // EM_ARM
            try (FileOutputStream fos = new FileOutputStream(armv7Elf)) {
                fos.write(h32);
            }

            ComponentInstallerManager.verifyElfAbiOrFail(arm64Elf, "arm64-v8a");
            ComponentInstallerManager.verifyElfAbiOrFail(armv7Elf, "armeabi-v7a");

            try {
                ComponentInstallerManager.verifyElfAbiOrFail(arm64Elf, "armeabi-v7a");
                fail("ARM64 ELF must be rejected on ARMv7");
            } catch (SecurityException expected) {
                // expected
            }

            try {
                ComponentInstallerManager.verifyElfAbiOrFail(armv7Elf, "arm64-v8a");
                fail("ARMv7 ELF must be rejected on ARM64");
            } catch (SecurityException expected) {
                // expected
            }

            File notElf = new File(tmpDir, "libcorrupt.so");
            try (FileOutputStream fos = new FileOutputStream(notElf)) {
                fos.write("NOT-AN-ELF-FILE-DATA".getBytes(StandardCharsets.UTF_8));
            }
            try {
                ComponentInstallerManager.verifyElfAbiOrFail(notElf, "armeabi-v7a");
                fail("Non-ELF binary must be rejected");
            } catch (SecurityException expected) {
                // expected
            }
        } finally {
            File[] files = tmpDir.listFiles();
            if (files != null) {
                for (File f : files) f.delete();
            }
            tmpDir.delete();
        }
    }

    @Test
    public void verifiesArmv7LiblwjglNanovgManifestChecksumAndAbi() throws Exception {
        final String expectedNanovgSha = "f6b46fffb9f317d6ab523b1485ea79707b536ad0565b3d42f82285b5da728f3c";
        final long expectedNanovgSize = 350996L;
        final String expectedNanovgUrl = "https://raw.githubusercontent.com/PojavLauncherTeam/PojavLauncher/gladiolus/app_pojavlauncher/src/main/jniLibs/armeabi-v7a/liblwjgl_nanovg.so";

        String[] manifestFiles = new String[]{"armeabi-v7a.json", "component_sources.json"};
        for (String name : manifestFiles) {
            File[] candidates = new File[]{
                    new File("src/main/assets/components/" + name),
                    new File("app/src/main/assets/components/" + name)
            };
            File chosen = null;
            for (File c : candidates) {
                if (c.exists() && c.isFile()) {
                    chosen = c;
                    break;
                }
            }
            assertNotNull(name + " must exist", chosen);
            String json;
            try (FileInputStream fis = new FileInputStream(chosen);
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = fis.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                json = new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
            ComponentDownloadManifest manifest = ComponentDownloadManifest.parse(json);
            Map<String, ComponentDownloadManifest.ManifestComponent> armv7 =
                    manifest.resolveForAbi("armeabi-v7a", 21);
            ComponentDownloadManifest.ManifestComponent nativeLibs = armv7.get("native_libs");
            assertNotNull("native_libs must exist for armeabi-v7a in " + name, nativeLibs);
            ComponentDownloadManifest.ArtifactEntry nanovg = null;
            for (ComponentDownloadManifest.ArtifactEntry art : nativeLibs.getVerifiedArtifacts()) {
                if ("liblwjgl_nanovg.so".equals(art.fileName)) {
                    nanovg = art;
                    break;
                }
            }
            assertNotNull("liblwjgl_nanovg.so must be listed in " + name, nanovg);
            assertEquals("ARMv7 liblwjgl_nanovg.so URL mismatch in " + name, expectedNanovgUrl, nanovg.downloadUrl);
            assertEquals("ARMv7 liblwjgl_nanovg.so SHA-256 mismatch in " + name, expectedNanovgSha, nanovg.sha256);
            assertEquals("ARMv7 liblwjgl_nanovg.so size mismatch in " + name, expectedNanovgSize, nanovg.sizeBytes);
        }
    }

    @Test
    public void recoversFromCorruptPartialResumeAndCleansOnlyCorruptCache() throws Exception {
        byte[] validNanovg = "ELF32-VALID-NANOVG-PAYLOAD-0123456789ABCDEF".getBytes(StandardCharsets.UTF_8);
        String validNanovgSha = sha256Hex(validNanovg);
        byte[] validStb = "ELF32-VALID-STB-PAYLOAD-ZYXWVUTSRQ".getBytes(StandardCharsets.UTF_8);
        String validStbSha = sha256Hex(validStb);

        File tmpDir = new File(System.getProperty("java.io.tmpdir"), "nexora_cache_test_" + System.nanoTime());
        assertTrue(tmpDir.mkdirs());
        try {
            String nanovgUrl = "https://raw.githubusercontent.com/PojavLauncherTeam/PojavLauncher/gladiolus/app_pojavlauncher/src/main/jniLibs/armeabi-v7a/liblwjgl_nanovg.so";
            String stbUrl = "https://raw.githubusercontent.com/PojavLauncherTeam/PojavLauncher/gladiolus/app_pojavlauncher/src/main/jniLibs/armeabi-v7a/liblwjgl_stb.so";
            File nanovgTarget = new File(tmpDir, "liblwjgl_nanovg.so");
            File stbTarget = new File(tmpDir, "liblwjgl_stb.so");
            File nanovgPart = new File(tmpDir, "liblwjgl_nanovg.so.part");

            // 1. Corrupt partial .part resumed via HTTP 206 -> SHA mismatch -> wipes .part -> auto clean HTTP 200 retry succeeds
            byte[] corruptHead = "XXXXXXXXXXXX".getBytes(StandardCharsets.UTF_8); // 12 bytes
            try (FileOutputStream fos = new FileOutputStream(nanovgPart)) {
                fos.write(corruptHead);
            }
            AtomicInteger resumeCalls = new AtomicInteger(0);
            OkHttpClient clientCorruptResume = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        int n = resumeCalls.incrementAndGet();
                        if (n == 1 && chain.request().header("Range") != null) {
                            byte[] tail = Arrays.copyOfRange(validNanovg, 12, validNanovg.length);
                            return new Response.Builder()
                                    .request(chain.request())
                                    .protocol(Protocol.HTTP_1_1)
                                    .code(206)
                                    .message("Partial Content")
                                    .header("Content-Range", "bytes 12-" + (validNanovg.length - 1) + "/" + validNanovg.length)
                                    .header("Content-Length", String.valueOf(tail.length))
                                    .body(ResponseBody.create(tail, MediaType.get("application/octet-stream")))
                                    .build();
                        }
                        return new Response.Builder()
                                .request(chain.request())
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(ResponseBody.create(validNanovg, MediaType.get("application/octet-stream")))
                                .build();
                    })
                    .build();
            ComponentDownloadManager dm = new ComponentDownloadManager(tmpDir, clientCorruptResume, 1);
            ComponentDownloadManager.DownloadRequest nanovgReq = new ComponentDownloadManager.DownloadRequest(
                    "native_libs", "Native Libraries", nanovgUrl, nanovgTarget, validNanovgSha, validNanovg.length
            );
            assertEquals(ComponentDownloadManager.DownloadOutcome.DOWNLOADED,
                    dm.downloadVerified(nanovgReq, new AtomicBoolean(false), null));
            assertEquals(2, resumeCalls.get());
            assertTrue(nanovgTarget.exists());
            assertFalse(nanovgPart.exists());
            assertEquals(validNanovgSha, ComponentDownloadManager.computeSha256(nanovgTarget));

            // 2. Selective cache repair: corrupt nanovg + stale .part wiped, valid sibling stb untouched
            try (FileOutputStream fos = new FileOutputStream(stbTarget)) {
                fos.write(validStb);
            }
            try (FileOutputStream fos = new FileOutputStream(nanovgTarget)) {
                fos.write("CORRUPT-CACHED-NANOVG".getBytes(StandardCharsets.UTF_8));
            }
            try (FileOutputStream fos = new FileOutputStream(nanovgPart)) {
                fos.write("STALE-PART".getBytes(StandardCharsets.UTF_8));
            }
            AtomicInteger stbCalls = new AtomicInteger(0);
            OkHttpClient clientSelective = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        if (chain.request().url().toString().contains("stb")) {
                            stbCalls.incrementAndGet();
                            throw new AssertionError("Valid sibling liblwjgl_stb.so must not be re-downloaded");
                        }
                        return new Response.Builder()
                                .request(chain.request())
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(ResponseBody.create(validNanovg, MediaType.get("application/octet-stream")))
                                .build();
                    })
                    .build();
            ComponentDownloadManager dmSelective = new ComponentDownloadManager(tmpDir, clientSelective, 1);
            ComponentDownloadManager.DownloadRequest stbReq = new ComponentDownloadManager.DownloadRequest(
                    "native_libs", "Native Libraries", stbUrl, stbTarget, validStbSha, validStb.length
            );
            assertEquals(ComponentDownloadManager.DownloadOutcome.ALREADY_VERIFIED,
                    dmSelective.downloadVerified(stbReq, new AtomicBoolean(false), null));
            assertEquals(0, stbCalls.get());
            assertEquals(ComponentDownloadManager.DownloadOutcome.DOWNLOADED,
                    dmSelective.downloadVerified(nanovgReq, new AtomicBoolean(false), null));
            assertFalse(nanovgPart.exists());
            assertEquals(validNanovgSha, ComponentDownloadManager.computeSha256(nanovgTarget));
            assertEquals(validStbSha, ComponentDownloadManager.computeSha256(stbTarget));

            // 3. Atomic failure: bad checksum reports filename, deletes .part, never touches final target
            assertTrue(nanovgTarget.delete());
            String wrongSha = "0000000000000000000000000000000000000000000000000000000000000000";
            ComponentDownloadManager.DownloadRequest badReq = new ComponentDownloadManager.DownloadRequest(
                    "native_libs", "Native Libraries", nanovgUrl, nanovgTarget, wrongSha, validNanovg.length
            );
            try {
                dmSelective.downloadVerified(badReq, new AtomicBoolean(false), null);
                fail("Expected SecurityException for mismatched SHA-256");
            } catch (SecurityException expected) {
                assertTrue(expected.getMessage().contains("liblwjgl_nanovg.so"));
                assertFalse(nanovgTarget.exists());
                assertFalse(nanovgPart.exists());
                assertFalse(new File(tmpDir, "liblwjgl_nanovg.so.mvtmp").exists());
            }
        } finally {
            File[] files = tmpDir.listFiles();
            if (files != null) {
                for (File f : files) f.delete();
            }
            tmpDir.delete();
        }
    }
}
