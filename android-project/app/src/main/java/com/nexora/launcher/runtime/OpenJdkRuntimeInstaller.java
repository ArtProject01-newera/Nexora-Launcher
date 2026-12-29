package com.nexora.launcher.runtime;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Installs audited OpenJDK Mobile Runtime ZIP packages (GPL-2.0 with Classpath Exception)
 * with mandatory HTTPS origin check, SHA-256 verification, zip-slip protection, and POSIX
 * executable permission assignment without spawning shell commands.
 */
public class OpenJdkRuntimeInstaller {

    public interface InstallProgress {
        void onStatus(String message);
    }

    private final OkHttpClient client;
    private final JavaRuntimeManager runtimeManager;

    public OpenJdkRuntimeInstaller(JavaRuntimeManager runtimeManager) {
        this.runtimeManager = runtimeManager;
        this.client = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .addNetworkInterceptor(chain -> {
                    Request req = chain.request();
                    if (!req.url().isHttps()) {
                        throw new SecurityException("Blocked HTTP downgrade redirect while downloading runtime: " + req.url());
                    }
                    return chain.proceed(req);
                })
                .build();
    }

    public void installFromVerifiedArchive(
            int javaMajor,
            String httpsArchiveUrl,
            String expectedSha256,
            InstallProgress progress
    ) throws IOException {
        String abi = runtimeManager.getPrimaryAbi();
        if (!JavaRuntimeManager.isJavaSupportedOnAbi(javaMajor, abi)) {
            throw new IllegalArgumentException(
                    "OpenJDK " + javaMajor + " is not supported on ABI " + abi + "."
            );
        }
        if (httpsArchiveUrl == null || !httpsArchiveUrl.startsWith("https://")) {
            throw new SecurityException("OpenJDK runtime URL must use HTTPS.");
        }
        if (expectedSha256 == null || expectedSha256.trim().length() != 64) {
            throw new SecurityException("Valid 64-character SHA-256 checksum is required.");
        }

        File targetDir = runtimeManager.getRuntimeDir(javaMajor);
        File tempZip = new File(runtimeManager.getRuntimesRoot(), "jre-" + javaMajor + "-" + abi + ".zip.tmp");
        File parent = tempZip.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }

        try {
            if (progress != null) progress.onStatus("Downloading OpenJDK " + javaMajor + " (" + abi + ")...");
            Request req = new Request.Builder().url(httpsArchiveUrl).get().build();
            try (Response res = client.newCall(req).execute()) {
                if (!res.isSuccessful() || res.body() == null) {
                    throw new IOException("Runtime download failed: HTTP " + res.code());
                }
                try (InputStream in = res.body().byteStream();
                     FileOutputStream out = new FileOutputStream(tempZip)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                    }
                }
            }

            if (progress != null) progress.onStatus("Verifying SHA-256 checksum...");
            String actual = computeSha256(tempZip);
            if (!expectedSha256.equalsIgnoreCase(actual)) {
                throw new SecurityException("SHA-256 mismatch for OpenJDK " + javaMajor + " runtime archive.");
            }

            if (progress != null) progress.onStatus("Extracting runtime safely...");
            extractZipSafely(tempZip, targetDir);
            markExecutables(new File(targetDir, "bin"));

            if (progress != null) progress.onStatus("OpenJDK " + javaMajor + " (" + abi + ") installed.");
        } finally {
            if (tempZip.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempZip.delete();
            }
        }
    }

    private void extractZipSafely(File zipFile, File destDir) throws IOException {
        if (!destDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            destDir.mkdirs();
        }
        String canonicalDest = destDir.getCanonicalPath() + File.separator;
        byte[] buf = new byte[16384];
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                File outFile = new File(destDir, entry.getName());
                if (!outFile.getCanonicalPath().startsWith(canonicalDest)) {
                    throw new SecurityException("Blocked zip-slip entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    //noinspection ResultOfMethodCallIgnored
                    outFile.mkdirs();
                } else {
                    File p = outFile.getParentFile();
                    if (p != null && !p.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        p.mkdirs();
                    }
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        int n;
                        while ((n = zis.read(buf)) != -1) {
                            fos.write(buf, 0, n);
                        }
                    }
                    String entryName = entry.getName();
                    if (entryName.endsWith(".so") || entryName.startsWith("bin/") || entryName.contains("/bin/")) {
                        //noinspection ResultOfMethodCallIgnored
                        outFile.setExecutable(true, false);
                    }
                }
                zis.closeEntry();
            }
        }
    }

    private void markExecutables(File binDir) {
        if (!binDir.exists() || !binDir.isDirectory()) return;
        File[] files = binDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                f.setExecutable(true, false);
            }
        }
    }

    public static String computeSha256(File file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = fis.read(buf)) != -1) {
                    digest.update(buf, 0, n);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : digest.digest()) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable on platform", e);
        }
    }
}
