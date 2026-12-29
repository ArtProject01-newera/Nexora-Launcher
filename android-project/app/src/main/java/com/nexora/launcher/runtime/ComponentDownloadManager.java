package com.nexora.launcher.runtime;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.io.SyncFailedException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.ConnectionPool;
import okhttp3.Dispatcher;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Production HTTPS component download engine for NEXORA Launcher.
 *
 * Features:
 * - Strict HTTPS-only enforcement with redirect host allowlisting (blocks HTTP downgrades).
 * - Streaming downloads into .part temporary files (never exposes partial archives as final).
 * - Real HTTP Range resume (206 Partial Content, 200 full restart, 416 verify/restart).
 * - Progress percentage, bytes transferred, total file size, and bytes/sec speed callbacks.
 * - Automatic retry with exponential backoff for transient network/5xx errors.
 * - Mandatory 64-character SHA-256 verification before atomic rename to final destination.
 * - Cooperative cancellation preserving .part files for seamless resume later.
 * - Sequential download queue support.
 */
public class ComponentDownloadManager {

    public static final int DEFAULT_MAX_RETRIES = 3;
    private static final long CONNECT_TIMEOUT_SEC = 20L;
    private static final long READ_TIMEOUT_SEC = 60L;
    private static final long WRITE_TIMEOUT_SEC = 60L;
    private static final int BUFFER_SIZE = 32768;
    private static final long PROGRESS_THROTTLE_MS = 220L; // ~4-5 updates/sec max
    private static final long MIN_FREE_SPACE_HEADROOM_BYTES = 24L * 1024L * 1024L;
    private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();

    public enum DownloadOutcome {
        ALREADY_VERIFIED,
        DOWNLOADED,
        RESUMED_AND_COMPLETED
    }

    public static class DownloadRequest {
        public final String componentId;
        public final String displayName;
        public final String url;
        public final File destinationFile;
        public final String expectedSha256;
        public final long expectedSizeBytes;

        public DownloadRequest(
                String componentId,
                String displayName,
                String url,
                File destinationFile,
                String expectedSha256,
                long expectedSizeBytes
        ) {
            this.componentId = componentId;
            this.displayName = displayName;
            this.url = url;
            this.destinationFile = destinationFile;
            this.expectedSha256 = expectedSha256;
            this.expectedSizeBytes = expectedSizeBytes;
        }
    }

    public interface DownloadProgressListener {
        void onProgress(long bytesDownloaded, long totalBytes, int percent, long bytesPerSecond);
        void onVerifying(String fileName);
    }

    public interface QueueProgressListener {
        void onItemStarted(int index, int total, DownloadRequest request);
        void onItemProgress(int index, int total, DownloadRequest request, long bytesDownloaded, long totalBytes, int percent, long bytesPerSecond);
        void onItemVerifying(int index, int total, DownloadRequest request);
        void onItemCompleted(int index, int total, DownloadRequest request, DownloadOutcome outcome);
    }

    public static class DownloadCancelledException extends IOException {
        public DownloadCancelledException(String message) {
            super(message);
        }
    }

    private final OkHttpClient client;
    private final File downloadsRoot;
    private final int maxRetries;
    private final ConcurrentHashMap<String, Object> targetLocks = new ConcurrentHashMap<>();

    public ComponentDownloadManager(Context context) {
        this(new File(context.getApplicationContext().getFilesDir(), "component_downloads"),
                createDefaultClient(),
                DEFAULT_MAX_RETRIES);
    }

    /**
     * JVM-testable constructor allowing custom directory, OkHttpClient, and retry limit.
     */
    public ComponentDownloadManager(File downloadsRoot, OkHttpClient client, int maxRetries) {
        this.downloadsRoot = downloadsRoot;
        this.client = client != null ? client : createDefaultClient();
        this.maxRetries = Math.max(1, maxRetries);
        if (this.downloadsRoot != null && !this.downloadsRoot.exists()) {
            //noinspection ResultOfMethodCallIgnored
            this.downloadsRoot.mkdirs();
        }
    }

    public static OkHttpClient createDefaultClient() {
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(2);
        dispatcher.setMaxRequestsPerHost(1);
        return new OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(new ConnectionPool(2, 2, TimeUnit.MINUTES))
                .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
                .writeTimeout(WRITE_TIMEOUT_SEC, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .addNetworkInterceptor(chain -> {
                    Request req = chain.request();
                    String url = req.url().toString();
                    if (!ComponentDownloadManifest.isAllowedHttpsUrl(url)) {
                        throw new SecurityException("Blocked redirect to untrusted or non-HTTPS URL: " + url);
                    }
                    return chain.proceed(req);
                })
                .build();
    }

    public File getDownloadsRoot() {
        return downloadsRoot;
    }

    public File getPartFile(File destinationFile) {
        return new File(destinationFile.getParentFile(), destinationFile.getName() + ".part");
    }

    /**
     * Downloads a sequence of verified component artifacts strictly in order.
     */
    public void downloadQueue(
            List<DownloadRequest> queue,
            AtomicBoolean cancelFlag,
            QueueProgressListener listener
    ) throws IOException {
        if (queue == null || queue.isEmpty()) return;
        int total = queue.size();
        for (int i = 0; i < total; i++) {
            final int idx = i;
            final DownloadRequest req = queue.get(i);
            if (cancelFlag != null && cancelFlag.get()) {
                throw new DownloadCancelledException("Download dibatalkan oleh pengguna.");
            }
            if (listener != null) {
                listener.onItemStarted(idx, total, req);
            }
            DownloadOutcome outcome = downloadVerified(req, cancelFlag, new DownloadProgressListener() {
                @Override
                public void onProgress(long bytesDownloaded, long totalBytes, int percent, long bytesPerSecond) {
                    if (listener != null) {
                        listener.onItemProgress(idx, total, req, bytesDownloaded, totalBytes, percent, bytesPerSecond);
                    }
                }

                @Override
                public void onVerifying(String fileName) {
                    if (listener != null) {
                        listener.onItemVerifying(idx, total, req);
                    }
                }
            });
            if (listener != null) {
                listener.onItemCompleted(idx, total, req, outcome);
            }
        }
    }

    /**
     * Downloads one artifact with automatic retries, Range resume, SHA-256 verification, and atomic rename.
     */
    public DownloadOutcome downloadVerified(
            DownloadRequest request,
            AtomicBoolean cancelFlag,
            DownloadProgressListener listener
    ) throws IOException {
        if (request == null || request.destinationFile == null) {
            throw new IllegalArgumentException("Download request or destination file is null.");
        }
        if (!ComponentDownloadManifest.isAllowedHttpsUrl(request.url)) {
            throw new SecurityException("Blocked unofficial or non-HTTPS download URL: " + request.url);
        }
        if (!ComponentDownloadManifest.isValidSha256(request.expectedSha256)) {
            throw new SecurityException("Valid 64-character SHA-256 checksum is required for " + request.destinationFile.getName());
        }

        String lockKey;
        try {
            lockKey = request.destinationFile.getCanonicalPath();
        } catch (IOException ignored) {
            lockKey = request.destinationFile.getAbsolutePath();
        }
        Object candidateLock = new Object();
        Object existingLock = targetLocks.putIfAbsent(lockKey, candidateLock);
        Object lock = existingLock != null ? existingLock : candidateLock;

        synchronized (lock) {
            // 1. Skip download if final archive already exists and matches size + SHA-256
            if (request.destinationFile.exists() && request.destinationFile.isFile()) {
                if (listener != null) {
                    listener.onVerifying(request.destinationFile.getName());
                }
                boolean sizeMatches = request.expectedSizeBytes <= 0L
                        || request.destinationFile.length() == request.expectedSizeBytes;
                if (sizeMatches) {
                    String existingSha = computeSha256(request.destinationFile);
                    if (request.expectedSha256.equalsIgnoreCase(existingSha)) {
                        return DownloadOutcome.ALREADY_VERIFIED;
                    }
                }
                // Corrupt cached archive — delete ONLY this artifact and any stale .part before re-downloading cleanly
                //noinspection ResultOfMethodCallIgnored
                request.destinationFile.delete();
                File stalePart = getPartFile(request.destinationFile);
                if (stalePart.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    stalePart.delete();
                }
            }

            IOException lastError = null;
            for (int attempt = 1; attempt <= maxRetries; attempt++) {
                if (cancelFlag != null && cancelFlag.get()) {
                    throw new DownloadCancelledException("Download dibatalkan.");
                }
                try {
                    return executeSingleAttempt(request, cancelFlag, listener, true);
                } catch (DownloadCancelledException | SecurityException e) {
                    // Never retry user cancellations or integrity/security failures
                    throw e;
                } catch (IOException e) {
                    lastError = e;
                    if (attempt < maxRetries) {
                        long backoffMs = (1L << (attempt - 1)) * 1000L; // 1s, 2s, 4s
                        sleepQuietly(backoffMs, cancelFlag);
                    }
                }
            }
            throw lastError != null ? lastError : new IOException("Download gagal setelah " + maxRetries + " percobaan.");
        }
    }

    private DownloadOutcome executeSingleAttempt(
            DownloadRequest req,
            AtomicBoolean cancelFlag,
            DownloadProgressListener listener,
            boolean allow416Retry
    ) throws IOException {
        File target = req.destinationFile;
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Tidak dapat membuat folder download: " + parent.getName());
        }

        File partFile = getPartFile(target);
        long existingBytes = (partFile.exists() && partFile.isFile()) ? partFile.length() : 0L;
        if (req.expectedSizeBytes > 0 && existingBytes > req.expectedSizeBytes) {
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
            existingBytes = 0L;
        } else if (req.expectedSizeBytes > 0 && existingBytes == req.expectedSizeBytes) {
            if (listener != null) {
                listener.onVerifying(target.getName());
            }
            String existingPartSha = computeSha256(partFile);
            if (req.expectedSha256.equalsIgnoreCase(existingPartSha)) {
                atomicMove(partFile, target);
                return DownloadOutcome.RESUMED_AND_COMPLETED;
            }
            // Complete-sized .part is corrupt — delete and start cleanly from byte 0
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
            existingBytes = 0L;
        }

        Request.Builder httpReq = new Request.Builder()
                .url(req.url)
                .header("User-Agent", "NEXORA-Launcher-Android/0.1")
                .header("Accept-Encoding", "identity")
                .get();

        boolean attemptingResume = existingBytes > 0L;
        if (attemptingResume) {
            httpReq.header("Range", "bytes=" + existingBytes + "-");
        }

        try (Response response = client.newCall(httpReq.build()).execute()) {
            int code = response.code();
            boolean append = false;

            if (code == 416 && partFile.exists()) {
                // Check whether existing .part already contains the complete verified archive
                if (listener != null) {
                    listener.onVerifying(target.getName());
                }
                String partSha = computeSha256(partFile);
                if (req.expectedSha256.equalsIgnoreCase(partSha)) {
                    atomicMove(partFile, target);
                    return DownloadOutcome.RESUMED_AND_COMPLETED;
                }
                if (!allow416Retry) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                    throw new IOException("Server berulang kali mengembalikan HTTP 416 untuk " + target.getName());
                }
                // Corrupt partial file — restart cleanly once
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                return executeSingleAttempt(req, cancelFlag, listener, false);
            }

            if (code == 206 && attemptingResume) {
                if (isContentRangeMatching(response.header("Content-Range"), existingBytes, req.expectedSizeBytes)) {
                    append = true;
                } else {
                    // Server returned missing or mismatched Content-Range offset; restart cleanly to prevent corrupting .part
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                    if (!allow416Retry) {
                        throw new IOException("Offset Content-Range tidak cocok untuk " + target.getName());
                    }
                    return executeSingleAttempt(req, cancelFlag, listener, false);
                }
            } else if (code == 200) {
                if (attemptingResume && partFile.exists()) {
                    // Server ignored Range and restarted from byte 0 — wipe stale .part cleanly
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                }
                append = false;
                existingBytes = 0L;
            } else {
                throw new IOException("HTTP " + code + " saat mengunduh " + target.getName());
            }

            if (response.body() == null) {
                throw new IOException("Body respons kosong untuk " + target.getName());
            }

            long contentLen = Math.max(0L, response.body().contentLength());
            String contentEncoding = response.header("Content-Encoding");
            boolean isIdentityEncoding = contentEncoding == null
                    || contentEncoding.trim().isEmpty()
                    || "identity".equalsIgnoreCase(contentEncoding.trim());
            if (code == 200 && isIdentityEncoding && contentLen > 0L
                    && req.expectedSizeBytes > 0L && contentLen > req.expectedSizeBytes) {
                if (partFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                }
                throw new SecurityException("Ukuran file melebihi batas manifest untuk " + target.getName()
                        + " (diharapkan " + req.expectedSizeBytes + " byte, server mengirim "
                        + contentLen + " byte).");
            }
            long totalExpected = req.expectedSizeBytes > 0
                    ? req.expectedSizeBytes
                    : (contentLen > 0 ? existingBytes + contentLen : -1L);
            long remainingNeeded = totalExpected > 0
                    ? Math.max(0L, totalExpected - existingBytes)
                    : Math.max(0L, contentLen);
            ensureUsableSpace(parent, remainingNeeded + MIN_FREE_SPACE_HEADROOM_BYTES, target.getName());

            long written = existingBytes;
            long sessionBytes = 0L;
            long startNs = System.nanoTime();
            long lastNotifyMs = 0L;
            int lastPct = totalExpected > 0
                    ? (int) Math.min(100L, (written * 100L) / totalExpected)
                    : -1;

            try (InputStream in = response.body().byteStream();
                 FileOutputStream out = new FileOutputStream(partFile, append)) {
                byte[] buf = new byte[BUFFER_SIZE];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancelFlag != null && cancelFlag.get()) {
                        out.flush();
                        throw new DownloadCancelledException("Download dijeda. File sementara disimpan untuk resume.");
                    }
                    out.write(buf, 0, n);
                    written += n;
                    sessionBytes += n;

                    if (listener != null) {
                        long nowMs = System.currentTimeMillis();
                        int pct = totalExpected > 0
                                ? (int) Math.min(100L, (written * 100L) / totalExpected)
                                : 0;
                        boolean timeElapsed = (nowMs - lastNotifyMs) >= PROGRESS_THROTTLE_MS;
                        boolean pctChanged = (pct != lastPct) && (nowMs - lastNotifyMs >= 160L);
                        boolean finished = totalExpected > 0 && written >= totalExpected;
                        if (timeElapsed || pctChanged || finished) {
                            lastNotifyMs = nowMs;
                            lastPct = pct;
                            double elapsedSec = Math.max(0.001, (System.nanoTime() - startNs) / 1_000_000_000.0);
                            long speed = (long) (sessionBytes / elapsedSec);
                            listener.onProgress(written, totalExpected, pct, speed);
                        }
                    }
                }
                out.flush();
                try {
                    out.getFD().sync();
                } catch (SyncFailedException ignored) {
                    // Some virtual/networked filesystems do not support fsync
                }
            }

            // Detect truncated or oversized transfers before promoting to final file
            long actualSize = partFile.length();
            if (req.expectedSizeBytes > 0 && actualSize < req.expectedSizeBytes) {
                // Keep .part so the next retry attempt can resume seamlessly via Range
                throw new IOException("Download terputus sebelum selesai untuk " + target.getName()
                        + " (" + actualSize + "/" + req.expectedSizeBytes + " byte).");
            }
            if (req.expectedSizeBytes > 0 && actualSize > req.expectedSizeBytes) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                if (append && allow416Retry) {
                    return executeSingleAttempt(req, cancelFlag, listener, false);
                }
                throw new SecurityException("Ukuran file melebihi batas manifest untuk " + target.getName()
                        + " (" + actualSize + " > " + req.expectedSizeBytes + ").");
            }

            // Mandatory SHA-256 integrity verification before atomic rename
            if (listener != null) {
                listener.onVerifying(target.getName());
            }
            String actualSha = computeSha256(partFile);
            if (!req.expectedSha256.equalsIgnoreCase(actualSha)) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                // If resume appended onto a silently corrupted .part file, retry cleanly once from byte 0
                if (append && allow416Retry) {
                    return executeSingleAttempt(req, cancelFlag, listener, false);
                }
                throw new SecurityException(
                        "SHA-256 verification failed for " + target.getName()
                                + " (diharapkan " + shaPrefix(req.expectedSha256) + "..., diterima "
                                + shaPrefix(actualSha) + "...)"
                );
            }

            atomicMove(partFile, target);
            return append ? DownloadOutcome.RESUMED_AND_COMPLETED : DownloadOutcome.DOWNLOADED;
        }
    }

    private void atomicMove(File source, File target) throws IOException {
        // Attempt atomic rename directly first (avoids deleting existing target prematurely on POSIX filesystems)
        if (source.renameTo(target)) {
            return;
        }
        if (target.exists() && !target.delete()) {
            throw new IOException("Tidak dapat mengganti file lama: " + target.getName());
        }
        if (source.renameTo(target)) {
            return;
        }
        File tmpCopy = new File(target.getParentFile(), target.getName() + ".mvtmp");
        try {
            try (FileInputStream in = new FileInputStream(source);
                 FileOutputStream out = new FileOutputStream(tmpCopy)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                out.flush();
                try {
                    out.getFD().sync();
                } catch (SyncFailedException ignored) {
                    // Virtual FS fallback
                }
            }
            if (tmpCopy.length() != source.length()) {
                throw new IOException("Salinan file tidak lengkap untuk " + target.getName());
            }
            if (!tmpCopy.renameTo(target)) {
                throw new IOException("Gagal memindahkan arsip terverifikasi ke " + target.getName());
            }
            //noinspection ResultOfMethodCallIgnored
            source.delete();
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmpCopy.delete();
            throw e;
        }
    }

    private void sleepQuietly(long ms, AtomicBoolean cancelFlag) throws DownloadCancelledException {
        long deadline = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < deadline) {
            if (cancelFlag != null && cancelFlag.get()) {
                throw new DownloadCancelledException("Download dibatalkan.");
            }
            try {
                Thread.sleep(Math.min(100L, Math.max(10L, deadline - System.currentTimeMillis())));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DownloadCancelledException("Download terinterupsi.");
            }
        }
    }

    private static boolean isContentRangeMatching(String contentRange, long expectedStart, long expectedTotal) {
        if (contentRange == null || contentRange.trim().isEmpty()) {
            return expectedStart == 0L;
        }
        String trimmed = contentRange.trim();
        if (!trimmed.toLowerCase(Locale.US).startsWith("bytes ")) {
            return false;
        }
        String spec = trimmed.substring(6).trim();
        int slash = spec.indexOf('/');
        String rangePart = slash >= 0 ? spec.substring(0, slash).trim() : spec;
        String totalPart = slash >= 0 ? spec.substring(slash + 1).trim() : "*";

        int dash = rangePart.indexOf('-');
        if (dash <= 0) return false;
        try {
            long start = Long.parseLong(rangePart.substring(0, dash).trim());
            long end = Long.parseLong(rangePart.substring(dash + 1).trim());
            if (start != expectedStart || end < start) {
                return false;
            }
            if (expectedTotal > 0L && !"*".equals(totalPart)) {
                long total = Long.parseLong(totalPart);
                if (total != expectedTotal) {
                    return false;
                }
            }
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static void ensureUsableSpace(File dir, long requiredBytes, String label) throws IOException {
        if (dir == null || requiredBytes <= 0L) return;
        long usable = dir.getUsableSpace();
        if (usable > 0L && usable < requiredBytes) {
            throw new IOException("Penyimpanan tidak cukup untuk " + label
                    + " (dibutuhkan " + formatBytes(requiredBytes)
                    + ", tersedia " + formatBytes(usable) + ").");
        }
    }

    public static String computeSha256(File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buf = new byte[BUFFER_SIZE];
                int n;
                while ((n = fis.read(buf)) != -1) {
                    md.update(buf, 0, n);
                }
            }
            byte[] digest = md.digest();
            char[] out = new char[digest.length * 2];
            for (int i = 0; i < digest.length; i++) {
                int v = digest[i] & 0xFF;
                out[i * 2] = HEX_CHARS[v >>> 4];
                out[i * 2 + 1] = HEX_CHARS[v & 0x0F];
            }
            return new String(out);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 tidak tersedia pada perangkat ini.", e);
        }
    }

    private static String shaPrefix(String sha256) {
        if (sha256 == null) return "null";
        return sha256.length() > 12 ? sha256.substring(0, 12) : sha256;
    }

    public static String formatBytes(long bytes) {
        if (bytes < 0) return "?";
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    public static String formatSpeed(long bytesPerSecond) {
        if (bytesPerSecond <= 0) return "0 KB/s";
        if (bytesPerSecond < 1024L * 1024L) return String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0);
        return String.format(Locale.US, "%.1f MB/s", bytesPerSecond / (1024.0 * 1024.0));
    }
}
