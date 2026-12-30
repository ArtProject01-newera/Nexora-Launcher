package com.nexora.launcher.compose.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexora.launcher.compose.engine.NexoraEngineCoordinator
import com.nexora.launcher.compose.model.NexoraUiState
import com.nexora.launcher.compose.theme.GlassBackdropTheme
import com.nexora.launcher.compose.theme.GlassConfig
import com.nexora.launcher.compose.theme.HomeLayoutStyle
import com.nexora.launcher.compose.theme.LandscapeLayoutMode
import com.nexora.launcher.compose.theme.NavPanelSide
import com.nexora.launcher.compose.theme.NexoraLayoutConfig
import com.nexora.launcher.controls.ControlEditorActivity
import com.nexora.launcher.controls.GameplayActivity
import com.nexora.launcher.launch.LaunchConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for the Jetpack Compose NEXORA Launcher shell.
 * Keeps all heavy hardware/runtime/ELF inspection off the main thread via coroutines.
 */
class NexoraLauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val coordinator = NexoraEngineCoordinator(application)
    private val setupPrefs = application.getSharedPreferences(SETUP_PREFS_NAME, Context.MODE_PRIVATE)
    private val layoutPrefs = application.getSharedPreferences(LAYOUT_PREFS_NAME, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        NexoraUiState(
            setupCompleted = setupPrefs.getBoolean(KEY_SETUP_COMPLETED, false),
            layoutConfig = readPersistedLayout(),
        )
    )
    val uiState: StateFlow<NexoraUiState> = _uiState.asStateFlow()

    init {
        refreshDiagnostics()
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            val current = _uiState.value
            val refreshed = try {
                coordinator.loadSnapshot(
                    currentGlass = current.glassConfig,
                    existingTasks = current.tasks,
                ).copy(
                    setupCompleted = setupPrefs.getBoolean(KEY_SETUP_COMPLETED, false),
                    layoutConfig = current.layoutConfig,
                    setupError = null,
                )
            } catch (e: Exception) {
                current.copy(
                    loading = false,
                    setupError = e.message ?: "Failed to verify device and runtime status",
                )
            }
            _uiState.value = refreshed
        }
    }

    fun updateLayoutConfig(transform: (NexoraLayoutConfig) -> NexoraLayoutConfig) {
        val next = transform(_uiState.value.layoutConfig)
        persistLayout(next)
        _uiState.update { it.copy(layoutConfig = next) }
    }

    fun resetLayoutConfig() {
        val defaults = NexoraLayoutConfig()
        persistLayout(defaults)
        _uiState.update {
            it.copy(
                layoutConfig = defaults,
                lastNotification = "Restored NEXORA default layout.",
            )
        }
    }

    private fun readPersistedLayout(): NexoraLayoutConfig {
        val landscape = runCatching {
            LandscapeLayoutMode.valueOf(layoutPrefs.getString("landscape_layout", LandscapeLayoutMode.AUTO.name)!!)
        }.getOrDefault(LandscapeLayoutMode.AUTO)
        val side = runCatching {
            NavPanelSide.valueOf(layoutPrefs.getString("nav_side", NavPanelSide.LEFT.name)!!)
        }.getOrDefault(NavPanelSide.LEFT)
        val home = runCatching {
            HomeLayoutStyle.valueOf(layoutPrefs.getString("home_style", HomeLayoutStyle.DEFAULT.name)!!)
        }.getOrDefault(HomeLayoutStyle.DEFAULT)
        return NexoraLayoutConfig(
            landscapeLayout = landscape,
            navSide = side,
            homeStyle = home,
            spacingDp = layoutPrefs.getFloat("spacing_dp", 14f).coerceIn(8f, 24f),
            paddingDp = layoutPrefs.getFloat("padding_dp", 16f).coerceIn(10f, 26f),
            componentScale = layoutPrefs.getFloat("component_scale", 1f).coerceIn(0.85f, 1.15f),
            iconScale = layoutPrefs.getFloat("icon_scale", 1f).coerceIn(0.85f, 1.25f),
            textScale = layoutPrefs.getFloat("text_scale", 1f).coerceIn(0.90f, 1.15f),
            showHomeHero = layoutPrefs.getBoolean("show_home_hero", true),
            showHomeStatus = layoutPrefs.getBoolean("show_home_status", true),
            showHomeQuickAccess = layoutPrefs.getBoolean("show_home_quick_access", true),
        )
    }

    private fun persistLayout(cfg: NexoraLayoutConfig) {
        layoutPrefs.edit()
            .putString("landscape_layout", cfg.landscapeLayout.name)
            .putString("nav_side", cfg.navSide.name)
            .putString("home_style", cfg.homeStyle.name)
            .putFloat("spacing_dp", cfg.spacingDp)
            .putFloat("padding_dp", cfg.paddingDp)
            .putFloat("component_scale", cfg.componentScale)
            .putFloat("icon_scale", cfg.iconScale)
            .putFloat("text_scale", cfg.textScale)
            .putBoolean("show_home_hero", cfg.showHomeHero)
            .putBoolean("show_home_status", cfg.showHomeStatus)
            .putBoolean("show_home_quick_access", cfg.showHomeQuickAccess)
            .apply()
    }

    fun completeFirstTimeSetup() {
        val state = _uiState.value
        val compatible = state.runtimes.filter { it.compatible }
        val runtimesOk = compatible.isNotEmpty() && compatible.all { it.complete }
        val renderersOk = state.renderers.any { it.isReady }
        if (!runtimesOk || !renderersOk || state.setupError != null) {
            _uiState.update {
                it.copy(
                    lastNotification = "Mandatory runtime or renderer binaries are missing; setup not marked complete.",
                )
            }
            return
        }
        setupPrefs.edit()
            .putBoolean(KEY_SETUP_COMPLETED, true)
            .putLong(KEY_SETUP_COMPLETED_AT, System.currentTimeMillis())
            .apply()
        _uiState.update {
            it.copy(
                setupCompleted = true,
                setupError = null,
                lastNotification = "First-Time Setup completed. Wizard will stay hidden on future launches.",
            )
        }
    }

    fun resetFirstTimeSetup() {
        setupPrefs.edit()
            .remove(KEY_SETUP_COMPLETED)
            .remove(KEY_SETUP_COMPLETED_AT)
            .apply()
        _uiState.update {
            it.copy(
                setupCompleted = false,
                lastNotification = "First-Time Setup reset. Onboarding wizard re-enabled.",
            )
        }
    }

    fun selectRenderer(renderer: LaunchConfig.Renderer) {
        viewModelScope.launch {
            coordinator.persistConfigUpdate { cfg -> cfg.renderer = renderer }
            refreshDiagnostics()
        }
    }

    fun setRendererFlags(
        gl4esNoError: Boolean = _uiState.value.gl4esNoError,
        zinkLazyDescriptors: Boolean = _uiState.value.zinkLazyDescriptors,
        mobileGluesMultidraw: Boolean = _uiState.value.mobileGluesMultidraw,
    ) {
        viewModelScope.launch {
            coordinator.persistConfigUpdate { cfg ->
                cfg.gl4esNoError = gl4esNoError
                cfg.zinkLazyDescriptors = zinkLazyDescriptors
                cfg.mobileGluesMultidraw = mobileGluesMultidraw
            }
            refreshDiagnostics()
        }
    }

    fun setAutoSelectJava(enabled: Boolean) {
        viewModelScope.launch {
            coordinator.persistConfigUpdate { cfg -> cfg.autoSelectJava = enabled }
            refreshDiagnostics()
        }
    }

    fun setAllocatedRamMb(ramMb: Int) {
        val clamped = ramMb.coerceIn(512, _uiState.value.maxAllowedRamMb)
        viewModelScope.launch {
            coordinator.persistConfigUpdate { cfg -> cfg.allocatedRamMb = clamped }
            _uiState.update { it.copy(allocatedRamMb = clamped) }
        }
    }

    fun updateGlassTheme(theme: GlassBackdropTheme) {
        _uiState.update { it.copy(glassConfig = it.glassConfig.copy(theme = theme)) }
    }

    fun updateGlassBlurEnabled(enabled: Boolean) {
        _uiState.update { it.copy(glassConfig = it.glassConfig.copy(enableBlur = enabled)) }
    }

    fun updateGlassBlurRadius(radiusDp: Float) {
        _uiState.update { it.copy(glassConfig = it.glassConfig.copy(blurRadiusDp = radiusDp)) }
    }

    fun updateGlassOpacity(alpha: Float) {
        _uiState.update { it.copy(glassConfig = it.glassConfig.copy(surfaceAlpha = alpha)) }
    }

    fun createOfflineAccount(username: String) {
        viewModelScope.launch {
            try {
                coordinator.createOfflineAccount(username)
                _uiState.update { it.copy(lastNotification = "Created offline profile \"$username\"") }
                refreshDiagnostics()
            } catch (e: IllegalArgumentException) {
                _uiState.update { it.copy(lastNotification = e.message ?: "Invalid username") }
            }
        }
    }

    fun selectAccount(id: String) {
        viewModelScope.launch {
            if (id.startsWith("ms_")) {
                coordinator.clearActiveOfflineAccount()
            } else {
                coordinator.selectOfflineAccount(id)
            }
            refreshDiagnostics()
        }
    }

    fun deleteAccount(id: String) {
        viewModelScope.launch {
            if (id.startsWith("ms_")) {
                coordinator.signOutMicrosoft()
                _uiState.update { it.copy(lastNotification = "Microsoft account signed out and cleared from Keystore.") }
            } else {
                coordinator.deleteOfflineAccount(id)
                _uiState.update { it.copy(lastNotification = "Removed offline profile.") }
            }
            refreshDiagnostics()
        }
    }

    fun openMicrosoftAuthPrompt() {
        val hasClientId = com.nexora.launcher.BuildConfig.MICROSOFT_CLIENT_ID.isNotEmpty()
        _uiState.update {
            it.copy(
                lastNotification = if (hasClientId) {
                    "Start official Microsoft OAuth Device Code sign-in via MicrosoftAuthManager."
                } else {
                    "Configure BuildConfig.MICROSOFT_CLIENT_ID in Gradle / GitHub Actions to enable official Microsoft sign-in."
                },
            )
        }
    }

    fun clearAccountRedirect() {
        _uiState.update { it.copy(accountRedirectReason = null) }
    }

    fun openControlEditor() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, ControlEditorActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
    }

    /**
     * Strictly refuses to launch Minecraft when no valid account is selected,
     * a Microsoft session requires re-authentication, or runtime/renderer verification fails.
     */
    fun launchMinecraft() {
        val state = _uiState.value
        val active = state.activeAccount
        if (active == null) {
            _uiState.update {
                it.copy(
                    accountRedirectReason = "Select or add a Minecraft account before launching.",
                    lastNotification = "Select or add a Minecraft account before launching.",
                )
            }
            return
        }
        if (active.isMicrosoft && active.requiresReauth) {
            _uiState.update {
                it.copy(
                    accountRedirectReason = "Microsoft session for ${active.username} requires re-authentication.",
                    lastNotification = "Microsoft session expired. Re-authenticate in Accounts.",
                )
            }
            return
        }
        if (!state.isLaunchReady) {
            _uiState.update {
                it.copy(
                    lastNotification = state.launchBlockerMessage
                        ?: "Launch blocked: complete runtime, account, version, and native renderer verification first.",
                )
            }
            return
        }
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, GameplayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("version_id", state.selectedVersionId)
        }
        ctx.startActivity(intent)
    }

    fun exportConfigSnapshot(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val json = coordinator.exportConfigJson()
            onReady(json)
        }
    }

    fun clearNotification() {
        _uiState.update { it.copy(lastNotification = null) }
    }

    companion object {
        private const val SETUP_PREFS_NAME = "nexora_setup_prefs"
        private const val LAYOUT_PREFS_NAME = "nexora_layout_prefs"
        private const val KEY_SETUP_COMPLETED = "setup_completed_v1"
        private const val KEY_SETUP_COMPLETED_AT = "setup_completed_at_ms"
    }
}
