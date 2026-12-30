package com.nexora.launcher.compose.ui.screens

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
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexora.launcher.compose.model.NexoraUiState
import com.nexora.launcher.compose.theme.GlassSurface
import com.nexora.launcher.compose.theme.NexoraColors
import com.nexora.launcher.compose.ui.components.AuroraPrimaryButton

private enum class OnboardingStage {
    WELCOME,
    PROGRESS,
    COMPLETE,
}

/**
 * Full-screen onboarding wizard shown ONLY before Home Dashboard while
 * setup_completed_v1 is false. Never shown inside main navigation or Settings.
 */
@Composable
fun FirstTimeSetupScreen(
    state: NexoraUiState,
    onRetryChecks: () -> Unit,
    onCompleteSetup: () -> Unit,
) {
    var stage by remember { mutableStateOf(OnboardingStage.WELCOME) }

    val runtimesReady = state.runtimes.count { it.compatible && it.complete }
    val runtimesTotal = state.runtimes.count { it.compatible }
    val renderersReady = state.renderers.count { it.isReady }
    val allMandatoryVerified = runtimesTotal > 0 && runtimesReady == runtimesTotal && renderersReady > 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "NEXORA LAUNCHER",
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            color = NexoraColors.Secondary,
        )

        when (stage) {
            OnboardingStage.WELCOME -> {
                GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp, strong = true) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Welcome to NEXORA",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = NexoraColors.TextPrimary,
                        )
                        Text(
                            text = "NEXORA will inspect your device architecture (${state.primaryAbi}), Android compatibility (API ${state.androidApiLevel}), storage directory, Java runtimes, native libraries, and renderers before opening the Home Dashboard.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Once completed, First-Time Setup hides automatically on every future launch and APK update.",
                            fontSize = 12.sp,
                            color = NexoraColors.TextSecondary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        AuroraPrimaryButton(
                            text = "Start First-Time Setup",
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
                GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp, strong = true) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Setup Progress",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        val progress = if (state.loading) 0.45f else 1f
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = NexoraColors.Secondary,
                        )
                        SetupCheckLine("Device & ABI", "${state.primaryAbi} (${if (state.is64Bit) "64-bit" else "32-bit"})", true)
                        SetupCheckLine("Android Compatibility", "Android ${state.androidRelease} (API ${state.androidApiLevel})", state.androidApiLevel >= 24)
                        SetupCheckLine("Storage Path", state.gameDirectory.ifBlank { "Resolving..." }, state.gameDirectory.isNotBlank())
                        SetupCheckLine("Java Runtimes", "$runtimesReady/$runtimesTotal verified on disk", runtimesTotal > 0 && runtimesReady == runtimesTotal)
                        SetupCheckLine("Native Renderers", "$renderersReady/${state.renderers.size} ready", renderersReady > 0)
                        SetupCheckLine("Minecraft Versions", "${state.installedVersions.count { it.installed }} installed", state.installedVersions.any { it.installed })

                        state.setupError?.let { err ->
                            Text(
                                text = "Verification error: $err",
                                color = NexoraColors.Warning,
                                fontSize = 12.sp,
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onRetryChecks, enabled = !state.loading) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                                Text(" Retry", fontSize = 12.sp)
                            }
                            AuroraPrimaryButton(
                                text = "View Summary",
                                icon = Icons.Rounded.ArrowForward,
                                enabled = !state.loading && state.setupError == null,
                                onClick = { stage = OnboardingStage.COMPLETE },
                            )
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
                                imageVector = if (allMandatoryVerified) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = if (allMandatoryVerified) NexoraColors.Success else NexoraColors.Warning,
                            )
                            Text(
                                text = if (allMandatoryVerified) "Setup Complete" else "Verification Finished (Missing Components)",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                        Text(
                            text = if (allMandatoryVerified) {
                                "All mandatory runtimes and native libraries passed verification for ${state.primaryAbi}."
                            } else {
                                "Some runtime or native binaries are still missing on disk ($runtimesReady/$runtimesTotal Java runtimes, $renderersReady renderers ready). Do not mark setup complete until mandatory files are installed, or use Component Manager inside Settings → Java Runtime after downloading."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = {
                                onRetryChecks()
                                stage = OnboardingStage.PROGRESS
                            }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                                Text(" Retry", fontSize = 12.sp)
                            }
                            AuroraPrimaryButton(
                                text = "Enter NEXORA",
                                icon = Icons.Rounded.ArrowForward,
                                enabled = allMandatoryVerified && state.setupError == null,
                                onClick = onCompleteSetup,
                            )
                        }
                        Text(
                            text = "Reset First-Time Setup is available only inside Settings → Advanced.",
                            fontSize = 11.sp,
                            color = NexoraColors.TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupCheckLine(label: String, value: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexoraColors.TextPrimary)
        Text(
            text = value,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = if (ok) NexoraColors.Success else NexoraColors.Warning,
        )
    }
}
