package com.nexora.launcher.compose.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexora.launcher.compose.model.NexoraUiState
import com.nexora.launcher.compose.model.SetupComponentItem
import com.nexora.launcher.compose.theme.GlassSurface
import com.nexora.launcher.compose.theme.NexoraColors
import com.nexora.launcher.compose.ui.components.AuroraPrimaryButton
import com.nexora.launcher.runtime.ComponentDownloadManager
import com.nexora.launcher.runtime.ComponentInstallerManager

private enum class OnboardingStage {
    WELCOME,
    PROGRESS,
    COMPLETE,
}

/**
 * Responsive Glassmorphism First-Time Setup & Component Installer screen for Jetpack Compose.
 *
 * Uses the real WorkManager ComponentInstallCoordinator + ComponentInstallerManager engine:
 * - Portrait phones: clean single-column stacked layout (no squished sidebar or truncated text).
 * - Landscape / tablets: centered two-column summary + component list matching the web preview.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirstTimeSetupScreen(
    state: NexoraUiState,
    onRetryChecks: () -> Unit,
    onStartInstallAll: () -> Unit,
    onInstallComponent: (String) -> Unit,
    onCancelInstall: () -> Unit,
    onCompleteSetup: () -> Unit,
) {
    val initialStage = if (state.setupInstalling || state.setupStatus == ComponentInstallerManager.SetupStatus.NEEDS_REPAIR) {
        OnboardingStage.PROGRESS
    } else {
        OnboardingStage.WELCOME
    }
    var stage by remember { mutableStateOf(initialStage) }

    val supportedComponents: List<SetupComponentItem> = state.setupComponents.filter { item: SetupComponentItem ->
        item.supportedOnAbi
    }
    val installedCount: Int = supportedComponents.count { item: SetupComponentItem -> item.isInstalled }
    val totalComponents: Int = supportedComponents.size
    val mandatoryValid: Boolean = state.setupAllMandatoryValid
    val runtimesReady: Int = state.runtimes.count { it.compatible && it.complete }
    val runtimesTotal: Int = state.runtimes.count { it.compatible }
    val renderersReady: Int = state.renderers.count { it.isReady }
    val isRepairMode: Boolean = state.setupStatus == ComponentInstallerManager.SetupStatus.NEEDS_REPAIR

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isWide: Boolean = maxWidth >= 700.dp

        Column(
            modifier = Modifier
                .widthIn(max = 1040.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isWide) 24.dp else 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "NEXORA LAUNCHER",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        color = NexoraColors.Secondary,
                    )
                    Text(
                        text = if (isRepairMode) "Repair Components" else "First-Time Setup",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = NexoraColors.TextPrimary,
                    )
                }
                if (stage == OnboardingStage.PROGRESS) {
                    OutlinedButton(
                        onClick = onRetryChecks,
                        enabled = !state.loading && !state.setupInstalling,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Periksa ulang",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Periksa Ulang", fontSize = 12.sp)
                    }
                }
            }

            when (stage) {
                OnboardingStage.WELCOME -> {
                    GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp, strong = true) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Siapkan NEXORA di Perangkat Ini",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = NexoraColors.TextPrimary,
                            )
                            Text(
                                text = "NEXORA akan memeriksa arsitektur (${state.primaryAbi}), kompatibilitas Android ${state.androidRelease} (API ${state.androidApiLevel}), penyimpanan, Java Runtime, native library, dan renderer lalu mengunduh komponen wajib yang belum terpasang.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NexoraColors.TextSecondary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                InfoPill(label = "ABI: ${state.primaryAbi}", color = NexoraColors.CyanAccent)
                                InfoPill(
                                    label = "RAM: ${state.totalRamMb} MB",
                                    color = NexoraColors.Secondary,
                                )
                                InfoPill(
                                    label = if (state.setupNetworkOnline) "Online" else "Offline",
                                    color = if (state.setupNetworkOnline) NexoraColors.Success else NexoraColors.Warning,
                                )
                            }
                            Text(
                                text = "Setelah selesai terverifikasi, layar setup ini otomatis tersembunyi pada peluncuran berikutnya.",
                                fontSize = 12.sp,
                                color = NexoraColors.TextSecondary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            AuroraPrimaryButton(
                                text = "Mulai Pemeriksaan & Instalasi",
                                icon = Icons.Rounded.ArrowForward,
                                onClick = {
                                    onRetryChecks()
                                    stage = OnboardingStage.PROGRESS
                                },
                            )
                        }
                    }
                }

                OnboardingStage.PROGRESS -> {
                    if (isRepairMode) {
                        GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp,
                            borderColor = NexoraColors.Warning.copy(alpha = 0.6f),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = NexoraColors.Warning,
                                )
                                Text(
                                    text = "Beberapa komponen wajib hilang atau perlu diperbaiki. Komponen yang masih valid tidak akan diunduh ulang.",
                                    fontSize = 12.sp,
                                    color = NexoraColors.TextPrimary,
                                )
                            }
                        }
                    }

                    val deviceCard: @Composable (Modifier) -> Unit = { mod: Modifier ->
                        GlassSurface(modifier = mod, cornerRadius = 20.dp) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Informasi Perangkat & Validasi",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                SetupCheckLine(
                                    label = "Arsitektur",
                                    value = "${state.primaryAbi} (${if (state.is64Bit) "64-bit" else "32-bit"})",
                                    ok = true,
                                )
                                SetupCheckLine(
                                    label = "Android",
                                    value = "Android ${state.androidRelease} (API ${state.androidApiLevel})",
                                    ok = state.androidApiLevel >= 21,
                                )
                                SetupCheckLine(
                                    label = "Koneksi",
                                    value = if (state.setupNetworkOnline) "Online (HTTPS)" else "Offline",
                                    ok = state.setupNetworkOnline || mandatoryValid,
                                )
                                SetupCheckLine(
                                    label = "Java Runtimes",
                                    value = "$runtimesReady/$runtimesTotal valid",
                                    ok = runtimesTotal > 0 && runtimesReady == runtimesTotal,
                                )
                                SetupCheckLine(
                                    label = "Renderer",
                                    value = "$renderersReady/${state.renderers.size} ready",
                                    ok = renderersReady > 0,
                                )
                                SetupCheckLine(
                                    label = "Manifest",
                                    value = if (state.setupManifestVersion > 0) "v${state.setupManifestVersion}" else "Memuat...",
                                    ok = state.setupManifestVersion > 0,
                                )
                                if (state.setupInstallRoot.isNotBlank()) {
                                    Text(
                                        text = state.setupInstallRoot,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = NexoraColors.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                state.setupError?.let { err: String ->
                                    Text(
                                        text = err,
                                        fontSize = 11.sp,
                                        color = NexoraColors.Warning,
                                    )
                                }
                            }
                        }
                    }

                    val componentsCard: @Composable (Modifier) -> Unit = { mod: Modifier ->
                        Column(
                            modifier = mod,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Komponen Wajib ($installedCount/$totalComponents)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (state.setupRemainingBytes > 0L) {
                                    Text(
                                        text = ComponentDownloadManager.formatBytes(state.setupRemainingBytes),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = NexoraColors.Secondary,
                                    )
                                }
                            }

                            if (supportedComponents.isEmpty()) {
                                GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                                    Text(
                                        text = if (state.loading) "Memeriksa komponen pada disk..." else "Belum ada katalog komponen untuk ABI ini.",
                                        modifier = Modifier.padding(16.dp),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            } else {
                                supportedComponents.forEach { item: SetupComponentItem ->
                                    SetupComponentRow(
                                        item = item,
                                        installingAny = state.setupInstalling,
                                        onInstallOne = { onInstallComponent(item.id) },
                                    )
                                }
                            }
                        }
                    }

                    if (isWide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            componentsCard(Modifier.weight(1.65f))
                            deviceCard(Modifier.weight(1f))
                        }
                    } else {
                        deviceCard(Modifier.fillMaxWidth())
                        componentsCard(Modifier.fillMaxWidth())
                    }

                    // Bottom Action & Live Progress Card
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 22.dp,
                        strong = true,
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (state.setupInstalling) {
                                            state.setupActiveComponentName.ifBlank { "Memasang komponen..." }
                                        } else if (mandatoryValid) {
                                            "Semua komponen wajib terverifikasi"
                                        } else {
                                            "Status Instalasi ($installedCount/$totalComponents)"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = when {
                                            state.setupInstallMessage.isNotBlank() -> state.setupInstallMessage
                                            mandatoryValid -> "Tekan Lanjut untuk membuka ringkasan dan masuk ke Home."
                                            state.setupRemainingBytes > 0L -> "Total unduhan: ${ComponentDownloadManager.formatBytes(state.setupRemainingBytes)} · HTTPS + SHA-256"
                                            else -> "Periksa komponen lokal atau sambungkan internet untuk mengunduh."
                                        },
                                        fontSize = 11.5.sp,
                                        color = NexoraColors.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "${state.setupOverallPercent}%",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp,
                                    color = NexoraColors.TextPrimary,
                                )
                            }

                            LinearProgressIndicator(
                                progress = { (state.setupOverallPercent.coerceIn(0, 100)) / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = if (mandatoryValid) NexoraColors.Success else NexoraColors.Primary,
                                trackColor = Color.White.copy(alpha = 0.10f),
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (state.setupInstalling) {
                                    OutlinedButton(onClick = onCancelInstall) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Batal", fontSize = 12.sp)
                                    }
                                } else {
                                    if (!mandatoryValid) {
                                        AuroraPrimaryButton(
                                            text = "DOWNLOAD & INSTALL",
                                            icon = Icons.Rounded.Download,
                                            enabled = state.setupCanStartInstall && !state.loading,
                                            onClick = onStartInstallAll,
                                        )
                                    }
                                    AuroraPrimaryButton(
                                        text = if (mandatoryValid) "Lanjut ke Ringkasan" else "View Summary",
                                        icon = Icons.Rounded.ArrowForward,
                                        enabled = !state.loading && mandatoryValid && state.setupError == null,
                                        onClick = { stage = OnboardingStage.COMPLETE },
                                    )
                                }
                            }
                        }
                    }
                }

                OnboardingStage.COMPLETE -> {
                    GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp, strong = true) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (mandatoryValid) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = if (mandatoryValid) NexoraColors.Success else NexoraColors.Warning,
                                    modifier = Modifier.size(28.dp),
                                )
                                Text(
                                    text = if (mandatoryValid) "Setup Selesai" else "Komponen Belum Lengkap",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Text(
                                text = if (mandatoryValid) {
                                    "Seluruh komponen wajib ($installedCount/$totalComponents) untuk ${state.primaryAbi} telah terverifikasi di disk."
                                } else {
                                    "Masih ada komponen wajib yang belum terpasang ($installedCount/$totalComponents). Kembali ke langkah instalasi untuk mengunduh sisanya."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = NexoraColors.TextSecondary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(onClick = {
                                    onRetryChecks()
                                    stage = OnboardingStage.PROGRESS
                                }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Kembali ke Komponen", fontSize = 12.sp)
                                }
                                AuroraPrimaryButton(
                                    text = "Masuk ke NEXORA",
                                    icon = Icons.Rounded.ArrowForward,
                                    enabled = mandatoryValid && !state.setupInstalling,
                                    onClick = onCompleteSetup,
                                )
                            }
                            Text(
                                text = "Reset First-Time Setup tetap tersedia di Settings → Advanced.",
                                fontSize = 11.sp,
                                color = NexoraColors.TextSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupComponentRow(
    item: SetupComponentItem,
    installingAny: Boolean,
    onInstallOne: () -> Unit,
) {
    val badgeColor: Color = when (item.status) {
        ComponentInstallerManager.Status.INSTALLED -> NexoraColors.Success
        ComponentInstallerManager.Status.DOWNLOADING,
        ComponentInstallerManager.Status.VERIFYING,
        ComponentInstallerManager.Status.INSTALLING -> NexoraColors.CyanAccent
        ComponentInstallerManager.Status.FAILED -> NexoraColors.Danger
        ComponentInstallerManager.Status.READY_TO_DOWNLOAD -> NexoraColors.Secondary
        ComponentInstallerManager.Status.WAITING -> if (item.isPackageAvailable) NexoraColors.Secondary else NexoraColors.Warning
        ComponentInstallerManager.Status.NOT_AVAILABLE -> NexoraColors.Warning
    }

    val icon: ImageVector = when {
        item.id.startsWith("java_") -> Icons.Rounded.Memory
        item.id == "caciocavallo" -> Icons.Rounded.Monitor
        item.id == "lwjgl" -> Icons.Rounded.ViewInAr
        item.id == "jna" -> Icons.Rounded.Extension
        item.id == "native_libs" -> Icons.Rounded.Folder
        else -> Icons.Rounded.RocketLaunch
    }

    val sizeLabel: String = if (item.packageSizeBytes > 0L) {
        ComponentDownloadManager.formatBytes(item.packageSizeBytes)
    } else {
        ""
    }
    val speedLabel: String = if (item.isBusy && item.speedBytesPerSec > 0L) {
        ComponentDownloadManager.formatSpeed(item.speedBytesPerSec)
    } else {
        ""
    }

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        borderColor = if (item.isInstalled) {
            NexoraColors.Success.copy(alpha = 0.35f)
        } else if (item.isBusy) {
            NexoraColors.CyanAccent.copy(alpha = 0.55f)
        } else {
            NexoraColors.GlassBorderSubtle
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    badgeColor.copy(alpha = 0.28f),
                                    NexoraColors.Primary.copy(alpha = 0.18f),
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = item.name,
                        tint = badgeColor,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexoraColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(
                            item.version.takeIf { it.isNotBlank() },
                            sizeLabel.takeIf { it.isNotBlank() },
                            speedLabel.takeIf { it.isNotBlank() },
                        ).joinToString(" · ").ifBlank { item.description },
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = NexoraColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                InfoPill(label = item.statusBadge, color = badgeColor)
            }

            if (item.detail.isNotBlank()) {
                Text(
                    text = item.detail,
                    fontSize = 11.sp,
                    color = if (item.status == ComponentInstallerManager.Status.FAILED) {
                        NexoraColors.Danger
                    } else {
                        NexoraColors.TextSecondary
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (item.repairNeeded && item.repairReason.isNotBlank()) {
                Text(
                    text = "Perlu perbaikan: ${item.repairReason}",
                    fontSize = 11.sp,
                    color = NexoraColors.Warning,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (item.isBusy || (item.hasResumablePart && item.downloadPercent > 0)) {
                LinearProgressIndicator(
                    progress = { (item.progressPercent.coerceIn(0, 100)) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = badgeColor,
                    trackColor = Color.White.copy(alpha = 0.08f),
                )
            }

            if (!item.isInstalled && item.isPackageAvailable && !installingAny) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedButton(onClick = onInstallOne) {
                        Icon(
                            imageVector = if (item.status == ComponentInstallerManager.Status.FAILED) {
                                Icons.Rounded.Refresh
                            } else {
                                Icons.Rounded.Download
                            },
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                item.status == ComponentInstallerManager.Status.FAILED -> "Coba Lagi"
                                item.hasResumablePart -> "Lanjutkan"
                                else -> "Unduh & Pasang"
                            },
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoPill(label: String, color: Color) {
    Text(
        text = label,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun SetupCheckLine(label: String, value: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = NexoraColors.TextPrimary,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = if (ok) NexoraColors.Success else NexoraColors.Warning,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
