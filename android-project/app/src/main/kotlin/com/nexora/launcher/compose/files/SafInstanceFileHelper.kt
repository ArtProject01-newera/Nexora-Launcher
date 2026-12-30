package com.nexora.launcher.compose.files

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Safe file manager helper scoped strictly inside an instance or `.minecraft` root directory.
 * Protects every path resolution and ZIP extraction against path traversal ("Zip Slip").
 */
class SafInstanceFileHelper(private val rootDir: File) {

    data class FileItem(
        val name: String,
        val relativePath: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModifiedMs: Long,
    )

    fun resolveSafe(relativePath: String): File {
        val rootCanonical = rootDir.canonicalFile
        val candidate = File(rootCanonical, relativePath).canonicalFile
        if (candidate != rootCanonical && !candidate.path.startsWith(rootCanonical.path + File.separator)) {
            throw SecurityException("Path traversal rejected: $relativePath")
        }
        return candidate
    }

    fun listDirectory(relativePath: String = ""): List<FileItem> {
        val dir = resolveSafe(relativePath)
        if (!dir.isDirectory) return emptyList()
        val rootPrefix = rootDir.canonicalFile.path.trimEnd(File.separatorChar) + File.separator
        return dir.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?.map { f ->
                FileItem(
                    name = f.name,
                    relativePath = f.canonicalPath.removePrefix(rootPrefix),
                    isDirectory = f.isDirectory,
                    sizeBytes = if (f.isFile) f.length() else 0L,
                    lastModifiedMs = f.lastModified(),
                )
            }
            ?: emptyList()
    }

    fun createFolder(relativePath: String): Boolean = resolveSafe(relativePath).mkdirs()

    fun rename(relativePath: String, newName: String): Boolean {
        val cleanName = newName.trim()
        require(cleanName.isNotEmpty() && !cleanName.contains('/') && !cleanName.contains('\\') && cleanName != ".." && cleanName != ".") {
            "Invalid filename: $newName"
        }
        val source = resolveSafe(relativePath)
        val target = File(source.parentFile ?: rootDir.canonicalFile, cleanName).canonicalFile
        if (!target.path.startsWith(rootDir.canonicalFile.path + File.separator)) {
            throw SecurityException("Rename target escapes root directory.")
        }
        return source.renameTo(target)
    }

    fun delete(relativePath: String): Boolean {
        val target = resolveSafe(relativePath)
        if (target == rootDir.canonicalFile) {
            throw SecurityException("Refused to delete root directory.")
        }
        return target.deleteRecursively()
    }

    @Throws(IOException::class)
    fun copy(sourceRel: String, destRel: String) {
        val src = resolveSafe(sourceRel)
        val dst = resolveSafe(destRel)
        if (src.isDirectory) {
            src.copyRecursively(dst, overwrite = true)
        } else {
            dst.parentFile?.mkdirs()
            src.copyTo(dst, overwrite = true)
        }
    }

    @Throws(IOException::class)
    fun move(sourceRel: String, destRel: String): Boolean {
        val src = resolveSafe(sourceRel)
        val dst = resolveSafe(destRel)
        dst.parentFile?.mkdirs()
        if (src.renameTo(dst)) return true
        copy(sourceRel, destRel)
        return src.deleteRecursively()
    }

    @Throws(IOException::class)
    fun extractZipSafely(zipRelPath: String, destDirRelPath: String): Int {
        val zipFile = resolveSafe(zipRelPath)
        val destRoot = resolveSafe(destDirRelPath).apply { mkdirs() }.canonicalFile
        val destPrefix = destRoot.path + File.separator
        var extractedCount = 0

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            while (true) {
                val entry: ZipEntry = zis.nextEntry ?: break
                val outFile = File(destRoot, entry.name).canonicalFile
                if (!outFile.path.startsWith(destPrefix)) {
                    throw SecurityException("Blocked Zip Slip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                        zis.copyTo(bos)
                    }
                    extractedCount += 1
                }
                zis.closeEntry()
            }
        }
        return extractedCount
    }

    @Throws(IOException::class)
    fun compressToZip(sourceDirRelPath: String, outputZipRelPath: String): File {
        val sourceRoot = resolveSafe(sourceDirRelPath).canonicalFile
        val outputFile = resolveSafe(outputZipRelPath)
        outputFile.parentFile?.mkdirs()
        val sourcePrefix = sourceRoot.path.trimEnd(File.separatorChar) + File.separator

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            sourceRoot.walkTopDown().forEach { file ->
                if (file == sourceRoot || file.canonicalFile == outputFile.canonicalFile) return@forEach
                val rel = file.canonicalPath.removePrefix(sourcePrefix).replace(File.separatorChar, '/')
                if (file.isDirectory) {
                    zos.putNextEntry(ZipEntry("$rel/"))
                    zos.closeEntry()
                } else {
                    zos.putNextEntry(ZipEntry(rel))
                    BufferedInputStream(FileInputStream(file)).use { bis ->
                        bis.copyTo(zos)
                    }
                    zos.closeEntry()
                }
            }
        }
        return outputFile
    }
}
