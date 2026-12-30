package com.nexora.launcher.compose.model

import androidx.compose.runtime.Immutable
import com.nexora.launcher.compose.theme.GlassConfig
import com.nexora.launcher.compose.theme.NexoraLayoutConfig
import com.nexora.launcher.engine.RendererProfileManager
import com.nexora.launcher.launch.LaunchConfig

@Immutable
data class RuntimeStatusItem(
    val javaMajor: Int,
    val displayName: String,
    val abiLabel: String,
    val compatible: Boolean,
    val complete: Boolean,
    val missingFiles: List<String>,
)

@Immutable
data class RendererStatusItem(
    val renderer: LaunchConfig.Renderer,
    val status: RendererProfileManager.ReadinessStatus,
    val libraryFile: String,
    val reason: String,
    val hardwareCompatible: Boolean,
    val binaryValidForAbi: Boolean,
    val loadVerified: Boolean,
) {
    val isReady: Boolean get() = status == RendererProfileManager.ReadinessStatus.READY
}

@Immutable
data class AccountItemUi(
    val id: String,
    val username: String,
    val uuid: String,
    val modeLabel: String,
    val isActive: Boolean,
    val isMicrosoft: Boolean = false,
    val authStatusLabel: String = "Offline Only",
    val requiresReauth: Boolean = false,
)

@Immutable
data class VersionItemUi(
    val versionId: String,
    val loaderType: String,
    val baseMcVersion: String,
    val installed: Boolean,
)

@Immutable
data class LauncherTaskUi(
    val id: String,
    val title: String,
    val detail: String,
    val progress: Float,
    val statusLabel: String,
    val errorLog: String? = null,
)

@Immutable
data class NexoraUiState(
    val loading: Boolean = true,
    val primaryAbi: String = "unknown",
    val is64Bit: Boolean = false,
    val androidRelease: String = "",
    val androidApiLevel: Int = 0,
    val totalRamMb: Int = 0,
    val availableRamMb: Int = 0,
    val isLowRamDevice: Boolean = false,
    val glesLabel: String = "",
    val vulkanLabel: String = "",
    val gpuDriverLabel: String = "",
    val selectedVersionId: String = "1.21.4",
    val allocatedRamMb: Int = 1536,
    val minRamMb: Int = 512,
    val maxAllowedRamMb: Int = 2048,
    val selectedJavaMajor: Int = 21,
    val autoSelectJava: Boolean = true,
    val selectedRenderer: LaunchConfig.Renderer = LaunchConfig.Renderer.GL4ES,
    val gl4esNoError: Boolean = true,
    val zinkLazyDescriptors: Boolean = true,
    val mobileGluesMultidraw: Boolean = true,
    val gameDirectory: String = "",
    val runtimes: List<RuntimeStatusItem> = emptyList(),
    val renderers: List<RendererStatusItem> = emptyList(),
    val accounts: List<AccountItemUi> = emptyList(),
    val installedVersions: List<VersionItemUi> = emptyList(),
    val tasks: List<LauncherTaskUi> = emptyList(),
    val engineDiagnosticLines: List<String> = emptyList(),
    val launchBlockerMessage: String? = null,
    val lastNotification: String? = null,
    val glassConfig: GlassConfig = GlassConfig(),
    val layoutConfig: NexoraLayoutConfig = NexoraLayoutConfig(),
    val setupCompleted: Boolean = false,
    val setupError: String? = null,
    val accountRedirectReason: String? = null,
) {
    val activeAccount: AccountItemUi?
        get() = accounts.firstOrNull { it.isActive }

    val selectedRendererStatus: RendererStatusItem?
        get() = renderers.firstOrNull { it.renderer == selectedRenderer }

    val readinessScore: Int
        get() {
            var score = 0
            if (activeAccount != null) score += 25
            if (installedVersions.any { it.versionId == selectedVersionId && it.installed }) score += 25
            if (runtimes.any { it.javaMajor == selectedJavaMajor && it.complete && it.compatible }) score += 25
            if (selectedRendererStatus?.isReady == true) score += 25
            return score
        }

    val isLaunchReady: Boolean
        get() = launchBlockerMessage == null && readinessScore == 100
}
