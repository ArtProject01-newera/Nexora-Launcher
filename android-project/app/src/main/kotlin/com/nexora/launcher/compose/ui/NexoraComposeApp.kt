package com.nexora.launcher.compose.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexora.launcher.compose.navigation.NexoraDestination
import com.nexora.launcher.compose.theme.AuroraBackdrop
import com.nexora.launcher.compose.theme.NavPanelSide
import com.nexora.launcher.compose.theme.NexoraColors
import com.nexora.launcher.compose.theme.NexoraGlassTheme
import com.nexora.launcher.compose.ui.screens.AccountsScreen
import com.nexora.launcher.compose.ui.screens.ControlsHubScreen
import com.nexora.launcher.compose.ui.screens.DownloadsHubScreen
import com.nexora.launcher.compose.ui.screens.FilesHubScreen
import com.nexora.launcher.compose.ui.screens.FirstTimeSetupScreen
import com.nexora.launcher.compose.ui.screens.HomeDashboardScreen
import com.nexora.launcher.compose.ui.screens.ModContentScreen
import com.nexora.launcher.compose.ui.screens.ModpacksHubScreen
import com.nexora.launcher.compose.ui.screens.SettingsHubScreen
import com.nexora.launcher.compose.ui.screens.VersionsHubScreen
import com.nexora.launcher.compose.ui.screens.WelcomeAccountScreen
import com.nexora.launcher.content.ContentManager
import kotlinx.coroutines.launch

/**
 * Single unified responsive Compose shell for all 11 NEXORA destinations:
 * - Landscape / Tablet (>= 600dp): scrollable frosted NavigationRail sidebar
 * - Portrait phone (< 600dp): compact 5-item NavigationBar + ModalNavigationDrawer
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NexoraComposeApp(viewModel: NexoraLauncherViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeDest by remember { mutableStateOf(NexoraDestination.HOME) }
    val snackbarHost = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val allItems = remember { NexoraDestination.entries }
    val bottomItems = remember { NexoraDestination.entries.filter { it.bottomBar } }

    LaunchedEffect(state.lastNotification) {
        val message = state.lastNotification ?: return@LaunchedEffect
        snackbarHost.showSnackbar(message)
        viewModel.clearNotification()
    }

    LaunchedEffect(state.accountRedirectReason) {
        if (state.accountRedirectReason != null) {
            activeDest = NexoraDestination.ACCOUNTS
            viewModel.clearAccountRedirect()
        }
    }

    NexoraGlassTheme(glassConfig = state.glassConfig, layoutConfig = state.layoutConfig) {
        Box(modifier = Modifier.fillMaxSize()) {
            AuroraBackdrop()

            if (state.loading && state.accounts.isEmpty() && state.setupComponents.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    androidx.compose.material3.CircularProgressIndicator(color = NexoraColors.Secondary)
                }
            } else if (!state.loading && state.accounts.isEmpty()) {
                Scaffold(
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(hostState = snackbarHost) },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        WelcomeAccountScreen(
                            onCreateOffline = viewModel::createOfflineAccount,
                            onStartMicrosoftAuth = viewModel::openMicrosoftAuthPrompt,
                        )
                    }
                }
            } else if (!state.setupCompleted) {
                Scaffold(
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(hostState = snackbarHost) },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        FirstTimeSetupScreen(
                            state = state,
                            onRetryChecks = viewModel::refreshDiagnostics,
                            onStartInstallAll = { viewModel.startComponentInstall(null) },
                            onInstallComponent = { id: String -> viewModel.startComponentInstall(id) },
                            onCancelInstall = viewModel::cancelComponentInstall,
                            onCompleteSetup = viewModel::completeFirstTimeSetup,
                        )
                    }
                }
            } else BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWide = maxWidth >= 600.dp

                val contentBody: @Composable (Modifier) -> Unit = { mod ->
                    Box(modifier = mod) {
                        when (activeDest) {
                            NexoraDestination.HOME -> HomeDashboardScreen(
                                state = state,
                                isWideScreen = isWide,
                                onNavigate = { activeDest = it },
                                onPlayClick = { viewModel.launchMinecraft() },
                                onRefreshClick = { viewModel.refreshDiagnostics() },
                                onToggleAutoJava = { viewModel.setAutoSelectJava(it) },
                            )
                            NexoraDestination.ACCOUNTS -> AccountsScreen(
                                state = state,
                                onCreateOffline = viewModel::createOfflineAccount,
                                onSelectAccount = viewModel::selectAccount,
                                onDeleteAccount = viewModel::deleteAccount,
                                onStartMicrosoftAuth = viewModel::openMicrosoftAuthPrompt,
                            )
                            NexoraDestination.CONTROLS -> ControlsHubScreen(
                                onOpenControlsEditor = viewModel::openControlEditor,
                            )
                            NexoraDestination.SETTINGS -> SettingsHubScreen(
                                state = state,
                                onSetRamMb = viewModel::setAllocatedRamMb,
                                onToggleAutoJava = viewModel::setAutoSelectJava,
                                onSelectRenderer = viewModel::selectRenderer,
                                onToggleRendererFlags = viewModel::setRendererFlags,
                                onSelectGlassTheme = viewModel::updateGlassTheme,
                                onToggleBlur = viewModel::updateGlassBlurEnabled,
                                onBlurRadius = viewModel::updateGlassBlurRadius,
                                onSurfaceAlpha = viewModel::updateGlassOpacity,
                                onRescan = viewModel::refreshDiagnostics,
                                onResetSetup = viewModel::resetFirstTimeSetup,
                                onUpdateLayout = viewModel::updateLayoutConfig,
                                onResetLayout = viewModel::resetLayoutConfig,
                            )
                            NexoraDestination.VERSIONS -> VersionsHubScreen(
                                state = state,
                                onRefreshInstalled = viewModel::refreshDiagnostics,
                                onNotify = { msg: String -> scope.launch { snackbarHost.showSnackbar(msg) } },
                            )
                            NexoraDestination.MODS -> ModContentScreen(
                                category = ContentManager.Category.MOD,
                                title = "Mods",
                                state = state,
                                onNotify = { msg: String -> scope.launch { snackbarHost.showSnackbar(msg) } },
                            )
                            NexoraDestination.MODPACKS -> ModpacksHubScreen(
                                onNavigate = { activeDest = it },
                            )
                            NexoraDestination.RESOURCE_PACKS -> ModContentScreen(
                                category = ContentManager.Category.RESOURCE_PACK,
                                title = "Resource Packs",
                                state = state,
                                onNotify = { msg: String -> scope.launch { snackbarHost.showSnackbar(msg) } },
                            )
                            NexoraDestination.SHADERS -> ModContentScreen(
                                category = ContentManager.Category.SHADER_PACK,
                                title = "Shaders",
                                state = state,
                                onNotify = { msg: String -> scope.launch { snackbarHost.showSnackbar(msg) } },
                            )
                            NexoraDestination.DOWNLOADS -> DownloadsHubScreen(
                                onNotify = { msg: String -> scope.launch { snackbarHost.showSnackbar(msg) } },
                            )
                            NexoraDestination.FILES -> FilesHubScreen(
                                onNotify = { msg: String -> scope.launch { snackbarHost.showSnackbar(msg) } },
                            )
                        }
                    }
                }

                if (isWide) {
                    Scaffold(
                        containerColor = Color.Transparent,
                        snackbarHost = { SnackbarHost(hostState = snackbarHost) },
                    ) { innerPadding ->
                        val railBlock: @Composable () -> Unit = {
                            Column(
                                modifier = Modifier
                                    .width(142.dp)
                                    .fillMaxHeight()
                                    .background(NexoraColors.Surface.copy(alpha = 0.72f))
                                    .border(
                                        width = 0.5.dp,
                                        color = NexoraColors.GlassBorderSubtle,
                                    )
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "NEXORA",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NexoraColors.Secondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                                allItems.forEach { dest ->
                                    val selected = activeDest == dest
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (selected) NexoraColors.Primary.copy(alpha = 0.85f)
                                                else Color.Transparent
                                            )
                                            .clickable { activeDest = dest }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = dest.icon,
                                            contentDescription = dest.label,
                                            tint = if (selected) Color.White else NexoraColors.TextSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = dest.label,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) Color.White else NexoraColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            if (state.layoutConfig.navSide == NavPanelSide.LEFT) {
                                railBlock()
                                contentBody(Modifier.weight(1f).fillMaxHeight())
                            } else {
                                contentBody(Modifier.weight(1f).fillMaxHeight())
                                railBlock()
                            }
                        }
                    }
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        drawerContent = {
                            ModalDrawerSheet(
                                drawerContainerColor = NexoraColors.Surface.copy(alpha = 0.96f),
                                modifier = Modifier.width(280.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState())
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        text = "NEXORA LAUNCHER",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = NexoraColors.TextPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                    )
                                    allItems.forEach { dest ->
                                        NavigationDrawerItem(
                                            selected = activeDest == dest,
                                            onClick = {
                                                activeDest = dest
                                                scope.launch { drawerState.close() }
                                            },
                                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                                            label = { Text(dest.label) },
                                        )
                                    }
                                }
                            }
                        },
                    ) {
                        Scaffold(
                            containerColor = Color.Transparent,
                            snackbarHost = { SnackbarHost(hostState = snackbarHost) },
                            topBar = {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = NexoraColors.Surface.copy(alpha = 0.72f),
                                        titleContentColor = NexoraColors.TextPrimary,
                                    ),
                                    navigationIcon = {
                                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Menu,
                                                contentDescription = "Open navigation menu",
                                                tint = NexoraColors.TextPrimary,
                                            )
                                        }
                                    },
                                    title = {
                                        Text(
                                            text = if (activeDest == NexoraDestination.HOME) "NEXORA" else activeDest.label,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp,
                                        )
                                    },
                                )
                            },
                            bottomBar = {
                                NavigationBar(containerColor = NexoraColors.Surface.copy(alpha = 0.88f)) {
                                    bottomItems.forEach { dest ->
                                        NavigationBarItem(
                                            selected = activeDest == dest,
                                            onClick = { activeDest = dest },
                                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                                            label = { Text(dest.label, maxLines = 1, fontSize = 10.sp) },
                                        )
                                    }
                                }
                            },
                        ) { innerPadding ->
                            contentBody(Modifier.fillMaxSize().padding(innerPadding))
                        }
                    }
                }
            }
        }
    }
}
