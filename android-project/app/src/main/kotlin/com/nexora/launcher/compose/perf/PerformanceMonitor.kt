package com.nexora.launcher.compose.perf

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import java.io.File
import kotlin.math.sqrt

/**
 * Real device performance snapshot, crash/log reader, and timed CPU benchmark
 * for the NEXORA Kotlin/Compose launcher layer.
 */
class PerformanceMonitor(
    private val context: Context,
    private val minecraftDir: File,
) {

    data class MemorySnapshot(
        val systemTotalMb: Long,
        val systemAvailableMb: Long,
        val lowMemory: Boolean,
        val appHeapUsedMb: Long,
        val appHeapMaxMb: Long,
    )

    data class LogEntryFile(
        val name: String,
        val path: String,
        val sizeBytes: Long,
        val modifiedAtMs: Long,
    )

    data class BenchmarkResult(
        val elapsedMs: Long,
        val iterations: Int,
        val primesFound: Int,
        val opsPerSecond: Long,
    )

    fun captureMemorySnapshot(): MemorySnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        val rt = Runtime.getRuntime()
        val usedBytes = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        return MemorySnapshot(
            systemTotalMb = info.totalMem / MB,
            systemAvailableMb = info.availMem / MB,
            lowMemory = info.lowMemory,
            appHeapUsedMb = usedBytes / MB,
            appHeapMaxMb = rt.maxMemory() / MB,
        )
    }

    fun listCrashReports(): List<LogEntryFile> = listFilesIn(File(minecraftDir, "crash-reports"))

    fun listLogFiles(): List<LogEntryFile> = listFilesIn(File(minecraftDir, "logs"))

    fun readFileTail(file: File, maxBytes: Int = 64 * 1024): String {
        val allowedRoots = listOf(
            File(minecraftDir, "crash-reports").canonicalPath,
            File(minecraftDir, "logs").canonicalPath,
        )
        val canonical = file.canonicalFile
        if (allowedRoots.none { canonical.path.startsWith(it + File.separator) }) {
            throw SecurityException("Refused log read outside logs/ or crash-reports/")
        }
        if (!canonical.isFile) return ""
        val length = canonical.length()
        if (length <= maxBytes) {
            return canonical.readText(Charsets.UTF_8)
        }
        canonical.inputStream().use { input ->
            input.skip(length - maxBytes)
            val bytes = input.readBytes()
            return "... (truncated to last ${maxBytes / 1024} KB)\n" + String(bytes, Charsets.UTF_8)
        }
    }

    /**
     * Deterministic timed CPU prime-sieve & math loop returning real elapsed time.
     */
    fun runCpuBenchmark(limit: Int = 120_000): BenchmarkResult {
        val safeLimit = limit.coerceIn(10_000, 500_000)
        val start = SystemClock.elapsedRealtime()
        var primes = 0
        for (n in 2..safeLimit) {
            if (isPrime(n)) primes++
        }
        val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
        val opsPerSec = (safeLimit.toLong() * 1000L) / elapsed
        return BenchmarkResult(
            elapsedMs = elapsed,
            iterations = safeLimit,
            primesFound = primes,
            opsPerSecond = opsPerSec,
        )
    }

    private fun isPrime(n: Int): Boolean {
        if (n < 2) return false
        if (n == 2) return true
        if (n % 2 == 0) return false
        val root = sqrt(n.toDouble()).toInt()
        var i = 3
        while (i <= root) {
            if (n % i == 0) return false
            i += 2
        }
        return true
    }

    private fun listFilesIn(dir: File): List<LogEntryFile> {
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { f: File -> f.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.map {
                LogEntryFile(
                    name = it.name,
                    path = it.absolutePath,
                    sizeBytes = it.length(),
                    modifiedAtMs = it.lastModified(),
                )
            }
            ?: emptyList()
    }

    companion object {
        private const val MB = 1024L * 1024L
    }
}
