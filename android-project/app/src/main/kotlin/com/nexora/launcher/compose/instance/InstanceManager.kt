package com.nexora.launcher.compose.instance

import com.nexora.launcher.launch.LaunchConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Isolated per-instance Minecraft manager for NEXORA Launcher.
 *
 * Each instance resides inside `<minecraftDir>/instances/<safeId>/` with its own
 * `mods/`, `saves/`, `resourcepacks/`, `shaderpacks/`, `screenshots/`, `config/`,
 * and `instance.json` manifest. Files are never shared across instances.
 */
class InstanceManager(private val minecraftDir: File) {

    data class InstanceProfile(
        val id: String,
        val name: String,
        val versionId: String,
        val loader: String,
        val loaderVersion: String? = null,
        val javaMajor: Int = 21,
        val ramMb: Int = 1536,
        val renderer: LaunchConfig.Renderer = LaunchConfig.Renderer.GL4ES,
        val playtimeMinutes: Long = 0L,
        val notes: String = "",
        val createdAt: String = todayIso(),
        val lastPlayedAt: String? = null,
    )

    private val instancesRoot: File
        get() = File(minecraftDir, "instances").apply {
            if (!exists()) mkdirs()
        }

    fun listInstances(): List<InstanceProfile> {
        val root = instancesRoot
        val dirs = root.listFiles { f: File -> f.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val manifest = File(dir, MANIFEST_FILE)
            if (!manifest.isFile) null else readManifest(manifest, dir.name)
        }.sortedByDescending { it.lastPlayedAt ?: it.createdAt }
    }

    fun resolveInstanceDir(id: String): File {
        val safeId = sanitizeId(id)
        val rootCanonical = instancesRoot.canonicalFile
        val target = File(rootCanonical, safeId).canonicalFile
        if (!target.path.startsWith(rootCanonical.path + File.separator)) {
            throw SecurityException("Rejected instance path outside root: $id")
        }
        return target
    }

    fun createInstance(
        name: String,
        versionId: String,
        loader: String = "vanilla",
        loaderVersion: String? = null,
        javaMajor: Int = 21,
        ramMb: Int = 1536,
        renderer: LaunchConfig.Renderer = LaunchConfig.Renderer.GL4ES,
        notes: String = "",
    ): InstanceProfile {
        val safeId = sanitizeId("${versionId}-${loader}-${UUID.randomUUID().toString().take(6)}")
        val profile = InstanceProfile(
            id = safeId,
            name = name.trim().ifEmpty { "Minecraft $versionId" },
            versionId = versionId.trim(),
            loader = loader.lowercase(Locale.ROOT),
            loaderVersion = loaderVersion,
            javaMajor = javaMajor,
            ramMb = ramMb.coerceIn(512, 8192),
            renderer = renderer,
            notes = notes,
        )
        val dir = resolveInstanceDir(safeId)
        ensureSubfolders(dir)
        writeManifest(dir, profile)
        return profile
    }

    fun renameInstance(id: String, newName: String): InstanceProfile? {
        val dir = resolveInstanceDir(id)
        val manifest = File(dir, MANIFEST_FILE)
        val current = readManifest(manifest, id) ?: return null
        val updated = current.copy(name = newName.trim().ifEmpty { current.name })
        writeManifest(dir, updated)
        return updated
    }

    fun updateInstanceConfig(
        id: String,
        renderer: LaunchConfig.Renderer? = null,
        ramMb: Int? = null,
        javaMajor: Int? = null,
        notes: String? = null,
    ): InstanceProfile? {
        val dir = resolveInstanceDir(id)
        val manifest = File(dir, MANIFEST_FILE)
        val current = readManifest(manifest, id) ?: return null
        val updated = current.copy(
            renderer = renderer ?: current.renderer,
            ramMb = ramMb?.coerceIn(512, 8192) ?: current.ramMb,
            javaMajor = javaMajor ?: current.javaMajor,
            notes = notes ?: current.notes,
        )
        writeManifest(dir, updated)
        return updated
    }

    fun recordPlaytime(id: String, deltaMinutes: Long): InstanceProfile? {
        val dir = resolveInstanceDir(id)
        val manifest = File(dir, MANIFEST_FILE)
        val current = readManifest(manifest, id) ?: return null
        val updated = current.copy(
            playtimeMinutes = current.playtimeMinutes + deltaMinutes.coerceAtLeast(0L),
            lastPlayedAt = nowIso(),
        )
        writeManifest(dir, updated)
        return updated
    }

    fun duplicateInstance(id: String): InstanceProfile? {
        val sourceDir = resolveInstanceDir(id)
        val source = readManifest(File(sourceDir, MANIFEST_FILE), id) ?: return null
        val copyId = sanitizeId("${source.versionId}-${source.loader}-${UUID.randomUUID().toString().take(6)}")
        val targetDir = resolveInstanceDir(copyId)
        ensureSubfolders(targetDir)
        for (folder in ISOLATED_SUBFOLDERS) {
            val srcSub = File(sourceDir, folder)
            if (srcSub.isDirectory) {
                copyRecursivelySafe(srcSub, File(targetDir, folder))
            }
        }
        val copyProfile = source.copy(
            id = copyId,
            name = "${source.name} (Copy)",
            playtimeMinutes = 0L,
            createdAt = todayIso(),
            lastPlayedAt = null,
        )
        writeManifest(targetDir, copyProfile)
        return copyProfile
    }

    fun deleteInstance(id: String): Boolean {
        val dir = resolveInstanceDir(id)
        if (!dir.exists()) return false
        return dir.deleteRecursively()
    }

    fun exportManifestJson(id: String): String? {
        val dir = resolveInstanceDir(id)
        val profile = readManifest(File(dir, MANIFEST_FILE), id) ?: return null
        return toJson(profile).toString(2)
    }

    fun importManifestJson(rawJson: String): InstanceProfile {
        val obj = JSONObject(rawJson)
        val versionId = obj.optString("versionId").trim()
        if (versionId.isEmpty()) {
            throw IllegalArgumentException("Missing required field: versionId")
        }
        val rendererName = obj.optString("renderer", LaunchConfig.Renderer.GL4ES.name)
        val renderer = runCatching { LaunchConfig.Renderer.valueOf(rendererName) }
            .getOrDefault(LaunchConfig.Renderer.GL4ES)
        return createInstance(
            name = obj.optString("name", "Imported $versionId"),
            versionId = versionId,
            loader = obj.optString("loader", "vanilla"),
            loaderVersion = obj.optString("loaderVersion").ifBlank { null },
            javaMajor = obj.optInt("javaMajor", 21),
            ramMb = obj.optInt("ramMb", 1536),
            renderer = renderer,
            notes = obj.optString("notes", ""),
        )
    }

    fun exportAllManifestsJson(): String {
        val arr = JSONArray()
        listInstances().forEach { arr.put(toJson(it)) }
        return arr.toString(2)
    }

    fun ensureSubfolders(instanceDir: File) {
        if (!instanceDir.exists()) instanceDir.mkdirs()
        for (folder in ISOLATED_SUBFOLDERS) {
            val sub = File(instanceDir, folder)
            if (!sub.exists()) sub.mkdirs()
        }
    }

    private fun readManifest(file: File, fallbackId: String): InstanceProfile? {
        if (!file.isFile) return null
        return runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val rendererName = obj.optString("renderer", LaunchConfig.Renderer.GL4ES.name)
            val renderer = runCatching { LaunchConfig.Renderer.valueOf(rendererName) }
                .getOrDefault(LaunchConfig.Renderer.GL4ES)
            InstanceProfile(
                id = obj.optString("id", fallbackId).ifBlank { fallbackId },
                name = obj.optString("name", fallbackId),
                versionId = obj.optString("versionId", ""),
                loader = obj.optString("loader", "vanilla"),
                loaderVersion = obj.optString("loaderVersion").ifBlank { null },
                javaMajor = obj.optInt("javaMajor", 21),
                ramMb = obj.optInt("ramMb", 1536),
                renderer = renderer,
                playtimeMinutes = obj.optLong("playtimeMinutes", 0L),
                notes = obj.optString("notes", ""),
                createdAt = obj.optString("createdAt", todayIso()),
                lastPlayedAt = obj.optString("lastPlayedAt").ifBlank { null },
            )
        }.getOrNull()
    }

    private fun writeManifest(dir: File, profile: InstanceProfile) {
        val out = File(dir, MANIFEST_FILE)
        val tmp = File(dir, "$MANIFEST_FILE.tmp")
        tmp.writeText(toJson(profile).toString(2), Charsets.UTF_8)
        if (!tmp.renameTo(out)) {
            out.writeText(toJson(profile).toString(2), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun toJson(profile: InstanceProfile): JSONObject = JSONObject().apply {
        put("schemaVersion", 1)
        put("id", profile.id)
        put("name", profile.name)
        put("versionId", profile.versionId)
        put("loader", profile.loader)
        if (profile.loaderVersion != null) put("loaderVersion", profile.loaderVersion)
        put("javaMajor", profile.javaMajor)
        put("ramMb", profile.ramMb)
        put("renderer", profile.renderer.name)
        put("playtimeMinutes", profile.playtimeMinutes)
        put("notes", profile.notes)
        put("createdAt", profile.createdAt)
        if (profile.lastPlayedAt != null) put("lastPlayedAt", profile.lastPlayedAt)
    }

    @Throws(IOException::class)
    private fun copyRecursivelySafe(source: File, target: File) {
        if (source.isDirectory) {
            if (!target.exists() && !target.mkdirs()) {
                throw IOException("Failed to create directory: ${target.absolutePath}")
            }
            source.listFiles()?.forEach { child ->
                copyRecursivelySafe(child, File(target, child.name))
            }
        } else if (source.isFile) {
            source.inputStream().use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9._-]"), "-")
            .replace(Regex("-+"), "-")
            .trim('-', '.')
        return cleaned.ifEmpty { "instance-${UUID.randomUUID().toString().take(8)}" }
    }

    companion object {
        private const val MANIFEST_FILE = "instance.json"
        val ISOLATED_SUBFOLDERS = listOf(
            "mods",
            "saves",
            "resourcepacks",
            "shaderpacks",
            "screenshots",
            "config",
        )

        private fun todayIso(): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        private fun nowIso(): String =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
    }
}
