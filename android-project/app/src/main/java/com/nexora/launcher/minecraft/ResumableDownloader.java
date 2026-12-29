package com.nexora.launcher.minecraft;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Official-host-only HTTPS downloader with:
 * - Immediate SHA-1 cache skip (never re-downloads verified files).
 * - Real HTTP Range resume via .part temporary files.
 * - Mandatory SHA-1 integrity verification before atomic rename.
 * - Cooperative cancellation preserving partial progress for later resume.
 */
public class ResumableDownloader {

    public enum Outcome {
        SKIPPED_CACHED,
        DOWNLOADED,
        RESUMED_AND_COMPLETED
    }

    public interface ByteProgressListener {
        void onBytes(long bytesReceived, long totalExpected);
    }

    private static final Set<String> ALLOWED_HOSTS = new HashSet<>(Arrays.asList(
            "piston-meta.mojang.com",
            "piston-data.mojang.com",
            "launchermeta.mojang.com",
            "launcher.mojang.com",
            "libraries.minecraft.net",
            "resources.download.minecraft.net"
    ));

    private final OkHttpClient client;

    public ResumableDownloader() {
        this.client = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(false)
                .build();
    }

    public static boolean isOfficialMojangUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            URI uri = URI.create(rawUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            return host != null && ALLOWED_HOSTS.contains(host.toLowerCase());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public Outcome downloadVerified(
            String url,
            File target,
            String expectedSha1,
            long expectedSize,
            AtomicBoolean cancelFlag,
            ByteProgressListener byteListener
    ) throws IOException {
        return downloadVerifiedInternal(url, target, expectedSha1, expectedSize, cancelFlag, byteListener, true);
    }

    private Outcome downloadVerifiedInternal(
            String url,
            File target,
            String expectedSha1,
            long expectedSize,
            AtomicBoolean cancelFlag,
            ByteProgressListener byteListener,
            boolean allow416Retry
    ) throws IOException {
        if (!isOfficialMojangUrl(url)) {
            throw new SecurityException("Blocked unofficial download host: " + url);
        }
        if (cancelFlag != null && cancelFlag.get()) {
            throw new InterruptedIOExceptionWrapper("Download cancelled.");
        }

        // 1. Skip immediately if already downloaded and SHA-1 verified
        if (target.exists() && target.isFile()) {
            if (expectedSha1 == null || expectedSha1.isEmpty()
                    || expectedSha1.equalsIgnoreCase(computeSha1(target))) {
                return Outcome.SKIPPED_CACHED;
            }
            // Existing target is corrupt — remove and re-fetch
            //noinspection ResultOfMethodCallIgnored
            target.delete();
        }

        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }

        File partFile = new File(parent, target.getName() + ".part");
        long existingBytes = partFile.exists() ? partFile.length() : 0L;
        if (expectedSize > 0 && existingBytes > expectedSize) {
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
            existingBytes = 0L;
        }

        Request.Builder reqBuilder = new Request.Builder().url(url).get();
        boolean attemptingResume = existingBytes > 0L;
        if (attemptingResume) {
            reqBuilder.header("Range", "bytes=" + existingBytes + "-");
        }

        try (Response response = client.newCall(reqBuilder.build()).execute()) {
            int code = response.code();
            boolean append = false;

            if (code == 416 && partFile.exists()) {
                // Range not satisfiable — verify if .part is already complete
                if (expectedSha1 != null && !expectedSha1.isEmpty()
                        && expectedSha1.equalsIgnoreCase(computeSha1(partFile))) {
                    atomicMove(partFile, target);
                    return Outcome.RESUMED_AND_COMPLETED;
                }
                if (!allow416Retry) {
                    throw new IOException("Server repeatedly returned HTTP 416 for " + url);
                }
                // Otherwise discard corrupt partial file and restart cleanly once
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                return downloadVerifiedInternal(url, target, expectedSha1, expectedSize, cancelFlag, byteListener, false);
            }

            if (code == 206 && attemptingResume) {
                append = true;
            } else if (code == 200) {
                append = false;
                existingBytes = 0L;
            } else {
                throw new IOException("Download failed (" + url + "): HTTP " + code);
            }

            if (response.body() == null) {
                throw new IOException("Empty response body for " + url);
            }

            long totalExpected = expectedSize > 0
                    ? expectedSize
                    : existingBytes + Math.max(0L, response.body().contentLength());
            long written = existingBytes;

            try (InputStream in = response.body().byteStream();
                 FileOutputStream out = new FileOutputStream(partFile, append)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancelFlag != null && cancelFlag.get()) {
                        // Keep .part file on disk so next run resumes cleanly!
                        throw new InterruptedIOExceptionWrapper("Download paused/cancelled.");
                    }
                    out.write(buf, 0, n);
                    written += n;
                    if (byteListener != null) {
                        byteListener.onBytes(written, totalExpected);
                    }
                }
            }

            if (expectedSha1 != null && !expectedSha1.isEmpty()) {
                String actualSha1 = computeSha1(partFile);
                if (!expectedSha1.equalsIgnoreCase(actualSha1)) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                    throw new IOException(
                            "SHA-1 verification failed for " + target.getName()
                                    + " (expected " + expectedSha1 + ", got " + actualSha1 + ")"
                    );
                }
            }

            atomicMove(partFile, target);
            return append ? Outcome.RESUMED_AND_COMPLETED : Outcome.DOWNLOADED;
        }
    }

    private void atomicMove(File source, File target) throws IOException {
        if (target.exists() && !target.delete()) {
            throw new IOException("Unable to overwrite existing file: " + target.getAbsolutePath());
        }
        if (!source.renameTo(target)) {
            try (FileInputStream in = new FileInputStream(source);
                 FileOutputStream out = new FileOutputStream(target)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
            }
            //noinspection ResultOfMethodCallIgnored
            source.delete();
        }
    }

    public static String computeSha1(File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = fis.read(buf)) != -1) {
                    md.update(buf, 0, n);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 unavailable on platform", e);
        }
    }

    public static class InterruptedIOExceptionWrapper extends IOException {
        public InterruptedIOExceptionWrapper(String message) {
            super(message);
        }
    }
}
