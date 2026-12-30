package com.nexora.launcher.compose.runtime

import com.nexora.launcher.runtime.JavaRuntimeManager

/**
 * Java Runtime selection policy (Automatic / Recommended / Manual) for NEXORA Full Edition.
 * Never confuses build JDK with the Android OpenJDK runtime used to launch Minecraft.
 */
object RuntimePolicyManager {

    enum class SelectionPolicy {
        AUTOMATIC,
        RECOMMENDED,
        MANUAL,
    }

    data class ResolutionResult(
        val selectedJavaMajor: Int,
        val policy: SelectionPolicy,
        val recommendedMajor: Int,
        val reason: String,
    )

    fun resolveRecommendedJavaMajor(mcVersionId: String, manifestJavaMajor: Int? = null): Int {
        if (manifestJavaMajor != null && manifestJavaMajor > 0) {
            return manifestJavaMajor
        }
        val clean = mcVersionId.trim().lowercase()
        val match = Regex("""^1\.(\d+)(?:\.(\d+))?""").find(clean)
        if (match != null) {
            val minor = match.groupValues[1].toIntOrNull() ?: 21
            val patch = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
            return when {
                minor <= 16 -> 8
                minor < 20 || (minor == 20 && patch <= 4) -> 17
                else -> 21
            }
        }
        return 21
    }

    fun resolve(
        policy: SelectionPolicy,
        mcVersionId: String,
        manifestJavaMajor: Int? = null,
        manualJavaMajor: Int? = null,
        runtimeManager: JavaRuntimeManager? = null,
    ): ResolutionResult {
        val recommended = resolveRecommendedJavaMajor(mcVersionId, manifestJavaMajor)
        return when (policy) {
            SelectionPolicy.MANUAL -> {
                val chosen = manualJavaMajor ?: recommended
                ResolutionResult(
                    selectedJavaMajor = chosen,
                    policy = policy,
                    recommendedMajor = recommended,
                    reason = if (chosen == recommended) {
                        "Manual Java $chosen matches recommended version for MC $mcVersionId."
                    } else {
                        "Manual override Java $chosen (recommended for MC $mcVersionId is Java $recommended)."
                    },
                )
            }
            SelectionPolicy.RECOMMENDED -> ResolutionResult(
                selectedJavaMajor = recommended,
                policy = policy,
                recommendedMajor = recommended,
                reason = "Using recommended Java $recommended for MC $mcVersionId.",
            )
            SelectionPolicy.AUTOMATIC -> {
                val isRecInstalled: Boolean = runtimeManager?.let { manager: JavaRuntimeManager ->
                    runCatching<Boolean> { manager.isRuntimeComplete(recommended) }.getOrDefault(false)
                } ?: false
                if (isRecInstalled || runtimeManager == null) {
                    ResolutionResult(
                        selectedJavaMajor = recommended,
                        policy = policy,
                        recommendedMajor = recommended,
                        reason = "Auto-selected Java $recommended for MC $mcVersionId.",
                    )
                } else {
                    val candidates: List<Int> = listOf(21, 17, 8).filter { major: Int -> major != recommended }
                    val fallback: Int = candidates.firstOrNull { major: Int ->
                        runCatching<Boolean> { runtimeManager.isRuntimeComplete(major) }.getOrDefault(false)
                    } ?: recommended
                    ResolutionResult(
                        selectedJavaMajor = fallback,
                        policy = policy,
                        recommendedMajor = recommended,
                        reason = if (fallback == recommended) {
                            "Java $recommended is required for MC $mcVersionId but not yet installed."
                        } else {
                            "Java $recommended missing; auto-fallback candidate is Java $fallback (compatibility not guaranteed)."
                        },
                    )
                }
            }
        }
    }
}
