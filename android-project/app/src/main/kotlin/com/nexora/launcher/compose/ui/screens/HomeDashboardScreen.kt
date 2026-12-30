package com.nexora.launcher.compose.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexora.launcher.compose.model.NexoraUiState
import com.nexora.launcher.compose.navigation.NexoraDestination
import com.nexora.launcher.compose.theme.GlassSurface
import com.nexora.launcher.compose.theme.NexoraColors
import com.nexora.launcher.compose.ui.components.AuroraPrimaryButton
import com.nexora.launcher.compose.ui.components.GlassKpiTile
import com.nexora.launcher.compose.ui.components.ReadinessDonutGauge
import com.nexora.launcher.compose.ui.components.SectionHeader

@Composable
fun HomeDashboardScreen(
    state: NexoraUiState,
    isWideScreen: Boolean,
    onNavigate: (NexoraDestination) -> Unit,
    onPlayClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onToggleAutoJava: (Boolean) -> Unit,
) {
    val layout = state.layoutConfig
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(layout.paddingDp.dp),
        verticalArrangement = Arrangement.spacedBy(layout.spacingDp.dp),
    ) {
        SectionHeader(
            title = "NEXORA",
            subtitle = "${state.primaryAbi} · Android ${state.androidRelease} (API ${state.androidApiLevel}) · ${state.glesLabel}",
        )

        // Hero Launch Card (PLAY prominent) + Readiness Ring
        val heroBlock: @Composable (Modifier, Modifier) -> Unit = { heroModifier: Modifier, statusModifier: Modifier ->
            GlassSurface(
                modifier = heroModifier,
                cornerRadius = 22.dp,
                strong = true,
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = if (state.isLaunchReady) "READY TO LAUNCH" else "SETUP REQUIRED",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.isLaunchReady) NexoraColors.Success else NexoraColors.Warning,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Minecraft ${state.selectedVersionId}",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Account: ${state.activeAccount?.username ?: "None selected"} · Java ${state.selectedJavaMajor} · ${state.selectedRenderer.name}",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.launchBlockerMessage != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = state.launchBlockerMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = NexoraColors.Warning,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AuroraPrimaryButton(
                            text = "PLAY",
                            icon = Icons.Rounded.PlayArrow,
                            onClick = onPlayClick,
                        )
                        GlassSurface(
                            modifier = Modifier.clickable(onClick = onRefreshClick),
                            cornerRadius = 14.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh status",
                                    tint = NexoraColors.TextPrimary,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Refresh",
                                    color = NexoraColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            if (isWideScreen) Spacer(modifier = Modifier.width(12.dp))
            else Spacer(modifier = Modifier.height(12.dp))

            GlassSurface(
                modifier = statusModifier,
                cornerRadius = 22.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ReadinessDonutGauge(percent = state.readinessScore, label = "Ready")
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "Device Status", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "RAM: ${state.allocatedRamMb} / ${state.totalRamMb} MB",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Renderer: ${state.selectedRendererStatus?.status?.displayLabel ?: "Not Installed"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.selectedRendererStatus?.isReady == true) NexoraColors.Success else NexoraColors.Warning,
                        )
                    }
                }
            }
        }

        if (layout.showHomeHero) {
            if (isWideScreen) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    heroBlock(Modifier.weight(1.75f), Modifier.weight(1f))
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    heroBlock(Modifier.fillMaxWidth(), Modifier.fillMaxWidth())
                }
            }
        }

        // Compact Status Strip (links to new 11 routes only)
        if (layout.showHomeStatus) {
        val statusItems = listOf(
            Triple("Account", state.activeAccount?.username ?: "None", NexoraDestination.ACCOUNTS),
            Triple("Version", state.selectedVersionId, NexoraDestination.VERSIONS),
            Triple("Java Runtime", "Java ${state.selectedJavaMajor}", NexoraDestination.SETTINGS),
            Triple("Renderer", state.selectedRenderer.name, NexoraDestination.SETTINGS),
        )
        if (isWideScreen) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                statusItems.forEachIndexed { idx, (label, value, dest) ->
                    val (icon, colors, sub) = homeTileVisuals(idx, state)
                    GlassKpiTile(
                        title = label,
                        value = value,
                        subtitle = sub,
                        icon = icon,
                        orbColors = colors,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(dest) },
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (rowStart in listOf(0, 2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (idx in rowStart..rowStart + 1) {
                            val (label, value, dest) = statusItems[idx]
                            val (icon, colors, sub) = homeTileVisuals(idx, state)
                            GlassKpiTile(
                                title = label,
                                value = value,
                                subtitle = sub,
                                icon = icon,
                                orbColors = colors,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(dest) },
                            )
                        }
                    }
                }
            }
        }
        }

        // Shortcuts: Mods, Controls, Downloads
        if (layout.showHomeQuickAccess) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val shortcuts = listOf(
                Triple("Mods", Icons.Rounded.Extension, NexoraDestination.MODS),
                Triple("Controls", Icons.Rounded.Gamepad, NexoraDestination.CONTROLS),
                Triple("Downloads", Icons.Rounded.Download, NexoraDestination.DOWNLOADS),
            )
            shortcuts.forEach { (label, icon, dest) ->
                GlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onNavigate(dest) },
                    cornerRadius = 18.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(imageVector = icon, contentDescription = label, tint = NexoraColors.Secondary)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexoraColors.TextPrimary)
                    }
                }
            }
        }
        }

        // Auto Java Runtime toggle + Launcher Activity summary
        GlassSurface(cornerRadius = 18.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-select Java Runtime", color = NexoraColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("Matches OpenJDK 8/17/21 to Minecraft version", style = MaterialTheme.typography.bodyMedium, fontSize = 11.sp)
                    }
                    Switch(
                        checked = state.autoSelectJava,
                        onCheckedChange = onToggleAutoJava,
                        colors = SwitchDefaults.colors(checkedTrackColor = NexoraColors.Primary, checkedThumbColor = Color.White),
                    )
                }
                if (state.engineDiagnosticLines.isNotEmpty()) {
                    Text(
                        text = state.engineDiagnosticLines.take(2).joinToString(" · "),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = NexoraColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun homeTileVisuals(index: Int, state: NexoraUiState): Triple<ImageVector, Pair<Color, Color>, String> = when (index) {
    0 -> Triple(
        Icons.Rounded.AccountCircle,
        NexoraColors.Primary to NexoraColors.Secondary,
        state.activeAccount?.modeLabel ?: "Tap to select",
    )
    1 -> Triple(
        Icons.Rounded.Layers,
        Color(0xFF4F46E5) to NexoraColors.CyanAccent,
        "${state.installedVersions.count { it.installed }} installed",
    )
    2 -> Triple(
        Icons.Rounded.Memory,
        Color(0xFF0EA5E9) to Color(0xFF10B981),
        if (state.runtimes.any { it.javaMajor == state.selectedJavaMajor && it.complete }) "Verified" else "Needs archive",
    )
    else -> Triple(
        Icons.Rounded.Settings,
        NexoraColors.Secondary to Color(0xFFEC4899),
        state.selectedRendererStatus?.status?.displayLabel ?: "Not Installed",
    )
}
