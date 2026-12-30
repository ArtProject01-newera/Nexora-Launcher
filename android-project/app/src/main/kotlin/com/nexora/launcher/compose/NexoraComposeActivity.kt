package com.nexora.launcher.compose

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.nexora.launcher.compose.ui.NexoraComposeApp
import com.nexora.launcher.compose.ui.NexoraLauncherViewModel

/**
 * Side-by-side Jetpack Compose entry activity for the NEXORA Glassmorphism migration.
 *
 * Kept alongside the legacy XML [com.nexora.launcher.MainActivity] until Android CI builds
 * and physical device tests confirm full feature parity across ARM64 and ARMv7.
 */
class NexoraComposeActivity : ComponentActivity() {

    private val viewModel: NexoraLauncherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            NexoraComposeApp(viewModel = viewModel)
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshDiagnostics()
    }
}
