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
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Official-host-only HTTPS downloader with:
 * - Immediate SHA-1 cache skip (never re-downloads verified files).
 * - Real HTTP Range resume via .part temporary files with strict Content-Range validation.
 * - Mandatory expected-size & SHA-1 integrity verification before atomic rename (never skipped).
 * - Automatic retry (max 3 attempts) with exponential backoff.
 * - Automatic fallback from failed/corrupt resume to clean full download from byte 0.
 * - Cooperative pause/cancel preserving partial progress for safe resume.
 */
public class ResumableDownloader {

    public static final int DEFAULT_MAX_RETRIES = 3;
    public static final long DEFAULT_BACKOFF_BASE_MS = 500L;

    public enum Outcome {
        SKIPPED_CACHED,
        DOWNLOADED,
        RESUMED_AND_COMPLETED
    }

    public interface ByteProgressListener {
        void onBytes(long bytesReceived, long totalExpected);
    }

    public interface VerificationListener {
        void onVerifying(String fileName);
    }

    public interface UrlPolicy {
        boolean isAllowed(String url);
    }

    public static final UrlPolicy OFFICIAL_MOJANG_POLICY = ResumableDownloader::isOfficialMojangUrl;

    private static final Pattern CONTENT_RANGE_PATTERN =
            Pattern.compile("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHA1_HEX_PATTERN = Pattern.compile("^[0-9a-fA-F]{40}$");

    private static final Set<String> ALLOWED_HOSTS = new HashSet<>(Arrays.asList(
            "piston-meta.mojang.com",
            "piston-data.mojang.com",
            "launchermeta.mojang.com",
            "launcher.mojang.com",
            "libraries.minecraft.net",
            "resources.download.minecraft.net"
    ));

    private final OkHttpClient client;
    private final UrlPolicy urlPolicy;
    private final int maxRetries;
    private final long backoffBaseMs;

    public ResumableDownloader() {
        this(
                new OkHttpClient.Builder()
                        .connectTimeout(20, TimeUnit.SECONDS)
                        .readTimeout(60, TimeUnit.SECONDS)
                        .followRedirects(false)
                        .build(),
                OFFICIAL_MOJANG_POLICY,
                DEFAULT_MAX_RETRIES,
                DEFAULT_BACKOFF_BASE_MS
        );
    }

    public ResumableDownloader(OkHttpClient client, UrlPolicy urlPolicy, int maxRetries, long backoffBaseMs) {
        this.client = client != null ? client : new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(false)
                .build();
        this.urlPolicy = urlPolicy != null ? urlPolicy : OFFICIAL_MOJANG_POLICY;
        this.maxRetries = Math.max(1, maxRetries);
        this.backoffBaseMs = Math.max(0L, backoffBaseMs);
    }

    public static boolean isOfficialMojangUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            URI uri = URI.create(rawUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            return host != null && ALLOWED_HOSTS.contains(host.toLowerCase(Locale.US));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static boolean isValidSha1Hex(String sha1) {
        return sha1 != null && SHA1_HEX_PATTERN.matcher(sha1.trim()).matches();
    }

    /**
     * Strictly validates HTTP Content-Range response header for Range resume requests.
     * Expected format: "bytes <start>-<end>/<total|*>".
     */
    public static boolean isValidContentRange(String header, long expectedStart, long expectedTotalSize) {
        if (header == null || header.trim().isEmpty()) return false;
        Matcher m = CONTENT_RANGE_PATTERN.matcher(header.trim());
        if (!m.matches()) return false;
        try {
            long start = Long.parseLong(m.group(1));
            long end = Long.parseLong(m.group(2));
            String totalStr = m.group(3);
            if (start != expectedStart || end < start) return false;
            if (!"*".equals(totalStr)) {
                long total = Long.parseLong(totalStr);
                if (end >= total) return false;
                if (expectedTotalSize > 0 && total != expectedTotalSize) return false;
            }
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public static long computeBackoffMs(int failedAttemptNumber, long baseMs) {
        if (baseMs <= 0L) return 0L;
        int shift = Math.max(0, Math.min(failedAttemptNumber - 1, 5));
        return baseMs * (1L << shift);
    }

    public Outcome downloadVerified(
            String url,
            File target,
            String expectedSha1,
            long expectedSize,
            AtomicBoolean cancelFlag,
            ByteProgressListener byteListener
    ) throws IOException {
        return downloadVerified(url, target, expectedSha1, expectedSize, cancelFlag, byteListener, null);
    }

    public Outcome downloadVerified(
            String url,
            File target,
            String expectedSha1,
            long expectedSize,
            AtomicBoolean cancelFlag,
            ByteProgressListener byteListener,
            VerificationListener verifyListener
    ) throws IOException {
        if (!urlPolicy.isAllowed(url)) {
            throw new SecurityException("Blocked unofficial download host: " + url);
        }
        String normalizedSha1 = expectedSha1 != null ? expectedSha1.trim().toLowerCase(Locale.US) : "";
        if (!isValidSha1Hex(normalizedSha1)) {
            throw new IOException("Missing or invalid expected SHA-1 for " + target.getName()
                    + " (verification cannot be skipped).");
        }
        if (cancelFlag != null && cancelFlag.get()) {
            throw new InterruptedIOExceptionWrapper("Download cancelled.");
        }

        // 1. Skip immediately ONLY if already on disk with matching size (if known) and SHA-1
        if (target.exists() && target.isFile()) {
            boolean sizeOk = expectedSize <= 0L || target.length() == expectedSize;
            if (sizeOk) {
                if (verifyListener != null) verifyListener.onVerifying(target.getName());
                if (normalizedSha1.equalsIgnoreCase(computeSha1(target))) {
                    return Outcome.SKIPPED_CACHED;
                }
            }
            // Existing target is corrupt or truncated — remove before downloading
            //noinspection ResultOfMethodCallIgnored
            target.delete();
        }

        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        File partFile = new File(parent, target.getName() + ".part");

        boolean forceFresh = false;
        IOException lastError = null;

        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            if (cancelFlag != null && cancelFlag.get()) {
                throw new InterruptedIOExceptionWrapper("Download paused/cancelled.");
            }
            try {
                return attemptSingleDownload(
                        url, target, partFile, normalizedSha1, expectedSize,
                        cancelFlag, byteListener, verifyListener, forceFresh, attempt
                );
            } catch (InterruptedIOExceptionWrapper paused) {
                throw paused;
            } catch (NonRetryableHttpException fatal) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                throw fatal;
            } catch (ResumeRejectedException resumeErr) {
                // Resume failed (bad Content-Range / corrupt .part / 416) — restart cleanly from byte 0
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                forceFresh = true;
                lastError = resumeErr;
            } catch (Sha1MismatchException shaErr) {
                // Corrupt file deleted already; force fresh download from byte 0 on retry
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                forceFresh = true;
                lastError = shaErr;
            } catch (IOException ioErr) {
                // Transient network drop or size mismatch
                lastError = ioErr;
                if (forceFresh) {
                    // Already retrying from scratch
                }
            }

            if (attempt < maxRetries) {
                sleepBackoff(attempt, cancelFlag);
            }
        }

        if (lastError instanceof Sha1MismatchException) {
            throw lastError;
        }
        throw new IOException(
                "Download failed for " + target.getName() + " after " + maxRetries + " attempts: "
                        + (lastError != null ? lastError.getMessage() : "Unknown error"),
                lastError
        );
    }

    private Outcome attemptSingleDownload(
            String url,
            File target,
            File partFile,
            String expectedSha1,
            long expectedSize,
            AtomicBoolean cancelFlag,
            ByteProgressListener byteListener,
            VerificationListener verifyListener,
            boolean forceFresh,
            int attempt
    ) throws IOException {
        if (forceFresh && partFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
        }

        long existingBytes = (!forceFresh && partFile.exists()) ? partFile.length() : 0L;
        if (expectedSize > 0L && existingBytes > expectedSize) {
            // Partial file exceeds official size — discard and restart cleanly
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
            existingBytes = 0L;
        }

        Request.Builder reqBuilder = new Request.Builder()
                .url(url)
                .header("Accept-Encoding", "identity")
                .get();
        boolean attemptingResume = existingBytes > 0L;
        if (attemptingResume) {
            reqBuilder.header("Range", "bytes=" + existingBytes + "-");
        }

        try (Response response = client.newCall(reqBuilder.build()).execute()) {
            int code = response.code();
            boolean append = false;

            if (code == 416 && attemptingResume && partFile.exists()) {
                boolean sizeOk = expectedSize <= 0L || partFile.length() == expectedSize;
                if (sizeOk) {
                    if (verifyListener != null) verifyListener.onVerifying(target.getName());
                    String actualSha1 = computeSha1(partFile);
                    if (expectedSha1.equalsIgnoreCase(actualSha1)) {
                        atomicMove(partFile, target);
                        return Outcome.RESUMED_AND_COMPLETED;
                    }
                }
                throw new ResumeRejectedException("HTTP 416 with invalid partial file for " + target.getName());
            }

            if (code == 206 && attemptingResume) {
                String contentRange = response.header("Content-Range");
                if (!isValidContentRange(contentRange, existingBytes, expectedSize)) {
                    throw new ResumeRejectedException(
                            "Invalid Content-Range '" + contentRange + "' while resuming " + target.getName()
                    );
                }
                append = true;
            } else if (code == 200) {
                append = false;
                existingBytes = 0L;
                if (partFile.exists()) {
                    // Server ignored Range or starting fresh — discard old partial data
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                }
            } else if (code == 400 || code == 401 || code == 403 || code == 404 || code == 410) {
                throw new NonRetryableHttpException(
                        "HTTP " + code + " downloading " + target.getName() + " from " + url
                );
            } else {
                throw new IOException(
                        "HTTP " + code + " downloading " + target.getName() + " (attempt " + attempt + ")"
                );
            }

            if (response.body() == null) {
                throw new IOException("Empty response body for " + target.getName());
            }

            long bodyLength = response.body().contentLength();
            if (!append && expectedSize > 0L && bodyLength > 0L && bodyLength != expectedSize) {
                throw new IOException(
                        "Size mismatch in HTTP header for " + target.getName()
                                + " (expected " + expectedSize + " B, server Content-Length " + bodyLength + " B)"
                );
            }

            long totalExpected = expectedSize > 0L
                    ? expectedSize
                    : (bodyLength > 0L ? existingBytes + bodyLength : -1L);
            long written = existingBytes;

            try (InputStream in = response.body().byteStream();
                 FileOutputStream out = new FileOutputStream(partFile, append)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancelFlag != null && cancelFlag.get()) {
                        // Keep .part file on disk so next Resume continues cleanly!
                        throw new InterruptedIOExceptionWrapper("Download paused/cancelled.");
                    }
                    out.write(buf, 0, n);
                    written += n;
                    if (byteListener != null) {
                        byteListener.onBytes(written, totalExpected);
                    }
                }
                out.getFD().sync();
            }

            long actualSize = partFile.length();
            if (expectedSize > 0L && actualSize != expectedSize) {
                if (append) {
                    throw new ResumeRejectedException(
                            "Resumed file size mismatch for " + target.getName()
                                    + " (expected " + expectedSize + " B, got " + actualSize + " B)"
                    );
                }
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                throw new IOException(
                        "Incomplete download for " + target.getName()
                                + " (expected " + expectedSize + " B, got " + actualSize + " B)"
                );
            }

            if (verifyListener != null) verifyListener.onVerifying(target.getName());
            String actualSha1 = computeSha1(partFile);
            if (!expectedSha1.equalsIgnoreCase(actualSha1)) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                throw new Sha1MismatchException(target.getName(), expectedSha1, actualSha1, url, attempt);
            }

            atomicMove(partFile, target);
            return append ? Outcome.RESUMED_AND_COMPLETED : Outcome.DOWNLOADED;
        }
    }

    private void sleepBackoff(int failedAttempt, AtomicBoolean cancelFlag) throws InterruptedIOExceptionWrapper {
        long delayMs = computeBackoffMs(failedAttempt, backoffBaseMs);
        if (delayMs <= 0L) return;
        long end = System.currentTimeMillis() + delayMs;
        while (System.currentTimeMillis() < end) {
            if (cancelFlag != null && cancelFlag.get()) {
                throw new InterruptedIOExceptionWrapper("Download paused/cancelled.");
            }
            try {
                Thread.sleep(Math.min(100L, Math.max(10L, end - System.currentTimeMillis())));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOExceptionWrapper("Download interrupted.");
            }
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

    public static class Sha1MismatchException extends IOException {
        public final String fileName;
        public final String expectedSha1;
        public final String actualSha1;
        public final String url;
        public final int attempts;

        public Sha1MismatchException(
                String fileName,
                String expectedSha1,
                String actualSha1,
                String url,
                int attempts
        ) {
            super("SHA-1 mismatch for " + fileName
                    + " (expected " + expectedSha1 + ", actual " + actualSha1 + ")");
            this.fileName = fileName;
            this.expectedSha1 = expectedSha1;
            this.actualSha1 = actualSha1;
            this.url = url;
            this.attempts = attempts;
        }
    }

    private static class ResumeRejectedException extends IOException {
        ResumeRejectedException(String message) {
            super(message);
        }
    }

    private static class NonRetryableHttpException extends IOException {
        NonRetryableHttpException(String message) {
            super(message);
        }
    }

    public static class InterruptedIOExceptionWrapper extends IOException {
        public InterruptedIOExceptionWrapper(String message) {
            super(message);
        }
    }
}
