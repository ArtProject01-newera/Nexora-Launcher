package com.nexora.launcher.compose.download

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Streaming cryptographic checksum verifier (SHA-1 / SHA-256 / SHA-512)
 * with automatic corrupt/partial file removal when integrity verification fails.
 */
object ChecksumVerifier {

    data class VerificationResult(
        val file: File,
        val algorithm: String,
        val actualHex: String,
        val expectedHex: String,
        val matches: Boolean,
        val deletedCorruptFile: Boolean = false,
    )

    fun computeHex(file: File, algorithm: String = "SHA-256"): String {
        val digest = MessageDigest.getInstance(algorithm)
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { b -> "%02x".format(b) }
    }

    fun verify(
        file: File,
        expectedHex: String,
        algorithm: String = "SHA-256",
        deleteOnMismatch: Boolean = true,
    ): VerificationResult {
        val normalizedExpected = expectedHex.trim().lowercase(Locale.ROOT)
        if (!file.isFile) {
            return VerificationResult(file, algorithm, "", normalizedExpected, matches = false)
        }
        val actual = computeHex(file, algorithm)
        val matches = actual == normalizedExpected
        var deleted = false
        if (!matches && deleteOnMismatch) {
            deleted = file.delete()
        }
        return VerificationResult(
            file = file,
            algorithm = algorithm,
            actualHex = actual,
            expectedHex = normalizedExpected,
            matches = matches,
            deletedCorruptFile = deleted,
        )
    }
}
