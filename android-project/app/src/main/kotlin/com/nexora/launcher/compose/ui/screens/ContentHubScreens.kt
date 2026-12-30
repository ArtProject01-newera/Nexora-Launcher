package com.nexora.launcher.compose.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexora.launcher.compose.model.NexoraUiState
import com.nexora.launcher.compose.model.VersionItemUi
import com.nexora.launcher.compose.navigation.NexoraDestination
import com.nexora.launcher.compose.theme.GlassSurface
import com.nexora.launcher.compose.theme.NexoraColors
import com.nexora.launcher.compose.ui.components.AuroraPrimaryButton
import com.nexora.launcher.compose.ui.components.SectionHeader
import com.nexora.launcher.content.ContentManager
import com.nexora.launcher.content.ModrinthClient
import com.nexora.launcher.files.MinecraftFileManager
import com.nexora.launcher.minecraft.VersionManifestService
import com.nexora.launcher.tasks.TaskItem
import com.nexora.launcher.tasks.TaskManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class VersionTab(val label: String) {
    INSTALLED("Installed"),
    RELEASES("Releases"),
    SNAPSHOTS("Snapshots"),
}

@Composable
fun VersionsHubScreen(
    state: NexoraUiState,
    onRefreshInstalled: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(if (state.installedVersions.isNotEmpty()) VersionTab.INSTALLED else VersionTab.RELEASES) }
    var manifestEntries by remember { mutableStateOf<List<VersionManifestService.VersionEntry>>(emptyList()) }
    var loadingManifest by remember { mutableStateOf(false) }
    var manifestError by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    fun loadManifest() {
        scope.launch {
            loadingManifest = true
            manifestError = null
            try {
                val entries: List<VersionManifestService.VersionEntry> = withContext(Dispatchers.IO) {
                    VersionManifestService().fetchManifest().versions
                }
                manifestEntries = entries
            } catch (e: Exception) {
                manifestError = e.message ?: "Gagal mengambil manifest Mojang."
            } finally {
                loadingManifest = false
            }
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab != VersionTab.INSTALLED && manifestEntries.isEmpty() && !loadingManifest) {
            loadManifest()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Versions", style = MaterialTheme.typography.headlineMedium, fontSize = 22.sp)
                Text(
                    "Minecraft Java Edition dari manifest resmi Mojang.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 11.5.sp,
                )
            }
            OutlinedButton(onClick = {
                onRefreshInstalled()
                if (activeTab != VersionTab.INSTALLED) loadManifest()
            }) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Refresh", fontSize = 11.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VersionTab.entries.forEach { tab ->
                FilterPill(
                    label = tab.label,
                    active = activeTab == tab,
                    onClick = { activeTab = tab },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari versi (mis. 1.21.4)", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.width(220.dp),
            )
        }

        when (activeTab) {
            VersionTab.INSTALLED -> {
                val filtered: List<VersionItemUi> = state.installedVersions.filter { v: VersionItemUi ->
                    searchQuery.isBlank() || v.versionId.contains(searchQuery.trim(), ignoreCase = true)
                }
                if (filtered.isEmpty()) {
                    GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "Belum ada versi Minecraft terpasang.",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "Buka tab Releases untuk mengunduh versi resmi dari Mojang.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            AuroraPrimaryButton(
                                text = "Lihat Releases",
                                icon = Icons.Rounded.Layers,
                                onClick = { activeTab = VersionTab.RELEASES },
                            )
                        }
                    }
                } else {
                    filtered.forEach { v: VersionItemUi ->
                        GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(v.versionId, style = MaterialTheme.typography.titleMedium, fontSize = 14.sp)
                                    Text(
                                        "${v.loaderType} · Base ${v.baseMcVersion}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontSize = 11.sp,
                                    )
                                }
                                StatusTag(
                                    label = if (v.installed) "INSTALLED" else "INCOMPLETE",
                                    color = if (v.installed) NexoraColors.Success else NexoraColors.Warning,
                                )
                            }
                        }
                    }
                }
            }

            VersionTab.RELEASES, VersionTab.SNAPSHOTS -> {
                if (loadingManifest) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = NexoraColors.Secondary)
                    }
                } else if (manifestError != null) {
                    GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        Text(
                            text = manifestError.orEmpty(),
                            color = NexoraColors.Warning,
                            modifier = Modifier.padding(16.dp),
                            fontSize = 12.sp,
                        )
                    }
                } else {
                    val targetType = if (activeTab == VersionTab.RELEASES) "release" else "snapshot"
                    val installedIds: Set<String> = state.installedVersions
                        .filter { it.installed }
                        .map { it.versionId }
                        .toSet()
                    val filtered: List<VersionManifestService.VersionEntry> = manifestEntries
                        .filter { entry: VersionManifestService.VersionEntry ->
                            entry.type == targetType &&
                                (searchQuery.isBlank() || entry.id.contains(searchQuery.trim(), ignoreCase = true))
                        }
                        .take(40)

                    filtered.forEach { entry: VersionManifestService.VersionEntry ->
                        val isInstalled = entry.id in installedIds
                        GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 15.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Minecraft ${entry.id}",
                                        fontWeight = FontWeight.Bold,
                                        color = NexoraColors.TextPrimary,
                                        fontSize = 13.5.sp,
                                    )
                                    Text(
                                        text = "${entry.type.uppercase()} · ${entry.releaseTime.orEmpty().take(10)}",
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = NexoraColors.TextSecondary,
                                    )
                                }
                                if (isInstalled) {
                                    StatusTag(label = "INSTALLED", color = NexoraColors.Success)
                                } else {
                                    OutlinedButton(onClick = {
                                        TaskManager.getInstance(context)
                                            .enqueueMinecraftInstall(entry.id, entry.url, null)
                                        onNotify("Menambahkan Minecraft ${entry.id} ke antrean Downloads.")
                                    }) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Install", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class ContentTab(val label: String) {
    INSTALLED("Terpasang"),
    BROWSE("Cari di Modrinth"),
}

@Composable
fun ModContentScreen(
    category: ContentManager.Category,
    title: String,
    state: NexoraUiState,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fileManager = remember(context) { MinecraftFileManager(context) }
    val contentManager = remember(fileManager) { ContentManager(fileManager) }
    val modrinthClient = remember { ModrinthClient() }

    var activeTab by remember(category) { mutableStateOf(ContentTab.INSTALLED) }
    var installedItems by remember(category) { mutableStateOf<List<ContentManager.ContentItem>>(emptyList()) }
    var loadingLocal by remember { mutableStateOf(false) }

    var searchQuery by remember(category) { mutableStateOf("") }
    var selectedLoader by remember(category) { mutableStateOf(if (category == ContentManager.Category.MOD) "fabric" else "all") }
    var searchResults by remember(category) { mutableStateOf<List<ModrinthClient.ProjectSummary>>(emptyList()) }
    var loadingBrowse by remember { mutableStateOf(false) }
    var browseError by remember { mutableStateOf<String?>(null) }
    var installingProjectId by remember { mutableStateOf<String?>(null) }

    fun reloadLocal() {
        scope.launch {
            loadingLocal = true
            val list: List<ContentManager.ContentItem> = withContext(Dispatchers.IO) {
                contentManager.ensureCategoryDir(category)
                contentManager.list(category, state.selectedVersionId)
            }
            installedItems = list
            loadingLocal = false
        }
    }

    fun runSearch(query: String) {
        scope.launch {
            loadingBrowse = true
            browseError = null
            try {
                val results: List<ModrinthClient.ProjectSummary> = withContext(Dispatchers.IO) {
                    modrinthClient.search(
                        category,
                        query,
                        state.selectedVersionId,
                        if (category == ContentManager.Category.MOD) selectedLoader else "all",
                        20,
                        0,
                    )
                }
                searchResults = results
            } catch (e: Exception) {
                browseError = e.message ?: "Gagal menghubungi Modrinth API."
            } finally {
                loadingBrowse = false
            }
        }
    }

    LaunchedEffect(category) {
        reloadLocal()
    }

    LaunchedEffect(activeTab, category, selectedLoader) {
        if (activeTab == ContentTab.BROWSE && !loadingBrowse) {
            runSearch(searchQuery)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineMedium, fontSize = 22.sp)
                Text(
                    "Folder: .minecraft/${category.folderName} · MC ${state.selectedVersionId}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(onClick = {
                if (activeTab == ContentTab.INSTALLED) reloadLocal() else runSearch(searchQuery)
            }) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Refresh", fontSize = 11.sp)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ContentTab.entries.forEach { tab ->
                FilterPill(
                    label = tab.label,
                    active = activeTab == tab,
                    onClick = { activeTab = tab },
                )
            }
            if (activeTab == ContentTab.BROWSE && category == ContentManager.Category.MOD) {
                Spacer(modifier = Modifier.width(6.dp))
                listOf("fabric", "forge", "neoforge", "quilt", "all").forEach { loader ->
                    FilterPill(
                        label = loader.replaceFirstChar { it.uppercase() },
                        active = selectedLoader == loader,
                        onClick = { selectedLoader = loader },
                    )
                }
            }
        }

        when (activeTab) {
            ContentTab.INSTALLED -> {
                if (loadingLocal) {
                    Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = NexoraColors.Secondary)
                    }
                } else if (installedItems.isEmpty()) {
                    GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "Belum ada ${title.lowercase()} terpasang.",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "Cari dan unduh langsung dari Modrinth dengan verifikasi SHA-512.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            AuroraPrimaryButton(
                                text = "Cari di Modrinth",
                                icon = Icons.Rounded.Search,
                                onClick = { activeTab = ContentTab.BROWSE },
                            )
                        }
                    }
                } else {
                    installedItems.forEach { item: ContentManager.ContentItem ->
                        GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 15.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        fontWeight = FontWeight.Bold,
                                        color = NexoraColors.TextPrimary,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            ContentManager.formatFileSize(item.sizeBytes),
                                            item.detectedLoader.takeIf { it.isNotBlank() },
                                            item.detectedMcVersion.takeIf { it.isNotBlank() },
                                        ).joinToString(" · "),
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = NexoraColors.TextSecondary,
                                    )
                                }
                                Switch(
                                    checked = item.enabled,
                                    onCheckedChange = {
                                        scope.launch {
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    contentManager.toggleEnabled(category, item)
                                                }
                                                reloadLocal()
                                            } catch (e: Exception) {
                                                onNotify(e.message ?: "Gagal mengubah status file.")
                                            }
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedTrackColor = NexoraColors.Primary,
                                        checkedThumbColor = Color.White,
                                    ),
                                )
                                IconButton(onClick = {
                                    scope.launch {
                                        try {
                                            withContext(Dispatchers.IO) {
                                                contentManager.delete(category, item)
                                            }
                                            onNotify("Dihapus: ${item.displayName}")
                                            reloadLocal()
                                        } catch (e: Exception) {
                                            onNotify(e.message ?: "Gagal menghapus file.")
                                        }
                                    }
                                }) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Hapus",
                                        tint = NexoraColors.Danger,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            ContentTab.BROWSE -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari ${title.lowercase()} di Modrinth...", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    AuroraPrimaryButton(
                        text = "Cari",
                        icon = Icons.Rounded.Search,
                        onClick = { runSearch(searchQuery) },
                    )
                }

                if (loadingBrowse) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = NexoraColors.Secondary)
                    }
                } else if (browseError != null) {
                    GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        Text(
                            text = browseError.orEmpty(),
                            color = NexoraColors.Warning,
                            modifier = Modifier.padding(16.dp),
                            fontSize = 12.sp,
                        )
                    }
                } else if (searchResults.isEmpty()) {
                    GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                        Text(
                            text = "Tidak ada hasil untuk filter ini.",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    searchResults.forEach { proj: ModrinthClient.ProjectSummary ->
                        val isInstallingThis = installingProjectId == proj.projectId
                        GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 15.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = proj.title.orEmpty(),
                                        fontWeight = FontWeight.Bold,
                                        color = NexoraColors.TextPrimary,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${proj.author.orEmpty()} · ${ModrinthClient.formatDownloads(proj.downloads)} unduhan · ${proj.latestVersionRange}",
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = NexoraColors.Secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = proj.description.orEmpty(),
                                        fontSize = 11.sp,
                                        color = NexoraColors.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                OutlinedButton(
                                    enabled = !isInstallingThis && installingProjectId == null,
                                    onClick = {
                                        scope.launch {
                                            installingProjectId = proj.projectId
                                            try {
                                                val installedFile: File = withContext(Dispatchers.IO) {
                                                    val versions = modrinthClient.fetchVersions(
                                                        proj.projectId,
                                                        category,
                                                        state.selectedVersionId,
                                                        if (category == ContentManager.Category.MOD) selectedLoader else "all",
                                                    )
                                                    val best = versions.firstOrNull()
                                                        ?: throw IllegalStateException("Tidak ada file kompatibel untuk MC ${state.selectedVersionId}.")
                                                    contentManager.installFromModrinth(
                                                        category,
                                                        best.filename,
                                                        best.downloadUrl,
                                                        best.sha512,
                                                    )
                                                }
                                                onNotify("Terpasang: ${installedFile.name}")
                                                reloadLocal()
                                            } catch (e: Exception) {
                                                onNotify(e.message ?: "Gagal memasang ${proj.title}.")
                                            } finally {
                                                installingProjectId = null
                                            }
                                        }
                                    },
                                ) {
                                    if (isInstallingThis) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = NexoraColors.Secondary,
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("Install", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ModpacksHubScreen(onNavigate: (NexoraDestination) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            title = "Modpacks",
            subtitle = "Kelola paket mod, resource pack, dan shader untuk instance Minecraft Java.",
        )
        GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp, strong = true) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Instalasi Otomatis .mrpack", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Ekstraktor otomatis Modrinth .mrpack belum aktif di build ini. Sementara itu, kamu bisa memasang Mods, Resource Packs, Shaders, dan Minecraft Versions langsung lewat tab di bawah ini.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AuroraPrimaryButton(text = "Mods", icon = Icons.Rounded.Extension) {
                        onNavigate(NexoraDestination.MODS)
                    }
                    OutlinedButton(onClick = { onNavigate(NexoraDestination.RESOURCE_PACKS) }) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Resource Packs", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { onNavigate(NexoraDestination.SHADERS) }) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Shaders", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadsHubScreen(onNotify: (String) -> Unit) {
    val context = LocalContext.current
    val taskManager = remember(context) { TaskManager.getInstance(context) }
    var tasks by remember { mutableStateOf<List<TaskItem>>(taskManager.tasksSnapshot) }

    DisposableEffect(taskManager) {
        val listener = TaskManager.TasksListener { updated: List<TaskItem> ->
            tasks = updated
        }
        taskManager.addListener(listener)
        onDispose { taskManager.removeListener(listener) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Downloads", style = MaterialTheme.typography.headlineMedium, fontSize = 22.sp)
                Text(
                    "Antrean unduhan & instalasi persisten (WorkManager).",
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 11.5.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val retried = taskManager.retryAllFailed()
                    onNotify("Mengulang $retried tugas gagal.")
                }) {
                    Text("Retry Failed", fontSize = 11.sp)
                }
                OutlinedButton(onClick = {
                    val cleared = taskManager.clearCompleted()
                    onNotify("Membersihkan $cleared tugas selesai.")
                }) {
                    Text("Clear Done", fontSize = 11.sp)
                }
            }
        }

        if (tasks.isEmpty()) {
            GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Text(
                    text = "Belum ada antrean unduhan aktif. Unduh Minecraft di Versions atau komponen di Setup.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            tasks.forEach { task: TaskItem ->
                val badgeColor = when (task.status) {
                    TaskItem.TaskStatus.COMPLETED -> NexoraColors.Success
                    TaskItem.TaskStatus.FAILED -> NexoraColors.Danger
                    TaskItem.TaskStatus.PAUSED, TaskItem.TaskStatus.CANCELLED -> NexoraColors.Warning
                    else -> NexoraColors.CyanAccent
                }
                GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 15.dp) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title.orEmpty(),
                                    fontWeight = FontWeight.Bold,
                                    color = NexoraColors.TextPrimary,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = listOfNotNull(
                                        task.type?.label,
                                        TaskItem.formatBytes(task.bytesDownloaded).takeIf { task.bytesDownloaded > 0L },
                                        TaskItem.formatSpeed(task.speedBytesPerSec).takeIf { it.isNotBlank() },
                                    ).joinToString(" · "),
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = NexoraColors.TextSecondary,
                                )
                            }
                            StatusTag(label = task.status?.label?.uppercase() ?: "QUEUED", color = badgeColor)
                        }
                        if (task.isActive) {
                            LinearProgressIndicator(
                                progress = { (task.progressPercent.coerceIn(0, 100)) / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = badgeColor,
                                trackColor = Color.White.copy(alpha = 0.08f),
                            )
                        }
                        val errMsg: String = task.errorMessage.orEmpty()
                        if (errMsg.isNotBlank()) {
                            Text(
                                text = errMsg,
                                fontSize = 11.sp,
                                color = NexoraColors.Danger,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (task.canPause()) {
                                OutlinedButton(onClick = { taskManager.pauseTask(task.id) }) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Pause", fontSize = 11.sp)
                                }
                            }
                            if (task.canResume()) {
                                OutlinedButton(onClick = { taskManager.resumeTask(task.id) }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Resume", fontSize = 11.sp)
                                }
                            }
                            if (task.canRetry()) {
                                OutlinedButton(onClick = { taskManager.retryTask(task.id) }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Retry", fontSize = 11.sp)
                                }
                            }
                            if (task.canCancel()) {
                                OutlinedButton(onClick = { taskManager.cancelTask(task.id) }) {
                                    Text("Cancel", fontSize = 11.sp, color = NexoraColors.Warning)
                                }
                            }
                            if (task.canRemove()) {
                                OutlinedButton(onClick = { taskManager.removeTask(task.id) }) {
                                    Text("Remove", fontSize = 11.sp, color = NexoraColors.Danger)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilesHubScreen(onNotify: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fileManager = remember(context) { MinecraftFileManager(context) }
    val rootDir: File = remember(fileManager) {
        fileManager.ensureDirectoryStructure()
        fileManager.rootDir
    }
    var currentDir by remember { mutableStateOf(rootDir) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }

    fun loadDir(dir: File) {
        scope.launch {
            val list: List<File> = withContext(Dispatchers.IO) {
                dir.listFiles()?.sortedWith(
                    compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
                ) ?: emptyList()
            }
            entries = list
        }
    }

    LaunchedEffect(currentDir) {
        loadDir(currentDir)
    }

    val isAtRoot = currentDir.canonicalPath == rootDir.canonicalPath

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!isAtRoot) {
                    IconButton(onClick = {
                        val parent = currentDir.parentFile
                        if (parent != null && parent.canonicalPath.startsWith(rootDir.canonicalPath)) {
                            currentDir = parent
                        } else {
                            currentDir = rootDir
                        }
                    }) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Naik folder", tint = NexoraColors.TextPrimary)
                    }
                }
                Column {
                    Text("File Manager", style = MaterialTheme.typography.headlineMedium, fontSize = 22.sp)
                    Text(
                        currentDir.absolutePath,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            OutlinedButton(onClick = { loadDir(currentDir) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Refresh", fontSize = 11.sp)
            }
        }

        if (entries.isEmpty()) {
            GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Text(
                    text = "Folder ini kosong.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            entries.forEach { file: File ->
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (file.isDirectory) {
                                currentDir = file
                            }
                        },
                    cornerRadius = 14.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (file.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                            contentDescription = null,
                            tint = if (file.isDirectory) NexoraColors.Secondary else NexoraColors.CyanAccent,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.name,
                                fontWeight = FontWeight.SemiBold,
                                color = NexoraColors.TextPrimary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (file.isDirectory) "Folder" else ContentManager.formatFileSize(file.length()),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = NexoraColors.TextSecondary,
                            )
                        }
                        if (file.isFile) {
                            IconButton(onClick = {
                                scope.launch {
                                    val deleted = withContext(Dispatchers.IO) {
                                        if (file.canonicalPath.startsWith(rootDir.canonicalPath)) {
                                            file.delete()
                                        } else {
                                            false
                                        }
                                    }
                                    onNotify(if (deleted) "Dihapus: ${file.name}" else "Gagal menghapus ${file.name}")
                                    loadDir(currentDir)
                                }
                            }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Hapus file", tint = NexoraColors.Danger, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (active) Color.White else NexoraColors.TextSecondary,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (active) NexoraColors.Primary.copy(alpha = 0.85f)
                else Color.White.copy(alpha = 0.06f)
            )
            .border(
                width = 1.dp,
                color = if (active) NexoraColors.Secondary else NexoraColors.GlassBorderSubtle,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun StatusTag(label: String, color: Color) {
    Text(
        text = label,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}
