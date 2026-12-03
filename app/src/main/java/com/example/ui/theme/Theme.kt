package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val StudioShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Immutable
data class GlassPalette(
    val isDark: Boolean,
    val backdropTop: Color,
    val backdropBottom: Color,
    val orbPrimary: Color,
    val orbSecondary: Color,
    val orbTertiary: Color,
    val cardFillTop: Color,
    val cardFillBottom: Color,
    val cardBorderTop: Color,
    val cardBorderBottom: Color,
    val cardShadow: Color,
    val navBarTop: Color,
    val navBarBottom: Color,
    val navActivePill: Color,
    val ctaCoolStart: Color,
    val ctaCoolEnd: Color,
    val ctaWarmStart: Color,
    val ctaWarmEnd: Color,
    val progressTrack: Color,
    val progressFillStart: Color,
    val progressFillEnd: Color
)

private val DarkAuroraGlass = GlassPalette(
    isDark = true,
    backdropTop = Color(0xFF0A1526),
    backdropBottom = Color(0xFF0D1628),
    orbPrimary = Color(0xFF147E9E),
    orbSecondary = Color(0xFF7B2F5E),
    orbTertiary = Color(0xFF28428A),
    cardFillTop = Color(0x24FFFFFF),
    cardFillBottom = Color(0x12FFFFFF),
    cardBorderTop = Color(0x4DFFFFFF),
    cardBorderBottom = Color(0x14FFFFFF),
    cardShadow = Color(0x55020814),
    navBarTop = Color(0xCC122035),
    navBarBottom = Color(0xE00D1728),
    navActivePill = Color(0x3000E5C3),
    ctaCoolStart = Color(0xFF8BF0B5),
    ctaCoolEnd = Color(0xFF38BDF8),
    ctaWarmStart = Color(0xFF9B51E0),
    ctaWarmEnd = Color(0xFFFF4D6D),
    progressTrack = Color(0x28FFFFFF),
    progressFillStart = Color(0xFFA3F77B),
    progressFillEnd = Color(0xFF00E5C3)
)

private val LightMilkGlass = GlassPalette(
    isDark = false,
    backdropTop = Color(0xFFE3ECF8),
    backdropBottom = Color(0xFFEDF2FA),
    orbPrimary = Color(0xFFFFFFFF),
    orbSecondary = Color(0xFFCCE0FA),
    orbTertiary = Color(0xFFD9E6FA),
    cardFillTop = Color(0xF5FFFFFF),
    cardFillBottom = Color(0xE0F6F9FF),
    cardBorderTop = Color(0xFFFFFFFF),
    cardBorderBottom = Color(0xFFB5C7E0),
    cardShadow = Color(0x3D475569),
    navBarTop = Color(0xFAFFFFFF),
    navBarBottom = Color(0xEBEEF4FC),
    navActivePill = Color(0x242196F3),
    ctaCoolStart = Color(0xFF2196F3),
    ctaCoolEnd = Color(0xFF38BDF8),
    ctaWarmStart = Color(0xFF7C6BFF),
    ctaWarmEnd = Color(0xFFEC4899),
    progressTrack = Color(0xFFDCE5F2),
    progressFillStart = Color(0xFF2196F3),
    progressFillEnd = Color(0xFF00B89C)
)

val LocalGlassPalette = staticCompositionLocalOf { DarkAuroraGlass }

val MaterialTheme.glass: GlassPalette
    @Composable
    get() = LocalGlassPalette.current

@Composable
fun ActionBubbleTheme(
    themeMode: String = "DARK",
    accentHex: String = "#00E5C3",
    displayFontKey: String = "space_grotesk",
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> isSystemInDarkTheme()
    }

    val customPrimary = runCatching {
        Color(android.graphics.Color.parseColor(accentHex))
    }.getOrDefault(CyanTeal)

    val onCustomPrimary = if (customPrimary.luminance() > 0.45f) Color(0xFF041C18) else Color.White

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = customPrimary,
            onPrimary = onCustomPrimary,
            primaryContainer = customPrimary.copy(alpha = 0.20f),
            onPrimaryContainer = customPrimary,
            secondary = ElectricIndigo,
            onSecondary = Color.White,
            secondaryContainer = ElectricIndigo.copy(alpha = 0.22f),
            onSecondaryContainer = Color(0xFFDCD6FF),
            tertiary = WarmAmber,
            onTertiary = Color(0xFF281800),
            tertiaryContainer = WarmAmber.copy(alpha = 0.20f),
            onTertiaryContainer = WarmAmber,
            background = ObsidianBg,
            onBackground = TextPrimaryDark,
            surface = ObsidianSurface,
            onSurface = TextPrimaryDark,
            surfaceVariant = ObsidianSurfaceHigh,
            onSurfaceVariant = TextSecondaryDark,
            outline = ObsidianOutline,
            error = CoralRose,
            onError = Color.White
        )
    } else {
        val lightPrimary = if (accentHex.equals("#00E5C3", ignoreCase = true)) {
            ElectricBlue
        } else if (customPrimary.luminance() > 0.65f) {
            CyanTealDark
        } else {
            customPrimary
        }
        val onLightPrimary = if (lightPrimary.luminance() > 0.48f) Color(0xFF041C18) else Color.White
        lightColorScheme(
            primary = lightPrimary,
            onPrimary = onLightPrimary,
            primaryContainer = lightPrimary.copy(alpha = 0.14f),
            onPrimaryContainer = lightPrimary,
            secondary = ElectricIndigo,
            onSecondary = Color.White,
            secondaryContainer = ElectricIndigo.copy(alpha = 0.12f),
            onSecondaryContainer = Color(0xFF4338CA),
            tertiary = Color(0xFFD97706),
            onTertiary = Color.White,
            tertiaryContainer = WarmAmber.copy(alpha = 0.22f),
            onTertiaryContainer = Color(0xFF78350F),
            background = StudioLightBg,
            onBackground = TextPrimaryLight,
            surface = StudioLightSurface,
            onSurface = TextPrimaryLight,
            surfaceVariant = StudioLightSurfaceHigh,
            onSurfaceVariant = TextSecondaryLight,
            outline = Color(0xFFC8D6EA),
            error = CoralRose,
            onError = Color.White
        )
    }

    val glassPalette = if (isDark) DarkAuroraGlass else LightMilkGlass
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findThemeActivity()
            if (activity != null) {
                val controller = WindowCompat.getInsetsController(activity.window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    CompositionLocalProvider(
        LocalGlassPalette provides glassPalette,
        LocalContentColor provides colorScheme.onBackground
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = createStudioTypography(displayFontKey),
            shapes = StudioShapes,
            content = content
        )
    }
}

private tailrec fun Context.findThemeActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findThemeActivity()
    else -> null
}

