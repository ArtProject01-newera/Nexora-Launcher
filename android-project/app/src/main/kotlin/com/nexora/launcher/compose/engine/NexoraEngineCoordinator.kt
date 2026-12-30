package com.nexora.launcher.compose.engine

import android.content.Context
import com.nexora.launcher.auth.MicrosoftAuthManager
import com.nexora.launcher.auth.OfflineAccountManager
import com.nexora.launcher.compose.model.AccountItemUi
import com.nexora.launcher.compose.model.LauncherTaskUi
import com.nexora.launcher.compose.model.NexoraUiState
import com.nexora.launcher.compose.model.RendererStatusItem
import com.nexora.launcher.compose.model.RuntimeStatusItem
import com.nexora.launcher.compose.model.VersionItemUi
import com.nexora.launcher.compose.theme.GlassConfig
import com.nexora.launcher.engine.PojavCompatibleEngineProvider
import com.nexora.launcher.engine.RendererProfileManager
import com.nexora.launcher.files.MinecraftFileManager
import com.nexora.launcher.launch.LaunchConfig
import com.nexora.launcher.minecraft.InstalledVersionStore
import com.nexora.launcher.runtime.DeviceHardwareInspector
import com.nexora.launcher.runtime.JavaRuntimeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Idiomatic Kotlin coroutine coordinator delegating to the REAL existing NEXORA Java engine
 * subsystems (DeviceHardwareInspector, JavaRuntimeManager, RendererProfileManager,
 * PojavCompatibleEngineProvider, InstalledVersionStore, OfflineAccountManager).
 *
 * Strictly honest: never fakes installed runtimes, renderer readiness, or Minecraft launches.
 */
class NexoraEngineCoordinator(context: Context) {

    private val appContext = context.applicationContext
    private val fileManager = MinecraftFileManager(appContext)
    private val versionStore = InstalledVersionStore(fileManager)
    private val offlineAccounts = OfflineAccountManager(appContext)
    private val javaManager = JavaRuntimeManager(appContext)
    private val engineProvider = PojavCompatibleEngineProvider()

    suspend fun loadSnapshot(
        currentGlass: GlassConfig = GlassConfig(),
        existingTasks: List<LauncherTaskUi> = emptyList(),
    ): NexoraUiState = withContext(Dispatchers.IO) {
        val hw = DeviceHardwareInspector.inspect(appContext)
        val config = LaunchConfig.loadOrDefault(appContext, "1.21.4")
        val maxRam = if ("armeabi-v7a" == hw.primaryAbi) {
            LaunchConfig.ARMV7_MAX_HEAP_MB
        } else {
            LaunchConfig.ARM64_MAX_HEAP_MB
        }

        val runtimeItems: List<RuntimeStatusItem> = listOf(8, 17, 21, 25).map { major: Int ->
            val supported: Boolean = JavaRuntimeManager.isJavaSupportedOnAbi(major, hw.primaryAbi)
            val missing = if (supported) {
                javaManager.getMissingRuntimeFiles(major)
            } else {
                listOf("Unsupported on ${hw.primaryAbi}")
            }
            RuntimeStatusItem(
                javaMajor = major,
                displayName = "OpenJDK $major",
                abiLabel = hw.primaryAbi,
                compatible = supported,
                complete = supported && missing.isEmpty(),
                missingFiles = missing,
            )
        }

        val rendererItems: List<RendererStatusItem> = LaunchConfig.Renderer.entries.map { r: LaunchConfig.Renderer ->
            val eval = RendererProfileManager.evaluateRenderer(
                appContext,
                r,
                hw.primaryAbi,
                hw.glesMajor,
                hw.supportsVulkan11,
                true,
            )
            RendererStatusItem(
                renderer = r,
                status = eval.status,
                libraryFile = eval.libraryFile,
                reason = eval.reason,
                hardwareCompatible = eval.hardwareCompatible,
                binaryValidForAbi = eval.binaryValidForAbi,
                loadVerified = eval.loadVerified,
            )
        }

        val msManager = MicrosoftAuthManager(appContext)
        val msProfile: MicrosoftAuthManager.MinecraftProfile? = msManager.cachedProfile
        val msUuid: String? = msProfile?.uuid
        val msUsername: String? = msProfile?.username
        val msItems: List<AccountItemUi> = if (msProfile != null && !msUuid.isNullOrBlank() && !msUsername.isNullOrBlank()) {
            val valid = msManager.isSessionValid(msProfile)
            val expired = msProfile.expiresAtEpochMs in 1..System.currentTimeMillis()
            listOf(
                AccountItemUi(
                    id = "ms_$msUuid",
                    username = msUsername,
                    uuid = msUuid,
                    modeLabel = "Microsoft Account",
                    isActive = valid && offlineAccounts.activeProfileId == null,
                    isMicrosoft = true,
                    authStatusLabel = when {
                        valid -> "Authenticated"
                        expired -> "Expired"
                        else -> "Re-auth Required"
                    },
                    requiresReauth = !valid,
                )
            )
        } else {
            emptyList()
        }

        val activeId: String? = offlineAccounts.activeProfileId
        val accountItems: List<AccountItemUi> = msItems + offlineAccounts.listProfiles().map { profile: OfflineAccountManager.OfflineProfile ->
            AccountItemUi(
                id = profile.id,
                username = profile.username,
                uuid = profile.uuid,
                modeLabel = "Offline Account",
                isActive = profile.id == activeId,
                isMicrosoft = false,
                authStatusLabel = "Offline Only",
                requiresReauth = false,
            )
        }

        val vanillaVersions: List<VersionItemUi> = versionStore.installedVersionIds.sortedDescending().map { id: String ->
            VersionItemUi(versionId = id, loaderType = "VANILLA", baseMcVersion = id, installed = true)
        }
        val loaderVersions: List<VersionItemUi> = versionStore.installedLoaderProfiles.map { lp: InstalledVersionStore.LoaderProfileInfo ->
            VersionItemUi(
                versionId = lp.profileId,
                loaderType = lp.loaderType,
                baseMcVersion = lp.baseMcVersion ?: lp.profileId,
                installed = lp.fullyReady,
            )
        }

        val effectiveVersion = config.versionId?.takeIf { it.isNotBlank() }
            ?: vanillaVersions.firstOrNull()?.versionId
            ?: "1.21.4"
        val effectiveJava = config.resolveEffectiveJavaMajor(effectiveVersion, hw.primaryAbi)

        val diagnostics = engineProvider.runInitializationDiagnostics(appContext, config)
        val blocker = if (diagnostics.allReady) {
            null
        } else {
            diagnostics.lines.firstOrNull { line: String ->
                line.contains("MISSING", ignoreCase = true) ||
                    line.contains("Not Installed", ignoreCase = true) ||
                    line.contains("Not Compatible", ignoreCase = true)
            } ?: "Required native .so libraries or OpenJDK Mobile Runtime are not yet packaged."
        }

        NexoraUiState(
            loading = false,
            primaryAbi = hw.primaryAbi,
            is64Bit = hw.is64Bit,
            androidRelease = hw.androidRelease,
            androidApiLevel = hw.androidApiLevel,
            totalRamMb = hw.totalRamMb,
            availableRamMb = hw.availableRamMb,
            isLowRamDevice = hw.isLowRamDevice,
            glesLabel = hw.glesLabel,
            vulkanLabel = hw.vulkanLabel,
            gpuDriverLabel = hw.gpuDriverLabel,
            selectedVersionId = effectiveVersion,
            allocatedRamMb = config.allocatedRamMb.coerceIn(512, maxRam),
            minRamMb = config.minRamMb.coerceIn(256, config.allocatedRamMb.coerceAtLeast(256)),
            maxAllowedRamMb = maxRam,
            selectedJavaMajor = effectiveJava,
            autoSelectJava = config.autoSelectJava,
            selectedRenderer = config.renderer ?: LaunchConfig.Renderer.GL4ES,
            gl4esNoError = config.gl4esNoError,
            zinkLazyDescriptors = config.zinkLazyDescriptors,
            mobileGluesMultidraw = config.mobileGluesMultidraw,
            gameDirectory = fileManager.rootDir.absolutePath,
            runtimes = runtimeItems,
            renderers = rendererItems,
            accounts = accountItems,
            installedVersions = vanillaVersions + loaderVersions,
            tasks = existingTasks,
            engineDiagnosticLines = diagnostics.lines,
            launchBlockerMessage = blocker,
            glassConfig = currentGlass,
        )
    }

    suspend fun persistConfigUpdate(transform: (LaunchConfig) -> Unit) = withContext(Dispatchers.IO) {
        val cfg = LaunchConfig.loadOrDefault(appContext, "1.21.4")
        transform(cfg)
        cfg.save(appContext)
    }

    suspend fun createOfflineAccount(username: String): AccountItemUi = withContext(Dispatchers.IO) {
        val created = offlineAccounts.createProfile(username)
        AccountItemUi(
            id = created.id,
            username = created.username,
            uuid = created.uuid,
            modeLabel = "Offline",
            isActive = true,
        )
    }

    suspend fun selectOfflineAccount(id: String) = withContext(Dispatchers.IO) {
        offlineAccounts.activeProfileId = id
    }

    suspend fun clearActiveOfflineAccount() = withContext(Dispatchers.IO) {
        offlineAccounts.clearActiveProfile()
    }

    suspend fun deleteOfflineAccount(id: String) = withContext(Dispatchers.IO) {
        offlineAccounts.deleteProfile(id)
    }

    suspend fun signOutMicrosoft() = withContext(Dispatchers.IO) {
        MicrosoftAuthManager(appContext).signOut()
    }

    suspend fun exportConfigJson(): String = withContext(Dispatchers.IO) {
        LaunchConfig.loadOrDefault(appContext, "1.21.4").toJson()
    }
}
