package com.nexora.launcher.compose.content

import com.nexora.launcher.engine.RendererProfileManager
import com.nexora.launcher.launch.LaunchConfig
import java.io.File
import java.util.Locale

/**
 * Validates whether a shader pack inside an isolated instance is actually usable.
 * Never marks a shader as Ready just because the .zip file exists.
 */
object ShaderCompatibilityValidator {

    enum class ShaderStatus {
        READY,
        MISSING_SHADER_MOD,
        RENDERER_NOT_READY,
        RENDERER_UNSUPPORTED,
        FILE_INVALID,
    }

    data class ValidationReport(
        val shaderFile: String,
        val status: ShaderStatus,
        val detectedShaderMod: String?,
        val renderer: LaunchConfig.Renderer,
        val message: String,
    )

    private val SHADER_CAPABLE_RENDERERS = setOf(
        LaunchConfig.Renderer.MOBILEGLUES,
        LaunchConfig.Renderer.LTW,
        LaunchConfig.Renderer.ZINK,
        LaunchConfig.Renderer.ANGLE,
    )

    fun validate(
        instanceDir: File,
        shaderFile: File,
        selectedRenderer: LaunchConfig.Renderer,
        rendererStatus: RendererProfileManager.ReadinessStatus,
    ): ValidationReport {
        if (!shaderFile.isFile || !shaderFile.name.lowercase(Locale.ROOT).endsWith(".zip") || shaderFile.length() <= 0L) {
            return ValidationReport(
                shaderFile = shaderFile.name,
                status = ShaderStatus.FILE_INVALID,
                detectedShaderMod = null,
                renderer = selectedRenderer,
                message = "Shader pack must be a non-empty .zip archive.",
            )
        }

        if (selectedRenderer !in SHADER_CAPABLE_RENDERERS) {
            return ValidationReport(
                shaderFile = shaderFile.name,
                status = ShaderStatus.RENDERER_UNSUPPORTED,
                detectedShaderMod = detectShaderMod(File(instanceDir, "mods")),
                renderer = selectedRenderer,
                message = "${selectedRenderer.name} does not provide reliable desktop shader pipeline support. Switch to MobileGlues, LTW, ANGLE, or Zink.",
            )
        }

        if (rendererStatus != RendererProfileManager.ReadinessStatus.READY) {
            return ValidationReport(
                shaderFile = shaderFile.name,
                status = ShaderStatus.RENDERER_NOT_READY,
                detectedShaderMod = detectShaderMod(File(instanceDir, "mods")),
                renderer = selectedRenderer,
                message = "Renderer ${selectedRenderer.name} is $rendererStatus (missing or unverified native binary).",
            )
        }

        val shaderMod = detectShaderMod(File(instanceDir, "mods"))
        if (shaderMod == null) {
            return ValidationReport(
                shaderFile = shaderFile.name,
                status = ShaderStatus.MISSING_SHADER_MOD,
                detectedShaderMod = null,
                renderer = selectedRenderer,
                message = "No Iris, Oculus, or OptiFine mod JAR detected inside this instance's mods/ folder.",
            )
        }

        return ValidationReport(
            shaderFile = shaderFile.name,
            status = ShaderStatus.READY,
            detectedShaderMod = shaderMod,
            renderer = selectedRenderer,
            message = "Compatible: $shaderMod found and ${selectedRenderer.name} verified READY.",
        )
    }

    fun detectShaderMod(modsDir: File): String? {
        if (!modsDir.isDirectory) return null
        val jars = modsDir.listFiles { f: File -> f.isFile && f.name.endsWith(".jar", ignoreCase = true) }
            ?: return null
        for (jar in jars) {
            val lower = jar.name.lowercase(Locale.ROOT)
            when {
                lower.contains("iris") -> return "Iris (${jar.name})"
                lower.contains("oculus") -> return "Oculus (${jar.name})"
                lower.contains("optifine") -> return "OptiFine (${jar.name})"
            }
        }
        return null
    }
}
