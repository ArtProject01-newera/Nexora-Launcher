package com.nexora.launcher.runtime;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Pure-Java utilities for safe runtime archive extraction (.zip / .tar.xz),
 * SAF folder import, ELF architecture detection (ARMv7 / ARM64 / x86 / x86_64),
 * OpenJDK "release" metadata parsing, JAR manifest inspection, and safe cleanup.
 */
public final class RuntimeArchiveUtils {

    public static final long MAX_EXTRACT_BYTES = 1536L * 1024L * 1024L; // 1.5 GB safety cap
    public static final int MAX_EXTRACT_ENTRIES = 60000;

    public interface ProgressCallback {
        void onProgress(String message);
    }

    public static class ElfInfo {
        public final boolean validElf;
        public final int elfClass; // 1 = 32-bit, 2 = 64-bit
        public final int machine;  // 40=ARM, 183=AARCH64, 3=386, 62=X86_64
        public final String androidAbi; // armeabi-v7a, arm64-v8a, x86, x86_64, or unknown
        public final String displayLabel; // ARMv7, ARM64, x86, x86_64, or Unknown

        public ElfInfo(boolean validElf, int elfClass, int machine, String androidAbi, String displayLabel) {
            this.validElf = validElf;
            this.elfClass = elfClass;
            this.machine = machine;
            this.androidAbi = androidAbi;
            this.displayLabel = displayLabel;
        }
    }

    public static class JarInfo {
        public final boolean validJar;
        public final String mainClass;
        public final String error;

        public JarInfo(boolean validJar, String mainClass, String error) {
            this.validJar = validJar;
            this.mainClass = mainClass;
            this.error = error;
        }
    }

    private RuntimeArchiveUtils() {}

    public static String toFriendlyAbiLabel(String abi) {
        if ("arm64-v8a".equals(abi)) return "ARM64";
        if ("armeabi-v7a".equals(abi)) return "ARMv7";
        if ("x86_64".equals(abi)) return "x86_64";
        if ("x86".equals(abi)) return "x86";
        return abi != null && !abi.isEmpty() ? abi : "Unknown";
    }

    public static ElfInfo inspectElf(File file) {
        if (file == null || !file.exists() || !file.isFile()) {
            return new ElfInfo(false, 0, 0, "unknown", "Missing");
        }
        byte[] header = new byte[20];
        int total = 0;
        try (FileInputStream fis = new FileInputStream(file)) {
            while (total < header.length) {
                int r = fis.read(header, total, header.length - total);
                if (r < 0) break;
                total += r;
            }
        } catch (IOException e) {
            return new ElfInfo(false, 0, 0, "unknown", "Unreadable");
        }
        if (total < 20
                || header[0] != 0x7f
                || header[1] != 'E'
                || header[2] != 'L'
                || header[3] != 'F') {
            return new ElfInfo(false, 0, 0, "unknown", "Not ELF");
        }
        int elfClass = header[4] & 0xff;
        int eiData = header[5] & 0xff;
        int machine;
        if (eiData == 1) {
            machine = (header[18] & 0xff) | ((header[19] & 0xff) << 8);
        } else if (eiData == 2) {
            machine = ((header[18] & 0xff) << 8) | (header[19] & 0xff);
        } else {
            return new ElfInfo(false, elfClass, 0, "unknown", "Invalid ELF");
        }

        if (elfClass == 2 && machine == 183) {
            return new ElfInfo(true, elfClass, machine, "arm64-v8a", "ARM64");
        }
        if (elfClass == 1 && machine == 40) {
            return new ElfInfo(true, elfClass, machine, "armeabi-v7a", "ARMv7");
        }
        if (elfClass == 2 && machine == 62) {
            return new ElfInfo(true, elfClass, machine, "x86_64", "x86_64");
        }
        if (elfClass == 1 && machine == 3) {
            return new ElfInfo(true, elfClass, machine, "x86", "x86");
        }
        return new ElfInfo(true, elfClass, machine, "unknown", "ELF(m=" + machine + ")");
    }

    public static void extractZipSafely(InputStream rawIn, File destDir, ProgressCallback cb) throws IOException {
        ensureDir(destDir);
        String canonicalDest = destDir.getCanonicalPath() + File.separator;
        long totalBytes = 0L;
        int entryCount = 0;
        byte[] buf = new byte[16384];

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(rawIn))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String safeName = sanitizeArchivePath(entry.getName());
                if (safeName == null) {
                    zis.closeEntry();
                    continue;
                }
                entryCount++;
                if (entryCount > MAX_EXTRACT_ENTRIES) {
                    throw new SecurityException("Archive contains too many entries (limit " + MAX_EXTRACT_ENTRIES + ").");
                }
                File outFile = new File(destDir, safeName);
                if (!outFile.getCanonicalPath().startsWith(canonicalDest)) {
                    throw new SecurityException("Blocked zip-slip entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    ensureDir(outFile);
                } else {
                    ensureParent(outFile);
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(outFile))) {
                        int n;
                        while ((n = zis.read(buf)) != -1) {
                            totalBytes += n;
                            if (totalBytes > MAX_EXTRACT_BYTES) {
                                throw new SecurityException("Extracted runtime exceeds 1.5 GB safety limit.");
                            }
                            bos.write(buf, 0, n);
                        }
                    }
                    applyExecBitIfNeeded(safeName, outFile);
                }
                if (cb != null && entryCount % 250 == 0) {
                    cb.onProgress("Extracting ZIP... (" + entryCount + " files)");
                }
                zis.closeEntry();
            }
        }
        flattenSingleTopLevelDir(destDir);
        markExecutablesRecursive(destDir);
    }

    public static void extractTarXzSafely(InputStream rawIn, File destDir, ProgressCallback cb) throws IOException {
        ensureDir(destDir);
        String canonicalDest = destDir.getCanonicalPath() + File.separator;
        long totalBytes = 0L;
        int entryCount = 0;
        byte[] buf = new byte[16384];

        try (BufferedInputStream bis = new BufferedInputStream(rawIn);
             XZCompressorInputStream xzis = new XZCompressorInputStream(bis);
             TarArchiveInputStream tais = new TarArchiveInputStream(xzis)) {
            TarArchiveEntry entry;
            while ((entry = tais.getNextTarEntry()) != null) {
                String safeName = sanitizeArchivePath(entry.getName());
                if (safeName == null) continue;
                entryCount++;
                if (entryCount > MAX_EXTRACT_ENTRIES) {
                    throw new SecurityException("Archive contains too many entries (limit " + MAX_EXTRACT_ENTRIES + ").");
                }
                if (entry.isSymbolicLink() || entry.isLink()) {
                    // Reject absolute or parent-escaping links inside untrusted imported archives
                    String linkTarget = entry.getLinkName();
                    if (linkTarget == null || linkTarget.startsWith("/") || linkTarget.contains("..")) {
                        continue;
                    }
                    continue;
                }
                File outFile = new File(destDir, safeName);
                if (!outFile.getCanonicalPath().startsWith(canonicalDest)) {
                    throw new SecurityException("Blocked tar-slip entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    ensureDir(outFile);
                } else if (entry.isFile()) {
                    ensureParent(outFile);
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(outFile))) {
                        int n;
                        while ((n = tais.read(buf)) != -1) {
                            totalBytes += n;
                            if (totalBytes > MAX_EXTRACT_BYTES) {
                                throw new SecurityException("Extracted runtime exceeds 1.5 GB safety limit.");
                            }
                            bos.write(buf, 0, n);
                        }
                    }
                    int mode = entry.getMode();
                    if ((mode & 0111) != 0) {
                        //noinspection ResultOfMethodCallIgnored
                        outFile.setExecutable(true, false);
                    } else {
                        applyExecBitIfNeeded(safeName, outFile);
                    }
                }
                if (cb != null && entryCount % 250 == 0) {
                    cb.onProgress("Extracting TAR.XZ... (" + entryCount + " files)");
                }
            }
        }
        flattenSingleTopLevelDir(destDir);
        markExecutablesRecursive(destDir);
    }

    public static void copyDocumentTreeSafely(
            Context context,
            Uri treeUri,
            File destDir,
            ProgressCallback cb
    ) throws IOException {
        ensureDir(destDir);
        String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
        long[] counters = new long[]{0L, 0L}; // [bytes, files]
        copyTreeNode(context.getContentResolver(), treeUri, rootDocId, destDir, destDir.getCanonicalPath() + File.separator, counters, cb);
        flattenSingleTopLevelDir(destDir);
        markExecutablesRecursive(destDir);
    }

    private static void copyTreeNode(
            ContentResolver cr,
            Uri treeUri,
            String docId,
            File targetDir,
            String canonicalRoot,
            long[] counters,
            ProgressCallback cb
    ) throws IOException {
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId);
        String[] proj = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        try (Cursor c = cr.query(childrenUri, proj, null, null, null)) {
            if (c == null) return;
            byte[] buf = new byte[16384];
            while (c.moveToNext()) {
                String childDocId = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\") || "..".equals(name) || ".".equals(name)) {
                    continue;
                }
                File out = new File(targetDir, name);
                if (!out.getCanonicalPath().startsWith(canonicalRoot)) {
                    throw new SecurityException("Blocked path traversal while importing folder: " + name);
                }
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    ensureDir(out);
                    copyTreeNode(cr, treeUri, childDocId, out, canonicalRoot, counters, cb);
                } else {
                    counters[1]++;
                    if (counters[1] > MAX_EXTRACT_ENTRIES) {
                        throw new SecurityException("Folder contains too many files (limit " + MAX_EXTRACT_ENTRIES + ").");
                    }
                    Uri childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId);
                    try (InputStream in = cr.openInputStream(childUri);
                         BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(out))) {
                        if (in == null) continue;
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            counters[0] += n;
                            if (counters[0] > MAX_EXTRACT_BYTES) {
                                throw new SecurityException("Imported runtime folder exceeds 1.5 GB safety limit.");
                            }
                            bos.write(buf, 0, n);
                        }
                    }
                    applyExecBitIfNeeded(out.getName(), out);
                    if (cb != null && counters[1] % 200 == 0) {
                        cb.onProgress("Copying runtime folder... (" + counters[1] + " files)");
                    }
                }
            }
        }
    }

    /**
     * If an extracted runtime has a single wrapper directory (e.g. jre-21/bin/java),
     * moves its contents directly into runtimeDir so runtimeDir/bin/java is resolved cleanly.
     */
    public static void flattenSingleTopLevelDir(File runtimeDir) throws IOException {
        File javaBin = new File(runtimeDir, "bin/java");
        if (javaBin.exists()) return;

        File[] children = runtimeDir.listFiles();
        if (children == null || children.length != 1 || !children[0].isDirectory()) {
            return;
        }
        File nested = children[0];
        File[] inner = nested.listFiles();
        if (inner == null) return;
        for (File f : inner) {
            File target = new File(runtimeDir, f.getName());
            if (!target.exists() && !f.renameTo(target)) {
                throw new IOException("Failed to normalize runtime folder layout: " + f.getName());
            }
        }
        //noinspection ResultOfMethodCallIgnored
        nested.delete();
    }

    public static Map<String, String> readReleaseProperties(File runtimeDir) {
        Map<String, String> props = new LinkedHashMap<>();
        File release = new File(runtimeDir, "release");
        if (!release.exists() || !release.isFile()) return props;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(release), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String k = line.substring(0, eq).trim();
                String v = line.substring(eq + 1).trim();
                if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
                    v = v.substring(1, v.length() - 1);
                }
                props.put(k, v);
            }
        } catch (IOException ignored) {
            // Return whatever was parsed
        }
        return props;
    }

    public static int parseMajorFromVersionString(String version) {
        if (version == null || version.trim().isEmpty()) return 0;
        String clean = version.trim();
        if (clean.startsWith("1.")) {
            String[] p = clean.split("\\.");
            if (p.length > 1) {
                try {
                    return Integer.parseInt(p[1].replaceAll("[^0-9].*", ""));
                } catch (NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        String lead = clean.split("[._\\-+]")[0].replaceAll("[^0-9].*", "");
        try {
            return lead.isEmpty() ? 0 : Integer.parseInt(lead);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    public static JarInfo inspectJarManifest(File jarFile) {
        if (jarFile == null || !jarFile.exists() || !jarFile.isFile()) {
            return new JarInfo(false, null, "JAR file does not exist.");
        }
        if (jarFile.length() < 4) {
            return new JarInfo(false, null, "File is too small to be a valid JAR.");
        }
        try (FileInputStream fis = new FileInputStream(jarFile)) {
            byte[] magic = new byte[4];
            if (fis.read(magic) < 4 || magic[0] != 'P' || magic[1] != 'K') {
                return new JarInfo(false, null, "Selected file is not a valid ZIP/JAR archive.");
            }
        } catch (IOException e) {
            return new JarInfo(false, null, "Cannot read JAR header: " + e.getMessage());
        }
        try (JarFile jf = new JarFile(jarFile)) {
            Manifest mf = jf.getManifest();
            String mainClass = mf != null && mf.getMainAttributes() != null
                    ? mf.getMainAttributes().getValue("Main-Class")
                    : null;
            return new JarInfo(true, mainClass, null);
        } catch (IOException e) {
            return new JarInfo(false, null, "Corrupt JAR archive: " + e.getMessage());
        }
    }

    public static long[] computeDirStats(File dir) {
        long[] stats = new long[]{0L, 0L}; // [fileCount, totalBytes]
        accumulateStats(dir, stats);
        return stats;
    }

    private static void accumulateStats(File f, long[] stats) {
        if (f == null || !f.exists()) return;
        if (f.isFile()) {
            stats[0]++;
            stats[1] += f.length();
            return;
        }
        File[] children = f.listFiles();
        if (children == null) return;
        for (File c : children) {
            accumulateStats(c, stats);
        }
    }

    public static void deleteRecursivelySafe(File target, File allowedRoot) throws IOException {
        if (target == null || !target.exists()) return;
        String rootPath = allowedRoot.getCanonicalPath() + File.separator;
        String targetPath = target.getCanonicalPath();
        if (!targetPath.startsWith(rootPath)) {
            throw new SecurityException("Refusing to delete path outside allowed root: " + targetPath);
        }
        deleteChildrenRecursive(target);
        if (!target.delete()) {
            throw new IOException("Failed to delete directory: " + target.getName());
        }
    }

    private static void deleteChildrenRecursive(File dir) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File c : children) {
            if (c.isDirectory()) {
                deleteChildrenRecursive(c);
            }
            //noinspection ResultOfMethodCallIgnored
            c.delete();
        }
    }

    public static void markExecutablesRecursive(File root) {
        if (root == null || !root.exists()) return;
        File bin = new File(root, "bin");
        if (bin.isDirectory()) {
            File[] files = bin.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isFile()) {
                        //noinspection ResultOfMethodCallIgnored
                        f.setExecutable(true, false);
                    }
                }
            }
        }
        markSoRecursive(new File(root, "lib"));
    }

    private static void markSoRecursive(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                markSoRecursive(f);
            } else if (f.getName().endsWith(".so") || f.getName().contains(".so.")) {
                //noinspection ResultOfMethodCallIgnored
                f.setExecutable(true, false);
            }
        }
    }

    public static String computeSha256(File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = fis.read(buf)) != -1) {
                    md.update(buf, 0, n);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static String sanitizeArchivePath(String rawName) {
        if (rawName == null || rawName.isEmpty()) return null;
        String normalized = rawName.replace('\\', '/');
        while (normalized.startsWith("./")) normalized = normalized.substring(2);
        if (normalized.isEmpty() || ".".equals(normalized) || normalized.startsWith("/")) {
            return null;
        }
        String[] parts = normalized.split("/");
        for (String p : parts) {
            if ("..".equals(p)) {
                return null;
            }
        }
        return normalized;
    }

    private static void applyExecBitIfNeeded(String name, File outFile) {
        if (name.endsWith(".so") || name.contains(".so.") || name.startsWith("bin/") || name.contains("/bin/")) {
            //noinspection ResultOfMethodCallIgnored
            outFile.setExecutable(true, false);
        }
    }

    private static void ensureDir(File dir) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Cannot create directory: " + dir.getAbsolutePath());
        }
    }

    private static void ensureParent(File file) throws IOException {
        File p = file.getParentFile();
        if (p != null && !p.exists() && !p.mkdirs()) {
            throw new IOException("Cannot create parent directory: " + p.getAbsolutePath());
        }
    }
}
