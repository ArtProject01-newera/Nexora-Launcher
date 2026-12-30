package com.nexora.launcher.compose.theme

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * NEXORA Premium Glassmorphism design system for Jetpack Compose Material 3.
 *
 * Uses real RenderEffect blur on Android 12+ (API 31+) when [GlassConfig.enableBlur] is true,
 * and gracefully falls back to layered translucent frosted glass surfaces on Android 5.0–11
 * (API 21–30) so ARMv7 and older devices remain fast and visually consistent.
 */
object NexoraColors {
    val Background = Color(0xFF080914)
    val Surface = Color(0xFF111426)
    val SurfaceElevated = Color(0xFF191D36)
    val Primary = Color(0xFF8B35FF)
    val Secondary = Color(0xFFB66BFF)
    val CyanAccent = Color(0xFF38BDF8)
    val Success = Color(0xFF10B981)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF9CA3AF)
    val GlassBorderPurple = Color(0x52B66BFF)
    val GlassBorderSubtle = Color(0x28FFFFFF)
}

enum class GlassBackdropTheme(val label: String) {
    AURORA("Aurora Violet"),
    MIDNIGHT("Midnight Indigo"),
    NEBULA("Nebula Magenta"),
}

@Immutable
data class GlassConfig(
    val theme: GlassBackdropTheme = GlassBackdropTheme.AURORA,
    val enableBlur: Boolean = true,
    val blurRadiusDp: Float = 20f,
    val surfaceAlpha: Float = 0.09f,
) {
    val supportsNativeBlur: Boolean
        get() = enableBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
}

enum class LandscapeLayoutMode(val label: String) {
    AUTO("Auto"),
    SIDEBAR("Sidebar"),
    RAIL("Rail"),
    TOP("Top Bar"),
}

enum class NavPanelSide(val label: String) {
    LEFT("Left"),
    RIGHT("Right"),
}

enum class HomeLayoutStyle(val label: String) {
    DEFAULT("Default"),
    CLASSIC("Classic"),
    COMPACT("Compact"),
}

@Immutable
data class NexoraLayoutConfig(
    val landscapeLayout: LandscapeLayoutMode = LandscapeLayoutMode.AUTO,
    val navSide: NavPanelSide = NavPanelSide.LEFT,
    val homeStyle: HomeLayoutStyle = HomeLayoutStyle.DEFAULT,
    val spacingDp: Float = 14f,
    val paddingDp: Float = 16f,
    val componentScale: Float = 1f,
    val iconScale: Float = 1f,
    val textScale: Float = 1f,
    val showHomeHero: Boolean = true,
    val showHomeStatus: Boolean = true,
    val showHomeQuickAccess: Boolean = true,
)

val LocalGlassConfig = staticCompositionLocalOf { GlassConfig() }
val LocalLayoutConfig = staticCompositionLocalOf { NexoraLayoutConfig() }

private val NexoraDarkColorScheme = darkColorScheme(
    primary = NexoraColors.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B157A),
    onPrimaryContainer = Color(0xFFF3E8FF),
    secondary = NexoraColors.Secondary,
    onSecondary = Color(0xFF120624),
    tertiary = NexoraColors.CyanAccent,
    background = NexoraColors.Background,
    onBackground = NexoraColors.TextPrimary,
    surface = NexoraColors.Surface,
    onSurface = NexoraColors.TextPrimary,
    surfaceVariant = NexoraColors.SurfaceElevated,
    onSurfaceVariant = NexoraColors.TextSecondary,
    outline = NexoraColors.GlassBorderPurple,
    error = NexoraColors.Danger,
)

private val NexoraTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        color = NexoraColors.TextPrimary,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = NexoraColors.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = NexoraColors.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = NexoraColors.TextSecondary,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        color = NexoraColors.TextPrimary,
    ),
)

@Composable
fun NexoraGlassTheme(
    glassConfig: GlassConfig = GlassConfig(),
    layoutConfig: NexoraLayoutConfig = NexoraLayoutConfig(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalGlassConfig provides glassConfig,
        LocalLayoutConfig provides layoutConfig,
    ) {
        MaterialTheme(
            colorScheme = NexoraDarkColorScheme,
            typography = NexoraTypography,
            content = content,
        )
    }
}

/**
 * Luminous dark indigo-violet-cyan aurora mesh backdrop inspired by frosted glass dashboards.
 */
@Composable
fun AuroraBackdrop(
    modifier: Modifier = Modifier,
    theme: GlassBackdropTheme = LocalGlassConfig.current.theme,
) {
    val config = LocalGlassConfig.current
    val (orbA, orbB, orbC) = when (theme) {
        GlassBackdropTheme.AURORA -> Triple(
            Color(0x888B35FF),
            Color(0x6638BDF8),
            Color(0x55B66BFF),
        )
        GlassBackdropTheme.MIDNIGHT -> Triple(
            Color(0x77312E81),
            Color(0x551E3A8A),
            Color(0x446366F1),
        )
        GlassBackdropTheme.NEBULA -> Triple(
            Color(0x88B66BFF),
            Color(0x66EC4899),
            Color(0x556D28D9),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NexoraColors.Background)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (config.supportsNativeBlur) {
                        Modifier.blur((config.blurRadiusDp * 1.6f).dp)
                    } else {
                        Modifier
                    }
                )
        ) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(orbA, Color.Transparent),
                    center = Offset(w * 0.16f, h * 0.14f),
                    radius = w.coerceAtLeast(h) * 0.62f,
                ),
                radius = w.coerceAtLeast(h) * 0.62f,
                center = Offset(w * 0.16f, h * 0.14f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(orbB, Color.Transparent),
                    center = Offset(w * 0.88f, h * 0.22f),
                    radius = w.coerceAtLeast(h) * 0.56f,
                ),
                radius = w.coerceAtLeast(h) * 0.56f,
                center = Offset(w * 0.88f, h * 0.22f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(orbC, Color.Transparent),
                    center = Offset(w * 0.62f, h * 0.90f),
                    radius = w.coerceAtLeast(h) * 0.58f,
                ),
                radius = w.coerceAtLeast(h) * 0.58f,
                center = Offset(w * 0.62f, h * 0.90f),
            )
        }
    }
}

/**
 * Layered frosted glass panel with thin specular border and graceful API 21–30 fallback.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    strong: Boolean = false,
    borderColor: Color = if (strong) NexoraColors.GlassBorderPurple else NexoraColors.GlassBorderSubtle,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlassConfig.current
    val shape = RoundedCornerShape(cornerRadius)
    val baseAlpha = (if (strong) glass.surfaceAlpha + 0.05f else glass.surfaceAlpha).coerceIn(0.04f, 0.28f)
    val fallbackBoost = if (glass.supportsNativeBlur) 0f else 0.06f

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = baseAlpha + fallbackBoost),
                        NexoraColors.Surface.copy(alpha = 0.72f - baseAlpha * 0.4f),
                    )
                )
            )
            .border(width = 1.dp, color = borderColor, shape = shape),
        content = content,
    )
}
