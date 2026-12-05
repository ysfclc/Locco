package com.locco.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * Locco's semantic design tokens. Components consume semantic roles rather than
 * defining their own palette. The same roles exist in both appearance modes.
 */
internal data class LoccoPalette(
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val border: Color,
    val surfaceRaised: Color,
    val textDisabled: Color
)

internal val LocalLoccoPalette = staticCompositionLocalOf {
    LoccoPalette(
        success = Color(0xFF167C58),
        warning = Color(0xFF946200),
        danger = Color(0xFFB3261E),
        info = Color(0xFF315FAD),
        border = Color(0xFFD9DEE7),
        surfaceRaised = Color(0xFFFFFFFF),
        textDisabled = Color(0xFF777D87)
    )
}

/** 4dp base rhythm; use multiples rather than arbitrary component spacing. */
internal object LoccoSpace {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 20.dp
    val x6 = 24.dp
    val x8 = 32.dp
    val x10 = 40.dp
    val x12 = 48.dp
}

/** Shared corner geometry for controls, cards and larger sheets. */
internal object LoccoRadii {
    val small = 8.dp
    val medium = 14.dp
    val large = 20.dp
    val extraLarge = 28.dp
}

/** Motion durations are centralized so transitions remain purposeful and consistent. */
internal object LoccoMotion {
    const val micro = 160
    const val standard = 240
    const val emphasis = 360
    val enter: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val exit: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
}

/** Breakpoints are expressed in dp and map to compact, medium and expanded layouts. */
internal object LoccoBreakpoints {
    val compactMax = 599.dp
    val mediumMax = 839.dp
}

/** Content width and page gutters keep reading measure comfortable on large displays. */
internal object LoccoLayout {
    val contentMaxWidth = 720.dp
    val compactGutter = 16.dp
    val expandedGutter = 24.dp
}

/** Layer order for app content, sticky chrome, sheets and blocking dialogs. */
internal object LoccoZIndex {
    const val content = 0f
    const val sticky = 10f
    const val sheet = 20f
    const val dialog = 30f
}

/** Compact density is opt-in for information-dense lists; touch targets stay >=48dp. */
internal enum class LoccoDensityMode { Comfortable, Compact }

internal data class LoccoDensity(
    val pageGutter: androidx.compose.ui.unit.Dp,
    val sectionGap: androidx.compose.ui.unit.Dp,
    val rowMinHeight: androidx.compose.ui.unit.Dp,
    val touchTarget: androidx.compose.ui.unit.Dp
)

internal fun loccoDensity(mode: LoccoDensityMode): LoccoDensity = when (mode) {
    LoccoDensityMode.Comfortable -> LoccoDensity(20.dp, 20.dp, 64.dp, 48.dp)
    LoccoDensityMode.Compact -> LoccoDensity(16.dp, 12.dp, 56.dp, 48.dp)
}

/** Elevation tokens, intentionally restrained for a content-first workspace. */
internal object LoccoElevation {
    val none = 0.dp
    val raised = 2.dp
    val overlay = 8.dp
}

private val LightScheme = lightColorScheme(
    primary = Color(0xFF315FAD),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF102F66),
    secondary = Color(0xFF356B61),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD0EDE5),
    onSecondaryContainer = Color(0xFF123D35),
    tertiary = Color(0xFF167C58),
    onTertiary = Color(0xFFFFFFFF),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF171B22),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF171B22),
    surfaceVariant = Color(0xFFECEFF4),
    onSurfaceVariant = Color(0xFF535D6B),
    outline = Color(0xFF747E8D),
    outlineVariant = Color(0xFFD9DEE7)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFA9C4FF),
    onPrimary = Color(0xFF173B78),
    primaryContainer = Color(0xFF254B8B),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFF9DD7C9),
    onSecondary = Color(0xFF173D35),
    secondaryContainer = Color(0xFF28564C),
    onSecondaryContainer = Color(0xFFD0EDE5),
    tertiary = Color(0xFF8DD6B6),
    onTertiary = Color(0xFF073D2B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    background = Color(0xFF10141B),
    onBackground = Color(0xFFE7EAF0),
    surface = Color(0xFF171D26),
    onSurface = Color(0xFFE7EAF0),
    surfaceVariant = Color(0xFF252D39),
    onSurfaceVariant = Color(0xFFB7C0CD),
    outline = Color(0xFF8994A3),
    outlineVariant = Color(0xFF3B4654)
)

private val LightPalette = LoccoPalette(
    success = Color(0xFF167C58),
    warning = Color(0xFF946200),
    danger = Color(0xFFB3261E),
    info = Color(0xFF315FAD),
    border = Color(0xFFD9DEE7),
    surfaceRaised = Color(0xFFFFFFFF),
    textDisabled = Color(0xFF777D87)
)

private val DarkPalette = LoccoPalette(
    success = Color(0xFF8DD6B6),
    warning = Color(0xFFF2C66D),
    danger = Color(0xFFFFB4AB),
    info = Color(0xFFA9C4FF),
    border = Color(0xFF3B4654),
    surfaceRaised = Color(0xFF202936),
    textDisabled = Color(0xFF8994A3)
)

private val LoccoTypography = Typography(
    displaySmall = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
)

private val LoccoShapes = Shapes(
    extraSmall = RoundedCornerShape(LoccoRadii.small),
    small = RoundedCornerShape(LoccoRadii.small),
    medium = RoundedCornerShape(LoccoRadii.medium),
    large = RoundedCornerShape(LoccoRadii.large),
    extraLarge = RoundedCornerShape(LoccoRadii.extraLarge)
)

@Composable
internal fun LoccoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) DarkScheme else LightScheme
    val palette = if (darkTheme) DarkPalette else LightPalette
    CompositionLocalProvider(LocalLoccoPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = LoccoTypography,
            shapes = LoccoShapes,
            content = content
        )
    }
}
