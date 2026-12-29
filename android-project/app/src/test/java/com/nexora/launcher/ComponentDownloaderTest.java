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
        assertTrue(arm64.get("native_libs").isBlocked());
        assertTrue(arm64.get("launcher_components").isBlocked());

        Map<String, ComponentDownloadManifest.ManifestComponent> armv7 =
                manifest.resolveForAbi("armeabi-v7a", 29);
        assertTrue(armv7.get("java_8").hasVerifiedDownload());
        assertTrue(armv7.get("java_17").hasVerifiedDownload());
        assertFalse("Java 21 must not be listed for ARMv7", armv7.containsKey("java_21"));
        assertFalse("Java 25 must not be listed for ARMv7", armv7.containsKey("java_25"));
        assertTrue(armv7.get("jna").hasVerifiedDownload());
        assertTrue(armv7.get("jna").requiredFiles.contains("jni/armeabi-v7a/libjnidispatch.so"));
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
    public void verifiesJdk8AndArmv7CatalogContracts() {
        List<String> jdk8Arm64 = Arrays.asList(JavaRuntimeManager.getRequiredRuntimeFiles(8, "arm64-v8a"));
        assertTrue(jdk8Arm64.contains("lib/aarch64/jli/libjli.so"));
        assertTrue(jdk8Arm64.contains("lib/aarch64/server/libjvm.so"));

        List<String> jdk8Armv7 = Arrays.asList(JavaRuntimeManager.getRequiredRuntimeFiles(8, "armeabi-v7a"));
        assertTrue(jdk8Armv7.contains("lib/aarch32/jli/libjli.so"));
        assertTrue(jdk8Armv7.contains("lib/aarch32/client/libjvm.so"));

        List<ComponentInstallerManager.ComponentSpec> armv7 =
                ComponentInstallerManager.buildCatalogForAbi("armeabi-v7a");
        for (ComponentInstallerManager.ComponentSpec spec : armv7) {
            if ("java_21".equals(spec.id) || "java_25".equals(spec.id)) {
                assertFalse("Java " + spec.javaMajor + " must not be mandatory on ARMv7", spec.mandatory);
                assertFalse("Java " + spec.javaMajor + " must not be supported on ARMv7", spec.supportedOnAbi);
            }
        }
    }
}
