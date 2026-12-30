package com.nexora.launcher.compose.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Unified 11-route Zalith-inspired navigation for NEXORA Launcher.
 * Old duplicate routes (INSTANCES, RUNTIME, RENDERER, TASKS, PERFORMANCE, DIAGNOSTICS,
 * IMPORT_EXPORT, ABOUT) are removed and consolidated cleanly inside HOME and SETTINGS.
 */
enum class NexoraDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val bottomBar: Boolean,
) {
    HOME("home", "Home", Icons.Rounded.Home, bottomBar = true),
    VERSIONS("versions", "Versions", Icons.Rounded.Layers, bottomBar = true),
    ACCOUNTS("accounts", "Accounts", Icons.Rounded.AccountCircle, bottomBar = false),
    MODS("mods", "Mods", Icons.Rounded.Extension, bottomBar = true),
    MODPACKS("modpacks", "Modpacks", Icons.Rounded.Inventory2, bottomBar = false),
    RESOURCE_PACKS("resourcepacks", "Resource Packs", Icons.Rounded.Palette, bottomBar = false),
    SHADERS("shaders", "Shaders", Icons.Rounded.AutoAwesome, bottomBar = false),
    CONTROLS("controls", "Controls", Icons.Rounded.Gamepad, bottomBar = true),
    DOWNLOADS("downloads", "Downloads", Icons.Rounded.Download, bottomBar = false),
    FILES("files", "File Manager", Icons.Rounded.Folder, bottomBar = false),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, bottomBar = true),
}
