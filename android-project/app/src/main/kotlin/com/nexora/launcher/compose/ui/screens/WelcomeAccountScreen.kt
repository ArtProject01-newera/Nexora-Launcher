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
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexora.launcher.compose.theme.GlassSurface
import com.nexora.launcher.compose.theme.NexoraColors
import com.nexora.launcher.compose.ui.components.AuroraPrimaryButton

/**
 * Zalith-style first-launch account onboarding shown when no Minecraft account exists yet.
 * No custom NEXORA registration, email, or password collection.
 */
@Composable
fun WelcomeAccountScreen(
    onCreateOffline: (String) -> Unit,
    onStartMicrosoftAuth: () -> Unit,
) {
    var mode by remember { mutableStateOf("choose") }
    var draftName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            strong = true,
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Welcome to NEXORA",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = NexoraColors.TextPrimary,
                )
                Text(
                    text = "Add a Minecraft account to begin. No NEXORA account or password is required.",
                    fontSize = 13.sp,
                    color = NexoraColors.TextSecondary,
                )

                Spacer(modifier = Modifier.height(4.dp))

                when (mode) {
                    "choose" -> {
                        AuroraPrimaryButton(
                            text = "Add Microsoft Account",
                            icon = Icons.Rounded.Key,
                            onClick = onStartMicrosoftAuth,
                        )
                        OutlinedButton(
                            onClick = { mode = "offline" },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Add Offline Account (Local Only)")
                        }
                    }

                    "offline" -> {
                        OutlinedTextField(
                            value = draftName,
                            onValueChange = { draftName = it },
                            label = { Text("Minecraft Username (3–16 chars)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "Offline accounts work locally only and never verify Minecraft ownership.",
                            fontSize = 11.sp,
                            color = NexoraColors.TextSecondary,
                        )
                        AuroraPrimaryButton(
                            text = "Continue with Offline Account",
                            icon = Icons.Rounded.PersonAdd,
                            enabled = draftName.trim().length in 3..16,
                            onClick = {
                                onCreateOffline(draftName.trim())
                                draftName = ""
                            },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            OutlinedButton(onClick = { mode = "choose" }) {
                                Text("Back")
                            }
                            OutlinedButton(onClick = onStartMicrosoftAuth) {
                                Text("Microsoft Sign-In")
                            }
                        }
                    }
                }
            }
        }
    }
}
