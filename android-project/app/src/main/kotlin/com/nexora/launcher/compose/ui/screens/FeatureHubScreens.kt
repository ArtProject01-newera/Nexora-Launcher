package com.nexora.launcher.compose.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexora.launcher.compose.model.NexoraUiState
import com.nexora.launcher.compose.navigation.NexoraDestination
import com.nexora.launcher.compose.theme.GlassBackdropTheme
import com.nexora.launcher.compose.theme.GlassSurface
import com.nexora.launcher.compose.theme.HomeLayoutStyle
import com.nexora.launcher.compose.theme.LandscapeLayoutMode
import com.nexora.launcher.compose.theme.NavPanelSide
import com.nexora.launcher.compose.theme.NexoraColors
import com.nexora.launcher.compose.theme.NexoraLayoutConfig
import com.nexora.launcher.compose.ui.components.AuroraPrimaryButton
import com.nexora.launcher.compose.ui.components.SectionHeader
import com.nexora.launcher.launch.LaunchConfig

@Composable
fun AccountsScreen(
    state: NexoraUiState,
    onCreateOffline: (String) -> Unit,
    onSelectAccount: (String) -> Unit,
    onDeleteAccount: (String) -> Unit,
    onStartMicrosoftAuth: () -> Unit,
) {
    var draftName by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            title = "Accounts",
            subtitle = "Manage official Microsoft accounts (Keystore AES-256) and local offline profiles. No NEXORA login required.",
        )

        GlassSurface(cornerRadius = 18.dp) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Microsoft Account (Official OAuth 2.0)", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Uses official Device Code → Xbox Live → XSTS → Minecraft Services ownership check. Zero passwords stored.",
                    fontSize = 12.sp,
                    color = NexoraColors.TextSecondary,
                )
                AuroraPrimaryButton(
                    text = "Add Microsoft Account",
                    icon = Icons.Rounded.Add,
                    onClick = onStartMicrosoftAuth,
                )
            }
        }

        GlassSurface(cornerRadius = 18.dp) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Add Offline Account (Local Only)", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    label = { Text("Minecraft Username (3–16 chars)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AuroraPrimaryButton(
                    text = "Create Offline Account",
                    icon = Icons.Rounded.Add,
                    enabled = draftName.trim().length in 3..16,
                    onClick = {
                        onCreateOffline(draftName.trim())
                        draftName = ""
                    },
                )
            }
        }

        state.accounts.forEach { acc ->
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectAccount(acc.id) },
                cornerRadius = 16.dp,
                strong = acc.isActive,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = acc.username, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${acc.modeLabel} · ${acc.authStatusLabel}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                acc.isMicrosoft && !acc.requiresReauth -> NexoraColors.Success
                                acc.requiresReauth -> Color(0xFFFBBF24)
                                else -> NexoraColors.Secondary
                            },
                        )
                        Text(
                            text = acc.uuid,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = NexoraColors.TextSecondary,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (acc.isActive) "ACTIVE" else "SWITCH",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (acc.isActive) NexoraColors.Success else NexoraColors.Secondary,
                        )
                        Text(
                            text = if (acc.isMicrosoft) "Logout" else "Remove",
                            fontSize = 11.sp,
                            color = Color(0xFFFB7185),
                            modifier = Modifier.clickable { onDeleteAccount(acc.id) },
                        )
                    }
                }
            }
        }
    }
}

private enum class ControlTab(val label: String) {
    TOUCHSCREEN("Touchscreen"),
    GAMEPAD("Gamepad"),
    KEYBOARD("Keyboard"),
    MOUSE("Mouse"),
}

@Composable
fun ControlsHubScreen(onOpenControlsEditor: () -> Unit) {
    var activeTab by remember { mutableStateOf(ControlTab.TOUCHSCREEN) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            title = "Controls",
            subtitle = "Touchscreen layout editor, gamepad mapping, keyboard shortcuts, and mouse input.",
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ControlTab.entries.forEach { tab ->
                val selected = activeTab == tab
                GlassSurface(
                    modifier = Modifier.clickable { activeTab = tab },
                    cornerRadius = 12.dp,
                    strong = selected,
                    borderColor = if (selected) NexoraColors.Secondary else NexoraColors.GlassBorderSubtle,
                ) {
                    Text(
                        text = tab.label,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NexoraColors.TextPrimary,
                    )
                }
            }
        }

        GlassSurface(cornerRadius = 18.dp) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(activeTab.label, style = MaterialTheme.typography.titleMedium)
                val desc = when (activeTab) {
                    ControlTab.TOUCHSCREEN -> "Customize button positions, sizes, opacity, and key mappings in the landscape ControlEditorActivity."
                    ControlTab.GAMEPAD -> "Configure PlayStation, Xbox, Bluetooth, and USB HID controller profiles, deadzone, and axis sensitivity. Physical controller testing is required before claiming full hardware support."
                    ControlTab.KEYBOARD -> "External keyboard shortcuts map to GLFW key codes through GlfwKeyCodes."
                    ControlTab.MOUSE -> "Pointer movement, scroll, and button grab route through the native PojavLauncher GLFW input bridge once native binaries are bundled."
                }
                Text(desc, style = MaterialTheme.typography.bodyMedium)
                if (activeTab == ControlTab.TOUCHSCREEN) {
                    AuroraPrimaryButton(
                        text = "Open Touch Control Editor",
                        icon = Icons.Rounded.Gamepad,
                        onClick = onOpenControlsEditor,
                    )
                }
            }
        }
    }
}

private enum class SettingsSection(val label: String) {
    GENERAL("General"),
    APPEARANCE("Appearance"),
    JAVA_RUNTIME("Java Runtime"),
    RENDERER("Renderer"),
    STORAGE("Storage"),
    LAUNCHER("Launcher"),
    ADVANCED("Advanced"),
    ABOUT("About"),
}

@Composable
fun SettingsHubScreen(
    state: NexoraUiState,
    onSetRamMb: (Int) -> Unit,
    onToggleAutoJava: (Boolean) -> Unit,
    onSelectRenderer: (LaunchConfig.Renderer) -> Unit,
    onToggleRendererFlags: (Boolean, Boolean, Boolean) -> Unit,
    onSelectGlassTheme: (GlassBackdropTheme) -> Unit,
    onToggleBlur: (Boolean) -> Unit,
    onBlurRadius: (Float) -> Unit,
    onSurfaceAlpha: (Float) -> Unit,
    onRescan: () -> Unit,
    onResetSetup: () -> Unit,
    onUpdateLayout: ((NexoraLayoutConfig) -> NexoraLayoutConfig) -> Unit,
    onResetLayout: () -> Unit,
) {
    var section by remember { mutableStateOf(SettingsSection.GENERAL) }
    var confirmResetSetup by remember { mutableStateOf(false) }
    var confirmResetLayout by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            title = "Settings",
            subtitle = "General · Appearance · Java Runtime · Renderer · Storage · Launcher · Advanced · About",
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsSection.entries.forEach { item ->
                val active = section == item
                GlassSurface(
                    modifier = Modifier.clickable { section = item },
                    cornerRadius = 12.dp,
                    strong = active,
                    borderColor = if (active) NexoraColors.Secondary else NexoraColors.GlassBorderSubtle,
                ) {
                    Text(
                        text = item.label,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NexoraColors.TextPrimary,
                    )
                }
            }
        }

        when (section) {
            SettingsSection.GENERAL -> GlassSurface(cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("General", style = MaterialTheme.typography.titleMedium)
                    Text("Package: com.nexora.launcher", style = MaterialTheme.typography.bodyMedium)
                    Text("Device: ${state.primaryAbi} · Android ${state.androidRelease} (API ${state.androidApiLevel})", style = MaterialTheme.typography.bodyMedium)
                    Text("Default Version: Minecraft ${state.selectedVersionId}", style = MaterialTheme.typography.bodyMedium)
                }
            }

            SettingsSection.APPEARANCE -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassSurface(cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Appearance", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassBackdropTheme.entries.forEach { theme ->
                                val active = state.glassConfig.theme == theme
                                GlassSurface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onSelectGlassTheme(theme) },
                                    cornerRadius = 12.dp,
                                    strong = active,
                                    borderColor = if (active) NexoraColors.Secondary else NexoraColors.GlassBorderSubtle,
                                ) {
                                    Text(
                                        text = theme.label.substringBefore(' '),
                                        modifier = Modifier.padding(10.dp),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = NexoraColors.TextPrimary,
                                    )
                                }
                            }
                        }
                        ToggleLine("Enable RenderEffect blur (API 31+)", state.glassConfig.enableBlur, onToggleBlur)
                        Text("Blur Radius: ${state.glassConfig.blurRadiusDp.toInt()} dp", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = state.glassConfig.blurRadiusDp,
                            onValueChange = onBlurRadius,
                            valueRange = 0f..32f,
                            enabled = state.glassConfig.enableBlur,
                        )
                        Text("Surface Alpha: ${(state.glassConfig.surfaceAlpha * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = state.glassConfig.surfaceAlpha,
                            onValueChange = onSurfaceAlpha,
                            valueRange = 0.04f..0.22f,
                        )
                    }
                }

                // Layout Customization (manual controls moved out of startup; Default Layout applies automatically)
                val layout = state.layoutConfig
                GlassSurface(cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Layout Customization", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "NEXORA starts with its ready-to-use default layout automatically. Customize manually only if needed.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text("Landscape Layout", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexoraColors.TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LandscapeLayoutMode.entries.forEach { mode ->
                                val active = layout.landscapeLayout == mode
                                GlassSurface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onUpdateLayout { it.copy(landscapeLayout = mode) } },
                                    cornerRadius = 10.dp,
                                    strong = active,
                                    borderColor = if (active) NexoraColors.Secondary else NexoraColors.GlassBorderSubtle,
                                ) {
                                    Text(
                                        text = mode.label,
                                        modifier = Modifier.padding(8.dp),
                                        fontSize = 11.sp,
                                        color = NexoraColors.TextPrimary,
                                    )
                                }
                            }
                        }
                        Text("Navigation Side", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexoraColors.TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NavPanelSide.entries.forEach { side ->
                                val active = layout.navSide == side
                                GlassSurface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onUpdateLayout { it.copy(navSide = side) } },
                                    cornerRadius = 10.dp,
                                    strong = active,
                                    borderColor = if (active) NexoraColors.Secondary else NexoraColors.GlassBorderSubtle,
                                ) {
                                    Text(
                                        text = side.label,
                                        modifier = Modifier.padding(8.dp),
                                        fontSize = 11.sp,
                                        color = NexoraColors.TextPrimary,
                                    )
                                }
                            }
                        }
                        Text("Home View Style", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexoraColors.TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            HomeLayoutStyle.entries.forEach { style ->
                                val active = layout.homeStyle == style
                                GlassSurface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onUpdateLayout { it.copy(homeStyle = style) } },
                                    cornerRadius = 10.dp,
                                    strong = active,
                                    borderColor = if (active) NexoraColors.Secondary else NexoraColors.GlassBorderSubtle,
                                ) {
                                    Text(
                                        text = style.label,
                                        modifier = Modifier.padding(8.dp),
                                        fontSize = 11.sp,
                                        color = NexoraColors.TextPrimary,
                                    )
                                }
                            }
                        }
                        Text("Panel Spacing: ${layout.spacingDp.toInt()} dp", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = layout.spacingDp,
                            onValueChange = { v -> onUpdateLayout { it.copy(spacingDp = v) } },
                            valueRange = 8f..24f,
                        )
                        Text("Panel Padding: ${layout.paddingDp.toInt()} dp", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = layout.paddingDp,
                            onValueChange = { v -> onUpdateLayout { it.copy(paddingDp = v) } },
                            valueRange = 10f..26f,
                        )
                        Text("Component Scale: ${(layout.componentScale * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = layout.componentScale,
                            onValueChange = { v -> onUpdateLayout { it.copy(componentScale = v) } },
                            valueRange = 0.85f..1.15f,
                        )
                        Text("Icon Scale: ${(layout.iconScale * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = layout.iconScale,
                            onValueChange = { v -> onUpdateLayout { it.copy(iconScale = v) } },
                            valueRange = 0.85f..1.25f,
                        )
                        Text("Text Scale: ${(layout.textScale * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = layout.textScale,
                            onValueChange = { v -> onUpdateLayout { it.copy(textScale = v) } },
                            valueRange = 0.90f..1.15f,
                        )
                        ToggleLine("Show Home Hero", layout.showHomeHero) { checked ->
                            onUpdateLayout { it.copy(showHomeHero = checked) }
                        }
                        ToggleLine("Show Status Cards", layout.showHomeStatus) { checked ->
                            onUpdateLayout { it.copy(showHomeStatus = checked) }
                        }
                        ToggleLine("Show Quick Access", layout.showHomeQuickAccess) { checked ->
                            onUpdateLayout { it.copy(showHomeQuickAccess = checked) }
                        }
                        if (!confirmResetLayout) {
                            AuroraPrimaryButton(
                                text = "Reset to Default Layout",
                                icon = Icons.Rounded.Refresh,
                                onClick = { confirmResetLayout = true },
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Cancel",
                                    modifier = Modifier
                                        .clickable { confirmResetLayout = false }
                                        .padding(10.dp),
                                    fontSize = 12.sp,
                                    color = NexoraColors.TextSecondary,
                                )
                                AuroraPrimaryButton(
                                    text = "Confirm Reset",
                                    icon = Icons.Rounded.Refresh,
                                    onClick = {
                                        confirmResetLayout = false
                                        onResetLayout()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            SettingsSection.JAVA_RUNTIME -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassSurface(cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Java Runtime & Memory", style = MaterialTheme.typography.titleMedium)
                        ToggleLine("Auto-select Java runtime", state.autoSelectJava, onToggleAutoJava)
                        Text("Max JVM Heap (-Xmx): ${state.allocatedRamMb} MB", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = state.allocatedRamMb.toFloat(),
                            onValueChange = { onSetRamMb((it / 128f).toInt() * 128) },
                            valueRange = 512f..state.maxAllowedRamMb.toFloat().coerceAtLeast(1024f),
                        )
                        Text("ABI cap: ${state.maxAllowedRamMb} MB · Available RAM: ${state.availableRamMb} MB", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                GlassSurface(cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Component Manager", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Inspect installed Java runtimes, verify ABI compatibility, and repair missing files. First-Time Setup lives only in the initial onboarding flow.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        AuroraPrimaryButton(text = "Re-Scan Components", icon = Icons.Rounded.Refresh, onClick = onRescan)
                    }
                }
                state.runtimes.forEach { rt ->
                    GlassSurface(cornerRadius = 16.dp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(rt.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = when {
                                    !rt.compatible -> "Unsupported ABI"
                                    rt.complete -> "Verified"
                                    else -> "Missing Files"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = if (rt.complete && rt.compatible) NexoraColors.Success else NexoraColors.Warning,
                            )
                        }
                    }
                }
            }

            SettingsSection.RENDERER -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.renderers.forEach { item ->
                    val selected = item.renderer == state.selectedRenderer
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectRenderer(item.renderer) },
                        cornerRadius = 16.dp,
                        strong = selected,
                        borderColor = if (selected) NexoraColors.Secondary else NexoraColors.GlassBorderSubtle,
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(item.renderer.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = item.status.displayLabel,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = if (item.isReady) NexoraColors.Success else NexoraColors.Warning,
                                )
                            }
                            Text("${item.libraryFile} · ${item.reason}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                GlassSurface(cornerRadius = 16.dp) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToggleLine("GL4ES LIBGL_NOERROR", state.gl4esNoError) {
                            onToggleRendererFlags(it, state.zinkLazyDescriptors, state.mobileGluesMultidraw)
                        }
                        ToggleLine("Mesa Zink Lazy Descriptors", state.zinkLazyDescriptors) {
                            onToggleRendererFlags(state.gl4esNoError, it, state.mobileGluesMultidraw)
                        }
                        ToggleLine("MobileGlues Multidraw (ARM64)", state.mobileGluesMultidraw) {
                            onToggleRendererFlags(state.gl4esNoError, state.zinkLazyDescriptors, it)
                        }
                    }
                }
            }

            SettingsSection.STORAGE -> GlassSurface(cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Storage", style = MaterialTheme.typography.titleMedium)
                    Text("Directory: ${state.gameDirectory}", style = MaterialTheme.typography.bodyMedium)
                    Text("Total RAM: ${state.totalRamMb} MB · Available: ${state.availableRamMb} MB", style = MaterialTheme.typography.bodyMedium)
                }
            }

            SettingsSection.LAUNCHER -> GlassSurface(cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Launcher & Tasks", style = MaterialTheme.typography.titleMedium)
                    Text("Queued/Active Tasks: ${state.tasks.size}", style = MaterialTheme.typography.bodyMedium)
                    Text("Background downloads run via WorkManager NexoraBackgroundWorker with SHA-1/SHA-256 verification.", style = MaterialTheme.typography.bodyMedium)
                }
            }

            SettingsSection.ADVANCED -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassSurface(cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Advanced Diagnostics", style = MaterialTheme.typography.titleMedium)
                        state.engineDiagnosticLines.forEach { line ->
                            Text(
                                text = "• $line",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = NexoraColors.TextPrimary.copy(alpha = 0.88f),
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        AuroraPrimaryButton(text = "Re-Scan Diagnostics", icon = Icons.Rounded.Refresh, onClick = onRescan)
                    }
                }
                GlassSurface(cornerRadius = 18.dp) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Reset First-Time Setup", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Status: ${if (state.setupCompleted) "Completed (auto-hidden)" else "Pending"}. Re-enables the initial onboarding wizard without deleting valid runtime files or instances.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (!confirmResetSetup) {
                            AuroraPrimaryButton(
                                text = "Reset First-Time Setup",
                                icon = Icons.Rounded.Refresh,
                                onClick = { confirmResetSetup = true },
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Cancel",
                                    modifier = Modifier
                                        .clickable { confirmResetSetup = false }
                                        .padding(10.dp),
                                    fontSize = 12.sp,
                                    color = NexoraColors.TextSecondary,
                                )
                                AuroraPrimaryButton(
                                    text = "Confirm Reset",
                                    icon = Icons.Rounded.Refresh,
                                    onClick = {
                                        confirmResetSetup = false
                                        onResetSetup()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            SettingsSection.ABOUT -> GlassSurface(cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("About NEXORA Launcher", style = MaterialTheme.typography.titleMedium)
                    Text("Package: com.nexora.launcher", style = MaterialTheme.typography.bodyMedium)
                    Text("Reference Architecture: ZalithLauncher2Plus (GPL-3.0-only) & PojavLauncher (LGPL-3.0-only)", style = MaterialTheme.typography.bodyMedium)
                    Text("See NOTICE.md and LICENSE for full open-source attribution and compliance requirements.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun ContentModuleScreen(
    destination: NexoraDestination,
    state: NexoraUiState,
    onRescan: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            title = destination.label,
            subtitle = "Connected to NEXORA storage: ${state.gameDirectory}",
        )

        if (destination == NexoraDestination.VERSIONS) {
            if (state.installedVersions.isEmpty()) {
                GlassSurface(cornerRadius = 18.dp) {
                    Text(
                        text = "No verified Minecraft versions installed on disk yet.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                state.installedVersions.forEach { v ->
                    GlassSurface(cornerRadius = 16.dp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(v.versionId, style = MaterialTheme.typography.titleMedium)
                                Text("${v.loaderType} · Base ${v.baseMcVersion}", style = MaterialTheme.typography.bodyMedium)
                            }
                            Text(
                                if (v.installed) "INSTALLED" else "INCOMPLETE",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = if (v.installed) NexoraColors.Success else NexoraColors.Warning,
                            )
                        }
                    }
                }
            }
        } else {
            GlassSurface(cornerRadius = 18.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Module Status", style = MaterialTheme.typography.titleMedium)
                    state.engineDiagnosticLines.forEach { line ->
                        Text(
                            text = "• $line",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = NexoraColors.TextPrimary.copy(alpha = 0.88f),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    AuroraPrimaryButton(text = "Refresh Status", icon = Icons.Rounded.Refresh, onClick = onRescan)
                }
            }
        }
    }
}

@Composable
private fun ToggleLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = NexoraColors.TextPrimary,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = NexoraColors.Primary,
                checkedThumbColor = Color.White,
            ),
        )
    }
}
